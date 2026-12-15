package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.ComparisonOperator;
import org.apache.poi.ss.usermodel.ConditionalFormattingRule;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.PatternFormatting;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.SheetConditionalFormatting;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 上部 Total 对数据区的差额、分厂月列底部 RD返修，以及月=四周、Total=各周的条件格式。
 */
public final class ModelProdSalesSheetBalanceSupport {

    public static final String ROW_RECONCILE = "对账";
    public static final String ROW_RD_REPAIR = "RD返修";

    /** 深黄，和月周对不上时的浅黄条件格式分开。 */
    private static final byte[] RD_YELLOW = new byte[]{(byte) 0xBF, (byte) 0x8F, (byte) 0x00};

    /** 宏把返修标记写在 Excel 第 8 列。 */
    private static final int REPAIR_MARK_COL = 7;

    private static final String REPAIR_MATERIAL = "瓶颈投产-物料";
    private static final String REPAIR_MODULE = "模块产出";
    private static final String REPAIR_DEPT = "RD";

    /** 厂别|RD → 拆解率,返修率,良率。对不上时用 0.975、0.91、0.57。 */
    private static final Map<String, String> RD_REPAIR_RATES = new HashMap<String, String>();

    static {
        RD_REPAIR_RATES.put("1000", "0.98,0.88,0.57");
        RD_REPAIR_RATES.put("2000", "0.985,0.93,0.57");
        RD_REPAIR_RATES.put("5000", "0.985,0.90,0.57");
        RD_REPAIR_RATES.put("6000", "1.00,1.00,0.57");
        RD_REPAIR_RATES.put("HA", "0.975,0.91,0.57");
    }

    private ModelProdSalesSheetBalanceSupport() {
    }

    public static void applyWorkbook(Workbook wb) {
        applyWorkbook(wb, false);
    }

    /**
     * 最终汇总：清掉「对账」行和分厂底部返修行（含旧「RD返修」、底部瓶颈两行），不写新的。
     * 不改套内「瓶颈投产-*」公式行。
     */
    public static void stripReconcileAndRepair(Workbook wb) {
        if (wb == null) {
            return;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            String name = sheet.getSheetName();
            boolean plant = ModelProdSalesConstants.isPlantOutputSheetName(name);
            boolean summary = ModelProdSalesConstants.isSummarySheetName(name);
            boolean group = ModelProdSalesConstants.isGroupSummarySheetName(name);
            if (!(plant || summary || group)) {
                continue;
            }
            int header0 = headerRow0(sheet);
            int catCol = columnOf(sheet, header0, ModelProdSalesLayout.HEADER_CATEGORY);
            if (catCol < 0) {
                continue;
            }
            int reconcile0 = ModelProdSalesLayout.rowReconcile() - 1;
            // 对账行：有无标签都清内容+黄底
            blankRow(sheet, reconcile0);
            clearReconcileInsideSuites(sheet, catCol);
            if (plant) {
                int end0 = dataBodyEndRow0(sheet, header0, catCol);
                clearRepairRows(sheet, end0 + 1, catCol);
                // 标签已空、只剩黄底的尾行也清掉（汇总后常见）
                int tail = Math.min(sheet.getLastRowNum(), end0 + 6);
                for (int r = end0 + 1; r <= tail; r++) {
                    blankRow(sheet, r);
                }
            }
        }
    }

    /** splitScope 为真时只写当前配置厂别和集团汇总，不写「汇总」和其他表。 */
    public static void applyWorkbook(Workbook wb, boolean splitScope) {
        if (wb == null) {
            return;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            String name = sheet.getSheetName();
            boolean plant = splitScope
                    ? ModelProdSalesConstants.isActivePlantSheetName(name)
                    : ModelProdSalesConstants.isPlantOutputSheetName(name);
            boolean summary = !splitScope && ModelProdSalesConstants.isSummarySheetName(name);
            if (plant || summary || ModelProdSalesConstants.isGroupSummarySheetName(name)) {
                writeReconcile(sheet);
                writeWeekMonthChecks(sheet);
            }
            if (plant || (!splitScope && repairTarget(name))) {
                writeRdRepair(sheet, null);
            }
        }
        ModelProdSalesGroupCheckColumnSupport.apply(wb, ModelProdSalesLayout.periodAnchor(), splitScope);
    }

