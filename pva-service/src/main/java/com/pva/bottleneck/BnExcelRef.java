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

    /** 列绝对、行相对：{@code $W2}（往右拖动列不变）。 */
    public static String addrAbsCol(int col1, int row1) {
        return "$" + colLetter(col1) + row1;
    }

    /** 列相对、行绝对：{@code W$2}（往右拖动列跟随，上下复制行不变）。 */
    public static String addrRowLock(int col1, int row1) {
        return colLetter(col1) + "$" + row1;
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

    /**
     * Sheet 名（对齐 poi {@link com.poi.bottleneck.BottleneckExcelUtils#sanitizeSheetName}）。
     *
     * <p><b>不要截尾</b>：Excel 允许 31 个字符，之前按「保留末尾 25 字」截断，
     * 会把 {@code 12.8T NPO 8DR8 ILS ICA,688,POC}（30 字）前 5 个字 {@code 12.8T} 切掉，
     * sheet 名变成 {@code " NPO 8DR8 ILS ICA,688,POC"}。现在保留完整名称，
     * 只有超过 Excel 硬上限 31 时才从尾部截断。</p>
     */
    public static String sheetNameForModel(String model) {
        String s = model == null ? "" : model.replaceAll("[\\\\/*?:\\[\\]]", "_").trim();
        if (s.isEmpty()) {
            s = "机型";
        }
        // Excel 硬上限 31 字符；超长才截断，且保留开头（前缀才带机种型号）
        if (s.length() > EXCEL_SHEET_NAME_MAX) {
            s = s.substring(0, EXCEL_SHEET_NAME_MAX);
        }
        return s;
    }

    /** Excel sheet 名长度上限。 */
    public static final int EXCEL_SHEET_NAME_MAX = 31;
}
