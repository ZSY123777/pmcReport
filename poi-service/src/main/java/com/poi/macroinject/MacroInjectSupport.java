package com.poi.macroinject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 把指定宏工程写进 xlsx/xlsm。
 * {@link #inject(byte[], MacroInjectPack)} 仍整包替换原来的宏。
 * 页面下载走 {@link #injectForDownload(byte[], MacroInjectPack, String)}：原宏留下，同名模块和同名公开宏换成这次注入的。
 * 若该宏带功能区，把对应页签并进已有 customUI；同名页签换成这次的。
 */
public final class MacroInjectSupport {

    private static final String VBA_BIN = "xl/vbaProject.bin";
    private static final String CONTENT_TYPES = "[Content_Types].xml";
    private static final String WORKBOOK_RELS = "xl/_rels/workbook.xml.rels";
    private static final String ROOT_RELS = "_rels/.rels";
    private static final String WORKBOOK_XML = "xl/workbook.xml";
    private static final String CUSTOM_UI = "customUI/customUI14.xml";
    private static final String CUSTOM_UI_REL =
            "http://schemas.microsoft.com/office/2007/relationships/ui/extensibility";
    private static final String CUSTOM_UI_OVERRIDE =
            "<Override PartName=\"/customUI/customUI14.xml\" "
                    + "ContentType=\"application/vnd.ms-office.customUI+xml\"/>";
    private static final String XLSX_MAIN =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml";
    private static final String XLSM_MAIN =
            "application/vnd.ms-excel.sheet.macroEnabled.main+xml";
    private static final String VBA_OVERRIDE =
            "<Override PartName=\"/xl/vbaProject.bin\" "
                    + "ContentType=\"application/vnd.ms-office.vbaProject\"/>";
    private static final String VBA_REL_TYPE =
            "http://schemas.microsoft.com/office/2006/relationships/vbaProject";
    private static final Pattern REL_ID_PATTERN = Pattern.compile("Id=\"rId(\\d+)\"");

    private MacroInjectSupport() {
    }

    public static byte[] inject(byte[] workbook, MacroInjectPack pack) throws IOException {
        if (pack == null) {
            throw new IllegalArgumentException("请选择要注入的宏");
        }
        byte[] vbaBin = MacroInjectCatalog.readResource(
                pack.getBinResource(),
                "缺少宏资源 " + pack.getBinResource());
        byte[] customUi = null;
        if (pack.hasCustomUi()) {
            customUi = MacroInjectCatalog.readResource(
                    pack.getCustomUiResource(),
                    "缺少功能区资源 " + pack.getCustomUiResource());
        }
        return inject(workbook, vbaBin, customUi, pack.getCustomUiTabId());
    }

    /**
     * 页面下载用：叠加注入后再记下宏包、版本号和接口根，执行时宏拿这些去对服务器。
     * 旧的 {@link #inject(byte[], MacroInjectPack)} 不写这些名称，也仍整包替换。
     */
    public static byte[] injectForDownload(byte[] workbook, MacroInjectPack pack, String apiBase)
            throws IOException {
        byte[] injected = injectKeepingExisting(workbook, pack);
        String rev = MacroInjectCatalog.revisionOf(pack);
        return stampMacroMeta(injected, pack.getId(), rev, apiBase);
    }

    /**
     * 原文件没有宏时，写入所选宏工程。已有宏时叠加上去，同名模块和同名公开宏替换。
     */
    static byte[] injectKeepingExisting(byte[] workbook, MacroInjectPack pack) throws IOException {
        if (pack == null) {
            throw new IllegalArgumentException("请选择要注入的宏");
        }
        byte[] vbaBin = MacroInjectCatalog.readResource(
                pack.getBinResource(),
                "缺少宏资源 " + pack.getBinResource());
        byte[] customUi = null;
        if (pack.hasCustomUi()) {
            customUi = MacroInjectCatalog.readResource(
                    pack.getCustomUiResource(),
                    "缺少功能区资源 " + pack.getCustomUiResource());
        }
        return injectKeepingExisting(workbook, vbaBin, customUi, pack.getCustomUiTabId());
    }

    static byte[] injectKeepingExisting(byte[] workbook, byte[] vbaBin, byte[] customUiXml, String customUiTabId)
            throws IOException {
        if (workbook == null || workbook.length < 4
                || workbook[0] != 'P' || workbook[1] != 'K') {
            throw new IllegalArgumentException("请上传未加密的 xlsx 或 xlsm");
        }
        if (vbaBin == null || vbaBin.length == 0) {
            throw new IllegalStateException("宏工程为空，无法注入");
        }
        Map<String, byte[]> entries = readZip(workbook);
        if (entries.get(CONTENT_TYPES) == null || entries.get(WORKBOOK_RELS) == null) {
            throw new IllegalArgumentException("这份文件不是可改的工作簿");
        }
        byte[] existing = entries.get(VBA_BIN);
        if (existing != null && existing.length > 0) {
            entries.put(VBA_BIN, VbaProjectMerge.merge(existing, vbaBin));
        } else {
            entries.put(VBA_BIN, vbaBin);
        }
        boolean withRibbon = customUiXml != null && customUiXml.length > 0;
        if (withRibbon) {
            entries.put(CUSTOM_UI, mergeCustomUiReplaceSameTab(entries.get(CUSTOM_UI), customUiXml, customUiTabId));
        }
        entries.put(CONTENT_TYPES, patchContentTypes(entries.get(CONTENT_TYPES), withRibbon));
        entries.put(WORKBOOK_RELS, patchWorkbookRels(entries.get(WORKBOOK_RELS)));
        if (withRibbon && entries.get(ROOT_RELS) != null) {
            entries.put(ROOT_RELS, patchRootRels(entries.get(ROOT_RELS)));
        }
        if (entries.get(WORKBOOK_XML) != null) {
            entries.put(WORKBOOK_XML, patchWorkbookXml(entries.get(WORKBOOK_XML)));
        }
        return writeZip(entries);
    }

    /** 测试可直接传入 bin，不必先读资源。 */
    public static byte[] inject(byte[] workbook, byte[] vbaBin, byte[] customUiXml, String customUiTabId)
            throws IOException {
        if (workbook == null || workbook.length < 4
                || workbook[0] != 'P' || workbook[1] != 'K') {
            throw new IllegalArgumentException("请上传未加密的 xlsx 或 xlsm");
        }
        if (vbaBin == null || vbaBin.length == 0) {
            throw new IllegalStateException("宏工程为空，无法注入");
        }
        Map<String, byte[]> entries = readZip(workbook);
        if (entries.get(CONTENT_TYPES) == null || entries.get(WORKBOOK_RELS) == null) {
            throw new IllegalArgumentException("这份文件不是可改的工作簿");
        }
        entries.put(VBA_BIN, vbaBin);
        boolean withRibbon = customUiXml != null && customUiXml.length > 0;
        if (withRibbon) {
            entries.put(CUSTOM_UI, mergeCustomUi(entries.get(CUSTOM_UI), customUiXml, customUiTabId));
        }
        entries.put(CONTENT_TYPES, patchContentTypes(entries.get(CONTENT_TYPES), withRibbon));
        entries.put(WORKBOOK_RELS, patchWorkbookRels(entries.get(WORKBOOK_RELS)));
        if (withRibbon && entries.get(ROOT_RELS) != null) {
            entries.put(ROOT_RELS, patchRootRels(entries.get(ROOT_RELS)));
        }
        if (entries.get(WORKBOOK_XML) != null) {
            entries.put(WORKBOOK_XML, patchWorkbookXml(entries.get(WORKBOOK_XML)));
        }
        return writeZip(entries);
    }

    public static String xlsmName(String originalName) {
        String name = originalName == null ? "" : originalName.trim();
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        if (name.isEmpty()) {
            return "宏注入.xlsm";
        }
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        return base + ".xlsm";
    }

    static byte[] mergeCustomUi(byte[] existing, byte[] incoming, String tabId) {
        if (incoming == null || incoming.length == 0) {
            return existing;
        }
        if (existing == null || existing.length == 0) {
            return incoming;
        }
        String xml = new String(existing, StandardCharsets.UTF_8);
        String marker = tabId == null ? "" : tabId.trim();
        if (!marker.isEmpty() && xml.contains(marker)) {
            return existing;
        }
        String tabXml = extractTabXml(new String(incoming, StandardCharsets.UTF_8));
        if (tabXml.isEmpty()) {
            return incoming;
        }
        int close = xml.indexOf("</tabs>");
        if (close < 0) {
            return incoming;
        }
        return (xml.substring(0, close) + tabXml + xml.substring(close))
                .getBytes(StandardCharsets.UTF_8);
    }

    static byte[] mergeCustomUiReplaceSameTab(byte[] existing, byte[] incoming, String tabId) {
        if (incoming == null || incoming.length == 0) {
            return existing;
        }
        if (existing == null || existing.length == 0) {
            return incoming;
        }
        String xml = new String(existing, StandardCharsets.UTF_8);
        String marker = tabId == null ? "" : tabId.trim();
        String tabXml = extractTabXml(new String(incoming, StandardCharsets.UTF_8));
        if (!marker.isEmpty()) {
            String replaced = replaceTabById(xml, marker, tabXml);
            if (replaced != null) {
                return replaced.getBytes(StandardCharsets.UTF_8);
            }
        }
        return mergeCustomUi(existing, incoming, tabId);
    }

    private static String replaceTabById(String xml, String tabId, String tabXml) {
        if (xml == null || tabXml == null || tabXml.isEmpty()) {
            return null;
        }
        String needle = "id=\"" + tabId + "\"";
        int idAt = xml.indexOf(needle);
        if (idAt < 0) {
            return null;
        }
        int start = xml.lastIndexOf("<tab ", idAt);
        int end = xml.indexOf("</tab>", idAt);
        if (start < 0 || end < 0 || end < start) {
            return null;
        }
        return xml.substring(0, start) + tabXml + xml.substring(end + "</tab>".length());
    }

    private static String extractTabXml(String customUiXml) {
        if (customUiXml == null) {
            return "";
        }
        int start = customUiXml.indexOf("<tab ");
        int end = customUiXml.indexOf("</tab>");
        if (start < 0 || end < 0 || end < start) {
            return "";
        }
        return customUiXml.substring(start, end + "</tab>".length());
    }

    private static byte[] patchContentTypes(byte[] existing, boolean withRibbon) {
        String xml = new String(existing, StandardCharsets.UTF_8);
        xml = xml.replace(XLSX_MAIN, XLSM_MAIN);
        if (!xml.contains("vbaProject.bin")) {
            int close = xml.indexOf("</Types>");
            if (close >= 0) {
                xml = xml.substring(0, close) + VBA_OVERRIDE + xml.substring(close);
            }
        }
        if (withRibbon && !xml.contains("customUI14.xml")) {
            int close = xml.indexOf("</Types>");
            if (close >= 0) {
                xml = xml.substring(0, close) + CUSTOM_UI_OVERRIDE + xml.substring(close);
            }
        }
        return xml.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] patchRootRels(byte[] existing) {
        String xml = new String(existing, StandardCharsets.UTF_8);
        if (xml.contains(CUSTOM_UI_REL)) {
            return existing;
        }
        int close = xml.indexOf("</Relationships>");
        if (close < 0) {
            return existing;
        }
        int nextId = nextRelId(xml);
        String rel = "<Relationship Id=\"rId" + nextId + "\" Type=\"" + CUSTOM_UI_REL
                + "\" Target=\"customUI/customUI14.xml\"/>";
        return (xml.substring(0, close) + rel + xml.substring(close)).getBytes(StandardCharsets.UTF_8);
    }

    static byte[] stampMacroMeta(byte[] workbook, String packId, String rev, String apiBase)
            throws IOException {
        Map<String, byte[]> entries = readZip(workbook);
        byte[] xmlBytes = entries.get(WORKBOOK_XML);
        if (xmlBytes == null) {
            throw new IllegalArgumentException("这份文件不是可改的工作簿");
        }
        String xml = new String(xmlBytes, StandardCharsets.UTF_8);
        String currentPack = readDefinedName(xml, "MiMacroPack");
        xml = patchDefinedName(xml, packRevName(packId), rev);
        xml = patchDefinedName(xml, "MiApiBase", apiBase);
        if (currentPack.isEmpty() || currentPack.equals(packId)) {
            xml = patchDefinedName(xml, "MiMacroPack", packId);
            xml = patchDefinedName(xml, "MiMacroRev", rev);
        }
        entries.put(WORKBOOK_XML, xml.getBytes(StandardCharsets.UTF_8));
        return writeZip(entries);
    }

    static String packRevName(String packId) {
        String id = packId == null ? "" : packId.trim();
        return "MiRev_" + id;
    }

    static String readDefinedName(String xml, String name) {
        if (xml == null || name == null || name.trim().isEmpty()) {
            return "";
        }
        Matcher matcher = Pattern.compile(
                "<definedName name=\"" + Pattern.quote(name.trim()) + "\">(.*?)</definedName>",
                Pattern.DOTALL).matcher(xml);
        if (!matcher.find()) {
            return "";
        }
        String raw = matcher.group(1) == null ? "" : matcher.group(1).trim();
        if (raw.startsWith("\"") && raw.endsWith("\"") && raw.length() >= 2) {
            raw = raw.substring(1, raw.length() - 1).replace("\"\"", "\"");
        }
        return raw.trim();
    }

    static String patchDefinedName(String xml, String name, String value) {
        if (xml == null || xml.isEmpty() || name == null || name.trim().isEmpty()) {
            return xml;
        }
        String safeName = name.trim();
        String text = value == null ? "" : value.trim();
        String formula = "\"" + escapeDefinedName(text) + "\"";
        String entry = "<definedName name=\"" + safeName + "\">" + formula + "</definedName>";
        String out = xml.replaceAll("(?s)<definedName name=\"" + Pattern.quote(safeName) + "\">.*?</definedName>", "");
        out = out.replaceAll("<definedNames\\s*/>", "<definedNames></definedNames>");
        int namesClose = out.indexOf("</definedNames>");
        if (namesClose >= 0) {
            return out.substring(0, namesClose) + entry + out.substring(namesClose);
        }
        int bookClose = out.lastIndexOf("</workbook>");
        if (bookClose < 0) {
            return out;
        }
        return out.substring(0, bookClose) + "<definedNames>" + entry + "</definedNames>" + out.substring(bookClose);
    }

    private static String escapeDefinedName(String value) {
        return value.replace("\"", "\"\"");
    }

    private static byte[] patchWorkbookXml(byte[] existing) {
        String xml = new String(existing, StandardCharsets.UTF_8);
        if (workbookPrHasCodeName(xml)) {
            return existing;
        }
        if (xml.contains("<workbookPr/>")) {
            xml = xml.replace("<workbookPr/>", "<workbookPr codeName=\"ThisWorkbook\"/>");
        } else if (xml.contains("<workbookPr ")) {
            xml = xml.replace("<workbookPr ", "<workbookPr codeName=\"ThisWorkbook\" ");
        } else if (xml.contains("<workbookPr>")) {
            xml = xml.replace("<workbookPr>", "<workbookPr codeName=\"ThisWorkbook\">");
        } else {
            int start = xml.indexOf("<workbook ");
            if (start < 0) {
                start = xml.indexOf("<workbook>");
            }
            if (start < 0) {
                return existing;
            }
            int end = xml.indexOf('>', start);
            if (end < 0) {
                return existing;
            }
            xml = xml.substring(0, end + 1)
                    + "<workbookPr codeName=\"ThisWorkbook\"/>"
                    + xml.substring(end + 1);
        }
        return xml.getBytes(StandardCharsets.UTF_8);
    }

    private static boolean workbookPrHasCodeName(String xml) {
        int at = xml.indexOf("<workbookPr");
        if (at < 0) {
            return false;
        }
        int end = xml.indexOf('>', at);
        if (end < 0) {
            return false;
        }
        return xml.substring(at, end).contains("codeName=");
    }

    private static byte[] patchWorkbookRels(byte[] existing) {
        String xml = new String(existing, StandardCharsets.UTF_8);
        if (xml.contains(VBA_REL_TYPE)) {
            return existing;
        }
        int close = xml.indexOf("</Relationships>");
        if (close < 0) {
            return existing;
        }
        int nextId = nextRelId(xml);
        String rel = "<Relationship Id=\"rId" + nextId + "\" Type=\"" + VBA_REL_TYPE
                + "\" Target=\"vbaProject.bin\"/>";
        return (xml.substring(0, close) + rel + xml.substring(close)).getBytes(StandardCharsets.UTF_8);
    }

    private static int nextRelId(String xml) {
        int nextId = 1;
        Matcher matcher = REL_ID_PATTERN.matcher(xml);
        while (matcher.find()) {
            nextId = Math.max(nextId, Integer.parseInt(matcher.group(1)) + 1);
        }
        return nextId;
    }

    private static Map<String, byte[]> readZip(byte[] zip) throws IOException {
        Map<String, byte[]> map = new LinkedHashMap<>();
        ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zip));
        try {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (!entry.isDirectory()) {
                    map.put(entry.getName(), readAll(zis));
                }
            }
        } finally {
            zis.close();
        }
        return map;
    }

    private static byte[] writeZip(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ZipOutputStream zos = new ZipOutputStream(bos);
        try {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(entry.getKey()));
                if (entry.getValue() != null) {
                    zos.write(entry.getValue());
                }
                zos.closeEntry();
            }
        } finally {
            zos.close();
        }
        return bos.toByteArray();
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) >= 0) {
            if (n > 0) {
                bos.write(buf, 0, n);
            }
        }
        return bos.toByteArray();
    }
}
