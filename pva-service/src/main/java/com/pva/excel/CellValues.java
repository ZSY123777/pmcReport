package com.pva.excel;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellType;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

public final class CellValues {

    private static final DataFormatter FORMATTER = new DataFormatter(Locale.CHINA);
    private static final DateTimeFormatter[] DATE_PARSERS = {
            DateTimeFormatter.ofPattern("yyyy-MM-dd"),
            DateTimeFormatter.ofPattern("yyyy/M/d"),
            DateTimeFormatter.ofPattern("yyyy.M.d"),
            DateTimeFormatter.ofPattern("yyyyMMdd"),
            // Excel 内置日期格式 mm-dd-yy（流式导入常见，如 DO 工单创建日期）
            DateTimeFormatter.ofPattern("MM-dd-yy"),
            DateTimeFormatter.ofPattern("M-d-yy"),
            DateTimeFormatter.ofPattern("MM/dd/yy"),
            DateTimeFormatter.ofPattern("M/d/yy")
    };

    private CellValues() {
    }

    /**
     * 流式读 xlsx 时用原始数值，不用单元格显示格式。
     * 例如本位币汇率格式为整数时格子显示 7，公式栏实际是 6.8067。
     */
    public static DataFormatter exactNumberFormatter() {
        return new ExactNumberFormatter();
    }

    private static final class ExactNumberFormatter extends DataFormatter {
        private ExactNumberFormatter() {
            super(Locale.CHINA);
        }

        @Override
        public String formatRawCellContents(double value, int formatIndex, String formatString) {
            return formatRawCellContents(value, formatIndex, formatString, false);
        }

        @Override
        public String formatRawCellContents(double value, int formatIndex, String formatString,
                                            boolean use1904Windowing) {
            if (DateUtil.isADateFormat(formatIndex, formatString)
                    || Double.isNaN(value) || Double.isInfinite(value)) {
                return super.formatRawCellContents(value, formatIndex, formatString, use1904Windowing);
            }
            return exactNumberText(value);
        }
    }

    private static String exactNumberText(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return "";
        }
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    /** 读单元格原始文本；数字列返回完整精度，不用 #,##0 显示值。 */
    public static String rawCellText(Cell cell) {
        if (cell == null) {
            return "";
        }
        CellType type = resultType(cell);
        if (type == CellType.NUMERIC && !DateUtil.isCellDateFormatted(cell)) {
            return exactNumberText(cell.getNumericCellValue());
        }
        return rawString(cell).trim();
    }

    /** 单元格显示文本（与 Excel 格子一致，含数字/日期格式）。 */
    public static String displayCellText(Cell cell) {
        if (cell == null) {
            return "";
        }
        return FORMATTER.formatCellValue(cell).trim();
    }

    /** 数量列入库：数值格读显示；公式格只读 xlsx 内公式结果缓存，禁止 POI 整条引用链重算。 */
    public static BigDecimal decimalQty(Cell cell) {
        if (cell == null) {
            return null;
        }
        if (cell.getCellType() == CellType.FORMULA) {
            return decimalQtyFromFormulaCache(cell);
        }
        return decimalQtyFromPlainCell(cell);
    }

