package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 生成后把「项目」上的「瓶颈物料」从填写数值改成公式：
 * 同一项目、同一周 = SUM(各分厂「瓶颈投产-物料」)。
 */
public final class ModelProdSalesProjectBottleneckRollupSupport {

    private ModelProdSalesProjectBottleneckRollupSupport() {
    }

    public static void rewriteFromPlants(XSSFWorkbook wb,
                                          Sheet projectSheet,
                                          ModelProdSalesBundleSheetIndex bundle,
                                          List<ModelProdSalesRecord> projectRecords,
                                          List<String> plantIds,
                                          List<ModelProdSalesRecord> plantLevelRecords,
                                          ModelProdSalesIntegrateLog log) {
        if (wb == null || projectSheet == null || bundle == null || bundle.isEmpty()
                || projectRecords == null || projectRecords.isEmpty()) {
            return;
        }
        int header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        List<WeekCol> projectWeeks = weekColumns(projectSheet, header0);
        if (projectWeeks.isEmpty()) {
            return;
        }
        Map<String, Map<String, Integer>> plantWeekCols = new LinkedHashMap<String, Map<String, Integer>>();
        // 套实例 ID（含源行）→ 该厂别表上这一套的起始行。厂别表扫出来的键只有 pk:，不能拿 suiteInstanceId 去对。
        Map<String, Map<String, Integer>> blockRowBySuite = new LinkedHashMap<String, Map<String, Integer>>();
        if (plantIds != null) {
            for (String plantId : plantIds) {
                if (plantId == null || plantId.trim().isEmpty()
                        || ModelProdSalesConstants.isPublicTailSheet(plantId)
                        || ModelProdSalesConstants.isPublicSheetSlot(plantId)) {
                    continue;
                }
                String id = plantId.trim();
                String name = ModelProdSalesConstants.plantOutputSheetName(id);
                Sheet plant = wb.getSheet(name);
                if (plant == null) {
                    continue;
                }
                plantWeekCols.put(name, weekColumnIndex(plant, ModelProdSalesLayout.rowHeader() - 1));
                blockRowBySuite.put(name, blockRowBySuite(plant, recordsOnPlant(plantLevelRecords, id)));
            }
        }
        int rewritten = 0;
        for (ModelProdSalesRecord record : projectRecords) {
            if (record == null) {
                continue;
            }
            Integer row0 = bundle.row0(record, ModelProdSalesBundleSheetIndex.BIZ_BOTTLENECK);
            if (row0 == null) {
                continue;
            }
            String sid = record.suiteInstanceId();
            for (WeekCol week : projectWeeks) {
                List<String> refs = new ArrayList<String>();
                for (Map.Entry<String, Map<String, Integer>> e : blockRowBySuite.entrySet()) {
                    Integer block = e.getValue().get(sid);
                    Integer col = plantWeekCols.get(e.getKey()).get(week.label);
                    if (block == null || col == null) {
                        continue;
                    }
                    int plantRow = block.intValue() + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL;
                    refs.add(ModelProdSalesExcelUtils.sheetCellRef(
                            "'" + e.getKey().replace("'", "''") + "'", col.intValue(), plantRow + 1));
                }
                if (refs.isEmpty()) {
                    continue;
                }
                Cell cell = cell(projectSheet, row0.intValue(), week.col);
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, ModelProdSalesExcelFormula.sumRefsCoerced(
                        refs.toArray(new String[0])));
                rewritten++;
            }
        }
        if (log != null) {
            log.info("「项目」瓶颈物料已改为 SUM(分厂瓶颈投产-物料)，格数 " + rewritten);
        }
    }

    /**
     * 「项目」瓶颈物料行：周、月全部置灰锁定，不能填写。公式仍保留。
     * 业务分类这一格和其它行不锁。工作表保护后，只有灰格不能编辑。
     *
     * @return 置灰的格子数
     */
    public static int grayLockCurrentAndLaterWeeks(Sheet sheet, YearMonth anchor) {
        if (!(sheet instanceof XSSFSheet)) {
            return 0;
        }
        int header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int bizCol = bizCategoryCol(sheet, header0);
        if (bizCol < 0) {
            return 0;
        }
        List<Integer> qtyCols = quantityCols(sheet, header0);
        if (qtyCols.isEmpty()) {
            return 0;
        }
        int lastRow = sheet.getLastRowNum();
        int[] rows = new int[Math.max(0, lastRow - header0)];
        int rowCount = 0;
        for (int r = header0 + 1; r <= lastRow; r++) {
            if (ModelProdSalesBundleSheetIndex.BIZ_BOTTLENECK.equals(
                    ModelProdSalesCellReader.read(sheet, r, bizCol))) {
                rows[rowCount++] = r;
            }
        }
        if (rowCount == 0) {
            return 0;
        }
        Workbook wb = sheet.getWorkbook();
        Map<Integer, CellStyle> opened = new HashMap<Integer, CellStyle>();
        Map<Integer, CellStyle> grayLocked = new HashMap<Integer, CellStyle>();
        int lastCol = 0;
        for (int r = 0; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short last = row.getLastCellNum();
            if (last > lastCol) {
                lastCol = last;
            }
            for (int c = 0; c < last; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                cell.setCellStyle(unlockedStyle(wb, cell.getCellStyle(), opened));
            }
        }
        XSSFCellStyle openColumn = (XSSFCellStyle) wb.createCellStyle();
        markLock(openColumn, false);
        for (int c = 0; c < lastCol; c++) {
            sheet.setDefaultColumnStyle(c, openColumn);
        }
        int locked = 0;
        for (int i = 0; i < rowCount; i++) {
            int r = rows[i];
            for (int q = 0; q < qtyCols.size(); q++) {
                Cell cell = cell(sheet, r, qtyCols.get(q).intValue());
                cell.setCellStyle(grayLockedStyle(wb, cell.getCellStyle(), grayLocked));
                locked++;
            }
        }
        XSSFSheet xssf = (XSSFSheet) sheet;
        xssf.protectSheet("");
        xssf.lockSelectLockedCells(false);
        xssf.lockSelectUnlockedCells(false);
        return locked;
    }

    private static List<Integer> quantityCols(Sheet sheet, int header0) {
        List<Integer> out = new ArrayList<Integer>();
        Row header = sheet.getRow(header0);
        if (header == null) {
            return out;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String label = ModelProdSalesCellReader.read(sheet, header0, c);
            if (label == null) {
                continue;
            }
            String text = label.trim();
            if (isWeekLabel(text) || text.matches("\\d{4}-\\d{2}") || "Total".equals(text)) {
                out.add(Integer.valueOf(c));
            }
        }
        return out;
    }

    /**
     * 厂别表套块顺序与写入顺序一致。按这个顺序把套实例 ID 对到起始行。
     * 项目信息全空的套，扫描时不会收进套块，这里同样跳过。
     */
    private static Map<String, Integer> blockRowBySuite(Sheet plant, List<ModelProdSalesRecord> written) {
        Map<String, Integer> out = new LinkedHashMap<String, Integer>();
        if (plant == null || written == null || written.isEmpty()) {
            return out;
        }
        List<ModelProdSalesSummaryModuleRollupSupport.SuiteBlock> blocks =
                ModelProdSalesSummaryModuleRollupSupport.listSuiteBlocks(plant);
        int bi = 0;
        for (int i = 0; i < written.size(); i++) {
            ModelProdSalesRecord pr = written.get(i);
            if (pr == null || ModelProdSalesProductKey.isBlank(pr.productUniqueKey())) {
                continue;
            }
            if (bi >= blocks.size()) {
                break;
            }
            ModelProdSalesSummaryModuleRollupSupport.SuiteBlock block = blocks.get(bi++);
            String sid = pr.suiteInstanceId();
            if (sid != null && !sid.isEmpty() && !out.containsKey(sid)) {
                out.put(sid, Integer.valueOf(block.row0));
            }
        }
        return out;
    }

    private static List<ModelProdSalesRecord> recordsOnPlant(List<ModelProdSalesRecord> records, String plantId) {
        List<ModelProdSalesRecord> out = new ArrayList<ModelProdSalesRecord>();
        if (records == null || plantId == null) {
            return out;
        }
        for (int i = 0; i < records.size(); i++) {
            ModelProdSalesRecord r = records.get(i);
            if (r != null && plantId.equals(r.getRatio())) {
                out.add(r);
            }
        }
        return out;
    }

    private static List<WeekCol> weekColumns(Sheet sheet, int header0) {
        List<WeekCol> out = new ArrayList<WeekCol>();
        Row header = sheet.getRow(header0);
        if (header == null) {
            return out;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String label = ModelProdSalesCellReader.read(sheet, header0, c);
            if (isWeekLabel(label)) {
                out.add(new WeekCol(label.trim(), c));
            }
        }
        return out;
    }

    private static Map<String, Integer> weekColumnIndex(Sheet sheet, int header0) {
        Map<String, Integer> out = new LinkedHashMap<String, Integer>();
        for (WeekCol week : weekColumns(sheet, header0)) {
            out.put(week.label, Integer.valueOf(week.col));
        }
        return out;
    }

    static boolean isWeekLabel(String label) {
        if (label == null) {
            return false;
        }
        String[] p = label.trim().split("/");
        if (p.length != 3) {
            return false;
        }
        try {
            int month = Integer.parseInt(p[1].trim());
            int day = Integer.parseInt(p[2].trim());
            Integer.parseInt(p[0].trim());
            return month >= 1 && month <= 12 && (day == 1 || day == 8 || day == 15 || day == 22);
        } catch (NumberFormatException ex) {
            return false;
        }
    }

    private static int bizCategoryCol(Sheet sheet, int header0) {
        Row header = sheet.getRow(header0);
        if (header == null) {
            return ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if ("业务分类".equals(ModelProdSalesCellReader.read(sheet, header0, c))) {
                return c;
            }
        }
        return ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
    }

    private static boolean containsWeekCol(List<WeekCol> weeks, int col) {
        for (WeekCol week : weeks) {
            if (week.col == col) {
                return true;
            }
        }
        return false;
    }

    private static final byte[] GRAY_RGB = new byte[]{(byte) 0xD9, (byte) 0xD9, (byte) 0xD9};

    private static boolean isGrayLocked(CellStyle style) {
        if (!(style instanceof XSSFCellStyle) || !style.getLocked()) {
            return false;
        }
        if (style.getFillPattern() != FillPatternType.SOLID_FOREGROUND) {
            return false;
        }
        XSSFColor color = ((XSSFCellStyle) style).getFillForegroundColorColor();
        if (color == null || color.getRGB() == null || color.getRGB().length < 3) {
            return false;
        }
        byte[] rgb = color.getRGB();
        int o = rgb.length >= 4 ? rgb.length - 3 : 0;
        return rgb[o] == GRAY_RGB[0] && rgb[o + 1] == GRAY_RGB[1] && rgb[o + 2] == GRAY_RGB[2];
    }

    private static CellStyle grayLockedStyle(Workbook wb, CellStyle src, Map<Integer, CellStyle> cache) {
        int key = src == null ? -1 : src.getIndex();
        CellStyle cached = cache.get(Integer.valueOf(key));
        if (cached != null) {
            return cached;
        }
        XSSFCellStyle st = (XSSFCellStyle) wb.createCellStyle();
        if (src != null) {
            st.cloneStyleFrom(src);
        }
        markLock(st, true);
        st.setFillForegroundColor(new XSSFColor(GRAY_RGB, null));
        st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        cache.put(Integer.valueOf(key), st);
        return st;
    }

    private static CellStyle unlockedStyle(Workbook wb, CellStyle src, Map<Integer, CellStyle> cache) {
        int key = src == null ? -1 : src.getIndex();
        CellStyle cached = cache.get(Integer.valueOf(key));
        if (cached != null) {
            return cached;
        }
        XSSFCellStyle st = (XSSFCellStyle) wb.createCellStyle();
        if (src != null) {
            st.cloneStyleFrom(src);
        }
        markLock(st, false);
        if (isGrayLocked(src)) {
            st.setFillPattern(FillPatternType.NO_FILL);
        }
        cache.put(Integer.valueOf(key), st);
        return st;
    }

    /** 保护属性必须 applyProtection，否则 Excel 忽略 locked=false，整表都不能填。 */
    private static void markLock(XSSFCellStyle style, boolean locked) {
        style.setLocked(locked);
        style.getCoreXf().setApplyProtection(true);
    }

    private static boolean isExplicitlyUnlocked(CellStyle style) {
        if (!(style instanceof XSSFCellStyle) || style.getLocked()) {
            return false;
        }
        return ((XSSFCellStyle) style).getCoreXf().getApplyProtection();
    }

    private static Cell cell(Sheet sheet, int row0, int col0) {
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

    private static final class WeekCol {
        final String label;
        final int col;

        WeekCol(String label, int col) {
            this.label = label;
            this.col = col;
        }
    }
}
