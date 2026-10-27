package com.pva.proddemand;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpPeriodHeaderImportTest {

    @Test
    void yearTotalNotImportable() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            org.apache.poi.ss.usermodel.Cell cell = wb.createSheet().createRow(0).createCell(0);
            cell.setCellValue("2026 Total");
            PpPeriodHeader ph = PpPeriodHeader.parse(cell, 1);
            assertTrue(ph != null && PpPeriodHeader.KIND_YEAR_TOTAL.equals(ph.kind));
            assertFalse(ph.importable());
        }
    }

    @Test
    void writeWeekDatesTurnsTextIntoExcelDate() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            org.apache.poi.ss.usermodel.Row row = wb.createSheet().createRow(2);
            row.createCell(18).setCellValue(" 2026/10/22");
            PpPeriodHeader.writeWeekDates(row, 18);
            org.apache.poi.ss.usermodel.Cell cell = row.getCell(18);
            assertTrue(org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(cell));
            assertTrue(PpPeriodHeader.parse(cell, 19).periodDate.equals(java.time.LocalDate.of(2026, 10, 22)));
        }
    }
}
