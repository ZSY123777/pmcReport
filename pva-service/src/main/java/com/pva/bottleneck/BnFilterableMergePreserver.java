package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 对齐 RD SMT「结果」表 {@code 格式合并保留原值}：单元格真正合并，但块内每行底层仍保留同值，AutoFilter 能筛出整块。
 */
final class BnFilterableMergePreserver {

    private BnFilterableMergePreserver() {
    }

    static void preserveIdentityAfterMerge(Sheet sheet, int blockFirst, int blockEnd,
                                           int colFrom, int colTo, boolean skipMaterialPn) {
        if (sheet == null || blockEnd <= blockFirst) {
            return;
        }
        for (int c = colFrom; c <= colTo; c++) {
            if (c >= BnSummaryLayout.COL_STK) {
                continue;
            }
            if (skipMaterialPn && c == BnSummaryLayout.COL_PN) {
                continue;
            }
            Cell anchor = cell(sheet, blockFirst, c);
            if (anchor == null) {
                continue;
            }
            CellStyle style = anchor.getCellStyle();
            switch (anchor.getCellType()) {
                case STRING:
                    String text = anchor.getStringCellValue();
                    if (text == null || text.isEmpty()) {
                        continue;
                    }
                    for (int r = blockFirst; r <= blockEnd; r++) {
                        setString(sheet, r, c, text, style);
                    }
                    break;
                case NUMERIC:
                    double num = anchor.getNumericCellValue();
                    for (int r = blockFirst; r <= blockEnd; r++) {
                        setNumeric(sheet, r, c, num, style);
                    }
                    break;
                case BOOLEAN:
                    boolean bool = anchor.getBooleanCellValue();
                    for (int r = blockFirst; r <= blockEnd; r++) {
                        setBoolean(sheet, r, c, bool, style);
                    }
                    break;
                case BLANK:
                    break;
                default:
                    break;
            }
        }
    }

    private static Cell cell(Sheet sheet, int row1, int col1) {
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            return null;
        }
        return row.getCell(col1 - 1);
    }

    private static void setString(Sheet sheet, int row1, int col1, String text, CellStyle style) {
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            row = sheet.createRow(row1 - 1);
        }
        Cell cell = row.getCell(col1 - 1);
        if (cell == null) {
            cell = row.createCell(col1 - 1);
        }
        cell.setCellValue(text);
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    private static void setNumeric(Sheet sheet, int row1, int col1, double num, CellStyle style) {
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            row = sheet.createRow(row1 - 1);
        }
        Cell cell = row.getCell(col1 - 1);
        if (cell == null) {
            cell = row.createCell(col1 - 1);
        }
        cell.setCellValue(num);
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    private static void setBoolean(Sheet sheet, int row1, int col1, boolean bool, CellStyle style) {
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            row = sheet.createRow(row1 - 1);
        }
        Cell cell = row.getCell(col1 - 1);
        if (cell == null) {
            cell = row.createCell(col1 - 1);
        }
        cell.setCellValue(bool);
        if (style != null) {
            cell.setCellStyle(style);
        }
    }
}
