package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * 厂别 / 汇总 / 集团汇总顶部四块 Total。
 * 第 1 行是表头副本。第一块部门是「集团」，6 个类别，数量是后三块同类别相加。
 * 后三块部门固定「量产」「RD」「智禾」，各自 10 个类别，按部门汇总数据区。
 * 合并停在对账行之前。
 */
public final class ModelProdSalesSheetTopTotalSupport {

    private ModelProdSalesSheetTopTotalSupport() {
    }

    /**
     * @param lastDataRow0 数据区最后一行（0-based）。无项目套时求和区间退到数据起始行，公式仍写入。
     */
    public static void writeTopTotal(Sheet sheet, ModelProdSalesColumnMap cols,
                                     ModelProdSalesStyles styles, int lastDataRow0,
                                     String sheetName) {
        if (sheet == null || cols == null || styles == null) {
            return;
        }
        int header0 = ModelProdSalesLayout.rowHeader() - 1;
        int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
        if (catCol < 0) {
            catCol = ModelProdSalesLayout.colItem();
        }
        int fixedEnd = Math.max(0, catCol - 1);
        int deptCol = ModelProdSalesLayout.colDept();
        int totalMergeStart = Math.min(deptCol + 1, fixedEnd);
        int topLast0 = ModelProdSalesLayout.rowReconcile() - 2;
        boolean groupSheet = com.poi.modelprodsales.ModelProdSalesConstants.isGroupSummarySheetName(sheetName);
        int suiteRows = ModelProdSalesLayout.blockRows(sheetName);
        String[] suiteLabels = ModelProdSalesLayout.blockLabels(sheetName);
        String suiteStart = suiteLabels.length == 0 ? "" : suiteLabels[0];

        copyMainHeaderToRow1(sheet, cols, header0);
        clearMergesInRange(sheet, 1, topLast0, 0, fixedEnd);

        String totalText = totalLabel(sheetName);
        CellStyle totalStyle = styles.blockData(false);
        CellStyle itemStyle = styles.itemLabel(false);
        int totalCol = cols.bridgeTotalCol();
        int remarkCol = cols.bridgeEnd();
        String monthFirst = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthStart());
        String monthLast = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthEnd());

        String[] groupLabels = ModelProdSalesLayout.activeGroupLabels();
        String[] deptNames = ModelProdSalesLayout.activeDeptNames();
        int deptStart0 = 1 + groupLabels.length;
        writeIdentityBlock(sheet, 1, groupLabels.length,
                deptCol, totalMergeStart, fixedEnd, ModelProdSalesLayout.GROUP_TOTAL_DEPT,
                totalText, totalStyle);
        String[] deptLabels = ModelProdSalesLayout.activeDeptLabels();
        for (int d = 0; d < deptNames.length; d++) {
            int start0 = deptStart0 + d * deptLabels.length;
            writeIdentityBlock(sheet, start0, deptLabels.length,
                    deptCol, totalMergeStart, fixedEnd, deptNames[d],
                    totalText, totalStyle);
        }

        for (int i = 0; i < groupLabels.length; i++) {
            String label = groupLabels[i];
            int row0 = 1 + i;
            writeCategory(sheet, row0, catCol, label, itemStyle);
            int[] sources = deptTotalRows(label);
            writeQuantity(sheet, cols, row0, catCol, totalCol, remarkCol, monthFirst, monthLast,
                    styles, groupSheet, sources);
        }
        for (int d = 0; d < deptNames.length; d++) {
            String dept = deptNames[d];
            int start0 = deptStart0 + d * deptLabels.length;
            for (int i = 0; i < deptLabels.length; i++) {
                String label = deptLabels[i];
                int row0 = start0 + i;
                writeCategory(sheet, row0, catCol, label, itemStyle);
                int[] sources = dataRows(sheet, catCol, deptCol, lastDataRow0, suiteRows,
                        suiteStart, dept, label);
                writeQuantity(sheet, cols, row0, catCol, totalCol, remarkCol, monthFirst, monthLast,
                        styles, groupSheet, sources);
            }
        }
    }

    /** 一块 Total：部门纵向合并，部门右侧到类别前合并写 Total。 */
    private static void writeIdentityBlock(Sheet sheet, int start0, int rows, int deptCol,
                                           int totalMergeStart, int fixedEnd, String dept,
                                           String totalText, CellStyle style) {
        int end0 = start0 + rows - 1;
        for (int r = start0; r <= end0; r++) {
            Row row = getOrCreateRow(sheet, r);
            row.setHeightInPoints(18f);
            for (int c = 0; c <= fixedEnd; c++) {
                Cell cell = getOrCreateCell(row, c);
                cell.setCellStyle(style);
                if (c == deptCol) {
                    cell.setCellValue(dept);
                } else if (c == totalMergeStart) {
                    cell.setCellValue(totalText);
                }
            }
        }
        if (deptCol >= 0 && deptCol < totalMergeStart) {
            ModelProdSalesSheetBuilder.addMergeQuietly(sheet, start0, end0, deptCol, deptCol);
        }
        if (totalMergeStart <= fixedEnd) {
            ModelProdSalesSheetBuilder.addMergeQuietly(sheet, start0, end0, totalMergeStart, fixedEnd);
        }
    }

    private static void writeCategory(Sheet sheet, int row0, int catCol, String label, CellStyle style) {
        Row row = getOrCreateRow(sheet, row0);
        Cell catCell = getOrCreateCell(row, catCol);
        catCell.setCellValue(label);
        catCell.setCellStyle(style);
    }

    /**
     * 集团块：把三个部门块里同类别的格子相加。
     * 部门块：把数据区该部门、该类别的格子相加。
     */
    private static void writeQuantity(Sheet sheet, ModelProdSalesColumnMap cols, int row0, int catCol,
                                     int totalCol, int remarkCol, String monthFirst, String monthLast,
                                     ModelProdSalesStyles styles, boolean groupSheet, int[] sources) {
        Row row = getOrCreateRow(sheet, row0);
        int excelRow = row0 + 1;
        CellStyle numStyle = styles.blockNumeric(false);
        for (int c = catCol + 1; c < cols.totalCols(); c++) {
            if (groupSheet && isWeekColumn(cols, c)) {
                continue;
            }
            if (groupSheet && monthBeforeAnchor(cols, c)) {
                continue;
            }
            Cell cell = getOrCreateCell(row, c);
            if (c == remarkCol && remarkCol != totalCol) {
                cell.setBlank();
                cell.setCellStyle(styles.blockPlain());
                continue;
            }
            cell.setCellStyle(numStyle);
            if (c == totalCol) {
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                        cell, ModelProdSalesExcelFormula.sumMonthRangeCoerced(
                                monthFirst, monthLast, excelRow));
                continue;
            }
            String colLetter = ModelProdSalesExcelUtils.colLetterFromIndex(c);
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                    cell, sumRows(colLetter, sources));
        }
    }

    /** 三个部门块里与集团类别同名的行（Excel 行号）。 */
    private static int[] deptTotalRows(String label) {
        int idx = -1;
        String[] deptLabels = ModelProdSalesLayout.activeDeptLabels();
        for (int i = 0; i < deptLabels.length; i++) {
            if (deptLabels[i].equals(label)) {
                idx = i;
                break;
            }
        }
        if (idx < 0) {
            return new int[0];
        }
        String[] deptNames = ModelProdSalesLayout.activeDeptNames();
        int[] rows = new int[deptNames.length];
        int start0 = 1 + ModelProdSalesLayout.activeGroupLabels().length;
        for (int d = 0; d < rows.length; d++) {
            rows[d] = start0 + d * deptLabels.length + idx + 1;
        }
        return rows;
    }

    /** 数据区里部门、类别都对上的 Excel 行号。套首行不是销售预测就停，返修段不收。 */
    private static int[] dataRows(Sheet sheet, int catCol, int deptCol, int lastDataRow0,
                                 int suiteRows, String suiteStart, String dept, String category) {
        List<Integer> found = new ArrayList<Integer>();
        int dataStart0 = ModelProdSalesLayout.rowDataStart() - 1;
        if (suiteRows <= 0 || lastDataRow0 < dataStart0) {
            return new int[0];
        }
        for (int s = dataStart0; s + suiteRows - 1 <= lastDataRow0; s += suiteRows) {
            String first = readText(sheet, s, catCol);
            if (first == null || !suiteStart.equals(first.trim())) {
                break;
            }
            String suiteDept = readText(sheet, s, deptCol);
            if (suiteDept == null || !dept.equals(suiteDept.trim())) {
                continue;
            }
            for (int i = 0; i < suiteRows; i++) {
                String cat = readText(sheet, s + i, catCol);
                if (cat != null && category.equals(cat.trim())) {
                    found.add(Integer.valueOf(s + i + 1));
                }
            }
        }
        int[] rows = new int[found.size()];
        for (int i = 0; i < found.size(); i++) {
            rows[i] = found.get(i).intValue();
        }
        return rows;
    }

    private static String sumRows(String colLetter, int[] excelRows) {
        if (excelRows == null || excelRows.length == 0) {
            return "0";
        }
        StringBuilder sb = new StringBuilder("SUM(");
        for (int i = 0; i < excelRows.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(colLetter).append(excelRows[i]);
        }
        sb.append(')');
        return sb.toString();
    }

    private static boolean isWeekColumn(ModelProdSalesColumnMap cols, int col) {
        return cols.weekCount() > 0 && col >= cols.weekStart() && col <= cols.weekEnd();
    }

    private static boolean monthBeforeAnchor(ModelProdSalesColumnMap cols, int col) {
        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        if (anchor == null || cols == null || cols.getYears() == null) {
            return false;
        }
        List<Integer> years = cols.getYears();
        for (int yearIdx = 0; yearIdx < years.size(); yearIdx++) {
            Integer year = years.get(yearIdx);
            if (year == null) {
                continue;
            }
            for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                if (cols.monthCol(yearIdx, month) != col) {
                    continue;
                }
                return YearMonth.of(year.intValue(), month).isBefore(anchor);
            }
        }
        return false;
    }

    private static String readText(Sheet sheet, int row0, int col) {
        if (sheet == null || col < 0) {
            return "";
        }
        Row row = sheet.getRow(row0);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            return "";
        }
        switch (cell.getCellType()) {
            case STRING:
                return cell.getStringCellValue() == null ? "" : cell.getStringCellValue().trim();
            case NUMERIC:
                return String.valueOf(cell.getNumericCellValue());
            default:
                return "";
        }
    }

    /**
     * 厂别页（含中文厂名）写 {@code Total-厂名}。汇总、集团汇总、项目页仍只写 Total。
     */
    static String totalLabel(String sheetName) {
        if (sheetName == null) {
            return "Total";
        }
        String name = sheetName.trim();
        if (name.isEmpty()
                || com.poi.modelprodsales.ModelProdSalesConstants.isSummarySheetName(name)
                || com.poi.modelprodsales.ModelProdSalesConstants.isGroupSummarySheetName(name)
                || com.poi.modelprodsales.ModelProdSalesConstants.isProjectSummarySheetName(name)) {
            return "Total";
        }
        return "Total-" + name;
    }

    /** 取数据区首套项目的部门（合并单元格时在套首行）。 */
    private static String readFirstBlockDept(Sheet sheet, int deptCol, int lastDataRow0) {
        int dataStart0 = ModelProdSalesLayout.rowDataStart() - 1;
        if (sheet == null || lastDataRow0 < dataStart0 || deptCol < 0) {
            return "";
        }
        Row row = sheet.getRow(dataStart0);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(deptCol);
        if (cell == null) {
            return "";
        }
        switch (cell.getCellType()) {
            case STRING:
                return cell.getStringCellValue() == null ? "" : cell.getStringCellValue().trim();
            case NUMERIC:
                return String.valueOf(cell.getNumericCellValue());
            case FORMULA:
                try {
                    return cell.getStringCellValue() == null ? "" : cell.getStringCellValue().trim();
                } catch (RuntimeException e) {
                    return cell.getCellFormula() == null ? "" : cell.getCellFormula();
                }
            default:
                return "";
        }
    }

    private static void copyMainHeaderToRow1(Sheet sheet, ModelProdSalesColumnMap cols, int header0) {
        Row src = sheet.getRow(header0);
        if (src == null) {
            return;
        }
        Row dest = getOrCreateRow(sheet, 0);
        dest.setHeight(src.getHeight());
        int lastCol = Math.max(cols.totalCols() - 1, src.getLastCellNum() - 1);
        for (int c = 0; c <= lastCol; c++) {
            Cell sc = src.getCell(c);
            Cell dc = getOrCreateCell(dest, c);
            if (sc == null) {
                dc.setBlank();
                continue;
            }
            dc.setCellStyle(sc.getCellStyle());
            copyCellValue(sc, dc);
        }
    }

    private static void copyCellValue(Cell from, Cell to) {
        switch (from.getCellType()) {
            case STRING:
                to.setCellValue(from.getStringCellValue());
                break;
            case NUMERIC:
                to.setCellValue(from.getNumericCellValue());
                break;
            case BOOLEAN:
                to.setCellValue(from.getBooleanCellValue());
                break;
            case FORMULA:
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(to, ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(from));
                break;
            case BLANK:
                to.setBlank();
                break;
            default:
                to.setCellValue(from.toString());
                break;
        }
    }

    private static void clearMergesInRange(Sheet sheet, int r1, int r2, int c1, int c2) {
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getFirstRow() > r2 || region.getLastRow() < r1
                    || region.getFirstColumn() > c2 || region.getLastColumn() < c1) {
                continue;
            }
            sheet.removeMergedRegion(i);
        }
    }

    private static Row getOrCreateRow(Sheet sheet, int row0) {
        Row row = sheet.getRow(row0);
        return row != null ? row : sheet.createRow(row0);
    }

    private static Cell getOrCreateCell(Row row, int col0) {
        Cell cell = row.getCell(col0);
        return cell != null ? cell : row.createCell(col0);
    }
}
