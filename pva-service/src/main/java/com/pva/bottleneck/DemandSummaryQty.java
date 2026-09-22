package com.pva.bottleneck;

import com.pva.excel.CellValues;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.util.NumberToTextConverter;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** 需求汇总数量：Excel 读入、DECIMAL 入库、导出写回数值格（整数不用 double 避免 51.00000000000001）。 */
public final class DemandSummaryQty {

    private DemandSummaryQty() {
    }

    public static BigDecimal fromCell(Row row, int col, FormulaEvaluator ev) {
        if (row == null || col <= 0) {
            return null;
        }
        Cell cell = row.getCell(col - 1);
        if (cell == null) {
            return null;
        }
        if (ev != null && cell.getCellType() == CellType.FORMULA) {
            try {
                CellValue cv = ev.evaluate(cell);
                if (cv != null) {
                    if (cv.getCellType() == CellType.NUMERIC) {
                        return parse(NumberToTextConverter.toText(cv.getNumberValue()));
                    }
                    if (cv.getCellType() == CellType.STRING) {
                        return parse(cv.getStringValue());
                    }
                }
            } catch (RuntimeException ignored) {
                // fall through
            }
        }
        return parse(rawQtyText(cell));
    }

    public static BigDecimal fromDb(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal) {
            return normalize((BigDecimal) value);
        }
        if (value instanceof Number) {
            return parse(NumberToTextConverter.toText(((Number) value).doubleValue()));
        }
        return parse(String.valueOf(value));
    }

    public static BigDecimal parse(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim().replace(",", "");
        if (t.isEmpty() || "-".equals(t)) {
            return null;
        }
        try {
            return normalize(new BigDecimal(t));
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public static void writeCell(Sheet sheet, int row1, int col1, BigDecimal val, CellStyle qtyStyle) {
        Cell cell = BnExportCells.cellAt(sheet, row1, col1);
        if (val == null) {
            cell.setBlank();
            cell.setCellStyle(qtyStyle);
            return;
        }
        BigDecimal normalized = normalize(val);
        if (isWholeNumber(normalized)) {
            cell.setCellValue(normalized.longValue());
        } else {
            cell.setCellValue(normalized.doubleValue());
        }
        cell.setCellStyle(qtyStyle);
    }

    private static String rawQtyText(Cell cell) {
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        if (type == CellType.NUMERIC && !DateUtil.isCellDateFormatted(cell)) {
            return NumberToTextConverter.toText(cell.getNumericCellValue());
        }
        return CellValues.rawCellText(cell).trim();
    }

    private static BigDecimal normalize(BigDecimal val) {
        BigDecimal scaled = val.setScale(6, RoundingMode.HALF_UP).stripTrailingZeros();
        if (isWholeNumber(scaled)) {
            return BigDecimal.valueOf(scaled.longValue());
        }
        return scaled;
    }

    private static boolean isWholeNumber(BigDecimal val) {
        return val.scale() <= 0 || val.stripTrailingZeros().scale() <= 0;
    }
}
