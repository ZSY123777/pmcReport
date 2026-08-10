package com.poi.bottleneck;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BottleneckUniqueSheetNameParenTest {

    @Test
    void usesParen2WhenBaseTaken() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            wb.createSheet("2699");
            assertEquals("2699（2）", BottleneckExcelUtils.uniqueSheetNameParen(wb, "2699"));
            wb.createSheet("2699（2）");
            assertEquals("2699（3）", BottleneckExcelUtils.uniqueSheetNameParen(wb, "2699"));
        }
    }

    @Test
    void returnsBaseWhenFree() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            assertEquals("2699", BottleneckExcelUtils.uniqueSheetNameParen(wb, "2699"));
        }
    }
}
