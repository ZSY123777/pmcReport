package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpExportWeekOutlineTest {

    @Test
    void plan_keepsFromLastWeek() {
        String xml = headerRowXml(16, LocalDate.of(2026, 9, 22), LocalDate.of(2026, 10, 1),
                LocalDate.of(2026, 10, 8), LocalDate.of(2026, 10, 15), LocalDate.of(2026, 10, 22));
        PpExportWeekOutline.Range range = PpExportWeekOutline.plan(xml, List.of(),
                LocalDate.of(2026, 10, 15));
        assertNotNull(range);
        assertEquals(16, range.fromCol1);
        assertEquals(18, range.toCol1);
        assertEquals(19, range.keepCol1);
    }

    @Test
    void patchSheet_writesHiddenOutlineInXml() {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<sheetData>"
                + headerRowXml(16, LocalDate.of(2026, 9, 22), LocalDate.of(2026, 10, 1),
                LocalDate.of(2026, 10, 8), LocalDate.of(2026, 10, 15), LocalDate.of(2026, 10, 22))
                + "</sheetData></worksheet>";
        byte[] patched = PpExportWeekOutline.patchSheet(xml.getBytes(StandardCharsets.UTF_8), List.of(),
                LocalDate.of(2026, 10, 15));
        String out = new String(patched, StandardCharsets.UTF_8);
        assertTrue(out.contains("outlineLevel=\"1\""), out);
        assertTrue(out.contains("hidden=\"1\""), out);
        assertTrue(out.contains("collapsed=\"1\""), out);
        assertTrue(out.contains("summaryRight=\"1\""), out);
        assertTrue(out.contains("min=\"16\" max=\"18\""), out);
    }

    @Test
    void zipFinish_collapsesYieldAndDetail() throws Exception {
        byte[] xlsx = sampleWorkbook();
        byte[] finished = PpExportZipPost.finish(xlsx);
        assertEquals(2, PpExportWeekOutline.countCollapsedTargets(finished),
                "良率和投产明细都应写出列折叠");
    }

    @Test
    void patchSheet_keepsSheetProtection_andForcesSummaryRight() {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>"
                + "<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<sheetPr filterMode=\"1\"><outlinePr summaryRight=\"0\"/></sheetPr>"
                + "<sheetProtection formatCells=\"0\" formatColumns=\"0\"/>"
                + "<sheetData>"
                + headerRowXml(16, LocalDate.of(2026, 9, 22), LocalDate.of(2026, 10, 1),
                LocalDate.of(2026, 10, 8), LocalDate.of(2026, 10, 15), LocalDate.of(2026, 10, 22))
                + "</sheetData></worksheet>";
        String out = new String(PpExportWeekOutline.patchSheet(xml.getBytes(StandardCharsets.UTF_8), List.of(),
                LocalDate.of(2026, 10, 15)), StandardCharsets.UTF_8);
        assertTrue(out.contains("<sheetProtection formatCells=\"0\" formatColumns=\"0\"/>"), out);
        assertTrue(out.contains("<outlinePr summaryRight=\"1\" applyStyles=\"0\"/>"), out);
        assertFalse(out.contains("summaryRight=\"0\""), out);
        assertTrue(out.indexOf("<sheetProtection") > 0, out);
        assertTrue(out.contains("min=\"16\" max=\"18\""), out);
    }

    @Test
    void plan_readsSharedStringDatesWithLeadingSpace() {
        String xml = "<sheetData><row r=\"3\">"
                + "<c r=\"P3\" t=\"s\"><v>0</v></c>"
                + "<c r=\"Q3\" t=\"s\"><v>1</v></c>"
                + "<c r=\"R3\" t=\"s\"><v>2</v></c>"
                + "<c r=\"S3\" t=\"s\"><v>3</v></c>"
                + "<c r=\"T3\" t=\"s\"><v>4</v></c>"
                + "</row></sheetData>";
        List<String> shared = List.of(" 2026/1/1", " 2026/10/1", " 2026/10/8", " 2026/10/15", " 2026/10/22");
        PpExportWeekOutline.Range range = PpExportWeekOutline.plan(xml, shared, LocalDate.of(2026, 10, 15));
        assertNotNull(range);
        assertEquals(16, range.fromCol1);
        assertEquals(18, range.toCol1);
        assertEquals(19, range.keepCol1);
    }

    @Test
    void bundledTemplate_collapsesYieldAndDetailBeforeLastWeek() throws Exception {
        byte[] tpl = PpBundledTemplateResource.loadPlainBytes();
        Map<String, byte[]> zip = readZip(tpl);
        LocalDate keepFrom = LocalDate.of(2026, 10, 15);
        Map<String, String> sheets = sheetXmlByName(zip);
        String yieldXml = sheets.get("良率");
        String detailXml = sheets.get("投产明细（填写）");
        assertNotNull(yieldXml);
        assertNotNull(detailXml);
        List<String> shared = sharedStrings(zip.get("xl/sharedStrings.xml"));
        PpExportWeekOutline.Range yieldRange = PpExportWeekOutline.plan(yieldXml, shared, keepFrom);
        PpExportWeekOutline.Range detailRange = PpExportWeekOutline.plan(detailXml, shared, keepFrom);
        assertNotNull(yieldRange, "良率应识别 2026 周日期");
        assertNotNull(detailRange, "投产明细应识别 2026 周日期");
        assertEquals(16, yieldRange.fromCol1);
        assertEquals(54, yieldRange.keepCol1);
        PpExportWeekOutline.apply(zip, keepFrom);
        assertEquals(2, collapsedTargetCount(zip));
        String yieldPatched = new String(zip.get(sheetPath(zip, "良率")), StandardCharsets.UTF_8);
        String detailPatched = new String(zip.get(sheetPath(zip, "投产明细（填写）")), StandardCharsets.UTF_8);
        assertTrue(yieldPatched.contains("summaryRight=\"1\""));
        assertTrue(detailPatched.contains("summaryRight=\"1\""));
        assertTrue(yieldPatched.contains("<sheetProtection"));
        assertTrue(yieldPatched.contains("hidden=\"1\"") && yieldPatched.contains("outlineLevel=\"1\""));
        assertTrue(detailPatched.contains("hidden=\"1\"") && detailPatched.contains("outlineLevel=\"1\""));
        assertTrue(yieldPatched.contains("collapsed=\"1\""));
        assertTrue(detailPatched.contains("collapsed=\"1\""));
        for (int joinCol = 1; joinCol <= 4; joinCol++) {
            assertTrue(Pattern.compile("<col min=\"" + joinCol + "\" max=\"" + joinCol + "\"[^>]*hidden=\"1\"")
                    .matcher(detailPatched).find(),
                    "投产明细 Join 列 " + joinCol + " 应直接隐藏");
            assertFalse(Pattern.compile("<col min=\"" + joinCol + "\" max=\"" + joinCol + "\"[^>]*outlineLevel=")
                    .matcher(detailPatched).find(),
                    "Join 列 " + joinCol + " 不要分组加号");
        }
    }

    private static int collapsedTargetCount(Map<String, byte[]> zip) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(out)) {
            for (Map.Entry<String, byte[]> e : zip.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
        return PpExportWeekOutline.countCollapsedTargets(out.toByteArray());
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

    private static Map<String, String> sheetXmlByName(Map<String, byte[]> zip) {
        Map<String, String> out = new LinkedHashMap<>();
        String wb = new String(zip.get("xl/workbook.xml"), StandardCharsets.UTF_8);
        String rels = new String(zip.get("xl/_rels/workbook.xml.rels"), StandardCharsets.UTF_8);
        Matcher sheet = Pattern.compile("<sheet\\b([^>]*?)/>").matcher(wb);
        while (sheet.find()) {
            String attrs = sheet.group(1);
            Matcher name = Pattern.compile("name=\"([^\"]+)\"").matcher(attrs);
            Matcher rid = Pattern.compile("r:id=\"([^\"]+)\"").matcher(attrs);
            if (!name.find() || !rid.find()) {
                continue;
            }
            Matcher rel = Pattern.compile("<Relationship\\b([^>]*?)/>").matcher(rels);
            while (rel.find()) {
                String a = rel.group(1);
                Matcher id = Pattern.compile("Id=\"([^\"]+)\"").matcher(a);
                Matcher target = Pattern.compile("Target=\"([^\"]+)\"").matcher(a);
                if (!id.find() || !target.find() || !rid.group(1).equals(id.group(1))) {
                    continue;
                }
                String path = target.group(1);
                if (path.startsWith("/")) {
                    path = path.substring(1);
                } else if (!path.startsWith("xl/")) {
                    path = "xl/" + path;
                }
                byte[] xml = zip.get(path);
                if (xml != null) {
                    out.put(name.group(1), new String(xml, StandardCharsets.UTF_8));
                }
            }
        }
        return out;
    }

    private static String sheetPath(Map<String, byte[]> zip, String sheetName) {
        String wb = new String(zip.get("xl/workbook.xml"), StandardCharsets.UTF_8);
        String rels = new String(zip.get("xl/_rels/workbook.xml.rels"), StandardCharsets.UTF_8);
        Matcher sheet = Pattern.compile("<sheet\\b([^>]*?)/>").matcher(wb);
        while (sheet.find()) {
            String attrs = sheet.group(1);
            Matcher name = Pattern.compile("name=\"([^\"]+)\"").matcher(attrs);
            Matcher rid = Pattern.compile("r:id=\"([^\"]+)\"").matcher(attrs);
            if (!name.find() || !rid.find() || !sheetName.equals(name.group(1))) {
                continue;
            }
            Matcher rel = Pattern.compile("<Relationship\\b([^>]*?)/>").matcher(rels);
            while (rel.find()) {
                String a = rel.group(1);
                Matcher id = Pattern.compile("Id=\"([^\"]+)\"").matcher(a);
                Matcher target = Pattern.compile("Target=\"([^\"]+)\"").matcher(a);
                if (id.find() && target.find() && rid.group(1).equals(id.group(1))) {
                    String path = target.group(1);
                    if (path.startsWith("/")) {
                        return path.substring(1);
                    }
                    return path.startsWith("xl/") ? path : "xl/" + path;
                }
            }
        }
        return null;
    }

    private static List<String> sharedStrings(byte[] xml) {
        List<String> out = new java.util.ArrayList<>();
        if (xml == null) {
            return out;
        }
        Matcher si = Pattern.compile("<si>(.*?)</si>", Pattern.DOTALL)
                .matcher(new String(xml, StandardCharsets.UTF_8));
        while (si.find()) {
            Matcher t = Pattern.compile("<t[^>]*>([^<]*)</t>").matcher(si.group(1));
            StringBuilder sb = new StringBuilder();
            while (t.find()) {
                sb.append(t.group(1));
            }
            out.add(sb.toString());
        }
        return out;
    }

    private static String headerRowXml(int startCol1, LocalDate... days) {
        StringBuilder sb = new StringBuilder();
        sb.append("<row r=\"3\">");
        for (int i = 0; i < days.length; i++) {
            String ref = colName(startCol1 + i) + "3";
            long serial = days[i].toEpochDay() - LocalDate.of(1899, 12, 30).toEpochDay();
            sb.append("<c r=\"").append(ref).append("\"><v>").append(serial).append("</v></c>");
        }
        sb.append("</row>");
        return sb.toString();
    }

    private static String colName(int col1) {
        return PpExportTemplateTrim.columnName(col1);
    }

    private static byte[] sampleWorkbook() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet yield = wb.createSheet("良率");
            Sheet detail = wb.createSheet("投产明细（填写）");
            writeDates(yield);
            writeDates(detail);
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static void writeDates(Sheet sheet) {
        Row header = sheet.createRow(2);
        LocalDate[] days = {
                LocalDate.of(2026, 9, 22),
                LocalDate.of(2026, 10, 1),
                LocalDate.of(2026, 10, 8),
                LocalDate.of(2026, 10, 15),
                LocalDate.of(2026, 10, 22)
        };
        for (int i = 0; i < days.length; i++) {
            header.createCell(15 + i).setCellValue(java.sql.Date.valueOf(days[i]));
        }
    }
}
