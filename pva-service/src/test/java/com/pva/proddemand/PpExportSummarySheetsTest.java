package com.pva.proddemand;

import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpExportSummarySheetsTest {

    @BeforeAll
    static void relaxZipBombCheck() {
        ZipSecureFile.setMinInflateRatio(0.001);
    }

    @Test
    void applyZip_extendsPivotThroughReportWindowEnd() throws Exception {
        Map<String, byte[]> zip = readZip(PpBundledTemplateResource.loadPlainBytes());
        PpExportSummarySheets.applyZip(zip);
        byte[] finished = writeZip(zip);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(finished))) {
            assertTrue(wb.getNumberOfSheets() > 0);
        }
        String pivot = new String(zip.get("xl/pivotTables/pivotTable2.xml"), StandardCharsets.UTF_8);
        assertTrue(pivot.contains("2026/11/1"), "pivot dataFields should include 2026/11/1: " + pivot);
        Matcher colItems = Pattern.compile("<colItems count=\"(\\d+)\">").matcher(pivot);
        Matcher dataFields = Pattern.compile("<dataFields count=\"(\\d+)\">").matcher(pivot);
        assertTrue(colItems.find() && dataFields.find(), pivot);
        assertEquals(Integer.parseInt(dataFields.group(1)), Integer.parseInt(colItems.group(1)),
                "colItems count must match dataFields");
        assertTrue(Integer.parseInt(dataFields.group(1)) > 8, "should extend beyond template 8 weeks");
    }

    private static Map<String, byte[]> readZip(byte[] xlsx) throws Exception {
        Map<String, byte[]> zip = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                zip.put(e.getName(), zis.readAllBytes());
            }
        }
        return zip;
    }

    private static byte[] writeZip(Map<String, byte[]> zip) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(out)) {
            for (Map.Entry<String, byte[]> e : zip.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
        return out.toByteArray();
    }
}