    /**
     * 历史周投产数量入库：只认格子显示（与肉眼所见一致）。
     * 空白 / “-” 不入库，不读公式缓存 &lt;v&gt;（避免公式链残留 140、180 等未展示数）。
     */
    public static BigDecimal pastWeekImportQty(Cell cell) {
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return null;
        }
        String shown = displayCellText(cell);
        boolean blankShow = isBlankQtyDisplay(shown);
        if (cell.getCellType() == CellType.FORMULA) {
            if (xssfFormulaStringResultEmpty(cell)) {
                return null;
            }
            CellType cached = cell.getCachedFormulaResultType();
            if (cached == CellType.BLANK || cached == CellType.ERROR) {
                return null;
            }
            if (cached == CellType.STRING) {
                String s = cell.getStringCellValue();
                if (s == null || s.trim().isEmpty()) {
                    return null;
                }
                return parseDecimalQtyText(s);
            }
            // 显示为空时，不信 NUMERIC / &lt;v&gt; 残留（如 5、180）
            if (blankShow) {
                return null;
            }
            BigDecimal raw = rawQtyBehindDisplay(cell);
            if (raw != null) {
                return raw;
            }
            return parseDecimalQtyText(shown);
        }
        if (blankShow) {
            return null;
        }
        BigDecimal rawPlain = rawQtyBehindDisplay(cell);
        if (rawPlain != null) {
            return rawPlain;
        }
        BigDecimal fromDisplay = parseDecimalQtyText(shown);
        if (fromDisplay != null) {
            return fromDisplay;
        }
        return decimalQtyFromPlainCell(cell);
    }

    /** 显示不是空时，入库用文件里的原始数（3.2、53.1），不用整数格式化后的显示。 */
    private static BigDecimal rawQtyBehindDisplay(Cell cell) {
        if (!(cell instanceof XSSFCell)) {
            return null;
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            CellType cached = cell.getCachedFormulaResultType();
            if (cached != CellType.NUMERIC) {
                return null;
            }
        } else if (type != CellType.NUMERIC) {
            return null;
        }
        try {
            if (DateUtil.isCellDateFormatted(cell)) {
                return null;
            }
        } catch (RuntimeException ex) {
            return null;
        }
        org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCell ct = ((XSSFCell) cell).getCTCell();
        if (ct != null && ct.isSetV()) {
            BigDecimal fromV = parseDecimalQtyText(ct.getV());
            if (fromV != null) {
                return fromV;
            }
        }
        try {
            return BigDecimal.valueOf(cell.getNumericCellValue());
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static boolean isBlankQtyDisplay(String shown) {
        if (shown == null) {
            return true;
        }
        String t = shown.trim();
        return t.isEmpty() || "-".equals(t);
    }

    private static boolean xssfFormulaStringResultEmpty(Cell cell) {
        if (!(cell instanceof XSSFCell) || cell.getCellType() != CellType.FORMULA) {
            return false;
        }
        org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCell ct =
                ((XSSFCell) cell).getCTCell();
        if (ct == null || !ct.isSetT()) {
            return false;
        }
        if (ct.getT() != STCellType.STR) {
            return false;
        }
        String v = ct.isSetV() ? ct.getV() : "";
        return v == null || v.isEmpty();
    }

    /** 导出读公式格：优先文件内 &lt;v&gt;，再显示（不重算整链）。 */
    public static BigDecimal decimalQtyFromFormulaCache(Cell cell) {
        if (cell == null || cell.getCellType() != CellType.FORMULA) {
            return null;
        }
        BigDecimal fromFileV = formulaCachedVFromFile(cell);
        if (fromFileV != null) {
            return fromFileV;
        }
        BigDecimal fromDisplay = parseDecimalQtyText(displayCellText(cell));
        if (fromDisplay != null) {
            return fromDisplay;
        }
        if (cell.getCachedFormulaResultType() == CellType.STRING) {
            return parseDecimalQtyText(cell.getStringCellValue());
        }
        return null;
    }

    private static BigDecimal decimalQtyFromPlainCell(Cell cell) {
        BigDecimal fromDisplay = parseDecimalQtyText(displayCellText(cell));
        if (fromDisplay != null) {
            return fromDisplay;
        }
        CellType type = resultType(cell);
        if (type == CellType.NUMERIC && !DateUtil.isCellDateFormatted(cell)) {
            return BigDecimal.valueOf(cell.getNumericCellValue());
        }
        return parseDecimalQtyText(rawString(cell));
    }

    private static BigDecimal formulaCachedVFromFile(Cell cell) {
        if (!(cell instanceof XSSFCell)) {
            return null;
        }
        XSSFCell x = (XSSFCell) cell;
        if (!x.getCTCell().isSetV()) {
            return null;
        }
        String v = x.getCTCell().getV();
        if (v == null || v.isEmpty()) {
            return null;
        }
        return parseDecimalQtyText(v);
    }

    private static BigDecimal parseDecimalQtyText(String text) {
        if (text == null) {
            return null;
        }
        String normalized = text.replace(",", "").trim();
        if (normalized.isEmpty() || "-".equals(normalized)) {
            return null;
        }
        try {
            return new BigDecimal(normalized);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static String headerText(Cell cell) {
        if (cell == null) {
            return "";
        }
        return normalizeHeader(rawString(cell));
    }

    public static String normalizeHeader(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replace('\u00A0', ' ')
                .replace('～', '~')
                .replace('－', '-')
                .replace('—', '-')
                .replace('（', '(')
                .replace('）', ')')
                .replace('：', ':')
                .trim()
                .replaceAll("\\s+", "");
    }

    public static boolean isRowEmpty(Row row, int lastCol) {
        if (row == null) {
            return true;
        }
        int max = Math.min(lastCol, Math.max(row.getLastCellNum() - 1, 0));
        for (int i = 0; i <= max; i++) {
            Cell cell = row.getCell(i);
            if (cell != null && cell.getCellType() != CellType.BLANK) {
                return false;
            }
        }
        return true;
    }

    public static Object read(Cell cell, ColumnType type) {
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return null;
        }
        switch (type) {
            case DATE:
                return toDate(cell);
            case DECIMAL:
                return toDecimal(cell);
            case INT:
                return toInt(cell);
            case STRING:
            default:
                return toString(cell);
        }
    }

    private static CellType resultType(Cell cell) {
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        return type;
    }

    private static String rawString(Cell cell) {
        CellType type = resultType(cell);
        if (type == CellType.STRING) {
            String s = cell.getRichStringCellValue() == null ? null : cell.getRichStringCellValue().getString();
            return s == null ? "" : s.trim();
        }
        if (type == CellType.NUMERIC) {
            if (DateUtil.isCellDateFormatted(cell)) {
                return FORMATTER.formatCellValue(cell).trim();
            }
            return exactNumberText(cell.getNumericCellValue());
        }
        if (type == CellType.BOOLEAN) {
            return Boolean.toString(cell.getBooleanCellValue());
        }
        return FORMATTER.formatCellValue(cell).trim();
    }

    public static Object fromText(String text, ColumnType type) {
        if (text == null) {
            return null;
        }
        String value = text.trim();
        if (value.isEmpty()) {
            return null;
        }
        switch (type) {
            case DATE:
                return parseDateText(value);
            case DECIMAL:
                return parseDecimalText(value);
            case INT:
                BigDecimal n = parseDecimalText(value);
                return n == null ? null : n.intValue();
            case STRING:
            default:
                return value;
        }
    }

    private static BigDecimal parseDecimalText(String text) {
        String normalized = text.replace(",", "").replace("%", "").trim();
        if (normalized.isEmpty() || "-".equals(normalized)) {
            return null;
        }
        try {
            return new BigDecimal(normalized);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Date parseDateText(String text) {
        String value = text.trim();
        int cut = value.indexOf(' ');
        if (cut < 0) {
            cut = value.indexOf('T');
        }
        if (cut > 0) {
            value = value.substring(0, cut);
        }
        for (DateTimeFormatter parser : DATE_PARSERS) {
            try {
                return Date.valueOf(LocalDate.parse(value, parser));
            } catch (DateTimeParseException ignored) {
                // next
            }
        }
        try {
            double serial = Double.parseDouble(text.trim());
            // Excel serial; 9999-12-31 ≈ 2958465（未结案工单结案时间）
            if (serial > 1 && serial < 3000000) {
                java.util.Date d = DateUtil.getJavaDate(serial);
                return d == null ? null : new Date(d.getTime());
            }
        } catch (NumberFormatException ignored) {
            // not a serial
        }
        return null;
    }

    private static String toString(Cell cell) {
        String text = rawString(cell);
        return text.isEmpty() ? null : text;
    }

    private static BigDecimal toDecimal(Cell cell) {
        CellType type = resultType(cell);
        if (type == CellType.NUMERIC && !DateUtil.isCellDateFormatted(cell)) {
            return BigDecimal.valueOf(cell.getNumericCellValue());
        }
        String text = rawString(cell).replace(",", "").replace("%", "");
        if (text.isEmpty() || "-".equals(text)) {
            return null;
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer toInt(Cell cell) {
        BigDecimal n = toDecimal(cell);
        return n == null ? null : n.intValue();
    }

    private static Date toDate(Cell cell) {
        CellType type = resultType(cell);
        if (type == CellType.NUMERIC) {
            try {
                java.util.Date d = DateUtil.getJavaDate(cell.getNumericCellValue());
                return d == null ? null : new Date(d.getTime());
            } catch (Exception ignored) {
                // fall through
            }
        }
        String text = rawString(cell);
        if (text.isEmpty()) {
            return null;
        }
        return parseDateText(text);
    }

    /** PR 料号常带版本后缀，如 100-0875#A；匹配前去掉 # 及之后部分。 */
    public static String stripRevisionSuffix(String raw) {
        if (raw == null) {
            return "";
        }
        int idx = raw.indexOf('#');
        return idx >= 0 ? raw.substring(0, idx) : raw;
    }

    public static String normalizePartNo(String raw) {
        if (raw == null) {
            return "";
        }
        String text = stripRevisionSuffix(raw).trim().replace('\u00A0', ' ').replace(" ", "");
        if (text.isEmpty()) {
            return "";
        }
        if (text.matches("(?i)[-+]?\\d+(\\.\\d+)?e[-+]?\\d+")) {
            try {
                text = new BigDecimal(text).stripTrailingZeros().toPlainString();
            } catch (NumberFormatException ignored) {
                return text;
            }
        }
        int dot = text.indexOf('.');
        if (dot > 0 && text.substring(dot + 1).matches("0+")) {
            text = text.substring(0, dot);
        }
        return text;
    }

    /** 去空格/科学计数，但保留 #A/#B 等后缀（MainMtrCode 完整匹配用）。 */
    public static String normalizePartNoKeepRevision(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.trim().replace('\u00A0', ' ').replace(" ", "");
        if (text.isEmpty()) {
            return "";
        }
        if (text.matches("(?i)[-+]?\\d+(\\.\\d+)?e[-+]?\\d+")) {
            try {
                text = new BigDecimal(text).stripTrailingZeros().toPlainString();
            } catch (NumberFormatException ignored) {
                return text;
            }
        }
        int hash = text.indexOf('#');
        String head = hash >= 0 ? text.substring(0, hash) : text;
        String tail = hash >= 0 ? text.substring(hash) : "";
        int dot = head.indexOf('.');
        if (dot > 0 && head.substring(dot + 1).matches("0+")) {
            head = head.substring(0, dot);
        }
        return head + tail;
    }

    public static String partMatchKey(String raw) {
        String text = normalizePartNo(raw);
        if (text.isEmpty()) {
            return "";
        }
        int i = 0;
        while (i < text.length() - 1 && text.charAt(i) == '0') {
            i++;
        }
        return text.substring(i).toUpperCase(Locale.ROOT);
    }

    /** MainMtrCode 完整键：不去 #，仅规整空格/大小写。 */
    public static String partMatchKeyKeepRevision(String raw) {
        String text = normalizePartNoKeepRevision(raw);
        if (text.isEmpty()) {
            return "";
        }
        int hash = text.indexOf('#');
        String head = hash >= 0 ? text.substring(0, hash) : text;
        String tail = hash >= 0 ? text.substring(hash) : "";
        int i = 0;
        while (i < head.length() - 1 && head.charAt(i) == '0') {
            i++;
        }
        return (head.substring(i) + tail).toUpperCase(Locale.ROOT);
    }
}
