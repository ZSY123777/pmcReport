package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnAltGroupGlobalImporterTest {

    @Test
    void findDataStartRow_rdDemandLayoutStartsAtRow5() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("大替代组");
            sheet.createRow(3).createCell(0).setCellValue("BOM料号");
            assertEquals(5, BnAltGroupGlobalImporter.findDataStartRow(sheet));
        }
    }

    @Test
    void findDataStartRow_bottleneckTemplateStartsAtRow2() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("大替代组");
            Row h = sheet.createRow(0);
            h.createCell(0).setCellValue("BOM料号");
            assertEquals(2, BnAltGroupGlobalImporter.findDataStartRow(sheet));
        }
    }
}