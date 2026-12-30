package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCell;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCellFormula;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellFormulaType;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellType;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** 落盘前/后公式 OOXML 清洗（对齐 poi BottleneckExcelUtils，避免 Excel 修复删公式）。 */
final class BnOoxmlFormulaSanitizer {

    private static final Pattern XLFN_FUNC_PATTERN = Pattern.compile(
            "(?i)(?<![A-Za-z0-9_.])(LET|FILTER|XLOOKUP|XMATCH|IFS|SWITCH|EOMONTH)(?=\\()");
    private static final Pattern AT_BEFORE_FUNC_CALL = Pattern.compile("@(?=[A-Za-z_][A-Za-z0-9_.]*\\()");
    private static final Pattern AT_BEFORE_DOLLAR_REF = Pattern.compile("@(?=\\$)");
    private static final Pattern AT_BEFORE_FUNC = Pattern.compile(
            "@(?=(?:_xlfn\\.)?(?:LET|FILTER|XLOOKUP|XMATCH|IFS|SWITCH|EOMONTH)\\()",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LEADING_AT_BEFORE_FUNC = Pattern.compile(
            "^\\s*@+(?=\\s*(?:_xlfn\\.)?(?:LET|FILTER|XLOOKUP|XMATCH|IFS)\\()",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern AT_LET_VAR = Pattern.compile("@([a-z][a-zA-Z0-9_]*)");

    private BnOoxmlFormulaSanitizer() {
    }

    /**
     * 落盘正文已转义（含 {@code _xlfn.}）时，是否须写成 {@code <f t="array" ref="…">}。
     * Excel 365 的 LET/FILTER 等不能标 {@code t="normal"}，否则打开时会删整张 sheet 的公式。
     */
    static boolean storedFormulaNeedsDynamicArray(String storageBody) {
        if (storageBody == null || storageBody.isEmpty()) {
            return false;
        }
        return storageBody.contains("_xlfn.LET")
                || storageBody.contains("_xlfn.FILTER");
    }

    /**
     * 落盘 {@code <f>} 开标签。
     * LET/FILTER 与 11/05 可打开导出一致：普通 {@code <f>}，不用 {@code t=array}+{@code cm}（否则 Excel 删整表公式）。
     * 仅分机种尾列 MIN(IF)/SUMPRODUCT 等保留 {@code t=array aca ca}。
     */
    static String formulaElementOpenTag(String cellAddr, boolean legacyArray, String storageBody) {
        if (legacyArray) {
            return "<f t=\"array\" ref=\"" + cellAddr + "\" aca=\"1\" ca=\"1\">";
        }
        return "<f>";
    }

    /** 从 worksheet.xml 读出或内存中的公式 → 落盘 {@code <f>} 内文本（先逻辑清洗再 XML 转义，可重复调用）。 */
    static String formatFormulaBodyForXmlStorage(String xmlOrLogicalBody) {
        if (xmlOrLogicalBody == null || xmlOrLogicalBody.isEmpty()) {
            return xmlOrLogicalBody;
        }
        String logical = decodeFormulaBodyFromXml(xmlOrLogicalBody);
        String prepared = prepareForStorage(logical);
        return escapeFormulaBodyForXml(prepared);
    }

    static String decodeFormulaBodyFromXml(String xmlBody) {
        if (xmlBody == null || xmlBody.isEmpty()) {
            return xmlBody;
        }
        StringBuilder sb = new StringBuilder(xmlBody.length());
        for (int i = 0; i < xmlBody.length(); i++) {
            if (xmlBody.startsWith("&amp;", i)) {
                sb.append('&');
                i += 4;
                continue;
            }
            if (xmlBody.startsWith("&lt;", i)) {
                sb.append('<');
                i += 3;
                continue;
            }
            if (xmlBody.startsWith("&gt;", i)) {
                sb.append('>');
                // &gt; 是 4 个字符；for 循环还会 i++，这里只前进 3，否则会留下分号（>= 变成 >;=）。
                i += 3;
                continue;
            }
            if (xmlBody.startsWith("&quot;", i)) {
                sb.append('"');
                i += 5;
                continue;
            }
            if (xmlBody.startsWith("&apos;", i)) {
                sb.append('\'');
                i += 5;
                continue;
            }
            sb.append(xmlBody.charAt(i));
        }
        return sb.toString();
    }

    static String escapeFormulaBodyForXml(String logicalFormula) {
        if (logicalFormula == null || logicalFormula.isEmpty()) {
            return logicalFormula;
        }
        return logicalFormula.replace("&", "&amp;").replace("<", "&lt;");
    }

    static String prepareForStorage(String formula) {
        if (formula == null || formula.isEmpty()) {
            return formula;
        }
        String f = stripFormulaAtPrefixes(formula);
        // 必须无条件执行：XLFN_FUNC_PATTERN 负责把 LET/FILTER/XLOOKUP 等补成 _xlfn.*，
        // 漏掉会让 Excel 打开后整片 #NAME?（不要为省正则而加 contains 判断）
        f = f.replace("_xlfn._xlfn.", "_xlfn.");
        f = XLFN_FUNC_PATTERN.matcher(f).replaceAll(
                mr -> "_xlfn." + mr.group(1).toUpperCase(Locale.ROOT));
        f = BnLetFormulaTransform.transformLetXlpm(f);
        f = f.replace("_xlpm._xlpm.", "_xlpm.");
        f = f.replace("_xlfn._xlfn.", "_xlfn.");
        return f;
    }

    /**
     * 登记公式注入后 worksheet 会再扫一遍 {@code <f>}；已带 {@code _xlpm.} 的不得再跑 LET 变换
     * （否则会二次拆 {@code {"1000","2000","5000"}} 并写出 {@code _xlpm."2000"}）。
     */
    static String prepareFormulaBodyForResanitize(String formula) {
        if (formula == null || formula.isEmpty()) {
            return formula;
        }
        if (formula.contains("_xlpm.")) {
            return stripFormulaAtPrefixes(formula);
        }
        return prepareForStorage(formula);
    }

    static String stripFormulaAtPrefixes(String formula) {
        if (formula == null || formula.isEmpty()) {
            return formula;
        }
        String f = formula.replace("\r\n", "\n").replace("\r", "\n");
        f = LEADING_AT_BEFORE_FUNC.matcher(f).replaceFirst("");
        f = AT_BEFORE_FUNC_CALL.matcher(f).replaceAll("");
        f = AT_BEFORE_DOLLAR_REF.matcher(f).replaceAll("");
        f = AT_BEFORE_FUNC.matcher(f).replaceAll("");
        f = AT_LET_VAR.matcher(f).replaceAll("$1");
        return f;
    }

    static int sanitizeWorkbookFormulas(Workbook wb) {
        if (wb == null) {
            return 0;
        }
        int changed = 0;
        for (int si = 0; si < wb.getNumberOfSheets(); si++) {
            Sheet sh = wb.getSheetAt(si);
            if (sh == null) {
                continue;
            }
            for (Row row : sh) {
                if (row == null) {
                    continue;
                }
                for (Cell cell : row) {
                    if (!(cell instanceof XSSFCell) || !isFormulaCell(cell)) {
                        continue;
                    }
                    XSSFCell xcell = (XSSFCell) cell;
                    String raw = formulaText(xcell);
                    if (raw.isEmpty()) {
                        continue;
                    }
                    String clean = prepareForStorage(raw);
                    BnExcelFormula.writeRaw(xcell, clean);
                    changed++;
                    CTCell ct = xcell.getCTCell();
                    if (ct.isSetV()) {
                        ct.unsetV();
                    }
                    if (ct.isSetT() && ct.getT() == STCellType.STR) {
                        ct.unsetT();
                    }
                }
            }
        }
        return changed;
    }

    /** 单 sheet XML：规范化所有单元格 {@code <f>} 文本并剥公式格缓存 {@code <v>}。 */
    static byte[] sanitizeSheetXml(byte[] xml) {
        if (xml == null || xml.length == 0) {
            return xml;
        }
        return patchFormulaWorksheetXml(xml);
    }

    static boolean zipContainsEntry(byte[] zipBytes, String entryName) {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (entryName.equals(e.getName())) {
                    return true;
                }
            }
        } catch (Exception ignored) {
            return false;
        }
        return false;
    }

