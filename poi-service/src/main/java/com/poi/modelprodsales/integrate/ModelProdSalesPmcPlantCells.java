package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 分厂「PMC回复出货」：月格去掉公式，留给手填；周格写成 0。
 * 不再置灰、不再锁定（2026-12-03 起整条置灰+保护路径停用）。
 */
public final class ModelProdSalesPmcPlantCells {

    private ModelProdSalesPmcPlantCells() {
    }

    public static void writeSpan(Sheet sheet, int row0, int weekFirst, int weekLast, int monthCol,
                                 CellStyle numeric) {
        if (sheet == null || weekFirst < 0 || weekLast < weekFirst) {
            return;
        }
        for (int c = weekFirst; c <= weekLast; c++) {
            lockWeek(cell(sheet, row0, c), numeric);
        }
        if (monthCol >= 0) {
            openMonth(cell(sheet, row0, monthCol), numeric);
        }
    }

    /** 周格写 0；方法名沿用旧调用，已不再灰底/锁定。 */
    public static void lockWeek(Cell cell, CellStyle numeric) {
        if (cell == null) {
            return;
        }
        cell.setBlank();
        cell.setCellValue(0d);
        if (numeric != null) {
            cell.setCellStyle(numeric);
        }
    }

    public static void openMonth(Cell cell, CellStyle numeric) {
        if (cell == null) {
            return;
        }
        cell.setBlank();
        if (numeric != null) {
            cell.setCellStyle(numeric);
        }
    }

    private static Cell cell(Sheet sheet, int row0, int col) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        return cell;
    }
}
