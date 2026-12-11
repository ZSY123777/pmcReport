package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesTopLayout;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;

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

        copyMainHeaderToRow1(sheet, cols, header0);
        clearMergesInRange(sheet, 1, topLast0, 0, fixedEnd);

        String totalText = totalLabel(sheetName);
        CellStyle totalStyle = styles.blockData(false);
        int totalCol = cols.bridgeTotalCol();
        int remarkCol = cols.bridgeEnd();
        String monthFirst = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthStart());
        String monthLast = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthEnd());

        String[] groupLabels = ModelProdSalesLayout.activeGroupLabels();
        String[] deptNames = ModelProdSalesLayout.activeDeptNames();
        ModelProdSalesTopLayout layout = ModelProdSalesTopLayout.current();
        writeIdentityBlock(sheet, 1, groupLabels.length,
                deptCol, totalMergeStart, fixedEnd, ModelProdSalesLayout.GROUP_TOTAL_DEPT,
                totalText, totalStyle);
        for (int d = 0; d < deptNames.length; d++) {
            int start0 = layout.deptStart0(d);
            writeIdentityBlock(sheet, start0, layout.rowsForDept(d),
                    deptCol, totalMergeStart, fixedEnd, deptNames[d],
                    totalText, totalStyle);
        }

        int deptAreaFirst = deptNames.length == 0 ? 0 : layout.deptStart0(0) + 1;
        int deptAreaLast = deptNames.length == 0 ? -1 : layout.reconcileExcel() - 1;
        int dataFirst = ModelProdSalesLayout.rowDataStart();
        int dataLast = Math.max(dataFirst, lastDataRow0 + 1);
        String catLetter = ModelProdSalesExcelUtils.colLetterFromIndex(catCol);
        String deptLetter = ModelProdSalesExcelUtils.colLetterFromIndex(deptCol);
        for (int i = 0; i < groupLabels.length; i++) {
            String label = groupLabels[i];
            int row0 = 1 + i;
            boolean accent = ModelProdSalesLayout.upperTotalAccent(label);
            writeCategory(sheet, row0, catCol, label, styles.itemLabel(accent));
            writeQuantity(sheet, cols, row0, catCol, totalCol, remarkCol, monthFirst, monthLast,
                    styles, groupSheet, catLetter, deptLetter,
                    deptAreaFirst, deptAreaLast, row0 + 1, false, accent);
        }
        for (int d = 0; d < deptNames.length; d++) {
            int start0 = layout.deptStart0(d);
            String[] labels = layout.labelsForDept(d);
            for (int i = 0; i < labels.length; i++) {
                String label = labels[i];
                int row0 = start0 + i;
                boolean accent = ModelProdSalesLayout.upperTotalAccent(label);
                writeCategory(sheet, row0, catCol, label, styles.itemLabel(accent));
                writeQuantity(sheet, cols, row0, catCol, totalCol, remarkCol, monthFirst, monthLast,
                        styles, groupSheet, catLetter, deptLetter,
                        dataFirst, dataLast, start0 + 1, true, accent);
            }
        }
        paintTopPeriodBorders(sheet, cols, styles, groupSheet);
        if (totalText.startsWith("Total-")) {
            clearSeparatorRow(sheet, layout.reconcileExcel() - 1, Math.max(cols.totalCols() - 1, catCol));
        }
    }

    /**
     * 一块 Total：A 列部门名写在块首并纵向合并；
     * Total 文案写在块首，并合并到类别前。
     */
    private static void writeIdentityBlock(Sheet sheet, int start0, int rows, int deptCol,
                                           int totalMergeStart, int fixedEnd, String dept,
                                           String totalText, CellStyle style) {
        if (rows <= 0) {
            return;
        }
        int end0 = start0 + rows - 1;
        for (int r = start0; r <= end0; r++) {
            Row row = getOrCreateRow(sheet, r);
            row.setHeightInPoints(18f);
            for (int c = 0; c <= fixedEnd; c++) {
                Cell cell = getOrCreateCell(row, c);
                cell.setCellStyle(style);
                if (c == deptCol && r == start0) {
                    cell.setCellValue(dept);
                } else if (c == totalMergeStart && r == start0) {
                    cell.setCellValue(totalText);
                }
            }
        }
        if (end0 > start0 && deptCol >= 0) {
            ModelProdSalesSheetBuilder.addMergeUnchecked(
                    sheet, start0, end0, deptCol, deptCol);
        }
        if (totalMergeStart <= fixedEnd && (end0 > start0 || fixedEnd > totalMergeStart)
                && totalMergeStart != deptCol) {
            ModelProdSalesSheetBuilder.addMergeUnchecked(
                    sheet, start0, end0, totalMergeStart, fixedEnd);
        }
    }

    /** 上部四块的月/周列边框，与数据区 PeriodBorderPainter 同口径。 */
    private static void paintTopPeriodBorders(Sheet sheet, ModelProdSalesColumnMap cols,
                                              ModelProdSalesStyles styles, boolean groupSheet) {
        if (sheet == null || cols == null || styles == null) {
            return;
        }
        ModelProdSalesTopLayout layout = ModelProdSalesTopLayout.current();
        int groupLen = layout.groupRows();
        if (groupLen > 0) {
            paintOneTopBlockBorders(sheet, cols, styles, groupSheet, 1, 1 + groupLen - 1);
        }
        for (int d = 0; d < layout.deptNames().length; d++) {
            int start0 = layout.deptStart0(d);
            int rows = layout.rowsForDept(d);
            if (rows <= 0) {
                continue;
            }
            paintOneTopBlockBorders(sheet, cols, styles, groupSheet, start0, start0 + rows - 1);
        }
    }

    private static void paintOneTopBlockBorders(Sheet sheet, ModelProdSalesColumnMap cols,
                                                ModelProdSalesStyles styles, boolean groupSheet,
                                                int blockStart0, int blockEnd0) {
        if (blockEnd0 < blockStart0) {
            return;
        }
        int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
        for (int r = blockStart0; r <= blockEnd0; r++) {
            boolean accent = ModelProdSalesLayout.upperTotalAccent(readLabel(sheet, r, catCol));
            if (cols.monthCount() > 0) {
                ModelProdSalesPeriodBorderPainter.paintRow(sheet, styles, r, blockStart0, blockEnd0,
                        cols.monthStart(), cols.monthEnd(), accent);
            }
            if (!groupSheet && cols.weekCount() > 0) {
                ModelProdSalesPeriodBorderPainter.paintRow(sheet, styles, r, blockStart0, blockEnd0,
                        cols.weekStart(), cols.weekEnd(), accent);
            }
        }
    }

    private static void writeCategory(Sheet sheet, int row0, int catCol, String label, CellStyle style) {
        Row row = getOrCreateRow(sheet, row0);
        Cell catCell = getOrCreateCell(row, catCol);
        catCell.setCellValue(label);
        catCell.setCellStyle(style);
    }

    /**
     * 集团块：SUMIF 后面各部门块里同名类别。
     * 部门块：数据区整段范围，类别对上本行；部门对上本块第一格。
     * 部门名纵向合并后，块内下面的格子是空的，不能拿本行去比。
     */
    private static void writeQuantity(Sheet sheet, ModelProdSalesColumnMap cols, int row0, int catCol,
                                     int totalCol, int remarkCol, String monthFirst, String monthLast,
                                     ModelProdSalesStyles styles, boolean groupSheet,
                                     String catLetter, String deptLetter,
                                     int firstExcel, int lastExcel, int deptAnchorExcel,
                                     boolean matchDept, boolean accent) {
        Row row = getOrCreateRow(sheet, row0);
        int excelRow = row0 + 1;
        CellStyle numStyle = styles.blockNumeric(accent);
        for (int c = catCol + 1; c < cols.totalCols(); c++) {
            if (groupSheet && isWeekColumn(cols, c)) {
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
            String formula = rangeFormula(colLetter, catLetter, excelRow, deptLetter, deptAnchorExcel,
                    firstExcel, lastExcel, matchDept);
            if (matchDept) {
                // 普通公式里的 ROW(整段) 在 Excel 365 会变成 @ROW，LOOKUP 不再按行展开，合计是 0。
                sheet.setArrayFormula(formula, new CellRangeAddress(row0, row0, c, c));
                Cell written = row.getCell(c);
                if (written != null) {
                    written.setCellStyle(numStyle);
                }
            } else {
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, formula);
            }
        }
    }

    /** 一段范围对上本行类别。部门块再对上本块第一格的部门。不写 $。 */
    private static String rangeFormula(String colLetter, String catLetter, int excelRow,
                                      String deptLetter, int deptAnchorExcel, int firstExcel, int lastExcel,
                                      boolean matchDept) {
        if (lastExcel < firstExcel || firstExcel <= 0) {
            return "SUM(0)";
        }
        String catRange = catLetter + firstExcel + ":" + catLetter + lastExcel;
        String valRange = colLetter + firstExcel + ":" + colLetter + lastExcel;
        String catCell = catLetter + excelRow;
        if (!matchDept) {
            return "SUMIF(" + catRange + "," + catCell + "," + valRange + ")";
        }
        String deptRange = deptLetter + firstExcel + ":" + deptLetter + lastExcel;
        String deptCell = deptLetter + deptAnchorExcel;
        // 没有项目时部门列是空的，LOOKUP 会得到 #N/A，整段合计和对账都会跟着报错。
        // 部门列没有文字就直接得 0。有套时对不上的行也按空部门，不当成错误。
        String suiteDept = "IFERROR(LOOKUP(ROW(" + catRange + "),ROW(" + deptRange + ")/("
                + deptRange + "<>\"\")," + deptRange + "),\"\")";
        String body = "SUMPRODUCT((" + catRange + "=" + catCell + ")*(" + suiteDept + "=" + deptCell
                + ")*(" + valRange + "))";
        return "IF(COUNTIF(" + deptRange + ",\"?*\")=0,0," + body + ")";
    }

    private static boolean isWeekColumn(ModelProdSalesColumnMap cols, int col) {
        return cols.weekCount() > 0 && col >= cols.weekStart() && col <= cols.weekEnd();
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

    /** 上部 Total 和两行表头之间的那一行。不写类别，不画边框。 */
    private static void clearSeparatorRow(Sheet sheet, int row0, int lastCol) {
        if (sheet == null || row0 < 0) {
            return;
        }
        Row row = getOrCreateRow(sheet, row0);
        row.setHeightInPoints(18f);
        CellStyle plain = sheet.getWorkbook().createCellStyle();
        for (int c = 0; c <= lastCol; c++) {
            Cell cell = row.getCell(c);
            if (cell == null) {
                continue;
            }
            cell.setBlank();
            cell.setCellStyle(plain);
        }
    }

    private static String readLabel(Sheet sheet, int row0, int col) {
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
        try {
            String text = cell.getStringCellValue();
            return text == null ? "" : text.trim();
        } catch (RuntimeException ex) {
            return "";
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
