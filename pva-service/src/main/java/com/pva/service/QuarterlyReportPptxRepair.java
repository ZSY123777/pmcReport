package com.pva.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** 修复 POI XSLFTable 偶发写入的行高 2147483647，避免 PowerPoint 报「内容有问题」。 */
final class QuarterlyReportPptxRepair {

    private QuarterlyReportPptxRepair() {}

    static byte[] patchTableRowHeights(byte[] pptx) throws IOException {
        if (pptx == null || pptx.length < 4 || pptx[0] != 'P' || pptx[1] != 'K') {
            return pptx;
        }
        java.nio.file.Path tmp = java.nio.file.Files.createTempFile("qr-ppt-repair-", ".pptx");
        try {
            java.nio.file.Files.write(tmp, pptx);
            try (ZipFile zf = new ZipFile(tmp.toFile());
                    ByteArrayOutputStream bout = new ByteArrayOutputStream();
                    ZipOutputStream zout = new ZipOutputStream(bout)) {
                Enumeration<? extends ZipEntry> entries = zf.entries();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    byte[] data;
                    try (InputStream in = zf.getInputStream(entry)) {
                        data = readAll(in);
                    }
                    String name = entry.getName();
                    if (name.startsWith("ppt/slides/slide") && name.endsWith(".xml")) {
                        String xml = new String(data, StandardCharsets.UTF_8);
                        if (xml.contains("2147483647")) {
                            // POI XSLFTable 行高/Extents 偶发写入 Integer.MAX_VALUE，PowerPoint 会报内容损坏
                            xml = xml.replace("2147483647", "280000");
                            data = xml.getBytes(StandardCharsets.UTF_8);
                        }
                    }
                    ZipEntry outEntry = new ZipEntry(name);
                    outEntry.setTime(entry.getTime());
                    zout.putNextEntry(outEntry);
                    zout.write(data);
                    zout.closeEntry();
                }
                zout.finish();
                return bout.toByteArray();
            }
        } finally {
            java.nio.file.Files.deleteIfExists(tmp);
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        byte[] chunk = new byte[8192];
        int n;
        while ((n = in.read(chunk)) >= 0) {
            buf.write(chunk, 0, n);
        }
        return buf.toByteArray();
    }
}
