package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;

final class BnCellWriter {

    private BnCellWriter() {
    }

    static void set(Sheet sheet, int row1, int col1, Object value) {
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            row = sheet.createRow(row1 - 1);
        }
        Cell cell = row.getCell(col1 - 1);
        if (cell == null) {
            cell = row.createCell(col1 - 1);
            copyStyleFromAbove(sheet, row1, col1, cell);
        }
        CellStyle style = cell.getCellStyle();
        if (value == null || (value instanceof String && ((String) value).isEmpty())) {
            cell.setBlank();
            if (style != null) {
                cell.setCellStyle(style);
            }
            return;
        }
        if (value instanceof BigDecimal) {
            cell.setCellValue(((BigDecimal) value).doubleValue());
        } else if (value instanceof Number) {
            cell.setCellValue(((Number) value).doubleValue());
        } else if (value instanceof Date) {
            cell.setCellValue(new java.util.Date(((Date) value).getTime()));
        } else if (value instanceof Timestamp) {
            cell.setCellValue(new java.util.Date(((Timestamp) value).getTime()));
        } else if (value instanceof LocalDate) {
            cell.setCellValue(((LocalDate) value).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli());
        } else if (value instanceof java.util.Date) {
            cell.setCellValue((java.util.Date) value);
        } else {
            cell.setCellValue(String.valueOf(value));
        }
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    private static void copyStyleFromAbove(Sheet sheet, int row1, int col1, Cell target) {
        if (row1 <= 1) {
            return;
        }
        Row above = sheet.getRow(row1 - 2);
        if (above == null) {
            return;
        }
        Cell ref = above.getCell(col1 - 1);
        if (ref != null && ref.getCellStyle() != null) {
            target.setCellStyle(ref.getCellStyle());
        }
    }

    /**
     * 公式一律登记到 {@link BnFormulaRegistry}，由 {@link BnZipXlsxFinisher} 注入 OOXML。
     * 不走 POI {@code setCellFormula}：POI 不补 {@code _xlfn.}/{@code _xlpm.}，
     * 会让 LET 等新函数成为非法公式，Excel 打开时删除整张 sheet 的公式。
     */
    static void setFormula(Sheet sheet, int row1, int col1, String formula) {
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            row = sheet.createRow(row1 - 1);
        }
        Cell cell = row.getCell(col1 - 1);
        if (cell == null) {
            cell = row.createCell(col1 - 1);
        }
        BnFormulaRegistry registry = BnExportSession.registry();
        if (registry != null) {
            registry.add(sheet, row1, col1, formula, false);
            return;
        }
        cell.setCellFormula(BnExcelFormula.forStorage(formula));
    }

    static void clearRange(Sheet sheet, int fromRow1, int toRow1, int fromCol1, int toCol1) {
        for (int r = fromRow1; r <= toRow1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                continue;
            }
            for (int c = fromCol1; c <= toCol1; c++) {
                Cell cell = row.getCell(c - 1);
                if (cell != null) {
                    cell.setBlank();
                }
            }
        }
    }
}
