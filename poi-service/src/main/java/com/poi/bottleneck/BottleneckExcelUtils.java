package com.poi.bottleneck;

import com.poi.bottleneck.integrate.BottleneckIntegrateContext;
import com.poi.bottleneck.integrate.BottleneckOutputColumnMap;
import com.poi.bottleneck.integrate.BottleneckSheetResolver;

import org.apache.poi.ss.usermodel.ClientAnchor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Comment;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.Drawing;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ooxml.POIXMLDocumentPart;
import org.apache.poi.xssf.model.CalculationChain;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCell;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCellFormula;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellFormulaType;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellType;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Excel 工具：列字母、单元格读写、版式内嵌坐标。
 */
public final class BottleneckExcelUtils {

    private static final Pattern CELL_REF_PATTERN = Pattern.compile(
            "(\\$?)([A-Z]{1,3})(\\$?)(\\d+)", Pattern.CASE_INSENSITIVE);

    /**
     * Excel 在 xlsx 内对新函数用 {@code _xlfn.} 存储；未加此前缀时 365 打开会强行插入 {@code @} 导致不算值。
     */
    private static final Pattern XLFN_FUNC_PATTERN = Pattern.compile(
            "(?i)(?<![A-Za-z0-9_.])(LET|XLOOKUP|XMATCH|IFS|SWITCH|EOMONTH)(?=\\()");

    /** Excel 365 隐式交集符：宏从不写入，POI/Excel 打开后可能插入，须统一剥掉 */
    private static final Pattern AT_BEFORE_FUNC_CALL = Pattern.compile(
            "@(?=[A-Za-z_][A-Za-z0-9_.]*\\()");
    /** 天数行 VBA UDF 前误带的 {@code @}（365/WPS 打开后插入，会导致 #NAME?） */
    private static final Pattern AT_BEFORE_BOTTLENECK_UDF = Pattern.compile(
            "@(?=Bottleneck[A-Za-z]+\\()", Pattern.CASE_INSENSITIVE);
    /** 数组参数里 {@code (@$S$1)} → {@code ($S$1)} */
    private static final Pattern AT_BEFORE_DOLLAR_REF = Pattern.compile("@(?=\\$)");

    /** 公式开头的 {@code @LET} / {@code @_xlfn.LET} 等隐式交集符（复制版式或 Excel 回读可能带入） */
    private static final Pattern AT_BEFORE_FUNC = Pattern.compile(
            "@(?=(?:_xlfn\\.)?(?:LET|XLOOKUP|XMATCH|IFS|SWITCH|EOMONTH)\\()",
            Pattern.CASE_INSENSITIVE);

    /** 行首 {@code = @LET(...)}：Excel 显示/修复时常带入，落盘须去掉 */
    private static final Pattern LEADING_AT_BEFORE_FUNC = Pattern.compile(
            "^\\s*@+(?=\\s*(?:_xlfn\\.)?(?:LET|XLOOKUP|XMATCH|IFS)\\()",
            Pattern.CASE_INSENSITIVE);

    /** LET 体内 {@code @cPn} → {@code cPn}（我们生成时不写 @，仅清理 Excel 带入的） */
    private static final Pattern AT_LET_VAR = Pattern.compile("@([a-z][a-zA-Z0-9_]*)");

    /** 跨簿克隆样式 / 数字格式改写时复用 CellStyle，避免集成大量料号块撑爆 64000 上限 */
    private static final ThreadLocal<Map<StyleCloneKey, CellStyle>> CLONED_STYLE_CACHE =
            ThreadLocal.withInitial(HashMap::new);
    private static final ThreadLocal<Map<DataFormatStyleKey, CellStyle>> DATA_FORMAT_STYLE_CACHE =
            ThreadLocal.withInitial(HashMap::new);

    private static final class StyleCloneKey {
        private final int destWbId;
        private final int srcWbId;
        private final short srcStyleIndex;

        private StyleCloneKey(int destWbId, int srcWbId, short srcStyleIndex) {
            this.destWbId = destWbId;
            this.srcWbId = srcWbId;
            this.srcStyleIndex = srcStyleIndex;
        }

