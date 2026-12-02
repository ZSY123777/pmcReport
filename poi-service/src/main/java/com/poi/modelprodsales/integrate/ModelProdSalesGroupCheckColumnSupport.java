package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.ComparisonOperator;
import org.apache.poi.ss.usermodel.ConditionalFormattingRule;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.PatternFormatting;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.SheetConditionalFormatting;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFSheet;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 集团汇总在周列之后（周列隐藏，看起来紧挨备注）写三列校验。
 * 三列都写在对账行，直接减分厂对账行上同一表头的那一格。
 * 月差异、周差异都用当月月列的对账格（集团汇总没有周格）。Total差异用 Total 列的对账格。
 * 右边是每一张分厂表的对账格，不能只留一个厂。
 * 0 绿，非 0 红。整表锁定，不置灰。
 */
public final class ModelProdSalesGroupCheckColumnSupport {

    public static final String COL_MONTH = "月差异";
    public static final String COL_WEEK = "周差异";
    public static final String COL_TOTAL = "Total差异";

    private ModelProdSalesGroupCheckColumnSupport() {
    }

    public static void apply(Workbook wb, YearMonth anchor) {
        apply(wb, anchor, false);
    }

    /** configuredPlantsOnly 为真时，差异公式只减当前配置厂别，不引用其他表。 */
    public static void apply(Workbook wb, YearMonth anchor, boolean configuredPlantsOnly) {
        if (!(wb instanceof org.apache.poi.xssf.usermodel.XSSFWorkbook)) {
            return;
        }
        Sheet group = null;
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet != null && ModelProdSalesConstants.isGroupSummarySheetName(sheet.getSheetName())) {
                group = sheet;
                break;
            }
        }
        if (!(group instanceof XSSFSheet)) {
            return;
        }
        YearMonth ym = anchor != null ? anchor : ModelProdSalesLayout.periodAnchor();
        if (ym == null) {
            ym = YearMonth.now();
        }
        write((XSSFSheet) group, plantSheets(wb, configuredPlantsOnly), ym);
    }

    private static void write(XSSFSheet group, List<Sheet> plants, YearMonth anchor) {
        int header0 = findHeader(group, "类别");
        if (header0 < 0) {
            header0 = ModelProdSalesLayout.groupSummaryHeaderRow0();
        }
        int[] cols = checkColumns(group, header0, anchor);
        int monthDiffCol = cols[0];
        int weekDiffCol = cols[1];
        int totalDiffCol = cols[2];
        writeHeader(group, 0, monthDiffCol, COL_MONTH);
        writeHeader(group, 0, weekDiffCol, COL_WEEK);
        writeHeader(group, 0, totalDiffCol, COL_TOTAL);
        writeHeader(group, header0, monthDiffCol, COL_MONTH);
        writeHeader(group, header0, weekDiffCol, COL_WEEK);
        writeHeader(group, header0, totalDiffCol, COL_TOTAL);
        for (int c = monthDiffCol; c <= totalDiffCol; c++) {
            group.setColumnHidden(c, false);
            group.setColumnWidth(c, 12 * 256);
        }

        String monthHeader = ModelProdSalesLayout.monthHeaderText(
                anchor.getYear(), anchor.getMonthValue());
        int groupMonthCol = columnOfHeader(group, header0, monthHeader);
        int groupTotalCol = columnOfHeader(group, header0, "Total");
        int reconcile0 = ModelProdSalesLayout.rowReconcile() - 1;
        int reconcileExcel = ModelProdSalesLayout.rowReconcile();
        clearCheckColumn(group, monthDiffCol, totalDiffCol, reconcile0, header0);
        List<String> monthCells = plantReconcileCells(plants, monthHeader, reconcileExcel);
        List<String> totalCells = plantReconcileCells(plants, "Total", reconcileExcel);
        putReconcileDiff(group, reconcile0, monthDiffCol, groupMonthCol, reconcileExcel, monthCells);
        putReconcileDiff(group, reconcile0, weekDiffCol, groupMonthCol, reconcileExcel, monthCells);
        putReconcileDiff(group, reconcile0, totalDiffCol, groupTotalCol, reconcileExcel, totalCells);
        paint(group, reconcile0, reconcile0, monthDiffCol, totalDiffCol);
        int last = group.getLastRowNum();
        lockWholeSheet(group, monthDiffCol, totalDiffCol);
        expandDimension(group, totalDiffCol, Math.max(last, header0));
    }

    private static void putDiff(Sheet sheet, int row0, int col, String self, List<String> refs) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        if (self == null || self.isEmpty()) {
            return;
        }
        String formula = self;
        if (refs != null && !refs.isEmpty()) {
            formula = self + "-SUM(" + joinRefs(refs) + ")";
        }
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, formula);
    }

    /** 对账差异：本表对账格减去各分厂同一表头的对账格。 */
    private static void putReconcileDiff(Sheet sheet, int row0, int diffCol, int valueCol,
                                          int reconcileExcel, List<String> plantCells) {
        if (valueCol < 0) {
            return;
        }
        String self = ModelProdSalesExcelUtils.colLetterFromIndex(valueCol) + reconcileExcel;
        putDiff(sheet, row0, diffCol, self, plantCells);
    }

    private static List<String> plantReconcileCells(List<Sheet> plants, String header, int reconcileExcel) {
        List<String> out = new ArrayList<String>();
        if (plants == null || header == null || header.isEmpty()) {
            return out;
        }
        for (int i = 0; i < plants.size(); i++) {
            Sheet plant = plants.get(i);
            if (plant == null) {
                continue;
            }
            int header0 = findHeader(plant, "类别");
            if (header0 < 0) {
                header0 = ModelProdSalesLayout.rowHeader() - 1;
            }
            int col = columnOfHeader(plant, header0, header);
            if (col < 0) {
                continue;
            }
            String letter = ModelProdSalesExcelUtils.colLetterFromIndex(col);
            String name = plant.getSheetName() == null ? "" : plant.getSheetName().replace("'", "''");
            out.add("'" + name + "'!" + letter + reconcileExcel);
        }
        return out;
    }

    private static int columnOfHeader(Sheet sheet, int header0, String name) {
        int col = columnOf(sheet, header0, name);
        if (col >= 0 || header0 == 0) {
            return col;
        }
        return columnOf(sheet, 0, name);
    }

    /** 三列只留第 1 行表头、主表头和对账行，清掉原来逐行写的公式。 */
    private static void clearCheckColumn(Sheet sheet, int col1, int col2, int keepReconcile, int keepHeader) {
        int last = sheet.getLastRowNum();
        for (int r = 0; r <= last; r++) {
            if (r == 0 || r == keepHeader || r == keepReconcile) {
                continue;
            }
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = col1; c <= col2; c++) {
                Cell cell = row.getCell(c);
                if (cell != null) {
                    cell.setBlank();
                }
            }
        }
    }

    /** 分厂当月四周。没有厂别表名就返回空，避免写成集团汇总自己的周列。 */
    private static String weekSpan(String sheetName, List<Integer> cols, int row0) {
        if (sheetName == null || sheetName.isEmpty() || cols == null || cols.isEmpty()) {
            return null;
        }
        int first = cols.get(0).intValue();
        int last = cols.get(cols.size() - 1).intValue();
        String row = String.valueOf(row0 + 1);
        String span = ModelProdSalesExcelUtils.colLetterFromIndex(first) + row
                + ":" + ModelProdSalesExcelUtils.colLetterFromIndex(last) + row;
        return "'" + sheetName.replace("'", "''") + "'!" + span;
    }

    private static String joinRefs(List<String> refs) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < refs.size(); i++) {
            String ref = refs.get(i);
            if (ref == null || ref.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append(',');
            }
            sb.append(ref);
        }
        return sb.toString();
    }

    private static int[] checkColumns(Sheet sheet, int header0, YearMonth anchor) {
        int month = columnOf(sheet, header0, COL_MONTH);
        int week = columnOf(sheet, header0, COL_WEEK);
        int total = columnOf(sheet, header0, COL_TOTAL);
        if (month >= 0 && week >= 0 && total >= 0) {
            return new int[]{month, week, total};
        }
        int start = tailColumn(sheet, anchor);
        return new int[]{start, start + 1, start + 2};
    }

    private static int tailColumn(Sheet sheet, YearMonth anchor) {
        try {
            List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(anchor);
            ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, anchor);
            if (cols.weekCount() > 0) {
                return cols.weekEnd() + 1;
            }
            return cols.bridgeEnd() + 1;
        } catch (RuntimeException ex) {
            int header0 = findHeader(sheet, "类别");
            Row header = header0 < 0 ? null : sheet.getRow(header0);
            int last = header == null ? 0 : header.getLastCellNum();
            return Math.max(last, 1);
        }
    }

    /**
     * 按项目键和第几套，把每张分厂表的八个类别行都收进来。
     * 同一套在 1000 和 5000 各有一行时，两行都留在同一次出现里，不能只留最后一张表。
     */
    private static Map<String, List<Map<Integer, List<int[]>>>> indexPlantSuites(List<Sheet> plants) {
        Map<String, List<Map<Integer, List<int[]>>>> out =
                new LinkedHashMap<String, List<Map<Integer, List<int[]>>>>();
        for (int p = 0; p < plants.size(); p++) {
            Sheet plant = plants.get(p);
            int header = findHeader(plant, "类别");
            if (header < 0) {
                header = ModelProdSalesLayout.rowHeader() - 1;
            }
            Map<String, Integer> seenOnPlant = new LinkedHashMap<String, Integer>();
            for (ModelProdSalesSummaryModuleRollupSupport.SuiteBlock block
                    : ModelProdSalesSummaryModuleRollupSupport.listSuiteBlocks(plant)) {
                int occ = seenOnPlant.containsKey(block.key) ? seenOnPlant.get(block.key).intValue() : 0;
                seenOnPlant.put(block.key, Integer.valueOf(occ + 1));
                List<Map<Integer, List<int[]>>> occList = out.get(block.key);
                if (occList == null) {
                    occList = new ArrayList<Map<Integer, List<int[]>>>();
                    out.put(block.key, occList);
                }
                while (occList.size() <= occ) {
                    occList.add(new LinkedHashMap<Integer, List<int[]>>());
                }
                Map<Integer, List<int[]>> byItem = occList.get(occ);
                for (int itemIdx = 0; itemIdx < ModelProdSalesLayout.ITEM_LABELS.length; itemIdx++) {
                    List<int[]> list = byItem.get(Integer.valueOf(itemIdx));
                    if (list == null) {
                        list = new ArrayList<int[]>();
                        byItem.put(Integer.valueOf(itemIdx), list);
                    }
                    list.add(new int[]{p, header, block.row0 + itemIdx});
                }
            }
        }
        return out;
    }

    private static Map<String, List<int[]>> indexPlantTops(List<Sheet> plants) {
        Map<String, List<int[]>> out = new LinkedHashMap<String, List<int[]>>();
        for (int p = 0; p < plants.size(); p++) {
            Sheet plant = plants.get(p);
            int header = findHeader(plant, "类别");
            if (header < 0) {
                continue;
            }
            int catCol = columnOf(plant, header, "类别");
            if (catCol < 0) {
                continue;
            }
            int topEnd = Math.min(plant.getLastRowNum(), ModelProdSalesLayout.activeGroupLabels().length);
            for (int r = 1; r <= topEnd; r++) {
                String cat = ModelProdSalesCellReader.read(plant, r, catCol);
                if (!isItem(cat)) {
                    continue;
                }
                List<int[]> list = out.get(cat.trim());
                if (list == null) {
                    list = new ArrayList<int[]>();
                    out.put(cat.trim(), list);
                }
                list.add(new int[]{p, header, r});
            }
        }
        return out;
    }

    private static List<Sheet> plantSheets(Workbook wb, boolean configuredPlantsOnly) {
        List<Sheet> out = new ArrayList<Sheet>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            boolean take = configuredPlantsOnly
                    ? ModelProdSalesConstants.isActivePlantSheetName(sheet.getSheetName())
                    : ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet);
            if (take) {
                out.add(sheet);
            }
        }
        return out;
    }

    private static int itemIndex(String cat) {
        if (cat == null) {
            return -1;
        }
        for (int i = 0; i < ModelProdSalesLayout.ITEM_LABELS.length; i++) {
            if (ModelProdSalesLayout.ITEM_LABELS[i].equals(cat)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean isItem(String cat) {
        if (cat == null) {
            return false;
        }
        String t = cat.trim();
        for (String label : ModelProdSalesLayout.ITEM_LABELS) {
            if (label.equals(t)) {
                return true;
            }
        }
        return false;
    }

    private static void writeHeader(Sheet sheet, int header0, int col, String text) {
        Row row = sheet.getRow(header0);
        if (row == null) {
            row = sheet.createRow(header0);
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        cell.setCellValue(text);
    }

    private static void paint(XSSFSheet sheet, int firstRow, int lastRow, int col1, int col2) {
        SheetConditionalFormatting cf = sheet.getSheetConditionalFormatting();
        for (int i = cf.getNumConditionalFormattings() - 1; i >= 0; i--) {
            cf.removeConditionalFormatting(i);
        }
        ConditionalFormattingRule zero = cf.createConditionalFormattingRule(ComparisonOperator.EQUAL, "0");
        PatternFormatting green = zero.createPatternFormatting();
        green.setFillPattern(PatternFormatting.SOLID_FOREGROUND);
        green.setFillForegroundColor(IndexedColors.BRIGHT_GREEN.getIndex());
        green.setFillBackgroundColor(IndexedColors.BRIGHT_GREEN.getIndex());
        ConditionalFormattingRule other = cf.createConditionalFormattingRule(ComparisonOperator.NOT_EQUAL, "0");
        PatternFormatting red = other.createPatternFormatting();
        red.setFillPattern(PatternFormatting.SOLID_FOREGROUND);
        red.setFillForegroundColor(IndexedColors.RED.getIndex());
        red.setFillBackgroundColor(IndexedColors.RED.getIndex());
        CellRangeAddress[] region = new CellRangeAddress[]{
                new CellRangeAddress(firstRow, Math.max(firstRow, lastRow), col1, col2)
        };
        cf.addConditionalFormatting(region, zero, other);
    }

    /** 整表锁定，不改成灰底。校验列只补 0.00 格式。 */
    private static void lockWholeSheet(XSSFSheet sheet, int checkStart, int checkEnd) {
        Workbook wb = sheet.getWorkbook();
        Map<Integer, CellStyle> lockedBy = new HashMap<Integer, CellStyle>();
        short format = wb.createDataFormat().getFormat("0.00");
        int lastRow = sheet.getLastRowNum();
        int maxCol = Math.max(checkEnd, 0);
        for (int r = 0; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short last = row.getLastCellNum();
            if (last > maxCol) {
                maxCol = last;
            }
            for (int c = 0; c < last; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                boolean check = checkStart >= 0 && c >= checkStart && c <= checkEnd;
                cell.setCellStyle(lockedCopy(wb, cell.getCellStyle(), check ? format : -1, lockedBy));
            }
        }
        XSSFCellStyle lockedDefault = (XSSFCellStyle) wb.createCellStyle();
        lockedDefault.setLocked(true);
        lockedDefault.getCoreXf().setApplyProtection(true);
        for (int c = 0; c <= maxCol; c++) {
            sheet.setDefaultColumnStyle(c, lockedDefault);
        }
    }

    private static CellStyle lockedCopy(Workbook wb, CellStyle src, short format, Map<Integer, CellStyle> cache) {
        int key = (src == null ? -1 : src.getIndex()) + format * 100000;
        CellStyle hit = cache.get(Integer.valueOf(key));
        if (hit != null) {
            return hit;
        }
        XSSFCellStyle copy = (XSSFCellStyle) wb.createCellStyle();
        if (src != null) {
            copy.cloneStyleFrom(src);
        }
        copy.setLocked(true);
        copy.getCoreXf().setApplyProtection(true);
        if (format >= 0) {
            copy.setDataFormat(format);
        }
        cache.put(Integer.valueOf(key), copy);
        return copy;
    }

    private static void expandDimension(XSSFSheet sheet, int lastCol0, int lastRow0) {
        org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet ct = sheet.getCTWorksheet();
        if (ct == null) {
            return;
        }
        String ref = "A1:" + ModelProdSalesExcelUtils.colLetterFromIndex(Math.max(0, lastCol0))
                + (Math.max(0, lastRow0) + 1);
        if (ct.isSetDimension()) {
            ct.getDimension().setRef(ref);
        } else {
            ct.addNewDimension().setRef(ref);
        }
    }

    private static int findHeader(Sheet sheet, String marker) {
        int found = -1;
        int last = Math.min(sheet.getLastRowNum(), 40);
        for (int r = 0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short n = row.getLastCellNum();
            for (int c = 0; c < n; c++) {
                if (marker.equals(ModelProdSalesCellReader.read(sheet, r, c).trim())) {
                    found = r;
                    break;
                }
            }
        }
        return found;
    }

    private static int columnOf(Sheet sheet, int header0, String name) {
        if (sheet == null || name == null || header0 < 0) {
            return -1;
        }
        Row row = sheet.getRow(header0);
        if (row == null) {
            return -1;
        }
        short n = row.getLastCellNum();
        for (int c = 0; c < n; c++) {
            if (name.equals(ModelProdSalesCellReader.read(sheet, header0, c).trim())) {
                return c;
            }
        }
        return -1;
    }

    /** 当月四周的列号。周表头被清掉后仍按列位置取，不靠表头文字。 */
    private static List<Integer> anchorWeekCols(YearMonth anchor) {
        List<Integer> out = new ArrayList<Integer>();
        if (anchor == null) {
            return out;
        }
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(anchor);
        ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, anchor);
        int yearIdx = years.indexOf(Integer.valueOf(anchor.getYear()));
        if (yearIdx < 0) {
            return out;
        }
        for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
            out.add(Integer.valueOf(cols.weekCol(yearIdx, anchor.getMonthValue(), w)));
        }
        return out;
    }

    private static String cellRef(String sheetName, int col, int row0) {
        String safe = sheetName == null ? "" : sheetName.replace("'", "''");
        return "'" + safe + "'!" + ModelProdSalesExcelUtils.colLetterFromIndex(col) + (row0 + 1);
    }
}
