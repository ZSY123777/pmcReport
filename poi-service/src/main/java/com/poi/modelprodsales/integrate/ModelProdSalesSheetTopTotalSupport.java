package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;

/**
 * 厂别 / 汇总 Sheet 顶部 Total 区（Excel 第 1～9 行）：
 * <ul>
 *   <li>第 1 行：与第 11 行主表头相同</li>
 *   <li>第 2～9 行：按 {@link ModelProdSalesLayout#ITEM_LABELS} 汇总；
 *       「部门」列不与其它列横合，仅列内纵向合并显示首套部门；
 *       部门右侧至类别前整块合并填 Total；类别后各动态列对本 Sheet 同类别求和</li>
 * </ul>
 * 仍落在行大纲 1～9 内，可与列组合一样折叠/展开。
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
        int header0 = ModelProdSalesLayout.ROW_HEADER - 1;
        int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
        if (catCol < 0) {
            catCol = ModelProdSalesLayout.colItem();
        }
        int fixedEnd = Math.max(0, catCol - 1);
        int deptCol = ModelProdSalesLayout.colDept();
        // Total 合并从部门右侧一列起（部门列本身不参与横合）
        int totalMergeStart = Math.min(deptCol + 1, fixedEnd);
        int dataStartExcel = ModelProdSalesLayout.ROW_DATA_START;
        int dataEndExcel = Math.max(dataStartExcel, lastDataRow0 + 1);

        copyMainHeaderToRow1(sheet, cols, header0);
        clearMergesInRange(sheet, 1, ModelProdSalesLayout.ROWS_PER_BLOCK, 0, fixedEnd);

        String totalText = totalLabel(sheetName);
        String deptText = readFirstBlockDept(sheet, deptCol, lastDataRow0);
        CellStyle totalStyle = styles.blockData(false);
        CellStyle itemStyle = styles.itemLabel(false);
        CellStyle numStyle = styles.blockNumeric(false);

        for (int r = 1; r <= ModelProdSalesLayout.ROWS_PER_BLOCK; r++) {
            Row row = getOrCreateRow(sheet, r);
            row.setHeightInPoints(18f);
            // 部门列：不与其它列横合，列内纵向合并后在首格写值
            for (int c = 0; c <= fixedEnd; c++) {
                Cell cell = getOrCreateCell(row, c);
                cell.setCellStyle(totalStyle);
                if (c == deptCol) {
                    if (deptText != null && !deptText.isEmpty()) {
                        cell.setCellValue(deptText);
                    }
                } else if (c == totalMergeStart) {
                    cell.setCellValue(totalText);
                }
            }
        }
        if (deptCol >= 0 && deptCol < totalMergeStart) {
            ModelProdSalesSheetBuilder.addMergeQuietly(
                    sheet, 1, ModelProdSalesLayout.ROWS_PER_BLOCK, deptCol, deptCol);
        }
        if (totalMergeStart <= fixedEnd) {
            ModelProdSalesSheetBuilder.addMergeQuietly(
                    sheet, 1, ModelProdSalesLayout.ROWS_PER_BLOCK, totalMergeStart, fixedEnd);
        }
        String catLetter = ModelProdSalesExcelUtils.colLetterFromIndex(catCol);
        int totalCol = cols.bridgeTotalCol();
        int remarkCol = cols.bridgeEnd();
        String monthFirst = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthStart());
        String monthLast = ModelProdSalesExcelUtils.colLetterFromIndex(cols.monthEnd());
        for (int i = 0; i < ModelProdSalesLayout.ITEM_LABELS.length; i++) {
            int row0 = 1 + i; // Excel 2～9
            Row row = getOrCreateRow(sheet, row0);
            Cell catCell = getOrCreateCell(row, catCol);
            catCell.setCellValue(ModelProdSalesLayout.ITEM_LABELS[i]);
            catCell.setCellStyle(itemStyle);

            int excelRow = row0 + 1;
            for (int c = catCol + 1; c < cols.totalCols(); c++) {
                Cell cell = getOrCreateCell(row, c);
                // 备注列：留空，清掉模板或旧 SUMIF
                if (c == remarkCol && remarkCol != totalCol) {
                    cell.setBlank();
                    cell.setCellStyle(styles.blockPlain());
                    continue;
                }
                cell.setCellStyle(numStyle);
                // Total 桥接列：与集团汇总一致 = SUM(本行月列)，不 SUMIF 数据区 Total
                if (c == totalCol) {
                    ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                            cell, ModelProdSalesExcelFormula.sumMonthRangeCoerced(
                                    monthFirst, monthLast, excelRow));
                    continue;
                }
                String colLetter = ModelProdSalesExcelUtils.colLetterFromIndex(c);
                // 月/周：SUMIF 按本表「类别」匹配
                String formula = ModelProdSalesExcelFormula.joinLines(
                        "SUMIF(",
                        "  $" + catLetter + "$" + dataStartExcel
                                + ":$" + catLetter + "$" + dataEndExcel + ",",
                        "  " + catLetter + excelRow + ",",
                        "  " + colLetter + "$" + dataStartExcel
                                + ":" + colLetter + "$" + dataEndExcel,
                        ")"
                );
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, formula);
            }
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
        int dataStart0 = ModelProdSalesLayout.ROW_DATA_START - 1;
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
