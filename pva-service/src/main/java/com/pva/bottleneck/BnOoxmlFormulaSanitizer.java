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
        if (xml == null || xml.length == 0) {
            return xml;
        }
        byte[] fixed = BnWorksheetFormulaFixer.fixInjected(xml);
        byte[] cols = BnWorksheetColsFixer.fix(fixed);
        return BnWorksheetDimensionFixer.fix(cols);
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
