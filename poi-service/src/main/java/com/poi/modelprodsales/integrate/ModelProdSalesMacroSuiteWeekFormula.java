package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellReference;

import java.util.ArrayList;
import java.util.List;

/**
 * 生成产销的分厂套周格，按宏「写套内周公式」写。
 * 销售预测整额或写成 0；瓶颈投产-物料按光学比例拆成整数；
 * 投产计划-DP、模块投入、模块产出用同一套 LET，周期取该行最后一个有数的格子。
 * PMC 和两行产能的周格不改。
 */
public final class ModelProdSalesMacroSuiteWeekFormula {

    private ModelProdSalesMacroSuiteWeekFormula() {
    }

    public static int apply(Workbook wb, Sheet project, ModelProdSalesBundleSheetIndex bundle,
                            List<ModelProdSalesRecord> plantRecords, ModelProdSalesIntegrateLog log) {
        if (wb == null || project == null || bundle == null || bundle.isEmpty()
                || plantRecords == null || plantRecords.isEmpty()) {
            return 0;
        }
        int written = 0;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet plant = wb.getSheetAt(i);
            if (plant == null || !ModelProdSalesConstants.isPlantOutputSheetName(plant.getSheetName())) {
                continue;
            }
            String plantName = plant.getSheetName().trim();
            written += applyPlant(plant, plantName, project, bundle, recordsOnPlant(plantRecords, plantName));
        }
        if (log != null) {
            log.info("分厂套周公式已按宏写入，格数 " + written);
            log.stat("macro_suite_week_cells", written);
        }
        return written;
    }

    private static int applyPlant(Sheet plant, String plantName, Sheet project,
                                 ModelProdSalesBundleSheetIndex bundle,
                                 List<ModelProdSalesRecord> writtenRecords) {
        if (writtenRecords.isEmpty()) {
            return 0;
        }
        int header0 = ModelProdSalesLayout.rowHeader() - 1;
        int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
        int[] plantWeeks = weekColumns(plant, header0);
        if (plantWeeks.length == 0 || catCol < 0) {
            return 0;
        }
        int projHeader0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int projBiz = bizColumn(project, projHeader0);
        int[] projWeeks = alignProjectWeeks(project, projHeader0, plant, header0, plantWeeks);
        List<ModelProdSalesSummaryModuleRollupSupport.SuiteBlock> blocks =
                ModelProdSalesSummaryModuleRollupSupport.listSuiteBlocks(plant);
        int bi = 0;
        int n = 0;
        int span = ModelProdSalesLayout.blockRows(plant.getSheetName());
        for (int i = 0; i < writtenRecords.size(); i++) {
            ModelProdSalesRecord record = writtenRecords.get(i);
            if (record == null || ModelProdSalesProductKey.isBlank(record.productUniqueKey())) {
                continue;
            }
            if (bi >= blocks.size()) {
                break;
            }
            ModelProdSalesSummaryModuleRollupSupport.SuiteBlock block = blocks.get(bi++);
            n += writeSuite(plant, plantName, block.row0, span, catCol, plantWeeks,
                    project, projBiz, projWeeks, bundle, record);
        }
        return n;
    }

    private static int writeSuite(Sheet plant, String plantName, int blockRow0, int span, int catCol,
                                 int[] plantWeeks, Sheet project, int projBiz, int[] projWeeks,
                                 ModelProdSalesBundleSheetIndex bundle, ModelProdSalesRecord record) {
        int end0 = blockRow0 + Math.max(span, 1) - 1;
        int salesR = labelRow(plant, blockRow0, end0, catCol, "销售预测");
        int bnR = labelRow(plant, blockRow0, end0, catCol, "瓶颈投产-物料");
        int dpR = labelRow(plant, blockRow0, end0, catCol, "投产计划-DP");
        int inR = labelRow(plant, blockRow0, end0, catCol, "模块投入");
        int outR = labelRow(plant, blockRow0, end0, catCol, "模块产出");
        Integer src = bundle.row0(record, "销售预测");
        int srcRow0 = src == null ? -1 : src.intValue();
        SuiteRows rows = locateProjectRows(project, projBiz, srcRow0, plantName);
        boolean optMulti = opticsMulti(project, projBiz, srcRow0, projWeeks);
        String quoted = quote(project.getSheetName());
        int nWeek = plantWeeks.length;
        int gap = gapOf(projWeeks);
        int plantGap = gapOf(plantWeeks);
        int n = 0;
        for (int i = 1; i <= nWeek; i++) {
            int projCol1 = extrapolate(projWeeks, i);
            if (salesR >= 0) {
                String ref = rows.sales > 0 && projCol1 > 0
                        ? quoted + "!" + letter(projCol1) + rows.sales : "";
                putFormula(plant, salesR, plantWeeks[i - 1], salesFormula(ref, rows.salesHere));
                n++;
            }
            if (bnR >= 0 && writeBottleneck(plant, bnR, plantWeeks[i - 1], project, projCol1, rows)) {
                n++;
            }
            if (dpR >= 0) {
                putFormula(plant, dpR, plantWeeks[i - 1],
                        dpFormula(quoted, i, nWeek, projWeeks, gap, rows, optMulti));
                n++;
            }
            if (inR >= 0) {
                putFormula(plant, inR, plantWeeks[i - 1],
                        moduleInFormula(quoted, i, nWeek, projWeeks, gap, rows));
                n++;
            }
            if (outR >= 0) {
                putFormula(plant, outR, plantWeeks[i - 1],
                        moduleOutFormula(quoted, i, nWeek, plantWeeks, plantGap, inR + 1, projWeeks, gap, rows));
                n++;
            }
        }
        return n;
    }

    /** 生成时周格已被页面先写过。宏是在空格上拆分，这里按那个结果覆盖。 */
    private static boolean writeBottleneck(Sheet plant, int row0, int col1, Sheet project,
                                          int projCol1, SuiteRows rows) {
        if (rows.bn < 1 || projCol1 < 1) {
            return false;
        }
        Cell source = cell(project, rows.bn - 1, projCol1 - 1);
        if (!isHandNumber(source)) {
            return false;
        }
        double ratio = 0d;
        if (rows.optRatio > 0) {
            Cell ratioCell = cell(project, rows.optRatio - 1, projCol1 - 1);
            if (ratioCell != null && ratioCell.getCellType() == CellType.NUMERIC) {
                ratio = ratioCell.getNumericCellValue();
            }
        }
        double qty = source.getNumericCellValue();
        putNumber(plant, row0, col1, Math.rint(qty * ratio));
        return true;
    }

    static String salesFormula(String ref, boolean salesHere) {
        if (ref == null || ref.isEmpty()) {
            return ModelProdSalesExcelFormula.let("销", "0", "销");
        }
        if (!salesHere) {
            return ModelProdSalesExcelFormula.let("销", numOr0(ref), "0");
        }
        return ref;
    }

    static String dpFormula(String quoted, int target, int nWeek, int[] projWeeks, int gap,
                            SuiteRows rows, boolean optMulti) {
        String salesArea = weekArea(quoted, projWeeks, rows.sales);
        String optAnchor = anchor(quoted, projWeeks, rows.optRatio);
        String modAnchor = anchor(quoted, projWeeks, rows.modRatio);
        String extra = "0";
        boolean multi = optMulti && salesArea.length() > 0 && optAnchor.length() > 0;
        if (multi) {
            if (modAnchor.length() == 0) {
                extra = "IF(光比>0,1,0)";
            } else {
                extra = "IF(AND(光比>0,OR(模比=0,ROUND(光比*1000,0)/10<ROUND(模比*1000,0)/10)),1,0)";
            }
        }
        List<String> parts = new ArrayList<String>();
        parts.add("本序");
        parts.add(String.valueOf(target));
        parts.add("光周");
        parts.add("ABS(" + lastNumber(weekArea(quoted, projWeeks, rows.optCycle)) + ")");
        parts.add("模周");
        parts.add("ABS(" + lastNumber(weekArea(quoted, projWeeks, rows.modCycle)) + ")");
        if (multi) {
            parts.add("销区");
            parts.add(salesArea);
            parts.add("销位");
            parts.add(firstPos("销区"));
            parts.add("光比");
            parts.add(atPos(optAnchor, "销位"));
            if (modAnchor.length() > 0) {
                parts.add("模比");
                parts.add(atPos(modAnchor, "销位"));
            }
        }
        parts.add("加周");
        parts.add(extra);
        parts.add("源序");
        parts.add("本序+光周+模周+加周");
        parts.add("销");
        parts.add(takeNumber(anchor(quoted, projWeeks, rows.sales), "源序", nWeek, gap));
        parts.add("光良");
        parts.add(takeYield(anchor(quoted, projWeeks, rows.optYield), "本序", nWeek, gap));
        parts.add("模良");
        parts.add(takeYield(anchor(quoted, projWeeks, rows.modYield), "源序-模周", nWeek, gap));
        parts.add("光比例");
        parts.add(takeNumber(optAnchor, "源序", nWeek, gap));
        parts.add("ROUND(销/(光良*模良)*光比例,0)");
        return ModelProdSalesExcelFormula.let(parts.toArray(new String[0]));
    }

    static String moduleInFormula(String quoted, int target, int nWeek, int[] projWeeks, int gap, SuiteRows rows) {
        return ModelProdSalesExcelFormula.let(
                "本序", String.valueOf(target),
                "光周", "ABS(" + lastNumber(weekArea(quoted, projWeeks, rows.optCycle)) + ")",
                "源序", "本序-光周",
                "跨序", "源序-1",
                "前数", takeNumber(anchor(quoted, projWeeks, rows.bn), "源序", nWeek, gap),
                "前良", takeYield(anchor(quoted, projWeeks, rows.optYield), "源序", nWeek, gap),
                "后数", takeNumber(anchor(quoted, projWeeks, rows.bn), "跨序", nWeek, gap),
                "后良", takeYield(anchor(quoted, projWeeks, rows.optYield), "跨序", nWeek, gap),
                "光比", takeNumber(anchor(quoted, projWeeks, rows.optRatio), "本序", nWeek, gap),
                "模比", takeNumber(anchor(quoted, projWeeks, rows.modRatio), "本序", nWeek, gap),
                "上一笔", "ROUND(前数*前良,0)*MIN(光比,模比)",
                "这一笔", "ROUND(后数*后良,0)*MAX(0,模比-光比)",
                "上一笔+这一笔");
    }

    static String moduleOutFormula(String quoted, int target, int nWeek, int[] plantWeeks, int plantGap,
                                  int inputExcelRow, int[] projWeeks, int projGap, SuiteRows rows) {
        return ModelProdSalesExcelFormula.let(
                "本序", String.valueOf(target),
                "模周", "ABS(" + lastNumber(weekArea(quoted, projWeeks, rows.modCycle)) + ")",
                "源序", "本序-模周",
                "数量", takeNumber(localAnchor(plantWeeks, inputExcelRow), "源序", nWeek, plantGap),
                "良率", takeYield(anchor(quoted, projWeeks, rows.modYield), "源序", nWeek, projGap),
                "ROUND(数量*良率,0)");
    }

    static int extrapolate(int[] cols, int idx) {
        int n = cols == null ? 0 : cols.length;
        if (n < 1) {
            return 0;
        }
        if (idx >= 1 && idx <= n && cols[idx - 1] > 0) {
            return cols[idx - 1];
        }
        int anchor = 0;
        int anchorAt = 0;
        int gap = 1;
        int prev = 0;
        for (int i = 0; i < n; i++) {
            if (cols[i] > 0) {
                if (anchor == 0) {
                    anchor = cols[i];
                    anchorAt = i + 1;
                } else if (prev > 0) {
                    gap = cols[i] - prev;
                    if (gap < 1) {
                        gap = 1;
                    }
                    break;
                }
                prev = cols[i];
            }
        }
        if (anchor == 0) {
            return 0;
        }
        int col = idx >= 1
                ? anchor + (idx - anchorAt) * gap
                : anchor + (n + anchorAt - idx) * gap;
        if (col < 1) {
            col = 1;
        }
        if (col > 16384) {
            col = 16384;
        }
        return col;
    }

    private static SuiteRows locateProjectRows(Sheet project, int bizCol, int srcRow0, String plantName) {
        SuiteRows rows = new SuiteRows();
        if (project == null || bizCol < 0 || srcRow0 < 0) {
            return rows;
        }
        rows.sales = srcRow0 + 1;
        String salesText = ModelProdSalesCellReader.read(project, srcRow0, bizCol);
        rows.salesHere = plantMatches(salesText, plantName);
        int last = Math.min(project.getLastRowNum(), srcRow0 + 40);
        for (int r = srcRow0; r <= last; r++) {
            String text = ModelProdSalesCellReader.read(project, r, bizCol);
            if (text == null) {
                text = "";
            }
            if (r > srcRow0 && (isSalesStart(text) || isStop(text))) {
                break;
            }
            if (text.contains("瓶颈物料") && !text.contains("投产")) {
                rows.bn = r + 1;
            }
            if (text.contains("投产厂别")) {
                if (text.contains("Optics") && plantMatches(text, plantName)) {
                    rows.optRatio = r + 1;
                }
                if (text.contains("Module") && plantMatches(text, plantName)) {
                    rows.modRatio = r + 1;
                }
            } else if (text.contains("周期")) {
                if (text.contains("Optics")) {
                    rows.optCycle = r + 1;
                }
                if (text.contains("Module")) {
                    rows.modCycle = r + 1;
                }
            } else if (text.contains("良率")) {
                if (text.contains("Optics")) {
                    rows.optYield = r + 1;
                }
                if (text.contains("Module")) {
                    rows.modYield = r + 1;
                }
            }
        }
        return rows;
    }

    private static boolean opticsMulti(Sheet project, int bizCol, int srcRow0, int[] projWeeks) {
        if (project == null || bizCol < 0 || srcRow0 < 0) {
            return false;
        }
        int n = 0;
        int last = Math.min(project.getLastRowNum(), srcRow0 + 40);
        for (int r = srcRow0; r <= last; r++) {
            String text = ModelProdSalesCellReader.read(project, r, bizCol);
            if (text == null) {
                text = "";
            }
            if (r > srcRow0 && (isSalesStart(text) || isStop(text))) {
                break;
            }
            if (text.contains("Optics") && text.contains("投产厂别") && rowHasQuantity(project, r, projWeeks)) {
                n++;
            }
        }
        return n >= 2;
    }

    private static boolean rowHasQuantity(Sheet sheet, int row0, int[] cols1) {
        if (cols1 == null) {
            return false;
        }
        for (int col1 : cols1) {
            if (col1 > 0 && hasQuantity(cell(sheet, row0, col1 - 1))) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasQuantity(Cell cell) {
        if (cell == null || cell.getCellType() == CellType.FORMULA || cell.getCellType() == CellType.BLANK) {
            return false;
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return cell.getNumericCellValue() != 0d;
        }
        if (cell.getCellType() != CellType.STRING) {
            return false;
        }
        String t = cell.getStringCellValue();
        return t != null && !t.trim().isEmpty() && !"-".equals(t.trim()) && !"0".equals(t.trim());
    }

    private static boolean isHandNumber(Cell cell) {
        return cell != null
                && cell.getCellType() != CellType.FORMULA
                && cell.getCellType() == CellType.NUMERIC;
    }

    private static boolean isSalesStart(String text) {
        return text != null && text.startsWith(ModelProdSalesConstants.BIZ_SALES_FORECAST_PREFIX);
    }

    private static boolean isStop(String text) {
        return text != null && "RD返修".equals(text.trim());
    }

    private static boolean plantMatches(String text, String plantName) {
        if (text == null || plantName == null || plantName.isEmpty()) {
            return false;
        }
        return text.contains("(" + plantName + ")") || text.contains("（" + plantName + "）");
    }

    private static int labelRow(Sheet sheet, int from0, int to0, int catCol, String label) {
        for (int r = from0; r <= to0; r++) {
            String text = ModelProdSalesCellReader.read(sheet, r, catCol);
            if (label.equals(text == null ? "" : text.trim())) {
                return r;
            }
        }
        return -1;
    }

    /** 1-based 列号。没有对应周表头时为 0。 */
    private static int[] alignProjectWeeks(Sheet project, int projHeader0, Sheet plant, int plantHeader0,
                                           int[] plantWeeks) {
        int[] out = new int[plantWeeks.length];
        for (int i = 0; i < plantWeeks.length; i++) {
            String key = weekKey(ModelProdSalesCellReader.read(plant, plantHeader0, plantWeeks[i] - 1));
            int found = 0;
            if (!key.isEmpty()) {
                Row header = project.getRow(projHeader0);
                if (header != null) {
                    short last = header.getLastCellNum();
                    for (int c = 0; c < last; c++) {
                        if (key.equals(weekKey(ModelProdSalesCellReader.read(project, projHeader0, c)))) {
                            found = c + 1;
                            break;
                        }
                    }
                }
            }
            out[i] = found;
        }
        return out;
    }

    /** 1-based 周列。 */
    private static int[] weekColumns(Sheet sheet, int header0) {
        List<Integer> cols = new ArrayList<Integer>();
        Row header = sheet.getRow(header0);
        if (header == null) {
            return new int[0];
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if (ModelProdSalesProjectBottleneckRollupSupport.isWeekLabel(
                    ModelProdSalesCellReader.read(sheet, header0, c))) {
                cols.add(Integer.valueOf(c + 1));
            }
        }
        int[] out = new int[cols.size()];
        for (int i = 0; i < cols.size(); i++) {
            out[i] = cols.get(i).intValue();
        }
        return out;
    }

    static String weekKey(String text) {
        if (!ModelProdSalesProjectBottleneckRollupSupport.isWeekLabel(text)) {
            return "";
        }
        String[] bits = text.trim().split("/");
        int yy = Integer.parseInt(bits[0].trim());
        int mm = Integer.parseInt(bits[1].trim());
        int dd = Integer.parseInt(bits[2].trim());
        if (yy >= 100) {
            yy = yy % 100;
        }
        return yy + "/" + mm + "/" + dd;
    }

    private static int bizColumn(Sheet sheet, int header0) {
        Row header = sheet.getRow(header0);
        if (header == null) {
            return -1;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String name = ModelProdSalesCellReader.read(sheet, header0, c);
            if ("业务分类".equals(name) || "类别".equals(name)) {
                return c;
            }
        }
        return -1;
    }

    private static List<ModelProdSalesRecord> recordsOnPlant(List<ModelProdSalesRecord> records, String plantId) {
        List<ModelProdSalesRecord> out = new ArrayList<ModelProdSalesRecord>();
        for (int i = 0; i < records.size(); i++) {
            ModelProdSalesRecord record = records.get(i);
            if (record != null && plantId.equals(record.getRatio())) {
                out.add(record);
            }
        }
        return out;
    }

    private static int gapOf(int[] cols) {
        int prev = 0;
        if (cols == null) {
            return 1;
        }
        for (int c : cols) {
            if (c > 0) {
                if (prev > 0) {
                    int gap = c - prev;
                    return gap < 1 ? 1 : gap;
                }
                prev = c;
            }
        }
        return 1;
    }

    private static String weekArea(String quoted, int[] cols, int excelRow) {
        if (quoted == null || cols == null || excelRow < 1) {
            return "";
        }
        int first = 0;
        int last = 0;
        for (int c : cols) {
            if (c > 0) {
                if (first == 0) {
                    first = c;
                }
                last = c;
            }
        }
        if (first < 1 || last < first) {
            return "";
        }
        return quoted + "!" + letter(first) + excelRow + ":" + letter(last) + excelRow;
    }

    private static String anchor(String quoted, int[] cols, int excelRow) {
        int c = firstPositive(cols);
        if (quoted == null || c < 1 || excelRow < 1) {
            return "";
        }
        return quoted + "!" + letter(c) + excelRow;
    }

    private static String localAnchor(int[] cols, int excelRow) {
        int c = firstPositive(cols);
        if (c < 1 || excelRow < 1) {
            return "";
        }
        return letter(c) + excelRow;
    }

    private static int firstPositive(int[] cols) {
        if (cols == null) {
            return 0;
        }
        for (int c : cols) {
            if (c > 0) {
                return c;
            }
        }
        return 0;
    }

    private static String lastNumber(String area) {
        if (area == null || area.isEmpty()) {
            return "0";
        }
        return "IFERROR(LOOKUP(2,1/(ISNUMBER(" + area + ")*(" + area + "<>0))," + area + "),0)";
    }

    private static String firstPos(String areaName) {
        return "IFERROR(MATCH(1,INDEX((ISNUMBER(" + areaName + "))*(" + areaName + "<>0),0),0),0)";
    }

    private static String weekOffset(String pos, int gap) {
        if (gap == 1) {
            return "(" + pos + ")-1";
        }
        return "((" + pos + ")-1)*" + gap;
    }

    /**
     * 数量取格：真数原样；空/"-" 按 0；其余非数直接 VALUE（非法报错，不 IFERROR 吞掉）。
     * 不用 N()（文本数字会被收成 0）。越界仍按 0。
     */
    private static String takeNumber(String cellAnchor, String pos, int nWeek, int gap) {
        if (cellAnchor == null || cellAnchor.isEmpty() || gap < 1) {
            return "0";
        }
        return "IF(OR((" + pos + ")<1,(" + pos + ")>" + nWeek + "),0,LET(格,OFFSET("
                + cellAnchor + ",0," + weekOffset(pos, gap)
                + "),IF(ISNUMBER(格),格,IF(OR(格=\"\",格=\"-\"),0,VALUE(格)))))";
    }

    private static String takeYield(String cellAnchor, String pos, int nWeek, int gap) {
        if (cellAnchor == null || cellAnchor.isEmpty() || gap < 1) {
            return "1";
        }
        return "IF(OR((" + pos + ")<1,(" + pos + ")>" + nWeek + "),1,LET(格,OFFSET("
                + cellAnchor + ",0," + weekOffset(pos, gap) + "),IF(ISNUMBER(格),格,1)))";
    }

    /** 按周序取数（同 {@link #takeNumber}：非法 VALUE 报错）。 */
    private static String atPos(String cellAnchor, String pos) {
        if (cellAnchor == null || cellAnchor.isEmpty()) {
            return "0";
        }
        return "IF((" + pos + ")<1,0,LET(格,OFFSET(" + cellAnchor + ",0,(" + pos
                + ")-1),IF(ISNUMBER(格),格,IF(OR(格=\"\",格=\"-\"),0,VALUE(格)))))";
    }

    private static String numOr0(String ref) {
        return "IF(OR(" + ref + "=\"\"," + ref + "=\"-\"),0," + ref + ")";
    }

    private static String letter(int col1) {
        return CellReference.convertNumToColString(col1 - 1);
    }

    private static String quote(String sheetName) {
        String name = sheetName == null ? "" : sheetName;
        return "'" + name.replace("'", "''") + "'";
    }

    private static void putFormula(Sheet sheet, int row0, int col1, String formula) {
        Cell cell = ensure(sheet, row0, col1 - 1);
        CellStyle style = cell.getCellStyle();
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, formula);
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    private static void putNumber(Sheet sheet, int row0, int col1, double value) {
        Cell cell = ensure(sheet, row0, col1 - 1);
        CellStyle style = cell.getCellStyle();
        cell.setBlank();
        cell.setCellValue(value);
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    private static Cell ensure(Sheet sheet, int row0, int col0) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        Cell cell = row.getCell(col0);
        if (cell == null) {
            cell = row.createCell(col0);
        }
        return cell;
    }

    private static Cell cell(Sheet sheet, int row0, int col0) {
        if (sheet == null || row0 < 0 || col0 < 0) {
            return null;
        }
        Row row = sheet.getRow(row0);
        if (row == null) {
            return null;
        }
        return row.getCell(col0);
    }

    static final class SuiteRows {
        int sales;
        int bn;
        int optYield;
        int modYield;
        int optCycle;
        int modCycle;
        int optRatio;
        int modRatio;
        boolean salesHere;
    }
}
