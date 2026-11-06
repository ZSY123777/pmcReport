package com.poi.modelprodsales;

public final class ModelProdSalesExcelUtils {

    private ModelProdSalesExcelUtils() {
    }

    public static String outStamp() {
        return java.time.LocalDateTime.now()
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
    }

    public static String resolveOutputExtension(String origName) {
        if (origName == null || origName.isEmpty()) {
            return ".xlsx";
        }
        String lower = origName.toLowerCase();
        if (lower.endsWith(".xlsm")) {
            return ".xlsm";
        }
        if (lower.endsWith(".xlsx")) {
            return ".xlsx";
        }
        if (lower.endsWith(".xls")) {
            return ".xlsx";
        }
        return ".xlsx";
    }

    /**
     * 千分位整数（非百分比）：正/负均带千分位，不显示小数点；0 显示为 "-"。
     * 百分比行仍走 {@link ModelProdSalesPercentSupport} 的 0% 格式。
     */
    public static final String NUM_FORMAT_THOUSAND_DASH = "#,##0;-#,##0;\"-\"";

    public static String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        }
        return String.format("%.2f MB", bytes / (1024.0 * 1024.0));
    }

    /** Excel 列号（1-based）转字母，如 1→A，46→AT */
    public static String colLetter(int colNum) {
        if (colNum < 1) {
            throw new IllegalArgumentException("colNum must be >= 1");
        }
        StringBuilder sb = new StringBuilder();
        int n = colNum;
        while (n > 0) {
            n--;
            sb.insert(0, (char) ('A' + (n % 26)));
            n /= 26;
        }
        return sb.toString();
    }

    /** 0-based 列索引转字母 */
    public static String colLetterFromIndex(int colIndex) {
        return colLetter(colIndex + 1);
    }

    /** 1-based Excel 行号 + 0-based 列索引 → 如 AT7 */
    public static String cellRef(int colIndex, int excelRow) {
        return colLetterFromIndex(colIndex) + excelRow;
    }

    /** 跨表单元格引用（相对，不含 $），如 {@code '项目汇总'!AY13} */
    public static String sheetCellRef(String quotedSheetName, int colIndex, int excelRow) {
        return quotedSheetName + "!" + cellRef(colIndex, excelRow);
    }

    /** 跨表单元格引用（相对，不含 $），列字母已解析时使用 */
    public static String sheetCellRef(String quotedSheetName, String colLetters, int excelRow) {
        return quotedSheetName + "!" + colLetters + excelRow;
    }
}
