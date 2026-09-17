package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.util.Date;

final class BnExportCells {

    private BnExportCells() {
    }

    static void header(Sheet sheet, int row1, int col1, String text, CellStyle style) {
        Cell cell = cell(sheet, row1, col1);
        cell.setCellValue(text == null ? "" : text);
        cell.setCellStyle(style);
    }

    /** 时间列表头：月份写 Excel 日期（格内 Dec-26，编辑栏 2026/12/1）；区间写文本。 */
    static void periodHeader(Sheet sheet, int row1, int col1, String dbLabel, BnExportStyles styles) {
        Cell cell = cell(sheet, row1, col1);
        String label = BnPeriodUtil.normalizeStoredLabel(dbLabel);
        java.time.LocalDate month = BnPeriodUtil.parseStoredMonthLabel(label);
        if (month != null) {
            Date date = Date.from(month.atStartOfDay(ZoneId.systemDefault()).toInstant());
            cell.setCellValue(date);
            cell.setCellStyle(styles.periodMonthHeader);
            return;
        }
        cell.setCellValue(BnPeriodUtil.normalizeRangeLabel(label));
        cell.setCellStyle(styles.periodHeader);
    }

    static void headers(Sheet sheet, int row1, int startCol1, String[] labels, CellStyle style) {
        for (int i = 0; i < labels.length; i++) {
            header(sheet, row1, startCol1 + i, labels[i], style);
        }
    }

    static void value(Sheet sheet, int row1, int col1, Object value, BnExportStyles styles) {
        Cell cell = cell(sheet, row1, col1);
        if (value == null || (value instanceof String && ((String) value).isEmpty())) {
            cell.setBlank();
            cell.setCellStyle(styles.text);
            return;
        }
        if (value instanceof BigDecimal) {
            cell.setCellValue(((BigDecimal) value).doubleValue());
            cell.setCellStyle(styles.qty);
            return;
        }
        if (value instanceof Number) {
            cell.setCellValue(((Number) value).doubleValue());
            cell.setCellStyle(styles.qty);
            return;
        }
        cell.setCellValue(String.valueOf(value));
        cell.setCellStyle(styles.text);
    }

    static void values(Sheet sheet, int row1, int startCol1, Object[] values, BnExportStyles styles) {
        for (int i = 0; i < values.length; i++) {
            value(sheet, row1, startCol1 + i, values[i], styles);
        }
    }

    private static Cell cell(Sheet sheet, int row1, int col1) {
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            row = sheet.createRow(row1 - 1);
        }
        Cell cell = row.getCell(col1 - 1);
        if (cell == null) {
            cell = row.createCell(col1 - 1);
        }
        return cell;
    }
}
