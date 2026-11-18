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
            // 窗口内短表头（本月）保持可见；右侧日期序列脏列隐藏
            java.time.LocalDate inWindow = PpWeekWindow.today().withDayOfMonth(1);
            head.createCell(19).setCellValue(inWindow.getMonthValue() + "/1");
            org.apache.poi.ss.usermodel.Cell dup = head.createCell(67);
            dup.setCellValue(46266);
            PpExportSummarySheets.applySummarySheet(sh);
            assertTrue(!sh.isColumnHidden(19), "in-window week header stays");
            assertTrue(sh.isColumnHidden(67), "date-serial duplicate week must be hidden");
        }
    }

    @Test
    void syncWeekHeaders_writesAllDetailWeeksPastTemplateEnd() throws Exception {
        try (org.apache.poi.xssf.usermodel.XSSFWorkbook wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
            org.apache.poi.ss.usermodel.Sheet detail = wb.createSheet("投产明细（填写）");
            org.apache.poi.ss.usermodel.Row dHead = detail.createRow(2);
            java.time.LocalDate[] weeks = {
                    java.time.LocalDate.of(2026, 5, 1),
                    java.time.LocalDate.of(2026, 5, 8),
                    java.time.LocalDate.of(2026, 10, 15),
                    java.time.LocalDate.of(2026, 10, 22),
                    java.time.LocalDate.of(2026, 11, 1),
                    java.time.LocalDate.of(2027, 1, 1),
                    java.time.LocalDate.of(2027, 1, 8),
                    java.time.LocalDate.of(2027, 1, 15),
                    java.time.LocalDate.of(2027, 1, 22),
                    java.time.LocalDate.of(2027, 3, 1),
                    java.time.LocalDate.of(2027, 3, 8),
                    java.time.LocalDate.of(2027, 3, 15)
            };
            java.time.format.DateTimeFormatter fmt = java.time.format.DateTimeFormatter.ofPattern("yyyy/M/d");
            for (int i = 0; i < weeks.length; i++) {
                dHead.createCell(10 + i).setCellValue(weeks[i].format(fmt));
            }
            org.apache.poi.ss.usermodel.Sheet summary = wb.createSheet("总结");
            org.apache.poi.ss.usermodel.Row sHead = summary.createRow(2);
            sHead.createCell(3).setCellValue("5/1");
            sHead.createCell(4).setCellValue("5/8");
            sHead.createCell(8).setCellValue(46113);
            org.apache.poi.ss.usermodel.Cell formula = sHead.createCell(9);
            formula.setCellFormula("H3+7");

            // 相干区第二套表头（约第 36 行）也应写成同一套日期
            org.apache.poi.ss.usermodel.Row coherentHead = summary.createRow(35);
            coherentHead.createCell(1).setCellValue("相干产品");
            coherentHead.createCell(3).setCellValue(" 5/1");
            coherentHead.createCell(4).setCellValue(" 5/8");

            PpExportSummarySheets.syncWeekHeadersFromDetail(summary, detail, 3, 3);
            PpExportSummarySheets.applySummarySheet(summary);

            assertEquals("2026/5/1", sHead.getCell(3).getStringCellValue());
            assertEquals("2027/3/15", sHead.getCell(3 + weeks.length - 1).getStringCellValue());
            assertEquals("2026/5/1", coherentHead.getCell(3).getStringCellValue(), "相干表头日期应与非相干一致");
            assertEquals("2027/3/15", coherentHead.getCell(3 + weeks.length - 1).getStringCellValue());
            assertTrue(sHead.getLastCellNum() > 9, "must extend past template junk cols");
            assertTrue(!summary.isColumnHidden(3 + 2), "in-window week stays visible");
            assertTrue(summary.isColumnHidden(3 + weeks.length - 1), "future week hidden but kept");
            // 达成公式行不得被当成第二套表头
            org.apache.poi.ss.usermodel.Row rate = summary.createRow(5);
            rate.createCell(2).setCellValue("input 达成");
            rate.createCell(3).setCellFormula("D5/D4");
            java.util.List<Integer> rows = PpExportSummarySheets.findWeekHeaderRows1(summary, 3, 3);
            assertEquals(java.util.List.of(3, 36), rows);
        }
    }

    @Test
    void syncWeekHeaders_rewritesRealTemplateCoherentAndPrimary() throws Exception {
        java.nio.file.Path tpl = java.nio.file.Paths.get("data/pp-upload/admin/202611W2.xlsx");
        if (!java.nio.file.Files.exists(tpl)) {
            tpl = java.nio.file.Paths.get("data/pp-bundled/PP_ProdDemandPlan_template.xlsx");
        }
        org.junit.jupiter.api.Assertions.assertTrue(java.nio.file.Files.exists(tpl), "template");
        java.nio.file.Path tmp = java.nio.file.Files.createTempFile("pp-sync-tpl-", ".xlsx");
        java.nio.file.Files.copy(tpl, tmp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        try (org.apache.poi.ss.usermodel.Workbook wb =
                     org.apache.poi.ss.usermodel.WorkbookFactory.create(tmp.toFile())) {
            org.apache.poi.ss.usermodel.Sheet detail = null;
            org.apache.poi.ss.usermodel.Sheet summary = null;
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                String n = wb.getSheetName(i);
                if (detail == null && n.contains("投产明细")) {
                    detail = wb.getSheetAt(i);
                }
                if (summary == null && n.contains("总结")) {
                    summary = wb.getSheetAt(i);
                }
            }
            org.junit.jupiter.api.Assertions.assertNotNull(detail);
            org.junit.jupiter.api.Assertions.assertNotNull(summary);
            java.util.List<java.time.LocalDate> weeks = PpExportSummarySheets.listDetailWeekDates(detail, 3);
            assertTrue(weeks.size() > 40, "detail weeks=" + weeks.size());
            assertEquals(java.time.LocalDate.of(2026, 1, 1), weeks.get(0));
            PpExportSummarySheets.syncWeekHeadersFromDetail(summary, detail, 3, 3);
            PpExportSummarySheets.applySummarySheet(summary);
            org.apache.poi.ss.usermodel.Row head = summary.getRow(2);
            int from = PpExportSummarySheets.detectWeekFromCol(head, summary, 3);
            assertTrue(from >= 0);
            assertEquals("2026/1/1", head.getCell(from).getStringCellValue());
            assertEquals("2026/1/1", summary.getRow(35).getCell(from).getStringCellValue(), "相干表头");
            assertEquals(WEEK_HEADER_LAST(weeks),
                    head.getCell(from + weeks.size() - 1).getStringCellValue());
            // 尾部模版脏列应清空
            org.apache.poi.ss.usermodel.Cell trailing = head.getCell(from + weeks.size() + 2);
            if (trailing != null) {
                assertTrue(trailing.getCellType() == org.apache.poi.ss.usermodel.CellType.BLANK
                        || com.pva.excel.CellValues.rawCellText(trailing).trim().isEmpty());
            }
        } finally {
            java.nio.file.Files.deleteIfExists(tmp);
        }
    }

    private static String WEEK_HEADER_LAST(java.util.List<java.time.LocalDate> weeks) {
        return weeks.get(weeks.size() - 1)
                .format(java.time.format.DateTimeFormatter.ofPattern("yyyy/M/d"));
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
