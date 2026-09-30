package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 扫描 admin 真实导出文件（由 curl 预生成）的 OOXML 健康度。 */
class BnAdminExportScanTest {

    @Test
    void adminExportHasNoBrokenFormulaXml() throws Exception {
        Path path = Path.of("target", "bn-admin-export.xlsx");
        assertTrue(Files.isRegularFile(path), "run: curl -o target/bn-admin-export.xlsx "
                + "\"http://127.0.0.1:8082/pva-api/bottleneck-detail/export?mc=admin\"");
        byte[] bytes = Files.readAllBytes(path);
        assertTrue(bytes.length > 1_000_000, "export too small: " + bytes.length);
        int siTotal = 0;
        int sharedTotal = 0;
        int emptyFTotal = 0;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                String name = e.getName();
                if (!name.startsWith("xl/worksheets/sheet") || !name.endsWith(".xml")) {
                    continue;
                }
                String xml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                int si = count(xml, "si=\"");
                int shared = count(xml, "t=\"shared\"");
                int emptyF = count(xml, "<f/>");
                siTotal += si;
                sharedTotal += shared;
                emptyFTotal += emptyF;
                assertFalse(staleA1DimensionWithCells(xml),
                        "dimension ref=A1 but sheet has data: " + name);
                if (name.compareTo("xl/worksheets/sheet10.xml") >= 0
                        && name.compareTo("xl/worksheets/sheet20.xml") <= 0) {
                    assertFalse(xml.contains("<f/>"), "empty formula in " + name);
                    assertFalse(xml.contains("t=\"shared\""), "shared in " + name);
                    assertTrue(xml.contains("<f"), "no formulas in " + name);
                    assertFalse(xml.contains("_xlpm.&quot;"), "broken LET string in " + name);
                    assertFalse(xml.contains("_xlpm.\"2"), "broken LET plant array in " + name);
                    System.out.println(name + " formulas=" + count(xml, "<f") + " si=" + si + " @=" + count(xml, "@"));
                }
            }
        }
        assertEquals(0, siTotal, "si= remains in worksheets");
        assertEquals(0, sharedTotal, "shared formulas remain");
        assertEquals(0, emptyFTotal, "empty <f/> remains");
        assertFalse(BnZipXlsxFinisher.containsCalcChain(bytes));
        assertTrue(hasThemePart(bytes), "export must include xl/theme for indexed colors");
        assertTrue(hasManualCalcPr(bytes), "workbook calcPr manual/fullCalcOnLoad=0");
        assertTrue(hasCellStyles(bytes), "styles.xml must include default cellStyles for Excel");
    }

    private static boolean hasCellStyles(byte[] zipBytes) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (!"xl/styles.xml".equals(e.getName())) {
                    continue;
                }
                String xml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                return xml.contains("<cellStyles") && xml.contains("name=\"Normal\"");
            }
        }
        return false;
    }

    private static boolean hasThemePart(byte[] zipBytes) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (BnOfficeOpenXmlPackaging.THEME_ENTRY.equals(e.getName())) {
                    return zis.readAllBytes().length > 100;
                }
            }
        }
        return false;
    }

    private static boolean hasManualCalcPr(byte[] zipBytes) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (!"xl/workbook.xml".equals(e.getName())) {
                    continue;
                }
                String xml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                return xml.contains("calcMode=\"manual\"") && xml.contains("fullCalcOnLoad=\"0\"");
            }
        }
        return false;
    }

    private static boolean staleA1DimensionWithCells(String xml) {
        if (!xml.contains("<c ") || !xml.contains("<dimension ref=\"A1\"")) {
            return false;
        }
        int cStart = xml.indexOf("<c r=\"");
        if (cStart < 0) {
            return false;
        }
        int q = xml.indexOf('"', cStart + 6);
        if (q <= cStart + 6) {
            return false;
        }
        String addr = xml.substring(cStart + 6, q);
        return !"A1".equals(addr);
    }

    private static int count(String s, String needle) {
        int n = 0;
        int i = 0;
        while ((i = s.indexOf(needle, i)) >= 0) {
            n++;
            i += needle.length();
        }
        return n;
    }
}