        static StyleCloneKey of(Workbook destWb, Workbook srcWb, CellStyle srcStyle) {
            short idx = srcStyle == null ? (short) -1 : srcStyle.getIndex();
            return new StyleCloneKey(System.identityHashCode(destWb), System.identityHashCode(srcWb), idx);
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof StyleCloneKey)) {
                return false;
            }
            StyleCloneKey that = (StyleCloneKey) o;
            return destWbId == that.destWbId && srcWbId == that.srcWbId && srcStyleIndex == that.srcStyleIndex;
        }

        @Override
        public int hashCode() {
            int h = destWbId;
            h = 31 * h + srcWbId;
            h = 31 * h + srcStyleIndex;
            return h;
        }
    }

    private static final class DataFormatStyleKey {
        private final int wbId;
        private final short baseStyleIndex;
        private final String pattern;

        private DataFormatStyleKey(int wbId, short baseStyleIndex, String pattern) {
            this.wbId = wbId;
            this.baseStyleIndex = baseStyleIndex;
            this.pattern = pattern;
        }

        static DataFormatStyleKey of(Workbook wb, CellStyle base, String pattern) {
            return new DataFormatStyleKey(System.identityHashCode(wb),
                    base == null ? (short) -1 : base.getIndex(), pattern);
        }

        @Override
        public boolean equals(Object o) {
            if (!(o instanceof DataFormatStyleKey)) {
                return false;
            }
            DataFormatStyleKey that = (DataFormatStyleKey) o;
            return wbId == that.wbId && baseStyleIndex == that.baseStyleIndex
                    && pattern.equals(that.pattern);
        }

        @Override
        public int hashCode() {
            int h = wbId;
            h = 31 * h + baseStyleIndex;
            h = 31 * h + pattern.hashCode();
            return h;
        }
    }

    /** 集成线程结束时调用，避免 ThreadLocal 样式缓存跨请求累积 */
    public static void clearStyleCaches() {
        CLONED_STYLE_CACHE.remove();
        DATA_FORMAT_STYLE_CACHE.remove();
    }

    /** 显式移除与指定 Workbook 绑定的静态样式缓存，避免跨请求保留整份工作簿。 */
    public static void clearWorkbookStyleCaches(Workbook wb) {
        if (wb == null) {
            return;
        }
        synchronized (SPLIT_WEEK_HDR_STYLES) {
            SPLIT_WEEK_HDR_STYLES.remove(wb);
        }
    }

    private BottleneckExcelUtils() {
    }

    /**
     * 写入 xlsx 前的公式规范化：
     * 去 {@code @}（宏从不写 @；365 打开 POI 文件可能插入，会导致 AGGREGATE/UDF 失效）→
     * 补 {@code _xlfn.} → LET 变量补 {@code _xlpm.} → 保留换行（对齐 VBA {@code vbLf}，公式栏可读）。
     * <p>机种产销等模块写 LET 时也须走此方法，否则中文变量名会被当成「定义名称」报
     * {@code Specified named range '说明' does not exist}。</p>
     */
    public static String prepareFormulaForXlsxStorage(String formula) {
        if (formula == null || formula.isEmpty()) {
            return formula;
        }
        String f = formula.replace("\r\n", "\n").replace("\r", "\n");
        f = LEADING_AT_BEFORE_FUNC.matcher(f).replaceFirst("");
        f = AT_BEFORE_BOTTLENECK_UDF.matcher(f).replaceAll("");
        f = AT_BEFORE_DOLLAR_REF.matcher(f).replaceAll("");
        f = AT_BEFORE_FUNC_CALL.matcher(f).replaceAll("");
        f = AT_BEFORE_FUNC.matcher(f).replaceAll("");
        f = AT_LET_VAR.matcher(f).replaceAll("$1");
        f = f.replace("_xlfn._xlfn.", "_xlfn.");
        f = XLFN_FUNC_PATTERN.matcher(f).replaceAll(
                mr -> "_xlfn." + mr.group(1).toUpperCase(Locale.ROOT));
        f = transformLetXlpmInFormula(f);
        f = f.replace("_xlpm._xlpm.", "_xlpm.");
        f = f.replace("_xlfn._xlfn.", "_xlfn.");
        return f;
    }

    /**
     * 落盘前遍历工作簿全部公式单元格，剥 {@code @} 并直写 OOXML {@code <f>}（对齐宏：从不带 @）。
     *
     * @return 被改写的公式单元格数
     */
    public static int sanitizeAllWorkbookFormulas(Workbook wb) {
        return sanitizeAndStripFormulaCells(wb)[0];
    }

    /**
     * 落盘前单次遍历：清洗公式 + 剥离 {@code <v>} 缓存（避免两趟全表扫描）。
     *
     * @return {@code [sanitizedFormulaCount, strippedCacheCount]}
     */
    public static int[] sanitizeAndStripFormulaCells(Workbook wb) {
        if (wb == null) {
            return new int[]{0, 0};
        }
        int sanitized = 0;
        int stripped = 0;
        for (int si = 0; si < wb.getNumberOfSheets(); si++) {
            Sheet sh = wb.getSheetAt(si);
            if (sh == null) {
                continue;
            }
            for (int r = 0; r <= sh.getLastRowNum(); r++) {
                Row row = sh.getRow(r);
                if (row == null) {
                    continue;
                }
                short lastC = row.getLastCellNum();
                for (int c = 0; c < lastC; c++) {
                    Cell cell = row.getCell(c);
                    if (!(cell instanceof XSSFCell) || !isFormulaCell(cell)) {
                        continue;
                    }
                    XSSFCell xcell = (XSSFCell) cell;
                    String raw = cellFormulaText(cell);
                    if (!raw.isEmpty()) {
                        String clean = prepareFormulaForXlsxStorage(raw);
                        if (!clean.equals(raw)) {
                            if (isXssfArrayFormula(xcell)) {
                                writeXssfArrayFormulaRaw(xcell, clean, r, c);
                            } else {
                                writeXssfFormulaRaw(xcell, clean);
                            }
                            sanitized++;
                        }
                    }
                    CTCell ct = xcell.getCTCell();
                    if (ct.isSetV()) {
                        ct.unsetV();
                        stripped++;
                    }
                    if (ct.isSetT() && ct.getT() == STCellType.STR) {
                        ct.unsetT();
                    }
                }
            }
        }
        return new int[]{sanitized, stripped};
    }

    /**
     * POI {@code wb.write()} 之后对 zip 内 worksheet.xml 的 {@code <f>} 再剥 {@code @}（兜底）。
     * 若无需修改则直接返回原字节，避免整包解压再压缩。
     */
    public static byte[] sanitizeOoxmlZipFormulas(byte[] zipBytes) {
        if (zipBytes == null || zipBytes.length < 4) {
            return zipBytes;
        }
        try {
            Map<String, byte[]> entries = new LinkedHashMap<>();
            boolean anyChanged = false;
            try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
                ZipEntry e;
                while ((e = zis.getNextEntry()) != null) {
                    String name = e.getName();
                    byte[] data = zis.readAllBytes();
                    if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")) {
                        byte[] cleaned = sanitizeWorksheetXmlFormulas(data);
                        if (cleaned != data) {
                            anyChanged = true;
                            data = cleaned;
                        }
                    }
                    entries.put(name, data);
                }
            }
            if (!anyChanged) {
                return zipBytes;
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream(zipBytes.length);
            try (ZipOutputStream zos = new ZipOutputStream(bos)) {
                zos.setLevel(Deflater.BEST_SPEED);
                for (Map.Entry<String, byte[]> en : entries.entrySet()) {
                    zos.putNextEntry(new ZipEntry(en.getKey()));
                    zos.write(en.getValue());
                    zos.closeEntry();
                }
            }
            return bos.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("sanitizeOoxmlZipFormulas failed", e);
        }
    }

    static byte[] sanitizeWorksheetXmlFormulas(byte[] xml) {
        String s = new String(xml, StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder(s.length());
        int i = 0;
        boolean changed = false;
        while (i < s.length()) {
            int fStart = s.indexOf("<f", i);
            if (fStart < 0) {
                out.append(s.substring(i));
                break;
            }
            out.append(s, i, fStart);
            int gt = s.indexOf('>', fStart);
            if (gt < 0) {
                out.append(s.substring(fStart));
                break;
            }
            int fEnd = s.indexOf("</f>", gt + 1);
            if (fEnd < 0) {
                out.append(s.substring(fStart));
                break;
            }
            String prefix = s.substring(fStart, gt + 1);
            String body = s.substring(gt + 1, fEnd);
            if (body.indexOf('@') >= 0) {
                out.append(prefix).append(prepareFormulaForXlsxStorage(body)).append("</f>");
                changed = true;
            } else {
                out.append(s, fStart, fEnd + 4);
            }
            i = fEnd + 4;
        }
        if (!changed) {
            return xml;
        }
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Excel 365 存储 LET 时变量名须带 {@code _xlpm.}，否则修复对话框会删除整表公式。
     * 例：{@code _xlfn.LET(_xlpm.h,'S'!$1:$1,_xlfn.XMATCH("x",_xlpm.h),...)}
     */
    static String transformLetXlpmInFormula(String formula) {
        if (formula == null || !formula.toUpperCase(Locale.ROOT).contains("LET(")) {
            return formula;
        }
        StringBuilder out = new StringBuilder();
        int pos = 0;
        while (pos < formula.length()) {
            int letIdx = indexOfLetCall(formula, pos);
            if (letIdx < 0) {
                out.append(formula.substring(pos));
                break;
            }
            boolean xlfn = letIdx >= 6 && formula.regionMatches(true, letIdx - 6, "_xlfn.", 0, 6);
            int emitFrom = xlfn ? letIdx - 6 : letIdx;
            out.append(formula, pos, emitFrom);
            int paren = formula.indexOf('(', letIdx);
            if (paren < 0) {
                out.append(formula.substring(emitFrom));
                break;
            }
            int close = findMatchingParen(formula, paren);
            if (close < 0) {
                out.append(formula.substring(emitFrom));
                break;
            }
            String inner = transformLetInside(formula.substring(paren + 1, close));
            List<String> innerArgs = splitTopLevelComma(inner);
            if (innerArgs.size() == 1 && !innerArgs.get(0).isEmpty()) {
                out.append(innerArgs.get(0));
                pos = close + 1;
                continue;
            }
            if (xlfn) {
                out.append("_xlfn.");
            }
            out.append("LET(").append(inner).append(")");
            pos = close + 1;
        }
        return out.toString();
    }

    private static int indexOfLetCall(String s, int from) {
        for (int i = from; i < s.length() - 3; i++) {
            if (i >= 6 && s.regionMatches(true, i - 6, "_xlfn.", 0, 6)
                    && s.regionMatches(true, i, "LET", 0, 3)
                    && i + 3 < s.length() && s.charAt(i + 3) == '(') {
                return i;
            }
            if (!s.regionMatches(true, i, "LET", 0, 3)) {
                continue;
            }
            if (i > 0) {
                char prev = s.charAt(i - 1);
                if (Character.isLetterOrDigit(prev) || prev == '_' || prev == '.') {
                    continue;
                }
            }
            if (i + 3 < s.length() && s.charAt(i + 3) == '(') {
                return i;
            }
        }
        return -1;
    }

    private static int findMatchingParen(String s, int openIdx) {
        int depth = 0;
        boolean inStr = false;
        for (int i = openIdx; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '"') {
                if (inStr && i + 1 < s.length() && s.charAt(i + 1) == '"') {
                    i++;
                    continue;
                }
                inStr = !inStr;
                continue;
            }
            if (inStr) {
                continue;
            }
            if (ch == '(') {
                depth++;
            } else if (ch == ')') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static String transformLetInside(String inside) {
        List<String> args = splitTopLevelComma(inside);
        if (args.size() < 3) {
            return inside;
        }
        List<String> names = new ArrayList<>();
        for (int i = 0; i < args.size() - 1; i += 2) {
            String n = args.get(i).trim();
            if (n.regionMatches(true, 0, "_xlpm.", 0, 6)) {
                n = n.substring(6);
            }
            names.add(n);
            args.set(i, "_xlpm." + n);
        }
        for (int i = 1; i < args.size(); i++) {
            if (i % 2 == 1 || i == args.size() - 1) {
                String part = transformLetXlpmInFormula(args.get(i));
                args.set(i, prefixXlpmVarRefs(part, names));
            }
        }
        String sep = inside.indexOf('\n') >= 0 ? ",\n" : ",";
        return String.join(sep, args);
    }

    private static List<String> splitTopLevelComma(String s) {
        List<String> parts = new ArrayList<>();
        int depth = 0;
        boolean inStr = false;
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '"') {
                if (inStr && i + 1 < s.length() && s.charAt(i + 1) == '"') {
                    cur.append("\"\"");
                    i++;
                    continue;
                }
                inStr = !inStr;
                cur.append(ch);
                continue;
            }
            if (!inStr) {
                if (ch == '(') {
                    depth++;
                } else if (ch == ')') {
                    depth--;
                } else if (ch == ',' && depth == 0) {
                    parts.add(cur.toString().trim());
                    cur.setLength(0);
                    continue;
                }
            }
            cur.append(ch);
        }
        if (cur.length() > 0) {
            parts.add(cur.toString().trim());
        }
        return parts;
    }

    /**
     * 把 LET 结果/右值里的局部变量引用补成 {@code _xlpm.名}。
     * <ul>
     *   <li>跳过 {@code "..."} 字符串（注释里的「剩余销」不能被改）</li>
     *   <li>按名称长度降序匹配，且用 Unicode 字母边界，避免「销」误伤「剩余销」</li>
     * </ul>
     */
    private static String prefixXlpmVarRefs(String expr, List<String> names) {
        if (expr == null || expr.isEmpty() || names.isEmpty()) {
            return expr;
        }
        List<String> sorted = new ArrayList<String>(names);
        sorted.sort(Comparator.comparingInt(String::length).reversed());
        StringBuilder out = new StringBuilder(expr.length() + 16);
        int i = 0;
        while (i < expr.length()) {
            char ch = expr.charAt(i);
            if (ch == '"') {
                out.append('"');
                i++;
                while (i < expr.length()) {
                    char c2 = expr.charAt(i);
                    out.append(c2);
                    i++;
                    if (c2 == '"') {
                        if (i < expr.length() && expr.charAt(i) == '"') {
                            out.append('"');
                            i++;
                            continue;
                        }
                        break;
                    }
                }
                continue;
            }
            // 跳过 'Sheet名'!…，避免 LET 变量「良率」误伤「'良率+生产周期'!」
            if (ch == '\'') {
                out.append('\'');
                i++;
                while (i < expr.length()) {
                    char c2 = expr.charAt(i);
                    out.append(c2);
                    i++;
                    if (c2 == '\'') {
                        if (i < expr.length() && expr.charAt(i) == '\'') {
                            out.append('\'');
                            i++;
                            continue;
                        }
                        break;
                    }
                }
                continue;
            }
            boolean matched = false;
            for (String n : sorted) {
                if (n == null || n.isEmpty() || i + n.length() > expr.length()) {
                    continue;
                }
                if (!expr.regionMatches(i, n, 0, n.length())) {
                    continue;
                }
                if (!isLetIdentBoundaryBefore(expr, i) || !isLetIdentBoundaryAfter(expr, i + n.length())) {
                    continue;
                }
                if (i >= 6 && expr.regionMatches(true, i - 6, "_xlpm.", 0, 6)) {
                    out.append(n);
                } else {
                    out.append("_xlpm.").append(n);
                }
                i += n.length();
                matched = true;
                break;
            }
            if (!matched) {
                out.append(ch);
                i++;
            }
        }
        return out.toString().replace("_xlpm._xlpm.", "_xlpm.");
    }

    /** LET 标识边界：字母/数字/下划线/点（含中文）都算标识字符。 */
    private static boolean isLetIdentChar(char c) {
        return Character.isLetterOrDigit(c) || c == '_' || c == '.';
    }

    private static boolean isLetIdentBoundaryBefore(String s, int idx) {
        return idx <= 0 || !isLetIdentChar(s.charAt(idx - 1));
    }

    private static boolean isLetIdentBoundaryAfter(String s, int idx) {
        return idx >= s.length() || !isLetIdentChar(s.charAt(idx));
    }

    /** @deprecated 使用 {@link #prepareFormulaForXlsxStorage} */
    static String normalizeFormulaForXlsxStorage(String formula) {
        return prepareFormulaForXlsxStorage(formula);
    }

    /** 统计指定行上的公式格数量（0-based 行号） */
    public static int countFormulaCellsOnRow(Sheet sheet, int row0) {
        if (sheet == null || row0 < 0) {
            return 0;
        }
        Row row = sheet.getRow(row0);
        if (row == null) {
            return 0;
        }
        int n = 0;
        for (int c = 0; c < row.getLastCellNum(); c++) {
            if (isFormulaCell(row.getCell(c))) {
                n++;
            }
        }
        return n;
    }

    /** 统计 Sheet 上含公式的单元格数（用于集成后自检） */
    public static int countFormulaCells(Sheet sheet, int firstRow0) {
        if (sheet == null) {
            return 0;
        }
        int n = 0;
        int lastR = sheet.getLastRowNum();
        for (int r = Math.max(0, firstRow0); r <= lastR; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short lastC = row.getLastCellNum();
            for (int c = 0; c < lastC; c++) {
                if (isFormulaCell(row.getCell(c))) {
                    n++;
                }
            }
        }
        return n;
    }

    /** 统计含 LET / _xlfn.LET 的公式单元格数 */
    public static int countLetFormulaCells(Sheet sheet, int firstRow0) {
        if (sheet == null) {
            return 0;
        }
        int n = 0;
        int lastR = sheet.getLastRowNum();
        for (int r = Math.max(0, firstRow0); r <= lastR; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short lastC = row.getLastCellNum();
            for (int c = 0; c < lastC; c++) {
                String f = cellFormulaText(row.getCell(c));
                if (f != null && (f.contains("LET(") || f.contains("_xlfn.LET("))) {
                    n++;
                }
            }
        }
        return n;
    }

    /** 统计公式文本包含指定片段的单元格数 */
    public static int countFormulaCellsContaining(Sheet sheet, String fragment) {
        if (sheet == null || fragment == null || fragment.isEmpty()) {
            return 0;
        }
        int n = 0;
        int lastR = sheet.getLastRowNum();
        for (int r = 0; r <= lastR; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short lastC = row.getLastCellNum();
            for (int c = 0; c < lastC; c++) {
                String f = cellFormulaText(row.getCell(c));
                if (f != null && f.contains(fragment)) {
                    n++;
                }
            }
        }
        return n;
    }

    /** 统计公式文本中含 {@code @} 的单元格（落盘后不应出现） */
    public static int countFormulaCellsWithAt(Sheet sheet, int firstRow0) {
        if (sheet == null) {
            return 0;
        }
        int n = 0;
        int lastR = sheet.getLastRowNum();
        for (int r = Math.max(0, firstRow0); r <= lastR; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short lastC = row.getLastCellNum();
            for (int c = 0; c < lastC; c++) {
                String f = cellFormulaText(row.getCell(c));
                if (!f.isEmpty() && f.indexOf('@') >= 0) {
                    n++;
                }
            }
        }
        return n;
    }

    public static boolean isFormulaCell(Cell cell) {
        if (cell == null) {
            return false;
        }
        if (cell instanceof XSSFCell) {
            CTCell ct = ((XSSFCell) cell).getCTCell();
            if (ct != null && ct.isSetF()) {
                CTCellFormula f = ct.getF();
                // 共享/数组从属格：<f t="shared" si="0"/> 无公式文本，但仍是公式格
                if (f.isSetT() && (f.getT() == STCellFormulaType.SHARED
                        || f.getT() == STCellFormulaType.ARRAY
                        || f.getT() == STCellFormulaType.DATA_TABLE)) {
                    return true;
                }
                String v = f.getStringValue();
                if (v != null && !v.isEmpty()) {
                    return true;
                }
            }
            try {
                return cell.getCellType() == CellType.FORMULA;
            } catch (Exception ignored) {
                return false;
            }
        }
        return cell.getCellType() == CellType.FORMULA;
    }

    public static String cellFormulaText(Cell cell) {
        if (cell == null) {
            return "";
        }
        // 共享公式从属格：CT 内 f 文本为空，须用 POI 展开为本格相对公式（如主格 P2+1 → 本格 P3+1）
        try {
            if (cell.getCellType() == CellType.FORMULA) {
                String poi = cell.getCellFormula();
                if (poi != null && !poi.isEmpty()) {
                    return poi;
                }
            }
        } catch (Exception ignored) {
            // fall through to CT / raw
        }
        if (cell instanceof XSSFCell) {
            CTCell ct = ((XSSFCell) cell).getCTCell();
            if (ct != null && ct.isSetF()) {
                String v = ct.getF().getStringValue();
                return v == null ? "" : v;
            }
            return "";
        }
        try {
            return cell.getCellFormula();
        } catch (Exception e) {
            return "";
        }
    }

    /** 读取单元格批注文本。 */
    public static String cellCommentText(Cell cell) {
        if (cell == null) {
            return "";
        }
        Comment cm = cell.getCellComment();
        if (cm == null || cm.getString() == null) {
            return "";
        }
        String t = cm.getString().getString();
        return t == null ? "" : t.trim();
    }

    /** 写批注（与现有文本一致时不重复写）。 */
    public static void setCellComment(Sheet sheet, int rowIdx, int colIdx, String noteText) {
        if (sheet == null || rowIdx < 0 || colIdx < 0 || noteText == null || noteText.trim().isEmpty()) {
            return;
        }
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            row = sheet.createRow(rowIdx);
        }
        Cell cell = row.getCell(colIdx);
        if (cell == null) {
            cell = row.createCell(colIdx);
        }
        String note = noteText.trim();
        if (note.equals(cellCommentText(cell))) {
            return;
        }
        cell.removeCellComment();
        CreationHelper helper = sheet.getWorkbook().getCreationHelper();
        Drawing<?> drawing = sheet.createDrawingPatriarch();
        ClientAnchor anchor = helper.createClientAnchor();
        anchor.setCol1(colIdx);
        anchor.setCol2(colIdx + 4);
        anchor.setRow1(rowIdx);
        anchor.setRow2(rowIdx + 4);
        Comment comment = drawing.createCellComment(anchor);
        comment.setString(helper.createRichTextString(note));
        comment.setVisible(false);
        cell.setCellComment(comment);
    }

    public static String cellFormulaText(Sheet sheet, int rowIdx, int colIdx) {
        if (sheet == null || rowIdx < 0 || colIdx < 0) {
            return "";
        }
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            return "";
        }
        return cellFormulaText(row.getCell(colIdx));
    }

    public static int colLetterToNum(String letters) {
        if (letters == null || letters.isEmpty()) {
            return 1;
        }
        int n = 0;
        String up = letters.toUpperCase(Locale.ROOT);
        for (int i = 0; i < up.length(); i++) {
            n = n * 26 + (up.charAt(i) - 'A' + 1);
        }
        return Math.max(n, 1);
    }

    /**
     * 内嵌版式(BA列区)复制到输出表时平移 A1 公式引用（对齐 VBA ShiftFormulaColRefs + 行偏移）。
     */
    public static String shiftFormulaRefs(String formula, int colDelta, int rowDelta) {
        if (formula == null || formula.isEmpty()) {
            return formula;
        }
        boolean hasEq = formula.startsWith("=");
        String body = hasEq ? formula.substring(1) : formula;
        Matcher m = CELL_REF_PATTERN.matcher(body);
        StringBuilder sb = new StringBuilder();
        int last = 0;
        while (m.find()) {
            sb.append(body, last, m.start());
            String colAbs = m.group(1);
            String colLetters = m.group(2).toUpperCase(Locale.ROOT);
            String rowAbs = m.group(3);
            int rowNum = Integer.parseInt(m.group(4));
            int colNum = colLetterToNum(colLetters);
            if (colAbs.isEmpty() && colDelta != 0) {
                colNum = Math.max(1, Math.min(colNum + colDelta, BottleneckConstants.COL_OUTPUT_MAX));
            }
            if (rowAbs.isEmpty() && rowDelta != 0) {
                rowNum = Math.max(1, rowNum + rowDelta);
            }
            sb.append(colAbs).append(colLetter(colNum)).append(rowAbs).append(rowNum);
            last = m.end();
        }
        sb.append(body.substring(last));
        String shifted = sb.toString();
        return hasEq ? "=" + shifted : shifted;
    }

    /**
     * 拆月成周：生成第 {@code weekOffset} 周（0=首周）公式。
     * <ul>
     *   <li>相对列：一律 +weekOffset（缺口 {@code $S9:AF10} 的 AF）</li>
     *   <li>绝对列：仅当列号属于 {@code driftCols1Based} 时 +weekOffset
     *       （本表月列、投产/到料/RD 对应首周列）</li>
     * </ul>
     * 覆盖组头/主需求/其他机种/到料/投产缺口/订单缺口，避免四周抄同一条绝对公式。
     */
    public static String shiftFormulaRefsForWeekSplit(String formula, int weekOffset, int... driftCols1Based) {
        if (formula == null || formula.isEmpty() || weekOffset == 0) {
            return formula;
        }
        boolean[] drift = new boolean[BottleneckConstants.COL_OUTPUT_MAX + 1];
        if (driftCols1Based != null) {
            for (int c : driftCols1Based) {
                if (c > 0 && c < drift.length) {
                    drift[c] = true;
                }
            }
        }
        boolean hasEq = formula.startsWith("=");
        String body = hasEq ? formula.substring(1) : formula;
        Matcher m = CELL_REF_PATTERN.matcher(body);
        StringBuilder sb = new StringBuilder();
        int last = 0;
        while (m.find()) {
            sb.append(body, last, m.start());
            String colAbs = m.group(1);
            String colLetters = m.group(2).toUpperCase(Locale.ROOT);
            String rowAbs = m.group(3);
            int rowNum = Integer.parseInt(m.group(4));
            int colNum = colLetterToNum(colLetters);
            boolean absCol = !colAbs.isEmpty();
            boolean absRow = !rowAbs.isEmpty();
            boolean move;
            if (!absCol) {
                // 相对列：一律右移（缺口结束列 AF、S 等）
                move = weekOffset != 0;
            } else if (colNum > 0 && colNum < drift.length && drift[colNum]) {
                // 绝对列在漂移集合内：
                // 仅列绝对、行相对，且列为周区首列 → 视为累计起点 $S9，不漂移
                if (!absRow && colNum == BottleneckConstants.COL_WEEK_START) {
                    move = false;
                } else {
                    // $S$3 组头引用、$AF$3 主需求、源表 $R$2 等：漂移
                    move = weekOffset != 0;
                }
            } else {
                move = false;
            }
            if (move) {
                colNum = Math.max(1, Math.min(colNum + weekOffset, BottleneckConstants.COL_OUTPUT_MAX));
            }
            sb.append(colAbs).append(colLetter(colNum)).append(rowAbs).append(rowNum);
            last = m.end();
        }
        sb.append(body.substring(last));
        String shifted = sb.toString();
        return hasEq ? "=" + shifted : shifted;
    }

    /**
     * 从用户端内嵌版式区复制到输出 Sheet（逻辑行列号 1 起；目标行列亦为 Excel 1 起）。
     * {@code copyStyles=true} 时对齐 VBA {@code PasteSpecial xlPasteFormats}：单元格样式 + 行高 + 列宽 + 合并单元格。
     */
    public static void copyLayoutEmbedRange(Sheet layout, Sheet dest,
                                            int layoutRow1, int layoutCol1, int layoutRow2, int layoutCol2,
                                            int destRow1Excel, int destCol1Excel, Workbook wb,
                                            boolean copyValues, boolean copyStyles) {
        copyLayoutEmbedRange(layout, dest, layoutRow1, layoutCol1, layoutRow2, layoutCol2,
                destRow1Excel, destCol1Excel, wb, copyValues, copyStyles, true);
    }

    /**
     * @param copyFormulas false 时跳过源单元格公式（仅复制值/样式），避免内嵌版式 UDF 污染输出表
     */
    public static void copyLayoutEmbedRange(Sheet layout, Sheet dest,
                                            int layoutRow1, int layoutCol1, int layoutRow2, int layoutCol2,
                                            int destRow1Excel, int destCol1Excel, Workbook wb,
                                            boolean copyValues, boolean copyStyles, boolean copyFormulas) {
        int srcR1 = layoutRow(layoutRow1) - 1;
        int srcC1 = layoutCol(layoutCol1) - 1;
        int srcR2 = layoutRow(layoutRow2) - 1;
        int srcC2 = layoutCol(layoutCol2) - 1;
        int destR0 = destRow1Excel - 1;
        int destC0 = destCol1Excel - 1;
        int colDelta = destC0 - srcC1;
        int rowDelta = destR0 - srcR1;
        for (int r = srcR1; r <= srcR2; r++) {
            Row srcRow = layout.getRow(r);
            int dr = destR0 + (r - srcR1);
            Row destRow = dest.getRow(dr);
            if (destRow == null) {
                destRow = dest.createRow(dr);
            }
            if (srcRow == null) {
                continue;
            }
            // 版式行上常有「空单元格未建格」：用同行已有实心底纹格补齐，避免黄底断段
            Cell styleDonor = null;
            if (copyStyles) {
                for (int c = srcC1; c <= srcC2; c++) {
                    Cell sc = srcRow.getCell(c);
                    if (sc != null && sc.getCellStyle() != null
                            && sc.getCellStyle().getFillPattern() == FillPatternType.SOLID_FOREGROUND) {
                        styleDonor = sc;
                        break;
                    }
                }
            }
            for (int c = srcC1; c <= srcC2; c++) {
                int dc = destC0 + (c - srcC1);
                Cell srcCell = srcRow.getCell(c);
                Cell destCell = destRow.getCell(dc);
                if (destCell == null) {
                    destCell = destRow.createCell(dc);
                }
                if (srcCell == null) {
                    if (copyStyles && styleDonor != null) {
                        cloneCellStyleOnto(styleDonor, destCell);
                    }
                    continue;
                }
                if (copyValues) {
                    copyCellWithFormulaShift(srcCell, destCell, wb, colDelta, rowDelta, copyFormulas);
                } else if (copyStyles && srcCell.getCellStyle() != null) {
                    cloneCellStyleOnto(srcCell, destCell);
                }
            }
        }
        if (copyStyles) {
            copyLayoutEmbedDimensions(layout, dest, srcR1, srcC1, srcR2, srcC2, destR0, destC0);
            copyLayoutEmbedMergedRegions(layout, dest, srcR1, srcC1, srcR2, srcC2, destR0, destC0);
        }
    }

    /** 对齐宏 PasteSpecial：行高、列宽随版式一并带过去 */
    private static void copyLayoutEmbedDimensions(Sheet layout, Sheet dest,
                                                  int srcR1, int srcC1, int srcR2, int srcC2,
                                                  int destR0, int destC0) {
        for (int r = srcR1; r <= srcR2; r++) {
            Row srcRow = layout.getRow(r);
            if (srcRow == null || srcRow.getHeight() <= 0) {
                continue;
            }
            int dr = destR0 + (r - srcR1);
            Row destRow = dest.getRow(dr);
            if (destRow == null) {
                destRow = dest.createRow(dr);
            }
            destRow.setHeight(srcRow.getHeight());
        }
        for (int c = srcC1; c <= srcC2; c++) {
            int dc = destC0 + (c - srcC1);
            int w = layout.getColumnWidth(c);
            if (w > 0) {
                dest.setColumnWidth(dc, w);
            }
        }
    }

    private static void copyLayoutEmbedMergedRegions(Sheet layout, Sheet dest,
                                                     int srcR1, int srcC1, int srcR2, int srcC2,
                                                     int destR0, int destC0) {
        for (int i = 0; i < layout.getNumMergedRegions(); i++) {
            CellRangeAddress region = layout.getMergedRegion(i);
            if (region.getFirstRow() < srcR1 || region.getLastRow() > srcR2
                    || region.getFirstColumn() < srcC1 || region.getLastColumn() > srcC2) {
                continue;
            }
            int dr1 = destR0 + (region.getFirstRow() - srcR1);
            int dr2 = destR0 + (region.getLastRow() - srcR1);
            int dc1 = destC0 + (region.getFirstColumn() - srcC1);
            int dc2 = destC0 + (region.getLastColumn() - srcC1);
            CellRangeAddress shifted = new CellRangeAddress(dr1, dr2, dc1, dc2);
            if (!mergedRegionExists(dest, shifted)) {
                dest.addMergedRegion(shifted);
            }
        }
    }

    private static boolean mergedRegionExists(Sheet sheet, CellRangeAddress candidate) {
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress existing = sheet.getMergedRegion(i);
            if (existing.formatAsString().equals(candidate.formatAsString())) {
                return true;
            }
        }
        return false;
    }

    /** 拆除与指定矩形相交的合并区（先拆再写值，才能让块内每一行都有值）。 */
    public static void removeMergedRegionsOverlapping(Sheet sheet, int firstRow, int lastRow,
                                                       int firstCol, int lastCol) {
        if (sheet == null) {
            return;
        }
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            CellRangeAddress existing = sheet.getMergedRegion(i);
            if (existing.getFirstRow() <= lastRow && existing.getLastRow() >= firstRow
                    && existing.getFirstColumn() <= lastCol && existing.getLastColumn() >= firstCol) {
                sheet.removeMergedRegion(i);
            }
        }
    }

    public static void addMergedRegionIfAbsent(Sheet sheet, int firstRow, int lastRow,
                                               int firstCol, int lastCol) {
        if (sheet == null || lastRow < firstRow || lastCol < firstCol) {
            return;
        }
        CellRangeAddress region = new CellRangeAddress(firstRow, lastRow, firstCol, lastCol);
        if (!mergedRegionExists(sheet, region)) {
            sheet.addMergedRegion(region);
        }
    }

    private static void copyCellWithFormulaShift(Cell src, Cell dest, Workbook wb, int colDelta, int rowDelta) {
        copyCellWithFormulaShift(src, dest, wb, colDelta, rowDelta, true);
    }

    private static void copyCellWithFormulaShift(Cell src, Cell dest, Workbook wb, int colDelta, int rowDelta,
                                                  boolean copyFormulas) {
        if (src == null || dest == null) {
            return;
        }
        if (!copyFormulas && (src.getCellType() == CellType.FORMULA || isFormulaCell(src))) {
            return;
        }
        switch (src.getCellType()) {
            case STRING:
                dest.setCellValue(src.getStringCellValue());
                break;
            case NUMERIC:
                dest.setCellValue(src.getNumericCellValue());
                break;
            case BOOLEAN:
                dest.setCellValue(src.getBooleanCellValue());
                break;
            case FORMULA:
                String srcF = cellFormulaText(src);
                if (srcF.isEmpty()) {
                    try {
                        srcF = src.getCellFormula();
                    } catch (Exception ignored) {
                        srcF = "";
                    }
                }
                String shifted = shiftFormulaRefs(
                        srcF.startsWith("=") ? srcF : "=" + srcF, colDelta, rowDelta);
                if (shifted.startsWith("=")) {
                    shifted = shifted.substring(1);
                }
                if (dest instanceof XSSFCell) {
                    writeXssfFormulaRaw((XSSFCell) dest, shifted);
                } else {
                    dest.setCellFormula(prepareFormulaForXlsxStorage(shifted));
                }
                break;
            case BLANK:
                dest.setBlank();
                break;
            default:
                break;
        }
        cloneCellStyleOnto(src, dest);
    }

    private static void cloneCellStyleOnto(Cell src, Cell dest) {
        if (src == null || dest == null || src.getCellStyle() == null) {
            return;
        }
        String formulaBefore = isFormulaCell(dest) ? cellFormulaText(dest) : null;
        Workbook destWb = dest.getSheet().getWorkbook();
        Workbook srcWb = src.getSheet().getWorkbook();
        CellStyle srcStyle = src.getCellStyle();
        if (srcWb == destWb) {
            dest.setCellStyle(srcStyle);
        } else {
            StyleCloneKey key = StyleCloneKey.of(destWb, srcWb, srcStyle);
            Map<StyleCloneKey, CellStyle> cache = CLONED_STYLE_CACHE.get();
            CellStyle cached = cache.get(key);
            if (cached == null) {
                cached = destWb.createCellStyle();
                cached.cloneStyleFrom(srcStyle);
                cache.put(key, cached);
            }
            dest.setCellStyle(cached);
        }
        if (formulaBefore != null && !formulaBefore.isEmpty()
                && dest instanceof XSSFCell && !isFormulaCell(dest)) {
            writeXssfFormulaRaw((XSSFCell) dest, formulaBefore);
        }
    }

    public static void copyLayoutColumnWidths(Sheet layout, Sheet dest, int lastOutCol, int layoutColLead) {
        for (int c = 1; c <= lastOutCol; c++) {
            int physCol = layoutCol(layoutColLead + c - 1) - 1;
            int w = layout.getColumnWidth(physCol);
            if (w > 0) {
                dest.setColumnWidth(c - 1, w);
            }
        }
    }

    public static void copyLayoutHeaderRowHeights(Sheet layout, Sheet dest) {
        for (int r = 1; r <= BottleneckConstants.ROW_HDR; r++) {
            Row src = layout.getRow(layoutRow(r) - 1);
            if (src == null || src.getHeight() <= 0) {
                continue;
            }
            Row destRow = dest.getRow(r - 1);
            if (destRow == null) {
                destRow = dest.createRow(r - 1);
            }
            destRow.setHeight(src.getHeight());
        }
    }

    /** 输出表 A 列区 → 用户端 BA 内嵌区（快照版式），列偏移 +52 */
    public static void copySheetRangeToEmbed(Sheet srcSheet, Sheet embedSheet,
                                             int srcR1, int srcC1, int srcR2, int srcC2,
                                             int layoutRow1, int layoutCol1, Workbook wb) {
        int destR0 = layoutRow(layoutRow1) - 1;
        int destC0 = layoutCol(layoutCol1) - 1;
        int colDelta = destC0 - srcC1;
        int rowDelta = destR0 - srcR1;
        for (int r = srcR1; r <= srcR2; r++) {
            Row srcRow = srcSheet.getRow(r);
            int dr = destR0 + (r - srcR1);
            Row destRow = embedSheet.getRow(dr);
            if (destRow == null) {
                destRow = embedSheet.createRow(dr);
            }
            if (srcRow == null) {
                continue;
            }
            for (int c = srcC1; c <= srcC2; c++) {
                int dc = destC0 + (c - srcC1);
                Cell srcCell = srcRow.getCell(c);
                Cell destCell = destRow.getCell(dc);
                if (destCell == null) {
                    destCell = destRow.createCell(dc);
                }
                if (srcCell != null) {
                    copyCellWithFormulaShift(srcCell, destCell, wb, colDelta, rowDelta);
                }
            }
        }
    }

    public static String firstMaterialPnLine(String pn) {
        if (pn == null || pn.isEmpty()) {
            return "";
        }
        int idx = pn.indexOf('\n');
        if (idx >= 0) {
            return pn.substring(0, idx).trim();
        }
        return pn.trim();
    }

    public static int layoutRow(int layoutRow) {
        return BottleneckConstants.LAYOUT_EMBED_ROW + layoutRow - 1;
    }

    public static int layoutCol(int layoutCol) {
        return BottleneckConstants.LAYOUT_EMBED_COL + layoutCol - 1;
    }

    public static String colLetter(int colNum) {
        if (colNum < 1) {
            return "A";
        }
        StringBuilder sb = new StringBuilder();
        int n = colNum;
        while (n > 0) {
            sb.insert(0, (char) ('A' + ((n - 1) % 26)));
            n = (n - 1) / 26;
        }
        return sb.toString();
    }

    public static String colAddr(int col, int row) {
        return "$" + colLetter(col) + row;
    }

    /** 相对引用，如 {@code R4}（无 $）。 */
    public static String colAddrRel(int col, int row) {
        return colLetter(col) + row;
    }

    public static String colAddrRowAbs(int col, int row) {
        return "$" + colLetter(col) + "$" + row;
    }

    public static String rangeAddrColRowAbs(String col1, int row1, String col2, int row2) {
        return "$" + col1 + "$" + row1 + ":$" + col2 + "$" + row2;
    }

    public static String rangeAddrRel(String col1, int row1, String col2, int row2) {
        return col1 + row1 + ":" + col2 + row2;
    }

    public static String normalizeText(String s) {
        if (s == null) {
            return "";
        }
        return s.replace('\u00A0', ' ').trim();
    }

    public static String normHdr(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("\n", "").replace('`', '\'').trim();
    }

    /**
     * 对齐 VBA {@code FormulaColHeaderLit}：{@code Trim$(CStr(Value2))}，供 XMATCH 字面量。
     */
    public static String headerCellRawValue(Sheet sheet, int hdrRow1, int col1) {
        if (sheet == null || hdrRow1 < 1 || col1 < 1) {
            return "";
        }
        Row row = sheet.getRow(hdrRow1 - 1);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col1 - 1);
        if (cell == null) {
            return "";
        }
        if (cell.getCellType() == CellType.STRING) {
            return normalizeText(cell.getStringCellValue());
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            double d = cell.getNumericCellValue();
            if (d == Math.floor(d) && !Double.isInfinite(d)) {
                return String.valueOf((long) d);
            }
            return String.valueOf(d);
        }
        if (cell.getCellType() == CellType.BOOLEAN) {
            return String.valueOf(cell.getBooleanCellValue());
        }
        if (cell.getCellType() == CellType.FORMULA) {
            try {
                if (cell.getCachedFormulaResultType() == CellType.STRING) {
                    return normalizeText(cell.getStringCellValue());
                }
                if (cell.getCachedFormulaResultType() == CellType.NUMERIC) {
                    double d = cell.getNumericCellValue();
                    if (d == Math.floor(d) && !Double.isInfinite(d)) {
                        return String.valueOf((long) d);
                    }
                    return String.valueOf(d);
                }
            } catch (Exception ignored) {
                return "";
            }
        }
        return "";
    }

    public static String headerCellFormulaLit(Sheet sheet, int hdrRow1, int col1) {
        return formulaLit(headerCellRawValue(sheet, hdrRow1, col1));
    }

    public static double nzDbl(Object v) {
        if (v == null) {
            return 0;
        }
        if (v instanceof Number) {
            return ((Number) v).doubleValue();
        }
        String s = String.valueOf(v).trim();
        if (s.isEmpty()) {
            return 0;
        }
        try {
            return Double.parseDouble(s.replace(",", ""));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 读单元格数值（含公式缓存结果）；非数值返回 0 */
    public static double cellDouble(Sheet sheet, int rowIdx, int colIdx) {
        if (sheet == null || rowIdx < 0 || colIdx < 0) {
            return 0;
        }
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            return 0;
        }
        Cell cell = row.getCell(colIdx);
        if (cell == null) {
            return 0;
        }
        try {
            if (cell.getCellType() == CellType.NUMERIC) {
                return cell.getNumericCellValue();
            }
            if (cell.getCellType() == CellType.STRING) {
                return nzDbl(cell.getStringCellValue());
            }
            if (cell.getCellType() == CellType.FORMULA) {
                CellType cached = cell.getCachedFormulaResultType();
                if (cached == CellType.NUMERIC) {
                    return cell.getNumericCellValue();
                }
                if (cached == CellType.STRING) {
                    return nzDbl(cell.getStringCellValue());
                }
            }
        } catch (Exception ignored) {
            return 0;
        }
        return 0;
    }

    /** 写入数值并清除公式；0 也须写入以保留版式千分位（显示为「-」） */
    public static void setCellNumeric(Sheet sheet, int rowIdx, int colIdx, double value) {
        setCellNumeric(sheet, rowIdx, colIdx, value, false);
    }

    /**
     * @param preserveFormula true 时仅给已有公式格写入缓存结果（公式版预计算，打开 Excel 无需全表重算）
     */
    public static void setCellNumeric(Sheet sheet, int rowIdx, int colIdx, double value, boolean preserveFormula) {
        if (sheet == null || rowIdx < 0 || colIdx < 0) {
            return;
        }
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            row = sheet.createRow(rowIdx);
        }
        Cell cell = row.getCell(colIdx);
        if (cell == null) {
            cell = row.createCell(colIdx);
        }
        if (preserveFormula) {
            if (isFormulaCell(cell)) {
                cacheFormulaNumeric(cell, value);
            }
            return;
        }
        if (cell.getCellType() == CellType.FORMULA) {
            cell.setBlank();
        }
        cell.setCellValue(value);
    }

    public static String cellString(Sheet sheet, int rowIdx, int colIdx) {
        if (sheet == null || rowIdx < 0 || colIdx < 0) {
            return "";
        }
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(colIdx);
        if (cell == null) {
            return "";
        }
        if (cell.getCellType() == CellType.STRING) {
            return normalizeText(cell.getStringCellValue());
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            double d = cell.getNumericCellValue();
            if (d == Math.floor(d) && !Double.isInfinite(d)) {
                return String.valueOf((long) d);
            }
            return String.valueOf(d);
        }
        if (cell.getCellType() == CellType.BOOLEAN) {
            return String.valueOf(cell.getBooleanCellValue());
        }
        if (cell.getCellType() == CellType.ERROR) {
            return "";
        }
        if (cell.getCellType() == CellType.FORMULA) {
            try {
                CellType cached = cell.getCachedFormulaResultType();
                if (cached == CellType.STRING) {
                    return normalizeText(cell.getStringCellValue());
                }
                if (cached == CellType.NUMERIC) {
                    double d = cell.getNumericCellValue();
                    if (d == Math.floor(d) && !Double.isInfinite(d)) {
                        return String.valueOf((long) d);
                    }
                    return String.valueOf(d);
                }
                if (cached == CellType.BOOLEAN) {
                    return String.valueOf(cell.getBooleanCellValue());
                }
                if (cached == CellType.ERROR || cached == CellType.BLANK) {
                    return "";
                }
            } catch (Exception ignored) {
                return "";
            }
            return "";
        }
        return "";
    }

    public static void setCellString(Sheet sheet, int rowIdx, int colIdx, String value) {
        setCellString(sheet, rowIdx, colIdx, value, false);
    }

    /** @see #setCellNumeric(Sheet, int, int, double, boolean) */
    public static void setCellString(Sheet sheet, int rowIdx, int colIdx, String value, boolean preserveFormula) {
        if (sheet == null || rowIdx < 0 || colIdx < 0) {
            return;
        }
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            row = sheet.createRow(rowIdx);
        }
        Cell cell = row.getCell(colIdx);
        if (cell == null) {
            cell = row.createCell(colIdx);
        }
        if (preserveFormula) {
            if (isFormulaCell(cell)) {
                cacheFormulaString(cell, value == null ? "" : value);
            }
            return;
        }
        if (cell.getCellType() == CellType.FORMULA) {
            cell.setBlank();
        }
        cell.setCellValue(value == null ? "" : value);
    }

    /** 保留 {@code <f>}，仅写入公式缓存数值（OOXML {@code <v>}） */
    public static void cacheFormulaNumeric(Cell cell, double value) {
        if (cell == null || !isFormulaCell(cell)) {
            return;
        }
        if (cell instanceof XSSFCell) {
            CTCell ct = ((XSSFCell) cell).getCTCell();
            if (ct.isSetT()) {
                ct.unsetT();
            }
            if (ct.isSetIs()) {
                ct.unsetIs();
            }
            ct.setV(String.valueOf(value));
            return;
        }
        cell.setCellValue(value);
    }

    /** 保留 {@code <f>}，仅写入公式缓存文本（OOXML {@code t="str"} + {@code <v>}） */
    public static void cacheFormulaString(Cell cell, String value) {
        if (cell == null || !isFormulaCell(cell)) {
            return;
        }
        String v = value == null ? "" : value;
        if (cell instanceof XSSFCell) {
            CTCell ct = ((XSSFCell) cell).getCTCell();
            if (ct.isSetIs()) {
                ct.unsetIs();
            }
            ct.setT(STCellType.STR);
            ct.setV(v);
            return;
        }
        cell.setCellValue(v);
    }

    /** 统计无缓存结果的公式格（落盘前自检） */
    public static int countFormulaCellsWithoutCachedValue(Sheet sheet, int startRow0) {
        if (sheet == null) {
            return 0;
        }
        int n = 0;
        int start = Math.max(0, startRow0);
        for (int r = start; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = 0; c < row.getLastCellNum(); c++) {
                Cell cell = row.getCell(c);
                if (cell == null || !isFormulaCell(cell)) {
                    continue;
                }
                if (cell instanceof XSSFCell) {
                    CTCell ct = ((XSSFCell) cell).getCTCell();
                    if (!ct.isSetV()) {
                        n++;
                    }
                }
            }
        }
        return n;
    }

    public static boolean hasFormulaCachedValue(Cell cell) {
        if (cell == null || !isFormulaCell(cell)) {
            return false;
        }
        if (cell instanceof XSSFCell) {
            return ((XSSFCell) cell).getCTCell().isSetV();
        }
        return false;
    }

    /** 落盘前剥离公式格 {@code <v>} 缓存，仅保留 {@code <f>} */
    public static int stripFormulaCachedValues(Workbook wb) {
        if (wb == null) {
            return 0;
        }
        int n = 0;
        for (int si = 0; si < wb.getNumberOfSheets(); si++) {
            Sheet sh = wb.getSheetAt(si);
            if (sh == null) {
                continue;
            }
            for (int r = 0; r <= sh.getLastRowNum(); r++) {
                Row row = sh.getRow(r);
                if (row == null) {
                    continue;
                }
                for (int c = 0; c < row.getLastCellNum(); c++) {
                    Cell cell = row.getCell(c);
                    if (cell instanceof XSSFCell && isFormulaCell(cell)) {
                        CTCell ct = ((XSSFCell) cell).getCTCell();
                        if (ct.isSetV()) {
                            ct.unsetV();
                            n++;
                        }
                        if (ct.isSetT() && ct.getT() == STCellType.STR) {
                            ct.unsetT();
                        }
                    }
                }
            }
        }
        return n;
    }

    /** 对齐 VBA WriteWeekHdrCell：文本格式写入（调用方传入已规范化表头） */
    public static void setWeekHdrCell(Sheet sheet, int row1, int col1, String hdr) {
        setWeekHdrCell(sheet, row1, col1, hdr, null);
    }

    /** 写入周表头并套用样式（优先沿用参考列；否则使用拆月默认周表头样式） */
    public static void setWeekHdrCell(Sheet sheet, int row1, int col1, String hdr, CellStyle style) {
        if (sheet == null || row1 < 1 || col1 < 1) {
            return;
        }
        String t = hdr == null ? "" : hdr.trim();
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            row = sheet.createRow(row1 - 1);
        }
        Cell cell = row.getCell(col1 - 1);
        if (cell == null) {
            cell = row.createCell(col1 - 1);
        }
        cell.setCellValue(t);
        Workbook wb = sheet.getWorkbook();
        CellStyle applied = style != null ? cloneWeekHdrTextStyle(wb, style) : getOrCreateSplitWeekHdrStyle(wb);
        if (applied != null) {
            cell.setCellStyle(applied);
        } else {
            try {
                cell.getCellStyle().setDataFormat((short) 49);
            } catch (Exception ignored) {
                // 49 = @ text format when style exists
            }
        }
    }

    /** 拆月成周默认周表头：琥珀底深字加粗、居中——醒目标记本次变更列 */
    public static CellStyle getOrCreateSplitWeekHdrStyle(Workbook wb) {
        if (wb == null) {
            return null;
        }
        synchronized (SPLIT_WEEK_HDR_STYLES) {
            CellStyle cached = SPLIT_WEEK_HDR_STYLES.get(wb);
            if (cached != null) {
                return cached;
            }
            CellStyle created = buildSplitWeekHdrStyle(wb);
            SPLIT_WEEK_HDR_STYLES.put(wb, created);
            return created;
        }
    }

    private static final java.util.Map<Workbook, CellStyle> SPLIT_WEEK_HDR_STYLES =
            new java.util.WeakHashMap<>();

    private static CellStyle buildSplitWeekHdrStyle(Workbook wb) {
        CellStyle base = wb.createCellStyle();
        Font font = wb.createFont();
        font.setFontName("微软雅黑");
        font.setFontHeightInPoints((short) 10);
        font.setBold(true);
        if (wb instanceof XSSFWorkbook) {
            XSSFCellStyle xs = (XSSFCellStyle) base;
            xs.setAlignment(HorizontalAlignment.CENTER);
            xs.setVerticalAlignment(VerticalAlignment.CENTER);
            xs.setWrapText(true);
            xs.setBorderTop(BorderStyle.THIN);
            xs.setBorderBottom(BorderStyle.THIN);
            xs.setBorderLeft(BorderStyle.THIN);
            xs.setBorderRight(BorderStyle.THIN);
            xs.setTopBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
            xs.setBottomBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
            xs.setLeftBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
            xs.setRightBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
            xs.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            // 琥珀高亮：打开文件即可辨认「本次拆出的周列」
            xs.setFillForegroundColor(new XSSFColor(new byte[]{(byte) 255, (byte) 193, (byte) 7},
                    new DefaultIndexedColorMap()));
            XSSFFont xf = (XSSFFont) font;
            xf.setColor(new XSSFColor(new byte[]{(byte) 61, (byte) 41, (byte) 0}, new DefaultIndexedColorMap()));
            xs.setFont(xf);
            xs.setDataFormat(wb.createDataFormat().getFormat("@"));
            return xs;
        }
        base.setFont(font);
        base.setAlignment(HorizontalAlignment.CENTER);
        base.setVerticalAlignment(VerticalAlignment.CENTER);
        base.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        base.setFillForegroundColor(IndexedColors.LIGHT_ORANGE.getIndex());
        base.setDataFormat(wb.createDataFormat().getFormat("@"));
        return base;
    }

    private static CellStyle cloneWeekHdrTextStyle(Workbook wb, CellStyle style) {
        if (wb == null || style == null) {
            return null;
        }
        CellStyle cloned = wb.createCellStyle();
        cloned.cloneStyleFrom(style);
        cloned.setDataFormat(wb.createDataFormat().getFormat("@"));
        return cloned;
    }

    /**
     * 写入依赖 VBA UDF 的短公式（如天数行 {@code BottleneckPeriodSpanDays}）。
     * 优先 {@link XSSFCell#setCellFormula}，与 Excel 宏工作簿兼容性更好；失败再直写 OOXML。
     */
    public static void setUdfFormula(Sheet sheet, int rowIdx, int colIdx, String formula) {
        if (sheet == null || rowIdx < 0 || colIdx < 0) {
            return;
        }
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            row = sheet.createRow(rowIdx);
        }
        Cell cell = row.getCell(colIdx);
        if (cell == null) {
            cell = row.createCell(colIdx);
        }
        String f = formula;
        if (f.startsWith("=")) {
            f = f.substring(1);
        }
        String stored = prepareFormulaForXlsxStorage(f);
        if (stored == null || stored.isEmpty()) {
            stored = "\"\"";
        }
        if (stored.indexOf('@') >= 0) {
            throw new IllegalStateException("UDF 公式落盘仍含 @（" + stored + "）");
        }
        if (cell instanceof XSSFCell) {
            XSSFCell xcell = (XSSFCell) cell;
            try {
                xcell.setCellFormula(stored);
                if (isFormulaCell(xcell)) {
                    return;
                }
            } catch (Exception ignored) {
                // POI 无法解析时走 raw OOXML
            }
            writeXssfFormulaRaw(xcell, stored);
        } else {
            try {
                cell.setCellFormula(stored);
                if (isFormulaCell(cell)) {
                    return;
                }
            } catch (Exception ignored) {
                // fall through
            }
            if (cell instanceof XSSFCell) {
                writeXssfFormulaRaw((XSSFCell) cell, stored);
            }
        }
        if (!isFormulaCell(cell)) {
            throw new IllegalStateException("UDF formula write failed at row=" + (rowIdx + 1)
                    + " col=" + (colIdx + 1));
        }
    }

    public static void setFormula(Sheet sheet, int rowIdx, int colIdx, String formula) {
        setFormula(sheet, rowIdx, colIdx, formula, null);
    }

    /** 写公式并可选写入缓存结果（公式版打开 Excel 无需重算） */
    public static void setFormula(Sheet sheet, int rowIdx, int colIdx, String formula, Object cachedValue) {
        if (sheet == null || rowIdx < 0 || colIdx < 0) {
            return;
        }
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            row = sheet.createRow(rowIdx);
        }
        Cell cell = row.getCell(colIdx);
        if (cell == null) {
            cell = row.createCell(colIdx);
        }
        String f = formula;
        if (f.startsWith("=")) {
            f = f.substring(1);
        }
        if (f == null || f.isEmpty()) {
            f = "\"\"";
        }
        if (cell instanceof XSSFCell) {
            writeXssfFormula((XSSFCell) cell, f);
        } else {
            cell.setCellFormula(prepareFormulaForXlsxStorage(f));
        }
        if (cachedValue != null && isFormulaCell(cell)) {
            if (cachedValue instanceof Number) {
                cacheFormulaNumeric(cell, ((Number) cachedValue).doubleValue());
            } else {
                cacheFormulaString(cell, String.valueOf(cachedValue));
            }
        }
    }

    /** 常量文本公式：一次写入 {@code <f>} 与缓存 {@code <v>} */
    public static void setFormulaWithCachedString(Sheet sheet, int rowIdx, int colIdx, String displayValue) {
        String v = displayValue == null ? "" : displayValue;
        setFormula(sheet, rowIdx, colIdx, formulaLit(v), v);
    }

    /** 将单元格数字格式设为指定 pattern（保留其余样式）。 */
    public static void ensureCellDataFormat(Sheet sheet, int rowIdx, int colIdx, Workbook wb, String pattern) {
        if (sheet == null || wb == null || rowIdx < 0 || colIdx < 0 || pattern == null || pattern.isEmpty()) {
            return;
        }
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            return;
        }
        Cell cell = row.getCell(colIdx);
        if (cell == null) {
            return;
        }
        applyDataFormatPatternOntoCell(cell, wb, pattern);
    }

    /** 库存列千分位：不依赖 embed 读取，直接套用标准 pattern（0 显示「-」）。 */
    public static void forceStockThousandCellFormat(Sheet sheet, int rowIdx, int colIdx, Workbook wb) {
        ensureCellDataFormat(sheet, rowIdx, colIdx, wb, BottleneckConstants.NUM_FMT_STOCK_THOUSAND);
    }

    private static void applyDataFormatPatternOntoCell(Cell cell, Workbook wb, String pattern) {
        CellStyle base = cell.getCellStyle();
        DataFormatStyleKey key = DataFormatStyleKey.of(wb, base, pattern);
        Map<DataFormatStyleKey, CellStyle> cache = DATA_FORMAT_STYLE_CACHE.get();
        CellStyle style = cache.get(key);
        if (style == null) {
            style = wb.createCellStyle();
            if (base != null) {
                style.cloneStyleFrom(base);
            }
            short fmtIdx = wb.createDataFormat().getFormat(pattern);
            if (fmtIdx < 0) {
                fmtIdx = 3;
            }
            style.setDataFormat(fmtIdx);
            cache.put(key, style);
        }
        String formulaBefore = isFormulaCell(cell) ? cellFormulaText(cell) : null;
        cell.setCellStyle(style);
        if (formulaBefore != null && !formulaBefore.isEmpty()
                && cell instanceof XSSFCell && !isFormulaCell(cell)) {
            writeXssfFormulaRaw((XSSFCell) cell, formulaBefore);
        }
        if (cell instanceof XSSFCell) {
            XSSFCellStyle xst = (XSSFCellStyle) cell.getCellStyle();
            String applied = xst.getDataFormatString();
            if (!hasThousandSeparatorFormat(applied)) {
                CellStyle retry = wb.createCellStyle();
                if (base != null) {
                    retry.cloneStyleFrom(base);
                }
                retry.setDataFormat(wb.createDataFormat().getFormat(pattern));
                cell.setCellStyle(retry);
                if (formulaBefore != null && !formulaBefore.isEmpty() && !isFormulaCell(cell)) {
                    writeXssfFormulaRaw((XSSFCell) cell, formulaBefore);
                }
            }
        }
    }

    /** 读取用户端内嵌版式单元格的数字格式 pattern（Excel 显示串，如千分位）。 */
    public static String layoutEmbedDataFormatPattern(BottleneckIntegrateContext ctx,
                                                     int layoutRowExcel, int layoutColExcel) {
        if (ctx == null || ctx.getWsUser() == null) {
            return "";
        }
        Sheet layout = ctx.getWsUser();
        int r0 = layoutRow(layoutRowExcel) - 1;
        int c0 = layoutCol(layoutColExcel) - 1;
        Row row = layout.getRow(r0);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(c0);
        if (cell == null) {
            return "";
        }
        CellStyle style = cell.getCellStyle();
        if (style == null) {
            return "";
        }
        if (style instanceof XSSFCellStyle) {
            String pat = ((XSSFCellStyle) style).getDataFormatString();
            return pat == null ? "" : pat.trim();
        }
        Workbook wb = layout.getWorkbook();
        if (wb == null) {
            return "";
        }
        try {
            return wb.createDataFormat().getFormat(style.getDataFormat());
        } catch (Exception ignored) {
            return "";
        }
    }

    /** 数字格式是否含千分位（含会计格式 {@code _ * #,##0_} 等）。 */
    public static boolean hasThousandSeparatorFormat(String fmt) {
        if (fmt == null || fmt.isEmpty()) {
            return false;
        }
        return fmt.contains("#,##") || fmt.contains("#,##0");
    }

    /** 从内嵌版式单元格克隆完整样式到输出格（保留公式）。 */
    public static void cloneLayoutEmbedCellStyleOnto(BottleneckIntegrateContext ctx, Sheet destSheet,
                                                      int destRowIdx, int destColIdx,
                                                      int embedLayoutRow, int embedLayoutCol) {
        if (ctx == null || ctx.getWsUser() == null || destSheet == null
                || destRowIdx < 0 || destColIdx < 0) {
            return;
        }
        Sheet layout = ctx.getWsUser();
        Row srcRow = layout.getRow(layoutRow(embedLayoutRow) - 1);
        if (srcRow == null) {
            return;
        }
        Cell src = srcRow.getCell(layoutCol(embedLayoutCol) - 1);
        if (src == null || src.getCellStyle() == null) {
            return;
        }
        Row destRow = destSheet.getRow(destRowIdx);
        if (destRow == null) {
            return;
        }
        Cell dest = destRow.getCell(destColIdx);
        if (dest == null) {
            return;
        }
        cloneCellStyleOnto(src, dest);
    }

    /** 公式写完后恢复库存列千分位：先贴内嵌版式样式，再强制千分位 pattern。 */
    public static void ensureCellDataFormatFromEmbed(BottleneckIntegrateContext ctx, Sheet sheet,
                                                      int rowIdx, int colIdx,
                                                      int embedLayoutRow, int embedLayoutCol) {
        if (ctx == null || ctx.getWorkbook() == null) {
            return;
        }
        String pat = layoutEmbedDataFormatPattern(ctx, embedLayoutRow, embedLayoutCol);
        if (hasThousandSeparatorFormat(pat)) {
            cloneLayoutEmbedCellStyleOnto(ctx, sheet, rowIdx, colIdx, embedLayoutRow, embedLayoutCol);
        }
        forceStockThousandCellFormat(sheet, rowIdx, colIdx, ctx.getWorkbook());
    }

    /** 输出列号 + 内嵌行 → 恢复库存列千分位（embed 逻辑列自动换算）。 */
    public static void ensureStockColumnFormatFromEmbed(BottleneckIntegrateContext ctx, Sheet sheet,
                                                         int rowIdx, int outColExcel,
                                                         int embedLayoutRow) {
        if (ctx == null) {
            return;
        }
        int embedLc = ctx.embedColFromOut(outColExcel);
        ensureCellDataFormatFromEmbed(ctx, sheet, rowIdx, outColExcel - 1, embedLayoutRow, embedLc);
    }

    /** 落盘前：扫描输出表料号行的库存列强制千分位（跳过制程组头黄底行）。 */
    public static void reapplyStockThousandFormatsOnOutputSheets(Workbook wb,
                                                                  BottleneckIntegrateContext ctx) {
        if (wb == null || ctx == null) {
            return;
        }
        BottleneckOutputColumnMap cols = ctx.getOutCols();
        if (cols == null) {
            cols = BottleneckOutputColumnMap.resolve(ctx);
            ctx.setOutCols(cols);
        }
        int[] stockCols = {
                cols.rdStkM5000(), cols.rdStkM2000(), cols.rdOpr(), cols.rdStk(), cols.rdOpen()
        };
        int embRow = BottleneckConstants.ROW_DATA_START;
        for (int si = 0; si < wb.getNumberOfSheets(); si++) {
            Sheet sh = wb.getSheetAt(si);
            if (!BottleneckSheetResolver.isOutputSheet(sh)) {
                continue;
            }
            int last = sh.getLastRowNum();
            for (int r0 = BottleneckConstants.OUT_ROW_DATA_START - 1; r0 <= last; r0++) {
                Row row = sh.getRow(r0);
                if (row == null) {
                    continue;
                }
                // 制程组头（黄底）：料号空、项目列为制程名。不得用料号行白底样式覆盖。
                if (isProcGroupHeaderRow(sh, r0, cols)) {
                    continue;
                }
                for (int outCol : stockCols) {
                    if (row.getCell(outCol - 1) == null) {
                        continue;
                    }
                    ensureStockColumnFormatFromEmbed(ctx, sh, r0, outCol, embRow);
                }
            }
        }
    }

    /** 制程组头行：BOM 料号为空且「项目」列有制程名（如 PCBA） */
    public static boolean isProcGroupHeaderRow(Sheet sh, int rowIdx0, BottleneckOutputColumnMap cols) {
        if (sh == null || cols == null || cols.pn() < 1 || cols.item() < 1) {
            return false;
        }
        String pn = cellString(sh, rowIdx0, cols.pn() - 1);
        if (pn != null && !pn.isEmpty()) {
            return false;
        }
        String item = cellString(sh, rowIdx0, cols.item() - 1);
        return item != null && !item.isEmpty();
    }

    /**
     * 单格数组公式落盘 {@code <f t="array" ref="…">}，供缺料天数等依赖数组语义的 AGGREGATE 公式。
     */
    public static void setArrayFormula(Sheet sheet, int rowIdx, int colIdx, String formula) {
        if (sheet == null || rowIdx < 0 || colIdx < 0) {
            return;
        }
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            row = sheet.createRow(rowIdx);
        }
        Cell cell = row.getCell(colIdx);
        if (cell == null) {
            cell = row.createCell(colIdx);
        }
        String f = formula;
        if (f.startsWith("=")) {
            f = f.substring(1);
        }
        if (f == null || f.isEmpty()) {
            f = "\"\"";
        }
        if (cell instanceof XSSFCell) {
            writeXssfArrayFormulaRaw((XSSFCell) cell, prepareFormulaForXlsxStorage(f), rowIdx, colIdx);
            if (!isFormulaCell(cell)) {
                throw new IllegalStateException("array formula write failed at " + cell.getAddress().formatAsString());
            }
            return;
        }
        CellRangeAddress range = new CellRangeAddress(rowIdx, rowIdx, colIdx, colIdx);
        sheet.setArrayFormula(prepareFormulaForXlsxStorage(f), range);
    }

    /**
     * 写入 XSSF 公式：优先 {@link XSSFCell#setCellFormula(String)}（保证落盘），
     * LET/XLOOKUP 等 POI 无法解析时再直写 OOXML {@code <f>}。
     */
    private static void writeXssfFormula(XSSFCell cell, String a1Formula) {
        String stored = prepareFormulaForXlsxStorage(a1Formula);
        if (stored == null || stored.isEmpty()) {
            stored = "\"\"";
        }
        // 统一直写 OOXML <f>：setCellFormula 对 LET/SWITCH/长公式不可靠，且可能落盘丢失
        writeXssfFormulaRaw(cell, stored);
        if (!isFormulaCell(cell)) {
            throw new IllegalStateException("formula write failed at " + cell.getAddress().formatAsString());
        }
    }

    /**
     * 直接写入 OOXML {@code <f>}，绕过 POI 公式解析。
     */
    /**
     * 集成写出前移除模板遗留的 calculationChain。POI 改公式后链路与单元格常不一致，
     * Excel 打开会弹「修复」并可能删除输出表全部公式（recoveryLog: sheet36/37 公式）。
     */
    public static void removeXssfCalculationChainSafely(Workbook workbook) {
        if (!(workbook instanceof XSSFWorkbook)) {
            return;
        }
        XSSFWorkbook xwb = (XSSFWorkbook) workbook;
        CalculationChain chain = xwb.getCalculationChain();
        if (chain == null) {
            return;
        }
        // 先清字段。POI 5.2.3 的字段名是 calcChain，不是 calculationChain。
        // 名字写错时异常被吃掉，关系摘了字段还在，随后每个删格都走 CalculationChain.removeItem，大表会卡几十分钟。
        nullCalcChainField(xwb);
        try {
            Method removeRelation = POIXMLDocumentPart.class.getDeclaredMethod("removeRelation", POIXMLDocumentPart.class);
            removeRelation.setAccessible(true);
            removeRelation.invoke(xwb, chain);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // 字段已经清空，删格子不会再逐条改链
        }
    }

    /** POI 5.2.3：{@code XSSFWorkbook.calcChain}。删格时 onDeleteFormula 只看这个字段。 */
    private static void nullCalcChainField(XSSFWorkbook workbook) {
        try {
            java.lang.reflect.Field field = XSSFWorkbook.class.getDeclaredField("calcChain");
            field.setAccessible(true);
            field.set(workbook, null);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // 字段名变了就留着链；调用方仍会摘掉关系
        }
    }

    /** 落盘结果须为 OOXML zip（PK 头），否则下载文件 Excel 无法打开 */
    public static void assertOoxmlZipPackage(byte[] bytes) {
        if (bytes == null || bytes.length < 4) {
            throw new IllegalStateException("落盘字节为空或过短");
        }
        if (bytes[0] != 'P' || bytes[1] != 'K') {
            throw new IllegalStateException("落盘不是有效 xlsx/xlsm（缺少 PK 头），下载后会损坏");
        }
    }

    /** 写出后包内不应再含 xl/calcChain.xml（须由 Excel 按新公式重建） */
    public static boolean zipContainsEntry(byte[] zipBytes, String entryName) {
        if (zipBytes == null || zipBytes.length < 4) {
            return false;
        }
        try (ZipInputStream zis = new ZipInputStream(new java.io.ByteArrayInputStream(zipBytes))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (entryName.equals(e.getName())) {
                    return true;
                }
            }
        } catch (java.io.IOException ignored) {
            return false;
        }
        return false;
    }

    static void writeXssfFormulaRaw(XSSFCell cell, String a1Formula) {
        String stored = prepareFormulaForXlsxStorage(a1Formula);
        if (stored == null || stored.isEmpty()) {
            stored = "\"\"";
        }
        CTCell ct = cell.getCTCell();
        String cachedV = ct.isSetV() ? ct.getV() : null;
        STCellType.Enum cachedT = ct.isSetT() ? ct.getT() : null;
        if (!ct.isSetR() && cell.getAddress() != null) {
            ct.setR(cell.getAddress().formatAsString());
        }
        if (ct.isSetT()) {
            ct.unsetT();
        }
        if (ct.isSetIs()) {
            ct.unsetIs();
        }
        if (ct.isSetV()) {
            ct.unsetV();
        }
        CTCellFormula xf = ct.isSetF() ? ct.getF() : ct.addNewF();
        xf.setStringValue(stored);
        xf.setT(STCellFormulaType.NORMAL);
        if (xf.isSetSi()) {
            xf.unsetSi();
        }
        if (xf.isSetRef()) {
            xf.unsetRef();
        }
        if (cachedV != null) {
            ct.setV(cachedV);
            if (cachedT != null) {
                ct.setT(cachedT);
            }
        }
    }

    static void writeXssfArrayFormulaRaw(XSSFCell cell, String a1Formula, int rowIdx, int colIdx) {
        String stored = prepareFormulaForXlsxStorage(a1Formula);
        if (stored == null || stored.isEmpty()) {
            stored = "\"\"";
        }
        CTCell ct = cell.getCTCell();
        String cachedV = ct.isSetV() ? ct.getV() : null;
        STCellType.Enum cachedT = ct.isSetT() ? ct.getT() : null;
        if (!ct.isSetR() && cell.getAddress() != null) {
            ct.setR(cell.getAddress().formatAsString());
        }
        if (ct.isSetT()) {
            ct.unsetT();
        }
        if (ct.isSetIs()) {
            ct.unsetIs();
        }
        if (ct.isSetV()) {
            ct.unsetV();
        }
        CTCellFormula xf = ct.isSetF() ? ct.getF() : ct.addNewF();
        xf.setStringValue(stored);
        if (xf.isSetSi()) {
            xf.unsetSi();
        }
        xf.setT(STCellFormulaType.ARRAY);
        xf.setRef(new CellRangeAddress(rowIdx, rowIdx, colIdx, colIdx).formatAsString());
        if (cachedV != null) {
            ct.setV(cachedV);
            if (cachedT != null) {
                ct.setT(cachedT);
            }
        }
    }

    /** 落盘是否为单格数组公式 {@code <f t="array">}（Excel 显示为 {@code {=…}}） */
    public static boolean isXssfArrayFormula(XSSFCell cell) {
        if (cell == null || !isFormulaCell(cell)) {
            return false;
        }
        CTCellFormula xf = cell.getCTCell().getF();
        return xf != null && xf.isSetT() && xf.getT() == STCellFormulaType.ARRAY;
    }

    /** 1-based 列号安全读取；列号 &lt; 1 时返回空串 */
    public static String cellStringCol(Sheet sheet, int rowIdx, int col1Based) {
        if (col1Based < 1) {
            return "";
        }
        return cellString(sheet, rowIdx, col1Based - 1);
    }

    public static int lastRowWithData(Sheet sheet, int colIdx) {
        if (sheet == null || colIdx < 0) {
            return 0;
        }
        int last = sheet.getLastRowNum();
        for (int r = last; r >= 0; r--) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            Cell cell = row.getCell(colIdx);
            if (cell != null && cell.getCellType() != CellType.BLANK) {
                String t = cellString(sheet, r, colIdx);
                if (!t.isEmpty()) {
                    return r;
                }
            }
        }
        return 0;
    }

    public static int lastColWithData(Sheet sheet, int hdrRowIdx) {
        Row row = sheet.getRow(hdrRowIdx);
        if (row == null) {
            return 0;
        }
        int last = 0;
        for (int c = 0; c <= row.getLastCellNum(); c++) {
            if (!cellString(sheet, hdrRowIdx, c).isEmpty()) {
                last = c;
            }
        }
        return last;
    }

    /** 机种比对用：统一全角逗号/空白，压缩连续空格。 */
    public static String normalizeModelKey(String s) {
        String t = normalizeText(s);
        if (t.isEmpty()) {
            return "";
        }
        t = t.replace('，', ',').replace('、', ',');
        t = t.replaceAll("[ \\t\\u00A0]+", " ").trim();
        return t;
    }

    public static boolean modelMatches(String a, String b) {
        a = normalizeModelKey(a);
        b = normalizeModelKey(b);
        if (a.isEmpty() || b.isEmpty()) {
            return false;
        }
        if (a.equalsIgnoreCase(b)) {
            return true;
        }
        String ua = a.toUpperCase(Locale.ROOT);
        String ub = b.toUpperCase(Locale.ROOT);
        return containsModelToken(ua, ub) || containsModelToken(ub, ua);
    }

    /**
     * 较长串是否包含较短串，且不是版本号误伤：
     * 例如 {@code ...GEN1.1...} 不得命中较短的 {@code ...GEN1}
     *（匹配结束后紧跟 {@code .} 或数字）。
     */
    static boolean containsModelToken(String longerUpper, String shorterUpper) {
        if (longerUpper == null || shorterUpper == null
                || longerUpper.isEmpty() || shorterUpper.isEmpty()
                || shorterUpper.length() > longerUpper.length()) {
            return false;
        }
        int from = 0;
        while (from <= longerUpper.length() - shorterUpper.length()) {
            int idx = longerUpper.indexOf(shorterUpper, from);
            if (idx < 0) {
                return false;
            }
            int after = idx + shorterUpper.length();
            if (after < longerUpper.length()) {
                char c = longerUpper.charAt(after);
                // Gen1 vs Gen1.1 / Gen1 vs Gen12
                if (c == '.' || (c >= '0' && c <= '9')) {
                    from = idx + 1;
                    continue;
                }
            }
            return true;
        }
        return false;
    }

    /** 机种精确相等（统一逗号/空白、忽略大小写）。 */
    public static boolean modelEquals(String a, String b) {
        a = normalizeModelKey(a);
        b = normalizeModelKey(b);
        if (a.isEmpty() || b.isEmpty()) {
            return false;
        }
        return a.equalsIgnoreCase(b);
    }

    /**
     * BOM 行归属到投产机种：<strong>精确相等优先</strong>；
     * 无精确时再双向包含（带 Gen1/Gen1.1 边界），取最长命中。
     * {@code 504-xxx} 短码仍可模糊挂到计划机种。
     */
    public static String resolveBestPlanModelOwner(String bomModel, java.util.List<String> planModels) {
        if (bomModel == null || planModels == null || planModels.isEmpty()) {
            return null;
        }
        String bom = normalizeModelKey(bomModel);
        if (bom.isEmpty()) {
            return null;
        }
        for (String planModel : planModels) {
            if (planModel != null && modelEquals(bom, planModel)) {
                return planModel.trim();
            }
        }
        String best = null;
        int bestLen = -1;
        for (String planModel : planModels) {
            if (planModel == null) {
                continue;
            }
            String plan = normalizeModelKey(planModel);
            if (plan.isEmpty() || !modelMatches(bom, plan)) {
                continue;
            }
            if (plan.length() > bestLen) {
                best = planModel.trim();
                bestLen = plan.length();
            }
        }
        return best;
    }

    public static String formulaLit(String s) {
        if (s == null) {
            return "\"\"";
        }
        return "\"" + s.trim().replace("\"", "\"\"") + "\"";
    }

    public static String sheetRefName(Sheet sheet) {
        String name = sheet.getSheetName().replace("'", "''");
        return "'" + name + "'";
    }

    public static String sanitizeSheetName(String raw) {
        String s = raw == null ? "" : raw.replaceAll("[\\\\/*?:\\[\\]]", "_").trim();
        if (s.length() > BottleneckConstants.OUTPUT_SHEET_MODEL_TAIL_LEN) {
            s = s.substring(s.length() - BottleneckConstants.OUTPUT_SHEET_MODEL_TAIL_LEN);
        }
        if (s.isEmpty()) {
            s = "机型";
        }
        if (s.length() > 31) {
            s = s.substring(0, 31);
        }
        return s;
    }

    public static String uniqueSheetName(Workbook wb, String base) {
        String nm = base;
        int n = 1;
        while (sheetNameExists(wb, nm) && n < 1000) {
            String suffix = "_" + n;
            int maxLen = 31 - suffix.length();
            String prefix = base.length() > maxLen ? base.substring(0, maxLen) : base;
            nm = prefix + suffix;
            n++;
        }
        return nm;
    }

    /**
     * 生成不冲突的 Sheet 名：基名可用则用基名，否则 {@code 基名（2）}、{@code 基名（3）}…
     * （全角括号，对齐中文 Excel 习惯；表名最长 31。）
     */
    public static String uniqueSheetNameParen(Workbook wb, String base) {
        String nm = sanitizeSheetName(base);
        if (!sheetNameExists(wb, nm)) {
            return nm;
        }
        for (int n = 2; n < 1000; n++) {
            String suffix = "（" + n + "）";
            int maxLen = 31 - suffix.length();
            String prefix = nm.length() > maxLen ? nm.substring(0, maxLen) : nm;
            String candidate = prefix + suffix;
            if (!sheetNameExists(wb, candidate)) {
                return candidate;
            }
        }
        return nm;
    }

    /** 工作簿中是否已有同名表（忽略大小写与首尾空格）。 */
    public static boolean sheetNameExists(Workbook wb, String name) {
        if (wb == null || name == null || name.isEmpty()) {
            return false;
        }
        String want = name.trim();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String sn = wb.getSheetAt(i).getSheetName();
            if (sn != null && sn.trim().equalsIgnoreCase(want)) {
                return true;
            }
        }
        return false;
    }

    public static void copyCell(Cell src, Cell dest, Workbook wb) {
        if (src == null || dest == null) {
            return;
        }
        switch (src.getCellType()) {
            case STRING:
                dest.setCellValue(src.getStringCellValue());
                break;
            case NUMERIC:
                dest.setCellValue(src.getNumericCellValue());
                break;
            case BOOLEAN:
                dest.setCellValue(src.getBooleanCellValue());
                break;
            case FORMULA:
                dest.setCellFormula(src.getCellFormula());
                break;
            case BLANK:
                dest.setBlank();
                break;
            default:
                break;
        }
        cloneCellStyleOnto(src, dest);
    }

    /**
     * 复制单元格为<strong>纯值</strong>（公式取缓存计算结果），并复制样式；目标格不写公式。
     */
    public static void copyCellAsValue(Cell src, Cell dest, Workbook wb) {
        if (src == null || dest == null) {
            return;
        }
        CellType type = src.getCellType();
        if (type == CellType.FORMULA) {
            type = src.getCachedFormulaResultType();
        }
        switch (type) {
            case STRING:
                dest.setCellValue(src.getStringCellValue());
                break;
            case NUMERIC:
                dest.setCellValue(src.getNumericCellValue());
                break;
            case BOOLEAN:
                dest.setCellValue(src.getBooleanCellValue());
                break;
            case BLANK:
                dest.setBlank();
                break;
            default:
                String text = normalizeText(cellString(
                        src.getSheet(), src.getRowIndex(), src.getColumnIndex())).trim();
                if (text.isEmpty()) {
                    dest.setBlank();
                } else {
                    dest.setCellValue(text);
                }
                break;
        }
        cloneCellStyleOnto(src, dest);
    }

    public static void copyRange(Sheet srcSheet, int r1, int c1, int r2, int c2,
                                 Sheet destSheet, int destR1, int destC1, Workbook wb) {
        for (int r = r1; r <= r2; r++) {
            Row srcRow = srcSheet.getRow(r);
            Row destRow = destSheet.getRow(destR1 + (r - r1));
            if (destRow == null) {
                destRow = destSheet.createRow(destR1 + (r - r1));
            }
            if (srcRow == null) {
                continue;
            }
            for (int c = c1; c <= c2; c++) {
                Cell srcCell = srcRow.getCell(c);
                Cell destCell = destRow.getCell(destC1 + (c - c1));
                if (destCell == null) {
                    destCell = destRow.createCell(destC1 + (c - c1));
                }
                if (srcCell != null) {
                    copyCell(srcCell, destCell, wb);
                }
            }
        }
    }

    public static void clearCell(Sheet sheet, int rowIdx, int colIdx) {
        clearCell(sheet, rowIdx, colIdx, false);
    }

    public static void clearCell(Sheet sheet, int rowIdx, int colIdx, boolean preserveFormula) {
        if (preserveFormula || sheet == null || rowIdx < 0 || colIdx < 0) {
            return;
        }
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            return;
        }
        Cell cell = row.getCell(colIdx);
        if (cell != null) {
            cell.setBlank();
        }
    }

    public static void clearRange(Sheet sheet, int r1, int c1, int r2, int c2) {
        for (int r = r1; r <= r2; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = c1; c <= c2; c++) {
                Cell cell = row.getCell(c);
                if (cell != null) {
                    cell.setBlank();
                }
            }
        }
    }

    public static String outStamp() {
        java.time.LocalDateTime now = java.time.LocalDateTime.now();
        return String.format("%d%02d%02d%02d",
                now.getMonthValue(), now.getDayOfMonth(), now.getHour(), now.getMinute());
    }

    public static String resolvePlanProcForBom(String bomProc) {
        if (bomProc != null && bomProc.startsWith(BottleneckConstants.PCBA_PREFIX)) {
            return BottleneckConstants.ITEM_PCBA;
        }
        return bomProc == null ? "" : bomProc.trim();
    }

    /**
     * 读取 BOM「制程端/PCBA料号」。
     * <p>该列常见为按 Parent PN 前缀推导的 LET/IFS 公式；POI 不重算 Excel，
     * 缓存结果经常是数字 {@code 0}，导致机种被误判为「BOM 无制程」。
     * 当读到空或 {@code 0} 时，按与表内公式相同的规则从 Parent PN 推导。
     */
    public static String cellBomProc(Sheet sheet, int rowIdx, int procCol1Based, int parentCol1Based) {
        String raw = procCol1Based > 0 ? cellString(sheet, rowIdx, procCol1Based - 1) : "";
        if (isUsableBomProcDisplay(raw)) {
            return raw;
        }
        if (parentCol1Based < 1) {
            return raw == null ? "" : raw.trim();
        }
        String derived = deriveBomProcFromParentPn(cellString(sheet, rowIdx, parentCol1Based - 1));
        if (!derived.isEmpty()) {
            return derived;
        }
        return raw == null ? "" : raw.trim();
    }

    static boolean isUsableBomProcDisplay(String raw) {
        if (raw == null) {
            return false;
        }
        String t = raw.trim();
        if (t.isEmpty()) {
            return false;
        }
        // Excel IFS 默认分支为 0；POI 读缓存时常落到这里
        if ("0".equals(t) || "0.0".equals(t)) {
            return false;
        }
        return true;
    }

    /**
     * 对齐 BOM 表「制程端/PCBA料号」列 LET/IFS：按 Parent PN 左 4 位映射制程。
     * 未匹配时返回空串（对应公式默认 0）。
     */
    public static String deriveBomProcFromParentPn(String parentPn) {
        String p = normalizeText(parentPn);
        if (p.isEmpty()) {
            return "";
        }
        String prefix = p.length() >= 4 ? p.substring(0, 4) : p;
        if (prefixEquals(prefix, "502-") || prefixEquals(prefix, "L082")) {
            return "Module";
        }
        if (prefixEquals(prefix, "260-") || prefixEquals(prefix, "211-") || prefixEquals(prefix, "203-")) {
            return "BOSA";
        }
        if (prefixEquals(prefix, "280-") || prefixEquals(prefix, "582-")) {
            return "CB";
        }
        if (prefixEquals(prefix, "263-")) {
            return "COC";
        }
        if (prefixEquals(prefix, "504-") || prefixEquals(prefix, "542-") || prefixEquals(prefix, "541-")) {
            return p;
        }
        if (prefixEquals(prefix, "L081")) {
            return "封装";
        }
        if (prefixEquals(prefix, "L083")) {
            return "测试";
        }
        if (prefixEquals(prefix, "262-")) {
            return "OE";
        }
        return "";
    }

    private static boolean prefixEquals(String prefix, String expect) {
        return prefix != null && prefix.equalsIgnoreCase(expect);
    }
}
