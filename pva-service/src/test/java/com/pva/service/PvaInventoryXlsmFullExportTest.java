package com.pva.service;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Full export pipeline with realistic row count and sheet3 content-type checks. */
class PvaInventoryXlsmFullExportTest {

    private static final Pattern OVERRIDE_PART =
            Pattern.compile("Override PartName=\"([^\"]+)\"");

    @Test
    void fullPipelineKeepsDataRowsAndRegistersAllSheets() throws Exception {
        byte[] template = loadTemplate();
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sheet = wb.createSheet("PVA_Inventory");
        String[] headers = {"工厂", "物料号", "物料描述", "仓库", "数量", "价值", "项目",
                "物料归属", "处理建议", "公用/专用", "备注", "消耗规则", "消耗原因备注"};
        Row header = sheet.createRow(2);
        for (int i = 0; i < headers.length; i++) {
            header.createCell(i).setCellValue(headers[i]);
        }
        Row dbRow = sheet.createRow(1);
        dbRow.createCell(9).setCellValue("SharedType");
        dbRow.createCell(11).setCellValue("ConsumeRule");
        for (int r = 3; r <= 502; r++) {
            Row row = sheet.createRow(r);
            row.createCell(0).setCellValue("SZ");
            row.createCell(1).setCellValue("MAT-" + r);
            row.createCell(2).setCellValue("测试物料" + r);
            row.createCell(3).setCellValue("1001");
            row.createCell(4).setCellValue(r);
            row.createCell(5).setCellValue(r * 10.5);
            row.createCell(6).setCellValue("项目A");
            row.createCell(9).setCellValue("专用");
            row.createCell(11).setCellValue("正常消耗");
        }
        Sheet projectSheet = wb.createSheet("项目清单");
        Row pHeader = projectSheet.createRow(0);
        pHeader.createCell(0).setCellValue("项目号");
        pHeader.createCell(1).setCellValue("项目名称");
        for (int r = 1; r <= 20; r++) {
            Row row = projectSheet.createRow(r);
            row.createCell(0).setCellValue("P" + r);
            row.createCell(1).setCellValue("项目" + r);
        }
        wb.createSheet("_PVA");
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        wb.write(buf);
        wb.close();

        byte[] dataBytes = buf.toByteArray();
        String dataCt = readZipEntry(dataBytes, "[Content_Types].xml");
        assertTrue(dataCt.contains("sheet3.xml"), "POI data workbook must declare sheet3: " + dataCt);

        byte[] merged = PvaInventoryXlsmExporter.mergeIntoTemplate(template, dataBytes);
        Map<String, Integer> fieldToCol = new LinkedHashMap<String, Integer>();
        fieldToCol.put("SharedType", 11);
        fieldToCol.put("ConsumeRule", 13);
        byte[] patched = PvaInventoryXlsmExporter.patchSubmitButtonAnchors(merged, fieldToCol);
        byte[] out = PvaInventoryXlsmExporter.sanitizeXlsmPackage(
                PvaInventoryXlsmExporter.patchListValidationsInZip(patched, fieldToCol, 503));
        PvaInventoryXlsmExporter.assertValidXlsmPackage(out);

        String contentTypes = readZipEntry(out, "[Content_Types].xml");
        List<String> worksheetParts = new ArrayList<String>();
        Matcher m = OVERRIDE_PART.matcher(contentTypes);
        while (m.find()) {
            String part = m.group(1);
            if (part.startsWith("/xl/worksheets/sheet")) {
                worksheetParts.add(part);
            }
        }
        assertTrue(worksheetParts.contains("/xl/worksheets/sheet1.xml"), contentTypes);
        assertTrue(worksheetParts.contains("/xl/worksheets/sheet2.xml"), contentTypes);
        assertTrue(worksheetParts.contains("/xl/worksheets/sheet3.xml"),
                "merged xlsm must register sheet3 in [Content_Types].xml; got " + worksheetParts);

        String sheet1 = readZipEntry(out, "xl/worksheets/sheet1.xml");
        int afIdx = sheet1.indexOf("<autoFilter");
        int dvIdx = sheet1.indexOf("<dataValidations");
        int ldIdx = sheet1.indexOf("<legacyDrawing");
        assertTrue(dvIdx > 0 && ldIdx > 0 && dvIdx < ldIdx,
                "dataValidations must precede legacyDrawing in sheet1.xml");
        if (afIdx > 0) {
            assertTrue(afIdx < dvIdx, "autoFilter must precede dataValidations in sheet1.xml");
        }
        int rowCount = countOccurrences(sheet1, "<row ");
        assertTrue(rowCount >= 500, "expected >=500 rows, got " + rowCount);
        String sharedStrings = readZipEntry(out, "xl/sharedStrings.xml");
        assertTrue(sharedStrings.contains("MAT-100"), sharedStrings);
        assertTrue(sharedStrings.contains("MAT-500"), sharedStrings);

        String sheet3 = readZipEntry(out, "xl/worksheets/sheet3.xml");
        assertTrue(sharedStrings.contains("项目1") || sheet3.contains("项目1"), sheet3);

        java.nio.file.Files.write(
                java.nio.file.Path.of("target/full-export-test.xlsm"), out);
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
