package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * POI 写出 xlsm 时可能丢失 {@code xl/vbaProject.bin}；天数行公式依赖
 * {@code BottleneckPeriodSpanDays} 等 UDF，须从原文件补回宏工程。
 */
public final class BottleneckXlsmMacroPreserver {

    private static final String VBA_BIN = "xl/vbaProject.bin";
    private static final String CONTENT_TYPES = "[Content_Types].xml";
    private static final String WORKBOOK_RELS = "xl/_rels/workbook.xml.rels";
    private static final String VBA_OVERRIDE =
            "<Override PartName=\"/xl/vbaProject.bin\" "
                    + "ContentType=\"application/vnd.ms-office.vbaProject\"/>";
    private static final String VBA_REL_TYPE =
            "http://schemas.microsoft.com/office/2006/relationships/vbaProject";
    private static final Pattern REL_ID_PATTERN = Pattern.compile("Id=\"rId(\\d+)\"");

    private BottleneckXlsmMacroPreserver() {
    }

    public static byte[] restoreMacroProjectIfMissing(byte[] originalXlsm, byte[] written) throws IOException {
        if (originalXlsm == null || written == null) {
            return written;
        }
        if (!BottleneckExcelUtils.zipContainsEntry(originalXlsm, VBA_BIN)) {
            return written;
        }
        if (BottleneckExcelUtils.zipContainsEntry(written, VBA_BIN)) {
            return written;
        }
        Map<String, byte[]> out = readZipEntries(written);
        out.put(VBA_BIN, readZipEntry(originalXlsm, VBA_BIN));
        out.put(CONTENT_TYPES, patchContentTypes(out.get(CONTENT_TYPES)));
        out.put(WORKBOOK_RELS, patchWorkbookRels(out.get(WORKBOOK_RELS)));
        return writeZip(out);
    }

    private static byte[] patchContentTypes(byte[] existing) {
        String xml = existing == null ? "" : new String(existing, StandardCharsets.UTF_8);
        if (xml.contains("vbaProject.bin")) {
            return existing;
        }
        int close = xml.indexOf("</Types>");
        if (close < 0) {
            return existing;
        }
        String patched = xml.substring(0, close) + VBA_OVERRIDE + xml.substring(close);
        return patched.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] patchWorkbookRels(byte[] existing) {
        String xml = existing == null ? "" : new String(existing, StandardCharsets.UTF_8);
        if (xml.contains(VBA_REL_TYPE)) {
            return existing;
        }
        int close = xml.indexOf("</Relationships>");
        if (close < 0) {
            return existing;
        }
        int nextId = 1;
        Matcher m = REL_ID_PATTERN.matcher(xml);
        while (m.find()) {
            nextId = Math.max(nextId, Integer.parseInt(m.group(1)) + 1);
        }
        String rel = "<Relationship Id=\"rId" + nextId + "\" Type=\"" + VBA_REL_TYPE
                + "\" Target=\"vbaProject.bin\"/>";
        String patched = xml.substring(0, close) + rel + xml.substring(close);
        return patched.getBytes(StandardCharsets.UTF_8);
    }

    private static Map<String, byte[]> readZipEntries(byte[] zip) throws IOException {
        Map<String, byte[]> map = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (!e.isDirectory()) {
                    map.put(e.getName(), zis.readAllBytes());
                }
            }
        }
        return map;
    }

    private static byte[] readZipEntry(byte[] zip, String name) throws IOException {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zip))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (name.equals(e.getName())) {
                    return zis.readAllBytes();
                }
            }
        }
        throw new IOException("zip entry missing: " + name);
    }

    private static byte[] writeZip(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos)) {
            for (Map.Entry<String, byte[]> e : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
        return bos.toByteArray();
    }
}
