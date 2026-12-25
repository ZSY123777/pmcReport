package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.NumberToTextConverter;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFRichTextString;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellType;

/**
 * 需求汇总单元格原始值：按 Excel 公式栏/缓存结果读出，不做 trim、小数位换算或显示格式转换。
 */
public final class DemandSummaryRawCell {

    private DemandSummaryRawCell() {
    }

    /**
     * 第 1 行分配类型：数据清洗后常见 {@code t="s"} 丢失但 {@code <v>} 仍是共享字符串下标。
     */
    public static String groupRowText(Row row, int col, FormulaEvaluator ev) {
        if (row == null || col <= 0) {
            return "";
        }
        Cell cell = row.getCell(col - 1);
        if (cell == null) {
            return "";
        }
        if (cell instanceof XSSFCell) {
            XSSFCell xc = (XSSFCell) cell;
            if (xc.getCTCell().isSetT()) {
                STCellType.Enum te = xc.getCTCell().getT();
                if (te == STCellType.S) {
                    return xc.getRichStringCellValue().getString().trim();
                }
            }
        }
        String raw = rawText(row, col, ev);
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        return resolveSharedStringIndex(cell, raw.trim(), true);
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

    /**
     * 数据清洗后第 1 行常见 {@code t="s"} 丢失：{@code <v>} 仍是共享字符串下标，但周期区也会出现真数字 1、2…
     * （若误按下标解析会得到版本号/机种名等脏 carry）。
     */
    private static final int GROUP_ROW_SHARED_STRING_MIN_INDEX = 256;

    private static String resolveSharedStringIndex(Cell cell, String raw) {
        return resolveSharedStringIndex(cell, raw, false);
    }

    private static String resolveSharedStringIndex(Cell cell, String raw, boolean groupRow) {
        if (!raw.matches("\\d+")) {
            return raw;
        }
        if (cell.getCellType() != CellType.NUMERIC && cell.getCellType() != CellType.STRING) {
            return raw;
        }
        int idx;
        try {
            idx = Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            return raw;
        }
        if (idx < 0 || idx > 2_000_000) {
            return raw;
        }
        if (groupRow && idx < GROUP_ROW_SHARED_STRING_MIN_INDEX) {
            return raw;
        }
        if (!(cell instanceof XSSFCell)) {
            return raw;
        }
        Workbook wb = cell.getSheet().getWorkbook();
        if (!(wb instanceof XSSFWorkbook)) {
            return raw;
        }
        try {
            org.apache.poi.ss.usermodel.RichTextString entry =
                    ((XSSFWorkbook) wb).getSharedStringSource().getItemAt(idx);
            if (entry != null) {
                String text = entry.getString();
                if (text != null && !text.isEmpty()) {
                    return text.trim();
                }
            }
        } catch (RuntimeException ignore) {
            // 不是共享字符串下标则保留原数字
        }
        return raw;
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
