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

    static String prepareForStorage(String formula) {
        if (formula == null || formula.isEmpty()) {
            return formula;
        }
        String f = formula.replace("\r\n", "\n").replace("\r", "\n");
        f = LEADING_AT_BEFORE_FUNC.matcher(f).replaceFirst("");
        f = AT_BEFORE_FUNC_CALL.matcher(f).replaceAll("");
        f = AT_BEFORE_DOLLAR_REF.matcher(f).replaceAll("");
        f = AT_BEFORE_FUNC.matcher(f).replaceAll("");
        f = AT_LET_VAR.matcher(f).replaceAll("$1");
        f = f.replace("_xlfn._xlfn.", "_xlfn.");
        f = XLFN_FUNC_PATTERN.matcher(f).replaceAll(
                mr -> "_xlfn." + mr.group(1).toUpperCase(Locale.ROOT));
        f = BnLetFormulaTransform.transformLetXlpm(f);
        f = f.replace("_xlpm._xlpm.", "_xlpm.");
        f = f.replace("_xlfn._xlfn.", "_xlfn.");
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

    /** 单 sheet XML：仅当公式含 {@code @} 时清洗（避免对每个含 &lt;f&gt; 的大 sheet 全量扫描）。 */
    static byte[] sanitizeSheetXml(byte[] xml) {
        if (xml == null || xml.length == 0 || indexOfAscii(xml, "@") < 0) {
            return xml;
        }
        return sanitizeWorksheetXml(xml);
    }

    /**
     * zip 兜底清洗：仅处理单元格 {@code <f>}，跳过条件格式 {@code <formula>}。
     * 失败时返回原字节，避免阻断导出。
     */
    static byte[] sanitizeZipFormulas(byte[] zipBytes) {
        if (zipBytes == null || zipBytes.length < 4) {
            return zipBytes;
        }
        try {
            Map<String, byte[]> entries = BnZipBytes.readAllEntries(zipBytes);
            boolean anyChanged = false;
            for (Map.Entry<String, byte[]> en : entries.entrySet()) {
                String name = en.getKey();
                byte[] data = en.getValue();
                if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")
                        && needsZipFormulaSanitize(data)) {
                    byte[] cleaned = sanitizeWorksheetXml(data);
                    if (cleaned != data) {
                        anyChanged = true;
                        en.setValue(cleaned);
                    }
                }
            }
            if (!anyChanged) {
                return zipBytes;
            }
            return BnZipBytes.writeAllEntries(entries);
        } catch (Exception ex) {
            return zipBytes;
        }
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

    private static boolean needsZipFormulaSanitize(byte[] xml) {
        if (indexOfAscii(xml, "@") >= 0) {
            return true;
        }
        return indexOfAscii(xml, "<f") >= 0;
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
                String clean = prepareForStorage(body);
                if (!clean.equals(body)) {
                    out.append(prefix).append(clean).append("</f>");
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