    /** 登记公式 sheet：公式 OOXML 规范化 + 去缓存值 + dimension。 */
    static byte[] patchFormulaWorksheetXml(byte[] xml) {
        if (xml == null || xml.length == 0) {
            return xml;
        }
        byte[] fixed = BnWorksheetFormulaFixer.fix(xml);
        byte[] sanitized = indexOfAscii(fixed, "<f") >= 0
                ? sanitizeWorksheetXml(fixed)
                : fixed;
        byte[] cols = BnWorksheetColsFixer.fix(sanitized);
        return BnWorksheetDimensionFixer.fix(cols);
    }

    /** 公式已在 {@link BnWorksheetFormulaInjector} 内 {@link #formatFormulaBodyForXmlStorage}，勿再全表 LET 变换。 */
    static byte[] patchInjectedFormulaWorksheetXml(byte[] xml) {
        return patchInjectedFormulaWorksheetXml(xml, false);
    }

    /**
     * @param keepMergedFormulas 用户原件保留的 Sheet（投产计划/BOM清单）为 true：
     *                           原件公式照留，包括合并区内公式，不做合并区剥公式兜底。
     */
    static byte[] patchInjectedFormulaWorksheetXml(byte[] xml, boolean keepMergedFormulas) {
        if (xml == null || xml.length == 0) {
            return xml;
        }
        byte[] fixed = BnWorksheetFormulaFixer.fixInjected(xml);
        byte[] cols = BnWorksheetColsFixer.fix(fixed);
        byte[] dim = BnWorksheetDimensionFixer.fix(cols);
        // 1) 合并单元格内不能有 t="array" 数组公式，否则 Excel 删除整条公式记录
        byte[] noArray = downgradeArrayFormulasInsideMerges(dim);
        if (keepMergedFormulas) {
            return noArray;
        }
        // 2) 合并区内非左上角公式兜底剥掉；分机种风险公式例外，整组保留才能筛选
        return stripFormulasInsideMergedRegions(noArray);
    }

