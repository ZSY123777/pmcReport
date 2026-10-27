package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PpExportPeriodColsTest {

    @Test
    void mapsHeaderDateNotStoredColNo() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("投产明细（填写）");
            Row head = sheet.createRow(2);
            head.createCell(44).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 8, 15)));
            head.createCell(45).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 8, 22)));
            head.createCell(46).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 9, 1)));
            Map<LocalDate, Integer> cols = PpExportPeriodCols.fromPoi(sheet, 3, 15);
            assertEquals(45, cols.get(LocalDate.of(2026, 8, 15)));
            assertEquals(47, cols.get(LocalDate.of(2026, 9, 1)));
            assertEquals(47, PpExportPeriodCols.excelCol(cols, LocalDate.of(2026, 9, 1), 45));
        }
    }
}
