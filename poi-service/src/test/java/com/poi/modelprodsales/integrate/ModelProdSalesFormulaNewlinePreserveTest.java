package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 确认 OOXML 写出后再读回，公式中的换行仍在（Excel 公式栏才可能错落显示）。
 */
class ModelProdSalesFormulaNewlinePreserveTest {

    @Test
    void safeDpPlanWeek_newlinesSurviveRoundTrip() throws Exception {
        String formula = ModelProdSalesExcelFormula.safeDpPlanWeek(
                "'项目'!BO15", "'项目'!BI17", "'项目'!BN18", "'项目'!BO21");
        assertTrue(formula.contains("\n"), "生成公式本身应含换行: " + formula);

        byte[] bytes;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("t");
            Cell cell = sheet.createRow(0).createCell(0);
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, formula);
            wb.write(bos);
            bytes = bos.toByteArray();
        }

        String sheetXml = readZipEntry(bytes, "xl/worksheets/sheet1.xml");
        assertTrue(sheetXml.contains("&#10;") || sheetXml.contains("\n"),
                "sheet XML 应保留换行/实体: " + sheetXml.substring(0, Math.min(500, sheetXml.length())));

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Cell cell = wb.getSheetAt(0).getRow(0).getCell(0);
            String back = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
            assertTrue(back != null && back.contains("\n"), "读回后应仍含换行，实际: " + back);
        }
    }

    private static String readZipEntry(byte[] zipBytes, String name) throws Exception {
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (name.equals(e.getName())) {
                    return new String(zin.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        throw new IllegalStateException("missing " + name);
    }
}
