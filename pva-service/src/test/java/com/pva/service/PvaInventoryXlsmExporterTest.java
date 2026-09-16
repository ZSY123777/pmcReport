package com.pva.service;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PvaInventoryXlsmExporterTest {

    @Test
    void templateIsValidMacroWorkbook() throws Exception {
        byte[] template = loadTemplate();
        assertTrue(template.length > 1000);
        assertEquals((byte) 0x50, template[0]);
        assertEquals((byte) 0x4B, template[1]);
        assertZipHasMacroParts(template);
    }

    @Test
    void submitButtonsAnchorSingleColumn() {
        String vml = PvaInventoryXlsmExporter.buildVmlDrawing(29, 35);
        assertTrue(vml.contains("<x:Anchor>29, 20, 0, 3, 29, 1004, 0, 45</x:Anchor>"));
        assertTrue(vml.contains("<x:Anchor>35, 20, 0, 3, 35, 1004, 0, 45</x:Anchor>"));
    }

    @Test
    void mergeKeepsMacroParts() throws Exception {
        byte[] template = loadTemplate();
        org.apache.poi.xssf.usermodel.XSSFWorkbook wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook();
        wb.createSheet("PVA_Inventory");
        java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
        wb.write(buf);
        wb.close();
        byte[] merged = PvaInventoryXlsmExporter.mergeIntoTemplate(template, buf.toByteArray());
        assertZipHasMacroParts(merged);
    }

    @Test
    void sanitizeRepairsDuplicateContentTypes() throws Exception {
        byte[] template = loadTemplate();
        org.apache.poi.xssf.usermodel.XSSFWorkbook wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook();
        wb.createSheet("PVA_Inventory");
        wb.createSheet("_PVA");
        java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
        wb.write(buf);
        wb.close();
        byte[] merged = PvaInventoryXlsmExporter.mergeIntoTemplate(template, buf.toByteArray());
        String contentTypes = readZipEntry(merged, "[Content_Types].xml");
        String corrupted = contentTypes.replace(
                "</Types>",
                "<Default Extension=\"bin\" ContentType=\"application/vnd.ms-office.vbaProject\"/>"
                        + "<Override PartName=\"/xl/sharedStrings.xml\" "
                        + "ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml\"/>"
                        + "</Types>");
        byte[] broken = replaceZipEntry(merged, "[Content_Types].xml", corrupted);
        assertThrows(IOException.class, () -> PvaInventoryXlsmExporter.assertValidXlsmPackage(broken));
        byte[] fixed = PvaInventoryXlsmExporter.sanitizeXlsmPackage(broken);
        PvaInventoryXlsmExporter.assertValidXlsmPackage(fixed);
        String fixedCt = readZipEntry(fixed, "[Content_Types].xml");
        assertEquals(1, countOccurrences(fixedCt, "Extension=\"bin\""));
    }

    @Test
    void exportPipelinePreservesHeadersAndDataRows() throws Exception {
        byte[] template = loadTemplate();
        org.apache.poi.xssf.usermodel.XSSFWorkbook wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook();
        org.apache.poi.ss.usermodel.Sheet sheet = wb.createSheet("PVA_Inventory");
        String[] headers = {"工厂", "物料号", "物料描述", "仓库", "数量", "价值", "项目",
                "物料归属", "处理建议", "公用/专用", "备注", "消耗规则", "消耗原因备注"};
        org.apache.poi.ss.usermodel.Row header = sheet.createRow(2);
        for (int i = 0; i < headers.length; i++) {
            header.createCell(i).setCellValue(headers[i]);
        }
        org.apache.poi.ss.usermodel.Row dbRow = sheet.createRow(1);
        dbRow.createCell(9).setCellValue("SharedType");
        dbRow.createCell(11).setCellValue("ConsumeRule");
        for (int r = 3; r <= 102; r++) {
            org.apache.poi.ss.usermodel.Row row = sheet.createRow(r);
            row.createCell(0).setCellValue("SZ");
            row.createCell(1).setCellValue("MAT-" + r);
            row.createCell(2).setCellValue("测试物料");
            row.createCell(3).setCellValue("1001");
            row.createCell(4).setCellValue(r);
            row.createCell(5).setCellValue(r * 10.5);
        }
        wb.createSheet("_PVA");
        wb.createSheet("项目清单");
        java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
        wb.write(buf);
        wb.close();

        byte[] merged = PvaInventoryXlsmExporter.mergeIntoTemplate(template, buf.toByteArray());
        java.util.Map<String, Integer> fieldToCol = new java.util.LinkedHashMap<String, Integer>();
        fieldToCol.put("SharedType", 10);
        fieldToCol.put("ConsumeRule", 12);
        byte[] patched = PvaInventoryXlsmExporter.patchSubmitButtonAnchors(merged, fieldToCol);
        byte[] out = PvaInventoryXlsmExporter.patchListValidationsInZip(
                PvaInventoryXlsmExporter.sanitizeXlsmPackage(patched), fieldToCol, 102);
        PvaInventoryXlsmExporter.assertValidXlsmPackage(out);

        String sheet1 = readZipEntry(out, "xl/worksheets/sheet1.xml");
        String sharedStrings = readZipEntry(out, "xl/sharedStrings.xml");
        assertTrue(sharedStrings.contains("物料号"), sharedStrings);
        assertTrue(sharedStrings.contains("MAT-50"), sharedStrings);
        assertTrue(sheet1.contains("dataValidation"), sheet1);
        int rowCount = countOccurrences(sheet1, "<row ");
        assertTrue(rowCount >= 100, "expected data rows, got " + rowCount);
    }

    @Test
    void mergeDoesNotDuplicateVbaContentTypes() throws Exception {
        byte[] template = loadTemplate();
        org.apache.poi.xssf.usermodel.XSSFWorkbook wb = new org.apache.poi.xssf.usermodel.XSSFWorkbook();
        wb.createSheet("PVA_Inventory");
        wb.createSheet("_PVA");
        java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
        wb.write(buf);
        wb.close();
        byte[] merged = PvaInventoryXlsmExporter.mergeIntoTemplate(template, buf.toByteArray());
        String contentTypes = readZipEntry(merged, "[Content_Types].xml");
        int binDefaults = countOccurrences(contentTypes, "Extension=\"bin\"");
        assertEquals(1, binDefaults,
                "duplicate Default Extension=bin makes Excel show repair dialog; contentTypes="
                        + contentTypes);
        assertTrue(contentTypes.contains("PartName=\"/xl/vbaProject.bin\""));
        assertTrue(contentTypes.contains("PartName=\"/xl/sharedStrings.xml\""));
        PvaInventoryXlsmExporter.assertValidXlsmPackage(merged);
    }

    private static byte[] loadTemplate() throws Exception {
        try (InputStream in = PvaInventoryXlsmExporter.class.getResourceAsStream("/templates/PVA_InventorySubmit.zip")) {
            assertNotNull(in, "missing template resource");
            return in.readAllBytes();
        }
    }

    private static byte[] replaceZipEntry(byte[] bytes, String name, String content) throws Exception {
        java.util.Map<String, byte[]> entries = new java.util.LinkedHashMap<String, byte[]>();
        try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(
                new java.io.ByteArrayInputStream(bytes))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entries.put(entry.getName(), zis.readAllBytes());
            }
        }
        entries.put(name, content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        try (java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(out)) {
            for (java.util.Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zos.putNextEntry(new java.util.zip.ZipEntry(entry.getKey()));
                zos.write(entry.getValue());
                zos.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private static String readZipEntry(byte[] bytes, String name) throws Exception {
        try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(
                new java.io.ByteArrayInputStream(bytes))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (name.equals(entry.getName())) {
                    return new String(zis.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                }
            }
        }
        throw new AssertionError("missing zip entry: " + name);
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(needle, idx)) >= 0) {
            count++;
            idx += needle.length();
        }
        return count;
    }

    private static void assertZipHasMacroParts(byte[] bytes) throws Exception {
        boolean hasVba = false;
        boolean hasButton = false;
        try (ZipInputStream zis = new ZipInputStream(new java.io.ByteArrayInputStream(bytes))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if ("xl/vbaProject.bin".equals(entry.getName())) {
                    hasVba = true;
                }
                if ("xl/drawings/vmlDrawing1.vml".equals(entry.getName())) {
                    hasButton = true;
                }
            }
        }
        assertTrue(hasVba, "missing xl/vbaProject.bin");
        assertTrue(hasButton, "missing submit button drawing");
    }
}
