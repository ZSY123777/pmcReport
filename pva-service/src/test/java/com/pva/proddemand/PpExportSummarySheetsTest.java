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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpExportSummarySheetsTest {

    @BeforeAll
    static void relaxZipBombCheck() {
        ZipSecureFile.setMinInflateRatio(0.001);
    }

    @Test
    void applyZip_trimsTrailingCellsOnWeeklyPivotSheet() throws Exception {
        Map<String, byte[]> zip = readZip(PpBundledTemplateResource.loadPlainBytes());
        PpExportSummarySheets.applyZip(zip);
        String pivot = new String(zip.get("xl/pivotTables/pivotTable2.xml"), StandardCharsets.UTF_8);
        Matcher loc = Pattern.compile("location ref=\"([A-Z]+)(\\d+):([A-Z]+)(\\d+)\"").matcher(pivot);
        assertTrue(loc.find(), pivot);
        int topRow = Integer.parseInt(loc.group(2));
        int endCol = col1(loc.group(3));
        int bottomRow = Integer.parseInt(loc.group(4));
        String sheetPath = null;
        for (String key : zip.keySet()) {
            if (key.startsWith("xl/worksheets/_rels/sheet") && key.endsWith(".xml.rels")) {
                String rels = new String(zip.get(key), StandardCharsets.UTF_8);
                if (rels.contains("pivotTable2.xml")) {
                    sheetPath = key.replace("/_rels/", "/").replace(".rels", "");
                    break;
                }
            }
        }
        assertNotNull(sheetPath);
        String sheet = new String(zip.get(sheetPath), StandardCharsets.UTF_8);
        Matcher bad = Pattern.compile("\\br=\"([A-Z]+)(\\d+)\"").matcher(sheet);
        while (bad.find()) {
            int row = Integer.parseInt(bad.group(2));
            if (row < topRow || row > bottomRow) {
                continue;
            }
            int col = col1(bad.group(1));
            assertTrue(col <= endCol,
                    "ghost cell " + bad.group(0) + " beyond pivot end col " + endCol + " on " + sheetPath);
        }
    }

    @Test
    void applyZip_pivotLocationMatchesDataFieldCount() throws Exception {
        Map<String, byte[]> zip = readZip(PpBundledTemplateResource.loadPlainBytes());
        PpExportSummarySheets.applyZip(zip);
        String pivot = new String(zip.get("xl/pivotTables/pivotTable2.xml"), StandardCharsets.UTF_8);
        Matcher loc = Pattern.compile("location ref=\"([A-Z]+)(\\d+):([A-Z]+)(\\d+)\"").matcher(pivot);
        Matcher df = Pattern.compile("<dataFields count=\"(\\d+)\">").matcher(pivot);
        Matcher fdc = Pattern.compile("firstDataCol=\"(\\d+)\"").matcher(pivot);
        assertTrue(loc.find() && df.find() && fdc.find(), pivot);
        int startCol = col1(loc.group(1));
        int endCol = col1(loc.group(3));
        int count = Integer.parseInt(df.group(1));
        int firstData = Integer.parseInt(fdc.group(1));
        assertEquals(startCol + firstData + count - 1, endCol,
                "pivot location width must match dataFields count");
    }

    private static int col1(String letters) {
        int n = 0;
        for (int i = 0; i < letters.length(); i++) {
            n = n * 26 + (letters.charAt(i) - 'A' + 1);
        }
        return n;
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
        assertPivotDataFieldsMatchCache(zip);
        assertPivotDataFlagsMatchDataFields(pivot);
    }

    @Test
    void summaryHidesNumericDateDuplicateWeeks() throws Exception {
        try (org.apache.poi.xssf.usermodel.XSSFWorkbook wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
            org.apache.poi.ss.usermodel.Sheet sh = wb.createSheet("总结");
            org.apache.poi.ss.usermodel.Row head = sh.createRow(2);
            head.createCell(19).setCellValue("9/1");
            org.apache.poi.ss.usermodel.Cell dup = head.createCell(67);
            dup.setCellValue(46266);
            PpExportSummarySheets.applySummarySheet(sh);
            assertTrue(!sh.isColumnHidden(19), "short week header stays");
            assertTrue(sh.isColumnHidden(67), "date-serial duplicate week must be hidden");
        }
    }

    /** 每个 dataField 的 fld 在 pivotFields 上必须有 dataField="1"，否则 Excel 修复透视。 */
    private static void assertPivotDataFlagsMatchDataFields(String pivot) {
        java.util.Set<Integer> flds = new java.util.HashSet<>();
        Matcher block = Pattern.compile("<dataFields count=\"\\d+\">(.*?)</dataFields>", Pattern.DOTALL).matcher(pivot);
        assertTrue(block.find());
        Matcher df = Pattern.compile("fld=\"(\\d+)\"").matcher(block.group(1));
        while (df.find()) {
            flds.add(Integer.parseInt(df.group(1)));
        }
        int bodyStart = pivot.indexOf("<pivotFields");
        bodyStart = pivot.indexOf('>', bodyStart);
        int bodyEnd = pivot.indexOf("</pivotFields>", bodyStart);
        String body = pivot.substring(bodyStart + 1, bodyEnd);
        Matcher pf = Pattern.compile("<pivotField\\b[^>]*>").matcher(body);
        int idx = 0;
        int flagged = 0;
        while (pf.find()) {
            boolean on = pf.group().contains("dataField=\"");
            if (on) {
                flagged++;
            }
            assertEquals(flds.contains(idx), on, "pivotField " + idx + " dataField flag");
            idx++;
        }
        assertEquals(flds.size(), flagged);
    }

    /** dataField 名与 fld 必须与 pivotCacheDefinition4 一致，否则 Excel 会弹修复。 */
    static void assertPivotDataFieldsMatchCache(Map<String, byte[]> zip) {
        String cache = new String(zip.get("xl/pivotCache/pivotCacheDefinition4.xml"), StandardCharsets.UTF_8);
        String pivot = new String(zip.get("xl/pivotTables/pivotTable2.xml"), StandardCharsets.UTF_8);
        Map<Integer, String> cacheNames = new LinkedHashMap<>();
        Matcher cf = Pattern.compile("<cacheField name=\"([^\"]+)\"").matcher(cache);
        int fld = 0;
        while (cf.find()) {
            cacheNames.put(fld++, cf.group(1));
        }
        Matcher block = Pattern.compile("<dataFields count=\"\\d+\">(.*?)</dataFields>", Pattern.DOTALL).matcher(pivot);
        assertTrue(block.find(), "missing dataFields");
        Matcher df = Pattern.compile("<dataField name=\"([^\"]+)\" fld=\"(\\d+)\"").matcher(block.group(1));
        while (df.find()) {
            int idx = Integer.parseInt(df.group(2));
            String expected = cacheNames.get(idx);
            assertEquals(expected, df.group(1), "dataField name must match cacheField at fld " + idx);
        }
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
