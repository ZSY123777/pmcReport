package com.pva.proddemand;

import com.pva.bottleneck.BnOfficeOpenXmlPackaging;
import com.pva.bottleneck.BnWorksheetFormulaFixer;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** POI åçåä¿®å¤å±äº«å¬å¼ç­ï¼é¿å Excel æå¼æ¥ãå·²å é¤çè®°å½: å±äº«å¬å¼ãã */
final class PpExportZipPost {

    private PpExportZipPost() {
    }

    static byte[] finish(byte[] xlsxBytes) throws IOException {
        return finish(xlsxBytes, null);
    }

    static byte[] finish(byte[] xlsxBytes, String versionNo) throws IOException {
        if (xlsxBytes == null || xlsxBytes.length == 0) {
            return xlsxBytes;
        }
        Map<String, byte[]> zip = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsxBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                zip.put(entry.getName(), zis.readAllBytes());
            }
        }
        for (Map.Entry<String, byte[]> e : zip.entrySet()) {
            String name = e.getKey();
            if (name.startsWith("xl/pivotCache/pivotCacheDefinition")) {
                e.setValue(enablePivotRefreshOnLoad(e.getValue(), detailLastRow(zip)));
            }
            if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")) {
                byte[] xml = e.getValue();
                if (worksheetXmlNeedsFormulaFix(xml)) {
                    // 投产需求计划：保留公式缓存值（打开即见数）
                    xml = BnWorksheetFormulaFixer.fix(xml, true);
                }
                String sheetXml = new String(xml, StandardCharsets.UTF_8);
                if (sheetXml.contains("<mergeCell")) {
                    String cleaned = PpTemplateExporter.sanitizeMergeCells(sheetXml);
                    if (!cleaned.equals(sheetXml)) {
                        xml = cleaned.getBytes(StandardCharsets.UTF_8);
                    }
                }
                e.setValue(xml);
            }
        }
        PpExportSummarySheets.applyZip(zip);
        if (versionNo != null && !versionNo.isBlank()) {
            PpExportWeekOutline.applyForVersion(zip, versionNo);
        } else {
            PpExportWeekOutline.apply(zip, PpWeekWindow.editableFrom(PpWeekWindow.today()));
        }
        for (Map.Entry<String, byte[]> e : zip.entrySet()) {
            String name = e.getKey();
            if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")) {
                String sheetXml = new String(e.getValue(), StandardCharsets.UTF_8);
                String cleaned = sanitizeWorksheetForExcel(sheetXml);
                if (!cleaned.equals(sheetXml)) {
                    e.setValue(cleaned.getBytes(StandardCharsets.UTF_8));
                }
            }
        }
        byte[] workbookXml = zip.get("xl/workbook.xml");
        if (workbookXml != null) {
            String wb = new String(workbookXml, StandardCharsets.UTF_8);
            String cleanedWb = wb.replaceAll("<externalReferences>[\\s\\S]*?</externalReferences>", "");
            // 删掉外链/透视表后，definedNames 里指向已不存在目标的命名区域会让 Excel 报
            // 「已删除的命名区域（工作簿）」。按现存 sheet 名过滤。
            cleanedWb = dropOrphanDefinedNames(cleanedWb);
            if (!cleanedWb.equals(wb)) {
                zip.put("xl/workbook.xml", cleanedWb.getBytes(StandardCharsets.UTF_8));
            }
        }
        PpDetailNotes.drainExportMarks();
        byte[] styles = zip.get("xl/styles.xml");
        if (styles != null) {
            byte[] normalized = normalizeStylesXml(styles);
            if (normalized != styles) {
                zip.put("xl/styles.xml", normalized);
            }
        }
        if (zip.remove(BnOfficeOpenXmlPackaging.CALC_CHAIN_ENTRY) != null) {
            byte[] ct = zip.get(BnOfficeOpenXmlPackaging.CONTENT_TYPES);
            if (ct != null) {
                byte[] patched = BnOfficeOpenXmlPackaging.patchContentTypes(ct, false, true);
                if (patched != null) {
                    zip.put(BnOfficeOpenXmlPackaging.CONTENT_TYPES, patched);
                }
            }
            byte[] rels = zip.get(BnOfficeOpenXmlPackaging.WORKBOOK_RELS);
            if (rels != null) {
                byte[] patched = BnOfficeOpenXmlPackaging.patchWorkbookRels(rels, false, true);
                if (patched != null) {
                    zip.put(BnOfficeOpenXmlPackaging.WORKBOOK_RELS, patched);
                }
            }
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream(xlsxBytes.length);
        try (ZipOutputStream zos = new ZipOutputStream(bos)) {
            zos.setLevel(Deflater.BEST_SPEED);
            for (Map.Entry<String, byte[]> e : zip.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
        return bos.toByteArray();
    }

    static boolean containsSharedFormulaRef(byte[] xlsxBytes) throws IOException {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsxBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (!entry.getName().startsWith("xl/worksheets/sheet") || !entry.getName().endsWith(".xml")) {
                    continue;
                }
                String xml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                if (xml.contains("si=\"")) {
                    return true;
                }
            }
        }
        return false;
    }

    /** æå¼æ¶éç®éè§ç¼å­ï¼å¹¶ææåº¦éè§çæ°æ®åºå»¶ä¼¸å°æäº§æç»æåä¸è¡ã */
    private static byte[] enablePivotRefreshOnLoad(byte[] xml, int detailLastRow) {
        if (xml == null || xml.length == 0) {
            return xml;
        }
        String s = new String(xml, StandardCharsets.UTF_8);
        String out = s.replace("refreshOnLoad=\"1\"", "refreshOnLoad=\"0\"");
        if (detailLastRow > 3 && out.contains("æäº§æç»")) {
            out = extendDetailPivotRows(out, detailLastRow);
        }
        return out.equals(s) ? xml : out.getBytes(StandardCharsets.UTF_8);
    }

    private static String extendDetailPivotRows(String xml, int detailLastRow) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "worksheetSource ref=\"([A-Z]+)(\\d+):([A-Z]+)(\\d+)\" sheet=\"([^\"]*æäº§æç»[^\"]*)\"")
                .matcher(xml);
        StringBuffer sb = new StringBuffer();
        boolean changed = false;
        while (m.find()) {
            int endRow = Integer.parseInt(m.group(4));
            int row = Math.max(endRow, detailLastRow);
            if (row == endRow) {
                m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(m.group(0)));
                continue;
            }
            String neu = "worksheetSource ref=\"" + m.group(1) + m.group(2) + ":" + m.group(3) + row
                    + "\" sheet=\"" + m.group(5) + "\"";
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(neu));
            changed = true;
        }
        if (!changed) {
            return xml;
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static int detailLastRow(Map<String, byte[]> zip) {
        String sheetPath = detailSheetPath(zip);
        if (sheetPath == null) {
            return 0;
        }
        byte[] xml = zip.get(sheetPath);
        if (xml == null) {
            return 0;
        }
        String s = new String(xml, StandardCharsets.UTF_8);
        java.util.regex.Matcher dim = java.util.regex.Pattern.compile("dimension ref=\"[A-Z]+\\d+:[A-Z]+(\\d+)\"")
                .matcher(s);
        if (dim.find()) {
            return Integer.parseInt(dim.group(1));
        }
        java.util.regex.Matcher row = java.util.regex.Pattern.compile("<row r=\"(\\d+)\"").matcher(s);
        int max = 0;
        while (row.find()) {
            max = Math.max(max, Integer.parseInt(row.group(1)));
        }
        return max;
    }

    private static String detailSheetPath(Map<String, byte[]> zip) {
        byte[] wbBytes = zip.get("xl/workbook.xml");
        byte[] relBytes = zip.get("xl/_rels/workbook.xml.rels");
        if (wbBytes == null || relBytes == null) {
            return null;
        }
        String wb = new String(wbBytes, StandardCharsets.UTF_8);
        String rels = new String(relBytes, StandardCharsets.UTF_8);
        java.util.Map<String, String> idToTarget = new java.util.LinkedHashMap<>();
        java.util.regex.Matcher rel = java.util.regex.Pattern.compile("<Relationship\\b([^>]*)/?>").matcher(rels);
        while (rel.find()) {
            String id = attr(rel.group(1), "Id");
            String target = attr(rel.group(1), "Target");
            if (!id.isEmpty() && !target.isEmpty()) {
                idToTarget.put(id, target);
            }
        }
        java.util.regex.Matcher sheet = java.util.regex.Pattern.compile("<sheet\\b([^>]*)/?>").matcher(wb);
        while (sheet.find()) {
            String name = attr(sheet.group(1), "name");
            if (!name.contains("\u6295\u4ea7\u660e\u7ec6") || !name.contains("\u586b\u5199")) {
                continue;
            }
            String target = idToTarget.get(attr(sheet.group(1), "r:id"));
            if (target == null) {
                return null;
            }
            int slash = target.lastIndexOf('/');
            String file = slash >= 0 ? target.substring(slash + 1) : target;
            return "xl/worksheets/" + file;
        }
        return null;
    }

    private static String relTarget(String rels, String rid) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(
                "Id=\"" + java.util.regex.Pattern.quote(rid) + "\"[^>]*Target=\"([^\"]+)\"")
                .matcher(rels);
        if (!m.find()) {
            m = java.util.regex.Pattern.compile(
                    "Target=\"([^\"]+)\"[^>]*Id=\"" + java.util.regex.Pattern.quote(rid) + "\"")
                    .matcher(rels);
            if (!m.find()) {
                return null;
            }
        }
        String target = m.group(1);
        if (target.startsWith("/")) {
            return target.substring(1);
        }
        if (target.startsWith("xl/")) {
            return target;
        }
        return "xl/" + target;
    }

    private static byte[] normalizeStylesXml(byte[] xml) {
        if (xml == null || xml.length == 0) {
            return xml;
        }
        String s = new String(xml, StandardCharsets.UTF_8);
        if (s.contains("pivotButton")) {
            return xml;
        }
        String out = s.replace(
                "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>",
                "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" "
                        + "pivotButton=\"0\" quotePrefix=\"0\" xfId=\"0\"/>");
        out = out.replace(
                "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/>",
                "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" "
                        + "pivotButton=\"0\" quotePrefix=\"0\"/>");
        return out.equals(s) ? xml : out.getBytes(StandardCharsets.UTF_8);
    }

    /*
     * Excel replaces a sheet whose row spans do not cover every cell.
     * ignoredErrors left over from the template still point at deleted rows.
     * 过滤 workbook.xml 的 definedNames：删掉引用已不存在 sheet 或外部工作簿的命名区域。
     * 不清的话 Excel 打开会报「已删除的记录: /xl/workbook.xml 部分的 命名区域（工作簿）」。
     */
    static String dropOrphanDefinedNames(String wbXml) {
        if (wbXml == null || !wbXml.contains("<definedName")) {
            return wbXml;
        }
        java.util.Set<String> sheets = new java.util.LinkedHashSet<>();
        java.util.regex.Matcher sm = java.util.regex.Pattern
                .compile("<sheet\\b[^>]*\\bname=\"([^\"]*)\"").matcher(wbXml);
        while (sm.find()) {
            sheets.add(sm.group(1).replace("&amp;", "&").replace("&lt;", "<")
                    .replace("&gt;", ">").replace("&quot;", "\""));
        }
        java.util.regex.Matcher dn = java.util.regex.Pattern
                .compile("<definedName\\b([^>]*)>(.*?)</definedName>",
                        java.util.regex.Pattern.DOTALL).matcher(wbXml);
        StringBuilder sb = new StringBuilder(wbXml.length());
        int lastEnd = 0;
        boolean dropped = false;
        while (dn.find()) {
            String body = dn.group(2) == null ? "" : dn.group(2);
            sb.append(wbXml, lastEnd, dn.start());
            if (isOrphanDefinedName(body, sheets)) {
                dropped = true;
            } else {
                sb.append(dn.group(0));
            }
            lastEnd = dn.end();
        }
        if (!dropped) {
            return wbXml;
        }
        sb.append(wbXml, lastEnd, wbXml.length());
        String out = sb.toString();
        if (!out.contains("<definedName ")) {
            out = out.replaceAll("(?s)<definedNames\\b[^>]*/>", "")
                    .replaceAll("(?s)<definedNames\\b[^>]*>\\s*</definedNames>", "");
        }
        return out;
    }

    private static boolean isOrphanDefinedName(String body, java.util.Set<String> sheets) {
        if (body == null || body.isEmpty()) {
            return false;
        }
        // 外部工作簿引用 [1]Sheet!$A$1
        if (body.matches("(?s).*\\[\\d+\\].*")) {
            return true;
        }
        java.util.regex.Matcher ref = java.util.regex.Pattern
                .compile("(?:'([^']+)'|([A-Za-z0-9_\\u4e00-\\u9fa5]+))!").matcher(body);
        while (ref.find()) {
            String name = ref.group(1) != null ? ref.group(1) : ref.group(2);
            if (name == null || name.isEmpty()) {
                continue;
            }
            if (!sheets.contains(name)) {
                return true;
            }
        }
        return false;
    }
    static String sanitizeWorksheetForExcel(String xml) {
        if (xml == null || xml.isEmpty()) {
            return xml;
        }
        String out = xml.replaceAll("(<row\\b[^>]*?)\\s+spans=\"\\d+:\\d+\"", "$1");
        out = out.replaceAll("<ignoredErrors>[\\s\\S]*?</ignoredErrors>", "");
        return fixSheetPrChildOrder(out);
    }

    /** OOXML 要求 sheetPr 子元素顺序为 tabColor、outlinePr、pageSetUpPr。顺序反了 Excel 会替换整张表。 */
    static String fixSheetPrChildOrder(String xml) {
        if (xml == null || !xml.contains("<sheetPr")) {
            return xml;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("<sheetPr\\b([^>]*)>(.*?)</sheetPr>", java.util.regex.Pattern.DOTALL)
                .matcher(xml);
        StringBuffer sb = new StringBuffer();
        boolean changed = false;
        while (m.find()) {
            String attrs = m.group(1);
            String inner = m.group(2);
            String tab = takeTag(inner, "tabColor");
            String outline = takeTag(inner, "outlinePr");
            String page = takeTag(inner, "pageSetUpPr");
            String rest = inner;
            if (tab != null) {
                rest = rest.replace(tab, "");
            }
            if (outline != null) {
                rest = rest.replace(outline, "");
            }
            if (page != null) {
                rest = rest.replace(page, "");
            }
            String neu = "<sheetPr" + attrs + ">"
                    + (tab == null ? "" : tab)
                    + (outline == null ? "" : outline)
                    + (page == null ? "" : page)
                    + rest
                    + "</sheetPr>";
            if (!neu.equals(m.group(0))) {
                changed = true;
            }
            m.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(neu));
        }
        if (!changed) {
            return xml;
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private static String takeTag(String xml, String name) {
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("<" + name + "\\b[^>]*/>|<" + name + "\\b[^>]*>[\\s\\S]*?</" + name + ">")
                .matcher(xml);
        return m.find() ? m.group(0) : null;
    }

    private static boolean worksheetXmlNeedsFormulaFix(byte[] xml) {
        if (xml == null || xml.length < 4) {
            return false;
        }
        if (xml.length < 800) {
            String s = new String(xml, StandardCharsets.UTF_8);
            return s.contains("<f") || s.contains("si=\"");
        }
        boolean hasSi = false;
        for (int i = 0; i < xml.length - 3; i++) {
            if (xml[i] == 's' && xml[i + 1] == 'i' && xml[i + 2] == '=' && xml[i + 3] == '"') {
                hasSi = true;
                break;
            }
        }
        if (hasSi) {
            return true;
        }
        for (int i = 0; i < xml.length - 1; i++) {
            if (xml[i] == '<' && xml[i + 1] == 'f') {
                if (i + 2 >= xml.length) {
                    return true;
                }
                char c = (char) xml[i + 2];
                if (c == '>' || c == ' ' || c == '/') {
                    return true;
                }
            }
        }
        return false;
    }

    private static String attr(String attrs, String key) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile(key + "=\"([^\"]*)\"").matcher(attrs);
        return m.find() ? m.group(1) : "";
    }
}
