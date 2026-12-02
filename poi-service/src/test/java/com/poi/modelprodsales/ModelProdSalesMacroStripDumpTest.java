package com.poi.modelprodsales;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 把带宏工作簿剥离后，列出包内残留，确认 Excel 不会再当成含宏内容。 */
class ModelProdSalesMacroStripDumpTest {

    @Test
    void stripClearsMacroMarkersVisibleToExcel() throws Exception {
        byte[] xlsm;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            wb.createSheet("项目").createRow(0).createCell(0).setCellValue("a");
            wb.createSheet("1000").createRow(0).createCell(0).setCellValue("b");
            ModelProdSalesWorkbookFinish.write(wb, bos);
            xlsm = bos.toByteArray();
        }
        String before = zipEntryText(xlsm, "xl/workbook.xml");
        assertTrue(before.contains("codeName") || zipHas(xlsm, "xl/vbaProject.bin"),
                "预置应带宏痕迹");

        byte[] xlsx = ModelProdSalesMacroSupport.stripProject(xlsm);
        String names = zipNames(xlsx);
        String types = zipEntryText(xlsx, "[Content_Types].xml");
        String workbook = zipEntryText(xlsx, "xl/workbook.xml");
        String rels = zipEntryText(xlsx, "xl/_rels/workbook.xml.rels");

        assertFalse(names.contains("vbaProject"), names);
        assertFalse(types.contains("vbaProject"), types);
        assertFalse(types.contains("macroEnabled"), types);
        assertFalse(workbook.contains("codeName"), workbook);
        assertFalse(workbook.contains("xlm=\"1\""), workbook);
        assertFalse(rels.contains("vbaProject"), rels);

        try (XSSFWorkbook reopened = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            assertFalse(reopened.isMacroEnabled());
        }
    }

    private static boolean zipHas(byte[] zip, String name) throws Exception {
        return zipNames(zip).contains(name);
    }

    private static String zipNames(byte[] zip) throws Exception {
        StringBuilder sb = new StringBuilder();
        ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zip));
        try {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                sb.append(entry.getName()).append('\n');
            }
        } finally {
            zis.close();
        }
        return sb.toString();
    }

    private static String zipEntryText(byte[] zip, String name) throws Exception {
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
                    return new String(bos.toByteArray(), StandardCharsets.UTF_8);
                }
            }
        } finally {
            zis.close();
        }
        return "";
    }
}
