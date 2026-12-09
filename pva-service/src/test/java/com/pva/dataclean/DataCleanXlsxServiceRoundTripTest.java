package com.pva.dataclean;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataCleanXlsxServiceRoundTripTest {

    @Test
    void cleanPreservesWorksheetStructure() throws Exception {
        Path src = Path.of("data/rd-consume/202611.xlsx");
        if (!Files.isRegularFile(src)) {
            return;
        }
        int cellsBefore = worksheetCellCount(src, "xl/worksheets/sheet1.xml");
        int valuesBefore = worksheetValueCount(src, "xl/worksheets/sheet1.xml");
        DataCleanXlsxService svc = new DataCleanXlsxService();
        Path out = Files.createTempFile("dc-rt-", ".xlsx");
        try {
            try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                svc.clean(src, bos);
                Files.write(out, bos.toByteArray());
            }
            assertSheetStructure(out, "xl/worksheets/sheet1.xml", cellsBefore, valuesBefore);
            try (ZipFile zf = new ZipFile(out.toFile())) {
                byte[] extra = zf.getEntry("xl/worksheets/sheet1.xml").getExtra();
                assertTrue(extra == null || extra.length == 0,
                        "Excel 会拒绝带 Zip64 扩展的小表, extra=" + (extra == null ? 0 : extra.length));
            }
            assertTrue(out.toFile().length() > 1024 * 1024, "cleaned zip too small");
        } finally {
            Files.deleteIfExists(out);
        }
    }

    @Test
    void cleanWorksheetAlonePreservesStructure() throws Exception {
        Path src = Path.of("data/rd-consume/202611.xlsx");
        if (!Files.isRegularFile(src)) {
            return;
        }
        int cellsBefore = worksheetCellCount(src, "xl/worksheets/sheet1.xml");
        int valuesBefore = worksheetValueCount(src, "xl/worksheets/sheet1.xml");
        Path xmlOut = Files.createTempFile("dc-ws-", ".xml");
        DataCleanXlsxService svc = new DataCleanXlsxService();
        java.lang.reflect.Method m = DataCleanXlsxService.class.getDeclaredMethod(
                "cleanWorksheetFromZipEntry",
                org.apache.commons.compress.archivers.zip.ZipFile.class,
                org.apache.commons.compress.archivers.zip.ZipArchiveEntry.class,
                java.io.OutputStream.class, String.class, int[].class);
        m.setAccessible(true);
        String name = "xl/worksheets/sheet1.xml";
        try (org.apache.commons.compress.archivers.zip.ZipFile zf =
                     new org.apache.commons.compress.archivers.zip.ZipFile(src.toFile());
             java.io.OutputStream os = Files.newOutputStream(xmlOut)) {
            m.invoke(svc, zf, zf.getEntry(name), os, "sheet1", new int[]{0, 0, 0, 0, 0});
        }
        byte[] xml = Files.readAllBytes(xmlOut);
        assertSheetXmlBytes(xml, cellsBefore, valuesBefore);
        Files.deleteIfExists(xmlOut);
    }

    static int worksheetCellCount(Path xlsx, String entry) throws Exception {
        try (ZipFile zf = new ZipFile(xlsx.toFile())) {
            return cellCountInSheet(zf.getInputStream(zf.getEntry(entry)).readAllBytes());
        }
    }

    static int worksheetValueCount(Path xlsx, String entry) throws Exception {
        try (ZipFile zf = new ZipFile(xlsx.toFile())) {
            return countToken(zf.getInputStream(zf.getEntry(entry)).readAllBytes(), "<v>");
        }
    }

    static void assertSheetStructure(Path xlsx, String entry, int cellsBefore, int valuesBefore)
            throws Exception {
        try (ZipFile zf = new ZipFile(xlsx.toFile())) {
            assertSheetXmlBytes(zf.getInputStream(zf.getEntry(entry)).readAllBytes(),
                    cellsBefore, valuesBefore);
        }
    }

    static void assertSheetXmlBytes(byte[] xml, int cellsBefore, int valuesBefore) {
        String text = new String(xml, StandardCharsets.UTF_8);
        assertTrue(text.contains("</worksheet>"), "missing worksheet end");
        assertTrue(text.contains("</sheetData>"), "missing sheetData end");
        int sd = text.indexOf("<sheetData");
        int se = text.indexOf("</sheetData>", sd);
        String body = text.substring(sd, se);
        assertFalse(body.contains("<f"), "formula tags remain in sheetData");
        assertEquals(cellsBefore, cellCountInSheet(xml),
                "cell count changed after clean");
        int valuesAfter = countToken(xml, "<v>") + countToken(xml, "<is><t");
        assertTrue(valuesAfter >= valuesBefore,
                "values or text dropped: before=" + valuesBefore + " after=" + valuesAfter);
    }

    static int countToken(byte[] xml, String token) {
        byte[] t = token.getBytes(StandardCharsets.US_ASCII);
        int n = 0;
        outer:
        for (int i = 0; i + t.length <= xml.length; i++) {
            for (int j = 0; j < t.length; j++) {
                if (xml[i + j] != t[j]) {
                    continue outer;
                }
            }
            n++;
        }
        return n;
    }

    static int cellCountInSheet(byte[] xml) {
        int n = 0;
        int i = 0;
        while (i < xml.length - 2) {
            if (xml[i] == '<' && xml[i + 1] == 'c'
                    && (xml[i + 2] == ' ' || xml[i + 2] == '>')) {
                n++;
            }
            i++;
        }
        return n;
    }
}