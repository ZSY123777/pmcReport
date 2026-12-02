package com.poi.modelprodsales;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ModelProdSalesStandaloneMacroInjectTest {

    @Test
    void injectsStandaloneProjectAndMarksWorkbookMacroEnabled() throws Exception {
        byte[] xlsx;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            wb.createSheet("1000");
            wb.write(bos);
            xlsx = bos.toByteArray();
        }
        byte[] xlsm = ModelProdSalesStandaloneMacroInject.inject(xlsx);
        String types = entryText(xlsm, "[Content_Types].xml");
        String rels = entryText(xlsm, "xl/_rels/workbook.xml.rels");
        String rootRels = entryText(xlsm, "_rels/.rels");
        String ribbon = entryText(xlsm, "customUI/customUI14.xml");
        String workbookXml = entryText(xlsm, "xl/workbook.xml");
        byte[] bin = entryBytes(xlsm, "xl/vbaProject.bin");
        assertTrue(types.contains("application/vnd.ms-excel.sheet.macroEnabled.main+xml"));
        assertTrue(types.contains("vbaProject.bin"));
        assertTrue(rels.contains("vbaProject"));
        assertTrue(rootRels.contains("customUI/customUI14.xml"));
        assertTrue(ribbon.contains("onAction=\"MpsRunSort\""));
        assertTrue(ribbon.contains("onAction=\"MpsRunSummary\""));
        assertTrue(workbookXml.contains("codeName=\"ThisWorkbook\""));
        assertTrue(bin.length > 1000);
        assertEquals("产销表.xlsm", ModelProdSalesStandaloneMacroInject.xlsmName("产销表.xlsx"));
    }

    @Test
    void rejectsEncryptedOrNonZip() {
        assertThrows(IllegalArgumentException.class,
                () -> ModelProdSalesStandaloneMacroInject.inject(new byte[] {0x62, 0x14, 0x23, 0x65}));
    }

    private static String entryText(byte[] zip, String name) throws Exception {
        return new String(entryBytes(zip, name), StandardCharsets.UTF_8);
    }

    private static byte[] entryBytes(byte[] zip, String name) throws Exception {
        ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zip));
        try {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (name.equals(entry.getName())) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int n;
                    while ((n = zis.read(buf)) >= 0) {
                        if (n > 0) {
                            bos.write(buf, 0, n);
                        }
                    }
                    return bos.toByteArray();
                }
            }
        } finally {
            zis.close();
        }
        throw new AssertionError("missing " + name);
    }
}
