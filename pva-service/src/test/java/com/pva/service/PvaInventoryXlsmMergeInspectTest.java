package com.pva.service;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Inspects merged xlsm zip for Excel corruption patterns. */
class PvaInventoryXlsmMergeInspectTest {

    private static final Pattern OVERRIDE_PART = Pattern.compile("Override PartName=\"([^\"]+)\"");

    @Test
    void mergedPackageHasNoDuplicateContentTypeOverrides() throws Exception {
        byte[] template = loadTemplate();
        XSSFWorkbook wb = new XSSFWorkbook();
        wb.createSheet("PVA_Inventory");
        wb.createSheet("项目清单");
        wb.createSheet("_PVA");
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        wb.write(buf);
        wb.close();

        byte[] merged = PvaInventoryXlsmExporter.mergeIntoTemplate(template, buf.toByteArray());
        assertTrue(readZipEntry(merged, "xl/worksheets/sheet2.xml").contains("<worksheet"));
        assertTrue(readZipEntry(merged, "[Content_Types].xml").contains("sheet2.xml"));
        byte[] patched = PvaInventoryXlsmExporter.patchSubmitButtonAnchors(merged, new java.util.LinkedHashMap<>());
        PvaInventoryXlsmExporter.assertValidXlsmPackage(patched);

        String contentTypes = readZipEntry(patched, "[Content_Types].xml");
        Set<String> overrides = new HashSet<>();
        Matcher m = OVERRIDE_PART.matcher(contentTypes);
        while (m.find()) {
            String part = m.group(1);
            assertTrue(overrides.add(part), "duplicate Override PartName: " + part);
        }

        String workbookRels = readZipEntry(patched, "xl/_rels/workbook.xml.rels");
        assertTrue(workbookRels.contains("vbaProject.bin"), workbookRels);

        String sheet1 = readZipEntry(patched, "xl/worksheets/sheet1.xml");
        assertTrue(sheet1.contains("legacyDrawing"), sheet1);

        int binDefaults = countOccurrences(contentTypes, "Extension=\"bin\"");
        assertEquals(1, binDefaults, contentTypes);
    }

    @Test
    void patchListValidationsWritesDropdownRules() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sheet = wb.createSheet("PVA_Inventory");
        Row dbRow = sheet.createRow(1);
        dbRow.createCell(6).setCellValue("SharedType");
        dbRow.createCell(7).setCellValue("ConsumeRule");
        Row header = sheet.createRow(2);
        header.createCell(6).setCellValue("公用/专用");
        header.createCell(7).setCellValue("消耗规则");
        Row data = sheet.createRow(3);
        data.createCell(6).setCellValue("公用");
        data.createCell(7).setCellValue("正常消耗");
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        wb.write(buf);
        wb.close();

        Map<String, Integer> fieldToCol = new LinkedHashMap<>();
        fieldToCol.put("SharedType", 7);
        fieldToCol.put("ConsumeRule", 8);
        byte[] patched = PvaInventoryXlsmExporter.patchListValidationsInZip(
                buf.toByteArray(), fieldToCol, 4);
        String sheet1 = readZipEntry(patched, "xl/worksheets/sheet1.xml");
        assertTrue(sheet1.contains("dataValidation"), sheet1);
        assertTrue(sheet1.contains("公用") && sheet1.contains("专用"), sheet1);
        assertTrue(sheet1.contains("正常消耗"), sheet1);
    }

    private static byte[] loadTemplate() throws Exception {
        try (InputStream in = PvaInventoryXlsmExporter.class.getResourceAsStream("/templates/PVA_InventorySubmit.zip")) {
            assertNotNull(in);
            return in.readAllBytes();
        }
    }

    private static String readZipEntry(byte[] bytes, String name) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (name.equals(entry.getName())) {
                    return new String(zis.readAllBytes(), StandardCharsets.UTF_8);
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
}