    /**
     * 对账在上部 Total 套外面（Excel 第 10 行），不写进套数据，也不进 Total 合并。
     * 分厂对账只合计本表上部 Total。
     * 集团汇总是上部八行合计，减去每一张分厂表同一列表头的上部八行。
     * 两边都按表头文字对列，不按同一个列号。只写月列和 Total。
     */
    public static void writeReconcile(Sheet sheet) {
        if (sheet == null) {
            return;
        }
        int header0 = headerRow0(sheet);
        int catCol = columnOf(sheet, header0, ModelProdSalesLayout.HEADER_CATEGORY);
        if (catCol < 0) {
            return;
        }
        clearReconcileInsideSuites(sheet, catCol);
        pullReconcileOutOfTotalMerge(sheet, catCol);
        int row0 = ModelProdSalesLayout.rowReconcile() - 1;
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        row.setHeightInPoints(18f);
        Cell label = cell(row, catCol);
        label.setCellValue(ROW_RECONCILE);
        int startExcel = header0 + 1;
        int endExcel = Math.max(startExcel, dataBodyEndRow0(sheet, header0, catCol) + 1);
        boolean group = ModelProdSalesConstants.isGroupSummarySheetName(sheet.getSheetName());
        int dataStartExcel = group
                ? ModelProdSalesLayout.groupSummaryDataStartRow0() + 1
                : startExcel;
        List<Integer> targets = group ? monthAndTotalCols(sheet, header0) : quantityCols(sheet, header0);
        String catLetter = ModelProdSalesExcelUtils.colLetterFromIndex(catCol);
        int topFirstExcel = 2;
        int topLastExcel = 1 + ModelProdSalesLayout.activeGroupLabels().length;
        for (int i = 0; i < targets.size(); i++) {
            int col = targets.get(i).intValue();
            String letter = ModelProdSalesExcelUtils.colLetterFromIndex(col);
            Cell value = cell(row, col);
            boolean plant = ModelProdSalesConstants.isPlantOutputSheetName(sheet.getSheetName());
            String formula = group
                    ? groupReconcileFormula(sheet, col, letter, catLetter, topFirstExcel, topLastExcel,
                            dataStartExcel, endExcel)
                    : plant
                    ? "SUM(" + letter + topFirstExcel + ":" + letter + topLastExcel + ")"
                    : plantReconcileFormula(sheet, col, letter, topFirstExcel, topLastExcel);
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(value, formula);
        }
        paintOutsideBand(sheet, row0, catCol, targets);
        paintMismatch(sheet, row0, targets);
    }

    /**
     * 集团那 6 行合计，减去各分厂同一表头的集团 6 行。
     * 没有分厂表时，改减本表数据区里这 6 个类别，避免把部门块再加一遍。
     */
    private static String groupReconcileFormula(Sheet sheet, int col, String colLetter, String catLetter,
                                                 int topFirstExcel, int topLastExcel,
                                                 int dataStartExcel, int dataEndExcel) {
        String top = "SUM(" + colLetter + topFirstExcel + ":" + colLetter + topLastExcel + ")";
        String plants = plantTopsSum(sheet.getWorkbook(), headerText(sheet, col),
                topFirstExcel, topLastExcel);
        if (plants != null && !plants.isEmpty()) {
            return top + "-" + plants;
        }
        String data = colLetter + dataStartExcel + ":" + colLetter + dataEndExcel;
        String cats = catLetter + dataStartExcel + ":" + catLetter + dataEndExcel;
        StringBuilder formula = new StringBuilder(top);
        String[] groupLabels = ModelProdSalesLayout.activeGroupLabels();
        for (int i = 0; i < groupLabels.length; i++) {
            formula.append("-SUMIF(").append(cats).append(",\"")
                    .append(groupLabels[i]).append("\",")
                    .append(data).append(')');
        }
        return formula.toString();
    }

