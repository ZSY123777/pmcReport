package com.pva.bottleneck;

/**
 * Excel 地址/列字母工具（1-based 行列，与 POI 写入一致）。
 */
public final class BnExcelRef {

    private BnExcelRef() {
    }

    public static String colLetter(int col1) {
        if (col1 < 1) {
            throw new IllegalArgumentException("col must be >= 1: " + col1);
        }
        StringBuilder sb = new StringBuilder();
        int n = col1;
        while (n > 0) {
            n--;
            sb.insert(0, (char) ('A' + n % 26));
            n /= 26;
        }
        return sb.toString();
    }

    public static String addr(int col1, int row1) {
        return colLetter(col1) + row1;
    }

    public static String addrAbsCol(int col1, int row1) {
        return "$" + colLetter(col1) + row1;
    }

    public static String addrAbs(int col1, int row1) {
        return "$" + colLetter(col1) + "$" + row1;
    }

    /** 有界列区域，如物料主数据!$C$2:$C$500 */
    public static String colRange(String sheetQuoted, int col1, int rowStart1, int rowEnd1) {
        String c = colLetter(col1);
        return sheetQuoted + "!$" + c + "$" + rowStart1 + ":$" + c + "$" + rowEnd1;
    }

    public static String sheet(String name) {
        if (name == null || name.isEmpty()) {
            return "''";
        }
        if (name.indexOf('\'') >= 0) {
            return "'" + name.replace("'", "''") + "'";
        }
        if (name.indexOf(' ') >= 0 || name.indexOf('-') >= 0 || name.indexOf('.') >= 0 || name.indexOf(',') >= 0) {
            return "'" + name + "'";
        }
        return name;
    }

    public static String lit(String text) {
        if (text == null) {
            return "\"\"";
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }

    /** Sheet 名（对齐 poi {@link com.poi.bottleneck.BottleneckExcelUtils#sanitizeSheetName}）。 */
    public static String sheetNameForModel(String model) {
        String s = model == null ? "" : model.replaceAll("[\\\\/*?:\\[\\]]", "_").trim();
        if (s.length() > BnOutLayout.OUTPUT_SHEET_MODEL_TAIL_LEN) {
            s = s.substring(s.length() - BnOutLayout.OUTPUT_SHEET_MODEL_TAIL_LEN);
        }
        if (s.isEmpty()) {
            s = "机型";
        }
        if (s.length() > 31) {
            s = s.substring(0, 31);
        }
        return s;
    }
}
