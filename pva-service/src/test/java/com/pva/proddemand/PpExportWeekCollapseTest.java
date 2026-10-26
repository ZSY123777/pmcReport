package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PpExportWeekCollapseTest {

    @Test
    void collapsesColumnsBeforeKeepFrom() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("良率");
            Row header = sheet.createRow(2);
            LocalDate[] days = {
                    LocalDate.of(2026, 9, 22),
                    LocalDate.of(2026, 10, 1),
                    LocalDate.of(2026, 10, 8),
                    LocalDate.of(2026, 10, 15),
                    LocalDate.of(2026, 10, 22)
            };
            for (int i = 0; i < days.length; i++) {
                header.createCell(10 + i).setCellValue(java.sql.Date.valueOf(days[i]));
            }
            PpExportSheetStyles.collapseWeeksBefore(sheet, 3, 10,
                    LocalDate.of(2026, 10, 15));
            XSSFSheet xs = (XSSFSheet) sheet;
            boolean hiddenPast = xs.isColumnHidden(10) || xs.isColumnHidden(11) || xs.isColumnHidden(12);
            boolean keepVisible = !xs.isColumnHidden(13) && !xs.isColumnHidden(14);
            assertTrue(hiddenPast, "10/15 之前的周列应收起");
            assertTrue(keepVisible, "10/15 及之后应展开");
        }
    }
}