    /**
     * 兜底：合并单元格内不能有 {@code t="array"} 数组公式，否则 Excel 会删除整条公式记录
     * （症状：打开时提示「已删除的记录: /xl/worksheets/sheetN.xml 部分的 公式」）。
     * <p>这里把这些冲突的 {@code t="array" ref="…" aca ca} 降级成普通 {@code <f>}。
     * 尾部指标公式已改用 {@code SUMPRODUCT} 写法，普通公式即可正确按数组求值。</p>
     */
    static byte[] downgradeArrayFormulasInsideMerges(byte[] xml) {
        if (xml == null || xml.length == 0) {
            return xml;
        }
        String s = new String(xml, StandardCharsets.UTF_8);
        if (!s.contains("<mergeCell") || !s.contains("t=\"array\"")) {
            return xml;
        }
        java.util.Set<String> mergedAnchors = mergedAnchorCells(s);
        if (mergedAnchors.isEmpty()) {
            return xml;
        }
        java.util.regex.Matcher m = ARRAY_FORMULA_CELL.matcher(s);
        StringBuilder out = new StringBuilder(s.length());
        int last = 0;
        boolean changed = false;
        while (m.find()) {
            String addr = m.group(1);
            if (!mergedAnchors.contains(addr)) {
                continue;
            }
            out.append(s, last, m.start());
            out.append(m.group(0).replaceFirst(
                    "<f t=\"array\"[^>]*>", "<f>"));
            last = m.end();
            changed = true;
        }
        if (!changed) {
            return xml;
        }
        out.append(s.substring(last));
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** 数组公式单元格（带 t="array"）。 */
    private static final java.util.regex.Pattern ARRAY_FORMULA_CELL = java.util.regex.Pattern.compile(
            "<c r=\"([A-Z]+\\d+)\"[^>]*>\\s*(<f t=\"array\"[^>]*>)");

    /** 所有合并区的左上角单元格地址。 */
    private static java.util.Set<String> mergedAnchorCells(String xml) {
        java.util.Set<String> out = new java.util.HashSet<>();
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("<mergeCell ref=\"([A-Z]+\\d+):[A-Z]+\\d+\"")
                .matcher(xml);
        while (m.find()) {
            out.add(m.group(1));
        }
        return out;
    }

    /**
     * 兜底：合并区内<b>非左上角</b>的公式一般要剥掉，只保留样式，避免 Excel 修复公式记录。
     *
     * <p>例外：分机种风险列要整组每行写同一条公式再合并，筛选才能按同一档整组留下；
     * 这类公式保留（见 {@link #isRiskFormula}）。</p>
     */
    static byte[] stripFormulasInsideMergedRegions(byte[] xml) {
        if (xml == null || xml.length == 0) {
            return xml;
        }
        String s = new String(xml, StandardCharsets.UTF_8);
        if (!s.contains("<mergeCell") || !s.contains("<f")) {
            return xml;
        }
        java.util.Set<String> inside = mergedInnerCells(s);
        if (inside.isEmpty()) {
            return xml;
        }
        java.util.regex.Matcher m = CELL_WITH_BODY.matcher(s);
        StringBuilder out = new StringBuilder(s.length());
        int last = 0;
        boolean changed = false;
        while (m.find()) {
            String addr = m.group(1) + m.group(2);
            String body = m.group(4);
            if (body == null || !body.contains("<f") || !inside.contains(addr)) {
                continue;
            }
            // 分机种风险列要整组写同一条公式再合并，筛选才能整组留下；这类公式保留。
            if (isRiskFormula(body)) {
                continue;
            }
            out.append(s, last, m.start());
            String stripped = FORMULA_TAG.matcher(body).replaceAll("");
            out.append("<c r=\"").append(addr).append("\"")
                    .append(m.group(3) == null ? "" : m.group(3)).append(">")
                    .append(stripped).append("</c>");
            last = m.end();
            changed = true;
        }
        if (!changed) {
            return xml;
        }
        out.append(s.substring(last));
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    /** 合并区内「非左上角」的所有单元格地址。 */
    private static java.util.Set<String> mergedInnerCells(String xml) {
        java.util.Set<String> out = new java.util.HashSet<>();
        java.util.regex.Matcher m = MERGE_REGION.matcher(xml);
        while (m.find()) {
            int c1 = colIndexOf(m.group(1));
            int r1 = Integer.parseInt(m.group(2));
            int c2 = colIndexOf(m.group(3));
            int r2 = Integer.parseInt(m.group(4));
            // 大区域只处理紧邻的一小段，避免内存爆掉（块内合并最大也只有几十行）
            if ((long) (c2 - c1 + 1) * (r2 - r1 + 1) > 2000) {
                continue;
            }
            for (int r = r1; r <= r2; r++) {
                for (int c = c1; c <= c2; c++) {
                    if (r == r1 && c == c1) {
                        continue;
                    }
                    out.add(BnExcelRef.addr(c, r));
                }
            }
        }
        return out;
    }

    private static final java.util.regex.Pattern MERGE_REGION = java.util.regex.Pattern.compile(
            "<mergeCell ref=\"([A-Z]+)(\\d+):([A-Z]+)(\\d+)\"");

    private static final java.util.regex.Pattern CELL_WITH_BODY = java.util.regex.Pattern.compile(
            "<c r=\"([A-Z]+)(\\d+)\"([^>]*?)>(.*?)</c>", java.util.regex.Pattern.DOTALL);

    private static final java.util.regex.Pattern FORMULA_TAG = java.util.regex.Pattern.compile(
            "<f[^>]*/>|<f[^>]*>.*?</f>", java.util.regex.Pattern.DOTALL);

    /** 投产/订单风险公式：合并区内每行都保留，Excel 实测可正常重算并筛选。 */
    private static boolean isRiskFormula(String body) {
        return body.contains("紧急停线风险") || body.contains("潜在风险监控")
                || (body.contains("高风险") && body.contains("中风险") && body.contains("低风险"));
    }

    private static int colIndexOf(String letters) {
        int c = 0;
        for (int i = 0; i < letters.length(); i++) {
            c = c * 26 + (letters.charAt(i) - 'A' + 1);
        }
        return c;
    }

    /** 原始数据 sheet（POI 直写公式）：去缓存值 + 公式 OOXML 规范化 + dimension。 */
    static byte[] patchLightWorksheetXml(byte[] xml) {
        if (xml == null || xml.length == 0) {
            return xml;
        }
        byte[] fixed = BnWorksheetFormulaFixer.fix(xml);
        byte[] sanitized = indexOfAscii(fixed, "<f") >= 0
                ? sanitizeWorksheetXml(fixed)
                : fixed;
        byte[] cols = BnWorksheetColsFixer.fix(sanitized);
        return BnWorksheetDimensionFixer.fix(cols);
    }

    /** @deprecated 内部统一走 {@link #patchFormulaWorksheetXml} / {@link #patchLightWorksheetXml} */
    private static byte[] patchWorksheetXml(byte[] xml) {
        return patchFormulaWorksheetXml(xml);
    }

    private static int indexOfAscii(byte[] data, String needle) {
        byte[] pat = needle.getBytes(StandardCharsets.US_ASCII);
        if (pat.length == 0 || data.length < pat.length) {
            return -1;
        }
        outer:
        for (int i = 0; i <= data.length - pat.length; i++) {
            for (int j = 0; j < pat.length; j++) {
                if (data[i + j] != pat[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    /** 仅匹配单元格 {@code <f>}，剥 {@code @}；共享从属格与条件格式 {@code <formula>} 不动。 */
    private static byte[] sanitizeWorksheetXml(byte[] xml) {
        String s = new String(xml, StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder(s.length());
        int i = 0;
        boolean changed = false;
        while (i < s.length()) {
            int fStart = nextCellFormulaTag(s, i);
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
            String prefix = s.substring(fStart, gt + 1);
            if (prefix.endsWith("/>")) {
                out.append(prefix);
                i = gt + 1;
                continue;
            }
            int fEnd = s.indexOf("</f>", gt + 1);
            if (fEnd < 0) {
                out.append(s.substring(fStart));
                break;
            }
            String body = s.substring(gt + 1, fEnd);
            if (body.isEmpty()) {
                out.append(s, fStart, fEnd + 4);
            } else {
                String logical = decodeFormulaBodyFromXml(body);
                String prepared = prepareFormulaBodyForResanitize(logical);
                String encoded = escapeFormulaBodyForXml(prepared);
                if (!encoded.equals(body)) {
                    out.append(prefix).append(encoded).append("</f>");
                    changed = true;
                } else {
                    out.append(s, fStart, fEnd + 4);
                }
            }
            i = fEnd + 4;
        }
        return changed ? out.toString().getBytes(StandardCharsets.UTF_8) : xml;
    }

    private static int nextCellFormulaTag(String s, int from) {
        int idx = from;
        while (idx < s.length()) {
            int p = s.indexOf("<f", idx);
            if (p < 0) {
                return -1;
            }
            if (p + 2 < s.length() && s.charAt(p + 2) == 'o') {
                idx = p + 2;
                continue;
            }
            if (p + 2 >= s.length()) {
                return p;
            }
            char c = s.charAt(p + 2);
            if (c == '>' || c == ' ' || c == '/' || c == '\t' || c == '\n' || c == '\r') {
                return p;
            }
            idx = p + 2;
        }
        return -1;
    }

    private static boolean isFormulaCell(Cell cell) {
        if (cell.getCellType() == CellType.FORMULA) {
            return true;
        }
        if (cell instanceof XSSFCell) {
            CTCellFormula xf = ((XSSFCell) cell).getCTCell().getF();
            if (xf == null) {
                return false;
            }
            if (xf.isSetSi()) {
                return true;
            }
            return xf.isSetT()
                    && (xf.getT() == STCellFormulaType.SHARED
                    || xf.getT() == STCellFormulaType.ARRAY
                    || xf.getT() == STCellFormulaType.DATA_TABLE);
        }
        return false;
    }

    private static boolean isSharedFormula(XSSFCell cell) {
        CTCellFormula xf = cell.getCTCell().getF();
        if (xf == null) {
            return false;
        }
        return xf.isSetSi() || (xf.isSetT() && xf.getT() == STCellFormulaType.SHARED);
    }

    private static String formulaText(XSSFCell cell) {
        try {
            if (cell.getCellType() == CellType.FORMULA) {
                String poi = cell.getCellFormula();
                if (poi != null && !poi.isEmpty()) {
                    return BnExcelFormula.normalize(poi);
                }
            }
        } catch (Exception ignored) {
            // fall through
        }
        CTCellFormula xf = cell.getCTCell().getF();
        if (xf != null) {
            String raw = xf.getStringValue();
            if (raw != null && !raw.isEmpty()) {
                return BnExcelFormula.normalize(raw);
            }
        }
        return "";
    }
}
