package com.pva.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArrivalPlanUploadFormulaNormalizerTest {

    @Test
    void keepsInternalFormula_freezesExternalToValue() throws Exception {
        byte[] src;
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("汇总");
            Row row = sheet.createRow(0);
            Cell internal = row.createCell(0);
            internal.setCellFormula("Sheet2!A1+1");
            Cell external = row.createCell(1);
            external.setCellFormula("[1]Sheet1!B2");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            src = out.toByteArray();
        }

        byte[] next = ArrivalPlanUploadFormulaNormalizer.normalize(src);
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(next))) {
            Cell internal = wb.getSheetAt(0).getRow(0).getCell(0);
            Cell external = wb.getSheetAt(0).getRow(0).getCell(1);
            assertEquals(CellType.FORMULA, internal.getCellType());
            assertEquals("Sheet2!A1+1", internal.getCellFormula());
            String extFormula = external.getCellType() == CellType.FORMULA ? external.getCellFormula() : "";
            assertTrue(external.getCellType() != CellType.FORMULA
                    || !ArrivalPlanUploadFormulaNormalizer.isExternalFormula(extFormula),
                    "外链应改成值，实际 type=" + external.getCellType() + " formula=" + extFormula);
        }
        assertTrue(ArrivalPlanUploadFormulaNormalizer.isExternalFormula("[1]本地表!B2"));
        assertTrue(ArrivalPlanUploadFormulaNormalizer.isExternalFormula("'C:\\data\\[a.xlsx]Sheet1'!A1"));
        assertFalse(ArrivalPlanUploadFormulaNormalizer.isExternalFormula("采购负责人!D:D"));
        assertFalse(ArrivalPlanUploadFormulaNormalizer.isExternalFormula("SUM(A1:A3)"));
    }

    @Test
    void xmlPatchKeepsInternalAndErrorValues_removesExternalLinks() throws Exception {
        Map<String, String> entries = new LinkedHashMap<String, String>();
        entries.put("[Content_Types].xml", "<?xml version=\"1.0\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">"
                + "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>"
                + "<Override PartName=\"/xl/externalLinks/externalLink1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.externalLink+xml\"/>"
                + "</Types>");
        entries.put("xl/workbook.xml", "<?xml version=\"1.0\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\""
                + " xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets/>"
                + "<externalReferences><externalReference r:id=\"rIdExt\"/></externalReferences></workbook>");
        entries.put("xl/_rels/workbook.xml.rels", "<?xml version=\"1.0\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                + "<Relationship Id=\"rIdExt\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/externalLink\""
                + " Target=\"externalLinks/externalLink1.xml\"/></Relationships>");
        entries.put("xl/externalLinks/externalLink1.xml", "<externalLink xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"/>");
        entries.put("xl/externalLinks/_rels/externalLink1.xml.rels", "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"/>");
        entries.put("xl/worksheets/sheet1.xml", "<?xml version=\"1.0\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">"
                + "<sheetData><row r=\"1\">"
                + "<c r=\"A1\"><f>Sheet2!A1+1</f><v>3</v></c>"
                + "<c r=\"B1\" t=\"e\"><f>[1]Sheet1!B2</f><v>#N/A</v></c>"
                + "<c r=\"C1\" t=\"str\"><f>[1]Sheet1!B2</f><v>hello</v></c>"
                + "<c r=\"D1\"><f t=\"shared\" ref=\"D1:D2\" si=\"0\">[1]Sheet1!B2</f><v>1</v></c>"
                + "<c r=\"D2\"><f t=\"shared\" si=\"0\"/><v>2</v></c>"
                + "</row></sheetData></worksheet>");

        Map<String, String> out = unzip(ArrivalPlanUploadFormulaNormalizer.normalize(zip(entries)));
        String sheet = out.get("xl/worksheets/sheet1.xml");
        assertTrue(sheet.contains("<f>Sheet2!A1+1</f>"), "内部公式必须原样保留");
        assertTrue(sheet.contains("<c r=\"B1\" t=\"e\"><v>#N/A</v></c>"), "错误缓存值应保留");
        assertTrue(sheet.contains("<c r=\"C1\" t=\"str\"><v>hello</v></c>"), "字符串缓存值应保留");
        assertFalse(sheet.contains("[1]"), "外链公式应全部转值");
        assertTrue(sheet.contains("<c r=\"D2\"><v>2</v></c>"), "共享公式 follower 也应转值");
        assertFalse(out.containsKey("xl/externalLinks/externalLink1.xml"));
        assertFalse(out.get("xl/workbook.xml").contains("externalReferences"));
        assertFalse(out.get("xl/_rels/workbook.xml.rels").contains("externalLink"));
        assertFalse(out.get("[Content_Types].xml").contains("externalLinks"));
    }

    private static byte[] zip(Map<String, String> entries) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zout = new ZipOutputStream(out)) {
            for (Map.Entry<String, String> e : entries.entrySet()) {
                zout.putNextEntry(new ZipEntry(e.getKey()));
                zout.write(e.getValue().getBytes(StandardCharsets.UTF_8));
                zout.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private static Map<String, String> unzip(byte[] data) throws Exception {
        Map<String, String> out = new LinkedHashMap<String, String>();
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                ByteArrayOutputStream buf = new ByteArrayOutputStream();
                byte[] tmp = new byte[4096];
                int n;
                while ((n = zin.read(tmp)) >= 0) {
                    buf.write(tmp, 0, n);
                }
                out.put(entry.getName(), new String(buf.toByteArray(), StandardCharsets.UTF_8));
            }
        }
        return out;
    }
}
