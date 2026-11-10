package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PpDetailWeekColumnsTest {

    @Test
    void dateMapUsesItemAfterColNotRow0Duplicates() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("投产明细（填写）");
            sh.createRow(0).createCell(10).setCellValue("2026/9/1");
            Row h3 = sh.createRow(2);
            h3.createCell(2).setCellValue("Join");
            h3.createCell(14).setCellValue("Item");
            h3.createCell(20).setCellValue(java.util.Date.from(
                    LocalDate.of(2026, 10, 8).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()));
            h3.createCell(21).setCellValue(java.util.Date.from(
                    LocalDate.of(2026, 10, 15).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()));
            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(h3);
            Map<LocalDate, Integer> map = PpDetailWeekColumns.dateToColumnMap(sh, layout, 3);
            assertEquals(21, map.get(LocalDate.of(2026, 10, 8)));
            assertEquals(22, map.get(LocalDate.of(2026, 10, 15)));
        }
    }
}
