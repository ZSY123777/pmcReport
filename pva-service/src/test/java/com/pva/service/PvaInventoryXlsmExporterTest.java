package com.pva.service;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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

    private static byte[] loadTemplate() throws Exception {
        try (InputStream in = PvaInventoryXlsmExporter.class.getResourceAsStream("/templates/PVA_InventorySubmit.zip")) {
            assertNotNull(in, "missing template resource");
            return in.readAllBytes();
        }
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
