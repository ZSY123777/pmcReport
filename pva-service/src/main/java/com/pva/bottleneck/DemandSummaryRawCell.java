package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.util.NumberToTextConverter;

/**
 * 需求汇总单元格原始值：按 Excel 公式栏/缓存结果读出，不做 trim、小数位换算或显示格式转换。
 */
public final class DemandSummaryRawCell {

    private DemandSummaryRawCell() {
    }

    public static String rawText(Row row, int col, FormulaEvaluator ev) {
        if (row == null || col <= 0) {
            return null;
        }
        Cell cell = row.getCell(col - 1);
        if (cell == null) {
            return null;
        }
        CellType type = cell.getCellType();
        if (type == CellType.BLANK) {
            return null;
        }
        if (type == CellType.FORMULA) {
            return rawFormulaText(cell, ev);
        }
        return rawDirectText(cell);
    }

    public static boolean isEmptyQty(String text) {
        if (text == null || text.isEmpty()) {
            return true;
        }
        String t = text.trim();
        return t.isEmpty() || "-".equals(t);
    }

    private static String rawFormulaText(Cell cell, FormulaEvaluator ev) {
        CellType cached = cell.getCachedFormulaResultType();
        if (cached == CellType.NUMERIC) {
            if (DateUtil.isCellDateFormatted(cell)) {
                return cell.getLocalDateTimeCellValue().toString();
            }
            return NumberToTextConverter.toText(cell.getNumericCellValue());
        }
        if (cached == CellType.STRING) {
            return cell.getStringCellValue();
        }
        if (cached == CellType.BOOLEAN) {
            return Boolean.toString(cell.getBooleanCellValue());
        }
        if (ev == null) {
            return null;
        }
        try {
            CellValue cv = ev.evaluate(cell);
            if (cv == null) {
                return null;
            }
            if (cv.getCellType() == CellType.NUMERIC) {
                return NumberToTextConverter.toText(cv.getNumberValue());
            }
            if (cv.getCellType() == CellType.STRING) {
                return cv.getStringValue();
            }
            if (cv.getCellType() == CellType.BOOLEAN) {
                return Boolean.toString(cv.getBooleanValue());
            }
        } catch (RuntimeException ignored) {
            // fall through
        }
        return null;
    }

    private static String rawDirectText(Cell cell) {
        CellType type = cell.getCellType();
        if (type == CellType.STRING) {
            return cell.getStringCellValue();
        }
        if (type == CellType.NUMERIC) {
            if (DateUtil.isCellDateFormatted(cell)) {
                return cell.getLocalDateTimeCellValue().toString();
            }
            return NumberToTextConverter.toText(cell.getNumericCellValue());
        }
        if (type == CellType.BOOLEAN) {
            return Boolean.toString(cell.getBooleanCellValue());
        }
        return null;
    }
}
