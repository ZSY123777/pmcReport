package com.poi.modelprodsales;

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
 * 把独立稿里的「按映射排序整组数据」和「生成汇总」写进上传的 xlsx/xlsm。
 * 用 vbaProject-standalone.bin，不走生成，也不换掉生成用的 vbaProject.bin。
 * 整份宏工程会被换成这一份；原来工作簿里的其他宏不会保留。
 */
public final class ModelProdSalesStandaloneMacroInject {

    private static final String RESOURCE = "/modelprodsales/vbaProject-standalone.bin";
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
    private static final String CUSTOM_UI_XML =
            "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                    + "<customUI xmlns=\"http://schemas.microsoft.com/office/2009/07/customui\">"
                    + "<ribbon><tabs>"
                    + "<tab id=\"tabMpsExec\" label=\"产销宏\" insertAfterMso=\"TabHome\">"
                    + "<group id=\"grpMpsExec\" label=\"执行\">"
                    + "<button id=\"btnMpsSort\" label=\"按映射排序\" imageMso=\"SortAscending\" onAction=\"MpsRunSort\"/>"
                    + "<button id=\"btnMpsSum\" label=\"生成汇总\" imageMso=\"TableInsert\" onAction=\"MpsRunSummary\"/>"
                    + "</group></tab></tabs></ribbon></customUI>";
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

    private ModelProdSalesStandaloneMacroInject() {
    }

    public static byte[] inject(byte[] workbook) throws IOException {
        if (workbook == null || workbook.length < 4
                || workbook[0] != 'P' || workbook[1] != 'K') {
            throw new IllegalArgumentException("请上传未加密的 xlsx 或 xlsm");
        }
        byte[] bin = readResource();
        Map<String, byte[]> entries = readZip(workbook);
        if (entries.get(CONTENT_TYPES) == null || entries.get(WORKBOOK_RELS) == null) {
            throw new IllegalArgumentException("这份文件不是可改的工作簿");
        }
        entries.put(VBA_BIN, bin);
        if (!entries.containsKey(CUSTOM_UI)) {
            entries.put(CUSTOM_UI, CUSTOM_UI_XML.getBytes(StandardCharsets.UTF_8));
        }
        entries.put(CONTENT_TYPES, patchContentTypes(entries.get(CONTENT_TYPES)));
        entries.put(WORKBOOK_RELS, patchWorkbookRels(entries.get(WORKBOOK_RELS)));
        if (entries.get(ROOT_RELS) != null) {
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
            return "注入宏.xlsm";
        }
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        return base + ".xlsm";
    }

    private static byte[] readResource() throws IOException {
        InputStream in = ModelProdSalesStandaloneMacroInject.class.getResourceAsStream(RESOURCE);
        if (in == null) {
            throw new IllegalStateException("缺少独立宏资源 modelprodsales/vbaProject-standalone.bin");
        }
        try {
            return readAll(in);
        } finally {
            in.close();
        }
    }

    private static byte[] patchContentTypes(byte[] existing) {
        String xml = new String(existing, StandardCharsets.UTF_8);
        xml = xml.replace(XLSX_MAIN, XLSM_MAIN);
        if (!xml.contains("vbaProject.bin")) {
            int close = xml.indexOf("</Types>");
            if (close >= 0) {
                xml = xml.substring(0, close) + VBA_OVERRIDE + xml.substring(close);
            }
        }
        if (!xml.contains("customUI14.xml")) {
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
        int nextId = 1;
        Matcher matcher = REL_ID_PATTERN.matcher(xml);
        while (matcher.find()) {
            nextId = Math.max(nextId, Integer.parseInt(matcher.group(1)) + 1);
        }
        String rel = "<Relationship Id=\"rId" + nextId + "\" Type=\"" + CUSTOM_UI_REL
                + "\" Target=\"customUI/customUI14.xml\"/>";
        return (xml.substring(0, close) + rel + xml.substring(close)).getBytes(StandardCharsets.UTF_8);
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

    /** 只看 workbookPr 上的 codeName。fileVersion 里的 guid 不能代替 ThisWorkbook。 */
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
        int nextId = 1;
        Matcher matcher = REL_ID_PATTERN.matcher(xml);
        while (matcher.find()) {
            nextId = Math.max(nextId, Integer.parseInt(matcher.group(1)) + 1);
        }
        String rel = "<Relationship Id=\"rId" + nextId + "\" Type=\"" + VBA_REL_TYPE
                + "\" Target=\"vbaProject.bin\"/>";
        return (xml.substring(0, close) + rel + xml.substring(close)).getBytes(StandardCharsets.UTF_8);
    }

    private static Map<String, byte[]> readZip(byte[] zip) throws IOException {
        Map<String, byte[]> map = new LinkedHashMap<String, byte[]>();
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
