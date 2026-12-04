package com.poi.modelprodsales;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesValueExportMacroInjectTest {

    private static final byte[] FAKE_BIN = "FAKE-VBA-BIN".getBytes(StandardCharsets.UTF_8);

    @Test
    void injectAddsVbaAndRibbonTab() throws Exception {
        byte[] out = ModelProdSalesValueExportMacroInject.inject(buildXlsx(), FAKE_BIN);
        Map<String, byte[]> zip = readZip(out);

        assertArrayEquals(FAKE_BIN, zip.get("xl/vbaProject.bin"));

        String contentTypes = text(zip.get("[Content_Types].xml"));
        assertTrue(contentTypes.contains("macroEnabled.main+xml"));
        assertTrue(contentTypes.contains("vbaProject.bin"));
        assertTrue(contentTypes.contains("customUI14.xml"));

        String customUi = text(zip.get("customUI/customUI14.xml"));
        assertTrue(customUi.contains("MpsRunValueExport"));
        assertTrue(customUi.contains("导出数值版"));

        String workbookRels = text(zip.get("xl/_rels/workbook.xml.rels"));
        assertTrue(workbookRels.contains("vbaProject"));

        String rootRels = text(zip.get("_rels/.rels"));
        assertTrue(rootRels.contains("customUI"));

        String workbookXml = text(zip.get("xl/workbook.xml"));
        assertTrue(workbookXml.contains("codeName=\"ThisWorkbook\""));

        // 注入后仍是一份 POI 能正常打开的工作簿
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(out))) {
            assertEquals("表1", wb.getSheetAt(0).getSheetName());
        }
    }

    @Test
    void existingRibbonKeepsOldTabAndAddsOurs() throws Exception {
        String oldUi = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<customUI xmlns=\"http://schemas.microsoft.com/office/2009/07/customui\">"
                + "<ribbon><tabs>"
                + "<tab id=\"tabMpsExec\" label=\"产销宏\"><group id=\"g1\" label=\"执行\">"
                + "<button id=\"b1\" label=\"按映射排序\" onAction=\"MpsRunSort\"/>"
                + "</group></tab></tabs></ribbon></customUI>";
        byte[] out = ModelProdSalesValueExportMacroInject.inject(buildXlsx(oldUi), FAKE_BIN);
        String merged = text(readZip(out).get("customUI/customUI14.xml"));
        assertTrue(merged.contains("tabMpsExec"));
        assertTrue(merged.contains("MpsRunSort"));
        assertTrue(merged.contains("tabMpsValueExport"));
        assertTrue(merged.contains("MpsRunValueExport"));
        assertEquals(1, countOccurrences(merged, "</tabs>"));
    }

    @Test
    void rejectsNonWorkbookBytes() {
        assertThrows(IllegalArgumentException.class,
                () -> ModelProdSalesValueExportMacroInject.inject("not-a-zip".getBytes(StandardCharsets.UTF_8), FAKE_BIN));
    }

    @Test
    void outputNameKeepsBaseAsXlsm() {
        assertEquals("产销表.xlsm", ModelProdSalesValueExportMacroInject.xlsmName("产销表.xlsx"));
        assertEquals("产销表.xlsm", ModelProdSalesValueExportMacroInject.xlsmName("C:\\tmp\\产销表.xlsm"));
        assertEquals("公式转数值.xlsm", ModelProdSalesValueExportMacroInject.xlsmName(null));
    }

    private static byte[] buildXlsx() throws Exception {
        return buildXlsx(null);
    }

    private static byte[] buildXlsx(String existingCustomUi) throws Exception {
        byte[] base;
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Row row = wb.createSheet("表1").createRow(0);
            row.createCell(0).setCellValue("甲");
            row.createCell(1).setCellValue(42);
            try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                wb.write(bos);
                base = bos.toByteArray();
            }
        }
        if (existingCustomUi == null) {
            return base;
        }
        Map<String, byte[]> zip = readZip(base);
        zip.put("customUI/customUI14.xml", existingCustomUi.getBytes(StandardCharsets.UTF_8));
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream();
             java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(bos)) {
            for (Map.Entry<String, byte[]> entry : zip.entrySet()) {
                zos.putNextEntry(new ZipEntry(entry.getKey()));
                zos.write(entry.getValue());
                zos.closeEntry();
            }
            zos.finish();
            return bos.toByteArray();
        }
    }

    private static Map<String, byte[]> readZip(byte[] bytes) throws Exception {
        Map<String, byte[]> map = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = zis.read(buf)) >= 0) {
                    if (n > 0) {
                        bos.write(buf, 0, n);
                    }
                }
                map.put(entry.getName(), bos.toByteArray());
            }
        }
        return map;
    }

    private static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int at = 0;
        while ((at = text.indexOf(needle, at)) >= 0) {
            count++;
            at += needle.length();
        }
        return count;
    }
}
