package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;

/** 在模板上只改数值，保留原有单元格样式与格式。 */
final class PpCellWriter {

    private PpCellWriter() {
    }

    static void set(Sheet sheet, int row1, int col1, Object value) {        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            row = sheet.createRow(row1 - 1);
        }
        Cell cell = row.getCell(col1 - 1);
        boolean empty = value == null || (value instanceof String && ((String) value).isEmpty());
        if (cell == null) {
            if (empty) {
                return;
            }
            cell = row.createCell(col1 - 1);
            copyStyleFromNeighbor(sheet, row1, col1, cell);
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            PpExcelCellOps.prepareForValueWrite(cell);
            type = cell.getCellType();
        }
        CellStyle style = cell.getCellStyle();
        if (value == null || (value instanceof String && ((String) value).isEmpty())) {
            if (cell.getCellType() == CellType.BLANK) {
                return;
            }
            PpExcelCellOps.clearContent(cell);
            cell = row.getCell(col1 - 1);
            if (cell == null) {
                return;
            }
            style = cell.getCellStyle();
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
            cell.setCellValue(java.util.Date.from(((LocalDate) value).atStartOfDay(ZoneId.systemDefault()).toInstant()));
        } else if (value instanceof java.util.Date) {
            cell.setCellValue((java.util.Date) value);
        } else {
            cell.setCellValue(String.valueOf(value));
        }
        if (style != null) {
            cell.setCellStyle(style);
        }
    }

    /** 写公式 + 缓存值：Excel/Univer 打开立即显示数，公式栏仍是公式（与页面一致）。 */
    static void setFormulaWithCachedValue(Sheet sheet, int row1, int col1, String formula, String display) {
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            row = sheet.createRow(row1 - 1);
        }
        Cell cell = row.getCell(col1 - 1);
        boolean created = false;
        if (cell == null) {
            cell = row.createCell(col1 - 1);
            created = true;
            copyStyleFromNeighbor(sheet, row1, col1, cell);
        }
        CellStyle style = cell.getCellStyle();
        String f = formula == null ? "" : formula.trim();
        if (f.startsWith("=")) {
            f = f.substring(1);
        }
        if (f.isEmpty()) {
            set(sheet, row1, col1, display);
            return;
        }
        cell.setCellFormula(f);
        // POI 没有「公式+缓存值」API：先置公式，再用 XSSF 底层把 <v> 缓存写进去，
        // 这样不重算也能显示数（Excel 打开会重算）。
        if (display != null && !display.trim().isEmpty() && !"-".equals(display.trim())
                && cell instanceof org.apache.poi.xssf.usermodel.XSSFCell) {
            java.math.BigDecimal v = PpQtyTexts.parseQty(display.trim());
            if (v != null) {
                try {
                    org.apache.poi.xssf.usermodel.XSSFCell xc = (org.apache.poi.xssf.usermodel.XSSFCell) cell;
                    org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCell ct = xc.getCTCell();
                    ct.setV(v.stripTrailingZeros().toPlainString());
                } catch (RuntimeException ignored) {
                    // 缓存值写入失败不影响公式
                }
            }
        }
        if (style != null) {
            cell.setCellStyle(style);
        }
        if (created && style == null) {
            copyStyleFromNeighbor(sheet, row1, col1, cell);
        }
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
                    PpExcelCellOps.clearContent(cell);
                }
            }
        }
    }

    private static void copyStyleFromNeighbor(Sheet sheet, int row1, int col1, Cell target) {
        if (row1 > 1) {
            Row above = sheet.getRow(row1 - 2);
            if (above != null) {
                Cell ref = above.getCell(col1 - 1);
                if (ref != null && ref.getCellStyle() != null) {
                    target.setCellStyle(ref.getCellStyle());
                    return;
                }
            }
        }
        Row same = sheet.getRow(row1 - 1);
        if (same != null && col1 > 1) {
            Cell left = same.getCell(col1 - 2);
            if (left != null && left.getCellStyle() != null) {
                target.setCellStyle(left.getCellStyle());
            }
        }
    }
}
