package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;

/**
 * 产销表视觉分组：不使用 Merge Cells。
 * 纵向合并改为同列向下重复填值；横向表头合并改为同行向右重复。
 * 二维区域只按各列自己的首格向下填，避免把「Total」涂进右侧身份列。
 */
public final class ModelProdSalesVisualGroupSupport {

    private ModelProdSalesVisualGroupSupport() {
    }

    /** 取消本表全部合并，并把原合并区的分组值填进空单元格。 */
    public static void unmergeAndFill(Sheet sheet) {
        if (sheet == null || sheet.getNumMergedRegions() <= 0) {
            return;
        }
        CellRangeAddress[] regions = new CellRangeAddress[sheet.getNumMergedRegions()];
        for (int i = 0; i < regions.length; i++) {
            regions[i] = sheet.getMergedRegion(i);
        }
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            sheet.removeMergedRegion(i);
        }
        for (CellRangeAddress region : regions) {
            fillRegion(sheet, region.getFirstRow(), region.getLastRow(),
                    region.getFirstColumn(), region.getLastColumn());
        }
    }

    /**
     * 不新增合并。单行区域向右填，单列区域向下填，矩形区域各列独立向下填。
     */
    public static void fillRegion(Sheet sheet, int r1, int r2, int c1, int c2) {
        if (sheet == null || r2 < r1 || c2 < c1) {
            return;
        }
        if (r1 == r2) {
            Cell seed = cell(sheet, r1, c1);
            if (isEmpty(seed)) {
                return;
            }
            for (int c = c1 + 1; c <= c2; c++) {
                Cell target = getOrCreate(sheet, r1, c);
                if (isEmpty(target)) {
                    copyValue(seed, target);
                }
            }
            return;
        }
        for (int c = c1; c <= c2; c++) {
            Cell seed = cell(sheet, r1, c);
            if (isEmpty(seed)) {
                continue;
            }
            for (int r = r1 + 1; r <= r2; r++) {
                Cell target = getOrCreate(sheet, r, c);
                if (isEmpty(target)) {
                    copyValue(seed, target);
                }
            }
        }
    }

    private static Cell cell(Sheet sheet, int r, int c) {
        Row row = sheet.getRow(r);
        return row == null ? null : row.getCell(c);
    }

    private static Cell getOrCreate(Sheet sheet, int r, int c) {
        Row row = sheet.getRow(r);
        if (row == null) {
            row = sheet.createRow(r);
        }
        Cell cell = row.getCell(c);
        if (cell == null) {
            cell = row.createCell(c);
        }
        return cell;
    }

    private static boolean isEmpty(Cell cell) {
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return true;
        }
        if (cell.getCellType() == CellType.STRING) {
            String v = cell.getStringCellValue();
            return v == null || v.trim().isEmpty();
        }
        return false;
    }

    private static void copyValue(Cell from, Cell to) {
        switch (from.getCellType()) {
            case STRING:
                to.setCellValue(from.getRichStringCellValue());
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
            default:
                return;
        }
        if (from.getCellStyle() != null) {
            to.setCellStyle(from.getCellStyle());
        }
    }
}
