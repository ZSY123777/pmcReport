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
 * 把填写模板宏写进一份只有数值的 xlsx。用 vbaProject-fill-template.bin，
 * 不换生成用的 vbaProject.bin，也不换独立排序宏。
 */
public final class ModelProdSalesFillTemplateMacroInject {

    private static final String RESOURCE = "/modelprodsales/vbaProject-fill-template.bin";
    private static final String VBA_BIN = "xl/vbaProject.bin";
    private static final String CONTENT_TYPES = "[Content_Types].xml";
    private static final String WORKBOOK_RELS = "xl/_rels/workbook.xml.rels";
    private static final String WORKBOOK_XML = "xl/workbook.xml";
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

    private ModelProdSalesFillTemplateMacroInject() {
    }

    public static byte[] inject(byte[] workbook) throws IOException {
        if (workbook == null || workbook.length < 4
                || workbook[0] != 'P' || workbook[1] != 'K') {
            throw new IllegalArgumentException("模板内容不是可打开的工作簿");
        }
        byte[] bin = readResource();
        Map<String, byte[]> entries = readZip(workbook);
        if (entries.get(CONTENT_TYPES) == null || entries.get(WORKBOOK_RELS) == null) {
            throw new IllegalArgumentException("这份文件不是可改的工作簿");
        }
        entries.put(VBA_BIN, bin);
        entries.put(CONTENT_TYPES, patchContentTypes(entries.get(CONTENT_TYPES)));
        entries.put(WORKBOOK_RELS, patchWorkbookRels(entries.get(WORKBOOK_RELS)));
        if (entries.get(WORKBOOK_XML) != null) {
            entries.put(WORKBOOK_XML, patchWorkbookXml(entries.get(WORKBOOK_XML)));
        }
        return writeZip(entries);
    }

    private static byte[] readResource() throws IOException {
        InputStream in = ModelProdSalesFillTemplateMacroInject.class.getResourceAsStream(RESOURCE);
        if (in == null) {
            throw new IllegalStateException("缺少填写模板宏 modelprodsales/vbaProject-fill-template.bin");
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
        return xml.getBytes(StandardCharsets.UTF_8);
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