    /** 各分厂同一表头的上部八行。表头对不上的厂别跳过。 */
    private static String plantTopsSum(Workbook wb, String header, int topFirstExcel, int topLastExcel) {
        if (wb == null || header == null || header.isEmpty()) {
            return "";
        }
        StringBuilder refs = new StringBuilder();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet plant = wb.getSheetAt(i);
            if (plant == null
                    || !ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(plant)) {
                continue;
            }
            int header0 = headerRow0(plant);
            int col = columnOf(plant, header0, header);
            if (col < 0) {
                continue;
            }
            String letter = ModelProdSalesExcelUtils.colLetterFromIndex(col);
            String name = plant.getSheetName() == null ? "" : plant.getSheetName().replace("'", "''");
            if (refs.length() > 0) {
                refs.append(',');
            }
            refs.append("'").append(name).append("'!").append(letter).append(topFirstExcel)
                    .append(':').append(letter).append(topLastExcel);
        }
        if (refs.length() == 0) {
            return "";
        }
        return "SUM(" + refs + ")";
    }

    /** 分厂对账：集团那一块合计，减「项目」表同一列数据合计。 */
    private static String plantReconcileFormula(Sheet sheet, int col, String letter,
                                                 int topFirstExcel, int topLastExcel) {
        String top = "SUM(" + letter + topFirstExcel + ":" + letter + topLastExcel + ")";
        String project = projectColumnSum(sheet.getWorkbook(), headerText(sheet, col));
        if (project == null || project.isEmpty()) {
            return top;
        }
        return top + "-" + project;
    }

    private static String headerText(Sheet sheet, int col) {
        int header0 = headerRow0(sheet);
        String text = ModelProdSalesCellReader.read(sheet, header0, col);
        return text == null ? "" : text.trim();
    }

    /** 「项目」表上与分厂同一表头的那一列，从表头下一行加到末行。对不上就返回空。 */
    private static String projectColumnSum(Workbook wb, String header) {
        if (wb == null || header == null || header.isEmpty()) {
            return "";
        }
        Sheet project = ModelProdSalesConstants.findProjectSummarySheet(wb);
        if (project == null) {
            return "";
        }
        int header0 = findProjectHeader(project);
        if (header0 < 0) {
            return "";
        }
        int col = columnOf(project, header0, header);
        if (col < 0) {
            return "";
        }
        int startExcel = header0 + 2;
        int endExcel = Math.max(startExcel, project.getLastRowNum() + 1);
        String letter = ModelProdSalesExcelUtils.colLetterFromIndex(col);
        String name = project.getSheetName() == null ? "项目" : project.getSheetName().replace("'", "''");
        return "SUM('" + name + "'!" + letter + startExcel + ":" + letter + endExcel + ")";
    }

    private static int findProjectHeader(Sheet project) {
        int found = -1;
        int last = Math.min(project.getLastRowNum(), 40);
        for (int r = 0; r <= last; r++) {
            Row row = project.getRow(r);
            if (row == null) {
                continue;
            }
            short n = row.getLastCellNum();
            for (int c = 0; c < n; c++) {
                if (com.poi.modelprodsales.ModelProdSalesHeaderNames.isProjectBizHeader(
                        ModelProdSalesCellReader.read(project, r, c))) {
                    found = r;
                }
            }
        }
        if (found >= 0) {
            return found;
        }
        return ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
    }

    /** Total 合并停在第 9 行。对账行和它下面的周分组行退出合并，并清掉被带下来的部门、Total 文字。 */
    private static void pullReconcileOutOfTotalMerge(Sheet sheet, int catCol) {
        int reconcile0 = ModelProdSalesLayout.rowReconcile() - 1;
        int topLast0 = ModelProdSalesLayout.rowReconcile() - 2;
        int clearUntil = ModelProdSalesLayout.rowHeader() - 2;
        for (int r = reconcile0; r <= clearUntil; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = 0; c < catCol; c++) {
                Cell cell = row.getCell(c);
                if (cell != null) {
                    cell.setBlank();
                }
            }
        }
        List<CellRangeAddress> shrink = new ArrayList<CellRangeAddress>();
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getFirstRow() > reconcile0 || region.getLastRow() < reconcile0) {
                continue;
            }
            if (region.getFirstColumn() >= catCol) {
                continue;
            }
            shrink.add(region);
            sheet.removeMergedRegion(i);
        }
        for (int i = 0; i < shrink.size(); i++) {
            CellRangeAddress region = shrink.get(i);
            int newLast = Math.min(region.getLastRow(), topLast0);
            int newLastCol = Math.min(region.getLastColumn(), catCol - 1);
            if (region.getFirstRow() <= topLast0 && newLast >= region.getFirstRow()
                    && newLastCol >= region.getFirstColumn()) {
                ModelProdSalesSheetBuilder.addMergeQuietly(
                        sheet, region.getFirstRow(), newLast, region.getFirstColumn(), newLastCol);
            }
        }
    }

    /**
     * 分厂和集团汇总底部两行，和宏②的返修一致。
     * 类别是「瓶颈投产-物料」「模块产出」。H 列写「RD返修」，部门写「RD」。
     * 物料月格只加返修标记以上的同类别、同部门，再乘 (1-拆解率*返修率)。
     * 模块产出从第二个月起，等于上个月物料月格乘良率。1000_旧 用 1000 的系数。
     * keptStarts 仍保留给旧调用，公式按整段数据区，不逐格相加。
     */
    public static void writeRdRepair(Sheet sheet, List<Integer> keptStarts) {
        if (sheet == null || !repairTarget(sheet.getSheetName())) {
            return;
        }
        int header0 = headerRow0(sheet);
        int catCol = columnOf(sheet, header0, ModelProdSalesLayout.HEADER_CATEGORY);
        if (catCol < 0) {
            return;
        }
        int end0 = dataBodyEndRow0(sheet, header0, catCol);
        // 表头下面没有套时，不写返修。空厂只留表头和顶部 Total。
        if (end0 <= header0) {
            clearRepairRows(sheet, header0 + 1, catCol);
            return;
        }
        int deptCol = columnOf(sheet, header0, "部门");
        List<Integer> months = monthCols(sheet, header0);
        if (deptCol < 0 || months.isEmpty()) {
            return;
        }
        int tail = sheet.getLastRowNum();
        for (int r = end0 + 3; r <= tail; r++) {
            if (isRepairLabelRow(sheet, r, catCol)) {
                blankRow(sheet, r);
            }
        }
        int material0 = end0 + 1;
        int module0 = end0 + 2;
        writeRepairIdentity(sheet, material0, catCol, deptCol, REPAIR_MATERIAL);
        writeRepairIdentity(sheet, module0, catCol, deptCol, REPAIR_MODULE);
        int startExcel = header0 + 2;
        int endExcel = end0 + 1;
        String[] rates = rdRepairRates(sheet.getSheetName());
        String materialFormulaFactor = "*(1-" + rates[0] + "*" + rates[1] + ")";
        writeMaterialMonths(sheet, material0, catCol, deptCol, months, startExcel, endExcel, materialFormulaFactor);
        writeModuleMonths(sheet, module0, material0, months, rates[2]);
        clearNonMonthQuantity(sheet, header0, material0, months);
        clearNonMonthQuantity(sheet, header0, module0, months);
        paintRepairRow(sheet, header0, material0, catCol, deptCol);
        paintRepairRow(sheet, header0, module0, catCol, deptCol);
    }

    /** 生成产销收尾：分厂和集团汇总写返修。不写对账。厂别_旧不重写。 */
    public static void writeRepairOnOutputSheets(Workbook wb) {
        if (wb == null) {
            return;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            writeRdRepair(sheet, null);
        }
    }

    private static void writeRepairIdentity(Sheet sheet, int row0, int catCol, int deptCol, String category) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        row.setHeightInPoints(18f);
        cell(row, REPAIR_MARK_COL).setCellValue(ROW_RD_REPAIR);
        if (deptCol >= 0 && deptCol != REPAIR_MARK_COL) {
            cell(row, deptCol).setCellValue(REPAIR_DEPT);
        }
        cell(row, catCol).setCellValue(category);
    }

    private static void writeMaterialMonths(Sheet sheet, int row0, int catCol, int deptCol,
                                            List<Integer> months, int startExcel, int endExcel, String factor) {
        String catLetter = ModelProdSalesExcelUtils.colLetterFromIndex(catCol);
        String deptLetter = ModelProdSalesExcelUtils.colLetterFromIndex(deptCol);
        int excel = row0 + 1;
        String catCrit = catLetter + excel;
        String shown = ModelProdSalesCellReader.read(sheet, row0, deptCol);
        String deptCrit = shown != null && REPAIR_DEPT.equals(shown.trim())
                ? deptLetter + excel
                : "\"RD\"";
        Row row = sheet.getRow(row0);
        for (int i = 0; i < months.size(); i++) {
            int col = months.get(i).intValue();
            String letter = ModelProdSalesExcelUtils.colLetterFromIndex(col);
            String values = letter + startExcel + ":" + letter + endExcel;
            String cats = catLetter + startExcel + ":" + catLetter + endExcel;
            String depts = deptLetter + startExcel + ":" + deptLetter + endExcel;
            String sumifs = "SUMIFS(" + values + "," + cats + "," + catCrit + "," + depts + "," + deptCrit + ")";
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell(row, col), sumifs + factor);
        }
    }

    private static void writeModuleMonths(Sheet sheet, int row0, int material0, List<Integer> months, String yield) {
        Row row = sheet.getRow(row0);
        int srcExcel = material0 + 1;
        for (int i = 0; i < months.size(); i++) {
            int col = months.get(i).intValue();
            Cell value = cell(row, col);
            if (i == 0) {
                value.setBlank();
                continue;
            }
            String prev = ModelProdSalesExcelUtils.colLetterFromIndex(months.get(i - 1).intValue());
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(value, prev + srcExcel + "*" + yield);
        }
    }

    private static void clearNonMonthQuantity(Sheet sheet, int header0, int row0, List<Integer> months) {
        List<Integer> targets = quantityCols(sheet, header0);
        Row row = sheet.getRow(row0);
        if (row == null) {
            return;
        }
        for (int i = 0; i < targets.size(); i++) {
            int col = targets.get(i).intValue();
            if (months.contains(Integer.valueOf(col))) {
                continue;
            }
            cell(row, col).setBlank();
        }
    }

    private static void paintRepairRow(Sheet sheet, int header0, int row0, int catCol, int deptCol) {
        int lastCol = Math.max(catCol, REPAIR_MARK_COL);
        lastCol = Math.max(lastCol, deptCol);
        Row header = sheet.getRow(header0);
        if (header != null && header.getLastCellNum() > 0) {
            lastCol = Math.max(lastCol, header.getLastCellNum() - 1);
        }
        Map<Short, CellStyle> yellow = new HashMap<Short, CellStyle>();
        Row row = sheet.getRow(row0);
        for (int c = 0; c <= lastCol; c++) {
            Cell painted = cell(row, c);
            painted.setCellStyle(darkYellow(sheet.getWorkbook(), painted.getCellStyle(), yellow));
        }
    }

    /** 1000_旧 用 1000。集团汇总和没列进表的厂用默认系数。 */
    private static String[] rdRepairRates(String sheetName) {
        String plant = coeffPlant(sheetName);
        String packed = plant == null ? null : RD_REPAIR_RATES.get(plant);
        if (packed == null) {
            return new String[]{"0.975", "0.91", "0.57"};
        }
        return packed.split(",");
    }

    private static String coeffPlant(String sheetName) {
        if (sheetName == null) {
            return null;
        }
        String name = sheetName.trim();
        if (RD_REPAIR_RATES.containsKey(name)) {
            return name;
        }
        int p = name.lastIndexOf('_');
        if (p > 0) {
            String tail = name.substring(p + 1);
            if (tail.matches("\\d+") || "旧".equals(tail)) {
                String head = name.substring(0, p);
                if (RD_REPAIR_RATES.containsKey(head)) {
                    return head;
                }
            }
        }
        return null;
    }

    private static boolean repairTarget(String name) {
        if (name == null || name.trim().isEmpty() || name.trim().endsWith("_旧")) {
            return false;
        }
        if (ModelProdSalesConstants.isPublicSheetSlot(name)) {
            return false;
        }
        if (ModelProdSalesConstants.isGroupSummarySheetName(name)
                || ModelProdSalesConstants.isPlantOutputSheetName(name)) {
            return true;
        }
        String plant = coeffPlant(name);
        return plant != null && !plant.equals(name.trim())
                && ModelProdSalesConstants.isPlantOutputSheetName(plant);
    }

    /** 主表头。优先第 12 行，避免对上第 1 行的表头副本。 */
    private static int headerRow0(Sheet sheet) {
        int header0 = ModelProdSalesLayout.rowHeader() - 1;
        if (columnOf(sheet, header0, ModelProdSalesLayout.HEADER_CATEGORY) >= 0) {
            return header0;
        }
        int found = findHeader(sheet);
        return found >= 0 ? found : header0;
    }

    /** 数据区最后一行。底部旧的返修行和空行不算进去，避免公式圈到自己。 */
    private static int dataBodyEndRow0(Sheet sheet, int header0, int catCol) {
        int end0 = sheet.getLastRowNum();
        while (end0 > header0) {
            if (isRepairLabelRow(sheet, end0, catCol) || !rowHasContent(sheet, end0)) {
                end0--;
                continue;
            }
            break;
        }
        return Math.max(header0, end0);
    }

    /** 对账只留在第 10 行。套内或上部 Total 里的「对账」文字清掉。 */
    private static void clearReconcileInsideSuites(Sheet sheet, int catCol) {
        int keep = ModelProdSalesLayout.rowReconcile() - 1;
        int last = sheet.getLastRowNum();
        for (int r = 0; r <= last; r++) {
            if (r == keep || !isPlainLabel(sheet, r, catCol, ROW_RECONCILE)) {
                continue;
            }
            Cell label = sheet.getRow(r).getCell(catCol);
            if (label != null) {
                label.setBlank();
            }
        }
    }

    private static boolean isRepairLabelRow(Sheet sheet, int row0, int catCol) {
        if (isPlainLabel(sheet, row0, catCol, ROW_RD_REPAIR)) {
            return true;
        }
        String mark = ModelProdSalesCellReader.read(sheet, row0, REPAIR_MARK_COL);
        if (mark != null && mark.contains("返修")) {
            return true;
        }
        String material = ModelProdSalesLayout.ITEM_LABELS[ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL];
        String optical = ModelProdSalesLayout.ITEM_LABELS[ModelProdSalesLayout.ITEM_BOTTLENECK_OPTICAL_CAPACITY];
        return isPlainLabel(sheet, row0, catCol, material) || isPlainLabel(sheet, row0, catCol, optical);
    }

    /** 只认手写文字。套内同名类别是公式，不能当成底部返修行。 */
    private static boolean isPlainLabel(Sheet sheet, int row0, int catCol, String label) {
        Row row = sheet.getRow(row0);
        if (row == null || label == null) {
            return false;
        }
        Cell cell = row.getCell(catCol);
        if (cell == null || cell.getCellType() == CellType.FORMULA) {
            return false;
        }
        String text = ModelProdSalesCellReader.read(sheet, row0, catCol);
        return text != null && label.equals(text.trim());
    }

    private static boolean rowHasContent(Sheet sheet, int row0) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return false;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            Cell cell = row.getCell(c);
            if (cell == null) {
                continue;
            }
            CellType type = cell.getCellType();
            if (type == CellType.FORMULA || type == CellType.NUMERIC || type == CellType.BOOLEAN) {
                return true;
            }
            if (type == CellType.STRING) {
                String text = cell.getStringCellValue();
                if (text != null && !text.trim().isEmpty()) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void clearRepairRows(Sheet sheet, int from0, int catCol) {
        int tail = sheet.getLastRowNum();
        for (int r = from0; r <= tail; r++) {
            if (isRepairLabelRow(sheet, r, catCol)) {
                blankRow(sheet, r);
            }
        }
    }

    private static void blankRow(Sheet sheet, int row0) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return;
        }
        short last = row.getLastCellNum();
        if (last < 0) {
            last = 0;
        }
        // 返修行往往整行刷黄；连无内容的列也要清底色
        Row header = sheet.getRow(headerRow0(sheet));
        if (header != null && header.getLastCellNum() > last) {
            last = header.getLastCellNum();
        }
        for (int c = 0; c < last; c++) {
            Cell cell = row.getCell(c);
            if (cell == null) {
                cell = row.createCell(c);
            }
            cell.setBlank();
            clearCellFill(sheet, cell);
        }
    }

    /** 去掉单元格填充（返修深黄），保留其余样式。 */
    private static void clearCellFill(Sheet sheet, Cell cell) {
        if (sheet == null || cell == null) {
            return;
        }
        CellStyle src = cell.getCellStyle();
        if (src == null || src.getFillPattern() == FillPatternType.NO_FILL) {
            return;
        }
        XSSFCellStyle st = (XSSFCellStyle) sheet.getWorkbook().createCellStyle();
        st.cloneStyleFrom(src);
        st.setFillPattern(FillPatternType.NO_FILL);
        cell.setCellStyle(st);
    }

    private static CellStyle darkYellow(Workbook wb, CellStyle src, Map<Short, CellStyle> cache) {
        short key = src == null ? -1 : src.getIndex();
        CellStyle hit = cache.get(Short.valueOf(key));
        if (hit != null) {
            return hit;
        }
        XSSFCellStyle st = (XSSFCellStyle) wb.createCellStyle();
        if (src != null) {
            st.cloneStyleFrom(src);
        }
        st.setFillForegroundColor(new XSSFColor(RD_YELLOW, null));
        st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        st.setAlignment(org.apache.poi.ss.usermodel.HorizontalAlignment.CENTER);
        st.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.CENTER);
        applyHorizontalBand(st);
        cache.put(Short.valueOf(key), st);
        return st;
    }

    /** 套外行只留上下细黑边，左右不要竖线，避免和套内格子混成一张表。 */
    private static void paintOutsideBand(Sheet sheet, int row0, int catCol, List<Integer> quantityCols) {
        if (!(sheet instanceof org.apache.poi.xssf.usermodel.XSSFSheet) || row0 < 0) {
            return;
        }
        int last = catCol;
        if (quantityCols != null) {
            for (int i = 0; i < quantityCols.size(); i++) {
                last = Math.max(last, quantityCols.get(i).intValue());
            }
        }
        Map<Short, CellStyle> cache = new HashMap<Short, CellStyle>();
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        for (int c = 0; c <= last; c++) {
            if (c > catCol && !containsCol(quantityCols, c)) {
                continue;
            }
            Cell painted = cell(row, c);
            painted.setCellStyle(horizontalBandStyle(sheet.getWorkbook(), painted.getCellStyle(), cache));
        }
    }

    private static boolean containsCol(List<Integer> cols, int col) {
        if (cols == null) {
            return false;
        }
        for (int i = 0; i < cols.size(); i++) {
            if (cols.get(i).intValue() == col) {
                return true;
            }
        }
        return false;
    }

    private static CellStyle horizontalBandStyle(Workbook wb, CellStyle src, Map<Short, CellStyle> cache) {
        short key = src == null ? -1 : src.getIndex();
        CellStyle hit = cache.get(Short.valueOf(key));
        if (hit != null) {
            return hit;
        }
        XSSFCellStyle st = (XSSFCellStyle) wb.createCellStyle();
        if (src != null) {
            st.cloneStyleFrom(src);
        }
        applyHorizontalBand(st);
        cache.put(Short.valueOf(key), st);
        return st;
    }

    private static void applyHorizontalBand(XSSFCellStyle st) {
        st.setBorderTop(BorderStyle.THIN);
        st.setBorderBottom(BorderStyle.THIN);
        st.setBorderLeft(BorderStyle.NONE);
        st.setBorderRight(BorderStyle.NONE);
        XSSFColor black = new XSSFColor(new byte[]{0, 0, 0}, null);
        st.setTopBorderColor(black);
        st.setBottomBorderColor(black);
    }

    /** 厂别、汇总：月格应等于四周，Total 应等于全部周。手改成别的数就变色。PMC 月格除外。 */
    public static void writeWeekMonthChecks(Sheet sheet) {
        if (sheet == null || ModelProdSalesConstants.isGroupSummarySheetName(sheet.getSheetName())) {
            return;
        }
        int header0 = findHeader(sheet);
        if (header0 < 0) {
            return;
        }
        int catCol = columnOf(sheet, header0, ModelProdSalesLayout.HEADER_CATEGORY);
        if (catCol < 0) {
            return;
        }
        List<int[]> weeksByMonth = weeksOfMonths(sheet, header0);
        List<Integer> allWeeks = allWeekCols(sheet, header0);
        if (weeksByMonth.isEmpty() || allWeeks.isEmpty()) {
            return;
        }
        int dataStart0 = header0 + 1;
        int dataEnd0 = dataBodyEndRow0(sheet, header0, catCol);
        if (dataEnd0 < dataStart0) {
            return;
        }
        String cat = ModelProdSalesExcelUtils.colLetterFromIndex(catCol);
        int excel = dataStart0 + 1;
        SheetConditionalFormatting formatting = sheet.getSheetConditionalFormatting();
        for (int i = 0; i < weeksByMonth.size(); i++) {
            int[] span = weeksByMonth.get(i);
            String monthLetter = ModelProdSalesExcelUtils.colLetterFromIndex(span[0]);
            String first = ModelProdSalesExcelUtils.colLetterFromIndex(span[1]);
            String last = ModelProdSalesExcelUtils.colLetterFromIndex(span[2]);
            String formula = "AND($" + cat + excel + "<>\"PMC回复出货\",$"
                    + cat + excel + "<>\"" + ROW_RD_REPAIR + "\",$"
                    + cat + excel + "<>\"" + ROW_RECONCILE + "\",$"
                    + cat + excel + "<>\"\",ABS(" + monthLetter + excel
                    + "-SUM(" + first + excel + ":" + last + excel + "))>0.51)";
            addRule(formatting, formula, new CellRangeAddress(dataStart0, dataEnd0, span[0], span[0]));
        }
        int totalCol = columnOf(sheet, header0, "Total");
        if (totalCol >= 0) {
            String total = ModelProdSalesExcelUtils.colLetterFromIndex(totalCol);
            String first = ModelProdSalesExcelUtils.colLetterFromIndex(allWeeks.get(0).intValue());
            String last = ModelProdSalesExcelUtils.colLetterFromIndex(
                    allWeeks.get(allWeeks.size() - 1).intValue());
            String formula = "AND($" + cat + excel + "<>\"PMC回复出货\",$"
                    + cat + excel + "<>\"" + ROW_RD_REPAIR + "\",$"
                    + cat + excel + "<>\"" + ROW_RECONCILE + "\",$"
                    + cat + excel + "<>\"\",ABS(" + total + excel
                    + "-SUM(" + first + excel + ":" + last + excel + "))>0.51)";
            addRule(formatting, formula, new CellRangeAddress(dataStart0, dataEnd0, totalCol, totalCol));
        }
    }

    private static void paintMismatch(Sheet sheet, int row0, List<Integer> cols) {
        if (cols.isEmpty() || !(sheet instanceof org.apache.poi.xssf.usermodel.XSSFSheet)) {
            return;
        }
        int first = cols.get(0).intValue();
        int last = cols.get(cols.size() - 1).intValue();
        ConditionalFormattingRule rule = sheet.getSheetConditionalFormatting()
                .createConditionalFormattingRule(ComparisonOperator.NOT_EQUAL, "0");
        PatternFormatting fill = rule.createPatternFormatting();
        fill.setFillBackgroundColor(IndexedColors.LIGHT_ORANGE.index);
        fill.setFillPattern(PatternFormatting.SOLID_FOREGROUND);
        sheet.getSheetConditionalFormatting().addConditionalFormatting(
                new CellRangeAddress[]{new CellRangeAddress(row0, row0, first, last)}, rule);
    }

    private static void addRule(SheetConditionalFormatting formatting, String formula, CellRangeAddress range) {
        ConditionalFormattingRule rule = formatting.createConditionalFormattingRule(formula);
        PatternFormatting fill = rule.createPatternFormatting();
        fill.setFillBackgroundColor(IndexedColors.LIGHT_YELLOW.index);
        fill.setFillPattern(PatternFormatting.SOLID_FOREGROUND);
        formatting.addConditionalFormatting(new CellRangeAddress[]{range}, rule);
    }

    /** 集团汇总没有周格，对账只写月列和 Total。 */
    private static List<Integer> monthAndTotalCols(Sheet sheet, int header0) {
        List<Integer> out = new ArrayList<Integer>(monthCols(sheet, header0));
        int totalCol = columnOf(sheet, header0, "Total");
        if (totalCol >= 0) {
            out.add(Integer.valueOf(totalCol));
        }
        return out;
    }

    /** 月、周、Total 都写同一条整列公式，不逐格相加。 */
    private static List<Integer> quantityCols(Sheet sheet, int header0) {
        List<Integer> out = new ArrayList<Integer>(monthCols(sheet, header0));
        out.addAll(allWeekCols(sheet, header0));
        int totalCol = columnOf(sheet, header0, "Total");
        if (totalCol >= 0) {
            out.add(Integer.valueOf(totalCol));
        }
        return out;
    }

    private static List<Integer> monthCols(Sheet sheet, int header0) {
        List<Integer> out = new ArrayList<Integer>();
        Row header = sheet.getRow(header0);
        if (header == null) {
            return out;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = ModelProdSalesCellReader.read(sheet, header0, c);
            if (text != null && text.matches("\\d{4}-\\d{2}")) {
                out.add(Integer.valueOf(c));
            }
        }
        return out;
    }

    private static List<Integer> allWeekCols(Sheet sheet, int header0) {
        List<Integer> out = new ArrayList<Integer>();
        Row header = sheet.getRow(header0);
        if (header == null) {
            return out;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if (ModelProdSalesHistoryLockSupport.parseWeek(
                    ModelProdSalesCellReader.read(sheet, header0, c)) != null) {
                out.add(Integer.valueOf(c));
            }
        }
        return out;
    }

    /** 每项：月列、该月第一周列、该月最后一周列。 */
    private static List<int[]> weeksOfMonths(Sheet sheet, int header0) {
        List<int[]> out = new ArrayList<int[]>();
        List<Integer> months = monthCols(sheet, header0);
        List<Integer> weeks = allWeekCols(sheet, header0);
        for (int i = 0; i < months.size(); i++) {
            String label = ModelProdSalesCellReader.read(sheet, header0, months.get(i).intValue());
            int[] ym = parseMonth(label);
            if (ym == null) {
                continue;
            }
            int first = -1;
            int last = -1;
            for (int w = 0; w < weeks.size(); w++) {
                int[] ymd = ModelProdSalesHistoryLockSupport.parseWeek(
                        ModelProdSalesCellReader.read(sheet, header0, weeks.get(w).intValue()));
                if (ymd == null || ymd[1] != ym[1]) {
                    continue;
                }
                if (ymd[0] != ym[0] % 100 && ymd[0] != ym[0]) {
                    continue;
                }
                int col = weeks.get(w).intValue();
                if (first < 0 || col < first) {
                    first = col;
                }
                if (col > last) {
                    last = col;
                }
            }
            if (first >= 0 && last >= first) {
                out.add(new int[]{months.get(i).intValue(), first, last});
            }
        }
        return out;
    }

    private static int[] parseMonth(String text) {
        if (text == null || !text.matches("\\d{4}-\\d{2}")) {
            return null;
        }
        int year = Integer.parseInt(text.substring(0, 4));
        int month = Integer.parseInt(text.substring(5, 7));
        return new int[]{year, month};
    }

    public static int findHeader(Sheet sheet) {
        int last = Math.min(sheet.getLastRowNum(), 30);
        int found = -1;
        for (int r = 0; r <= last; r++) {
            if (columnOf(sheet, r, ModelProdSalesLayout.HEADER_CATEGORY) >= 0
                    && columnOf(sheet, r, "部门") >= 0) {
                found = r;
            }
        }
        return found;
    }

    private static int columnOf(Sheet sheet, int row0, String header) {
        Row row = sheet.getRow(row0);
        if (row == null || header == null) {
            return -1;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String text = ModelProdSalesCellReader.read(sheet, row0, c);
            if (com.poi.modelprodsales.ModelProdSalesHeaderNames.same(header, text)) {
                return c;
            }
        }
        return -1;
    }

    private static Cell cell(Row row, int col) {
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        return cell;
    }
}
