package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 月/年合计：当年 Total 加周列，次年 Total 加月列。 */
class PpYearMonthFormulaTest {

    @Test
    void yearTotalUsesWeeks_monthTotalUsesWeeks_nextYearTotalUsesMonths() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("detail");
            Row band = sh.createRow(1);
            Row head = sh.createRow(2);
            // 2026 weeks (grouped)
            band.createCell(10).setCellValue(7);
            head.createCell(10).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 7, 1)));
            band.createCell(11).setCellValue(7);
            head.createCell(11).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 7, 8)));
            head.createCell(12).setCellValue("2026Total");
            // 2027 weeks + month labels
            band.createCell(20).setCellValue(1);
            head.createCell(20).setCellValue(java.sql.Date.valueOf(LocalDate.of(2027, 1, 1)));
            band.createCell(21).setCellValue(1);
            head.createCell(21).setCellValue(java.sql.Date.valueOf(LocalDate.of(2027, 1, 8)));
            head.createCell(22).setCellValue("Jan-27");
            head.createCell(23).setCellValue("Feb-27");
            head.createCell(24).setCellValue("2027Total");
            sh.createRow(3);

            PpExportSheetStyles.writeYearTotalFormulas(sh, 3, 4, 4);

            String y26 = sh.getRow(3).getCell(12).getCellFormula();
            assertNotNull(y26);
            assertTrue(y26.startsWith("SUM("), y26);
            assertTrue(y26.contains("K4") || y26.contains("L4"), y26);

            String jan = sh.getRow(3).getCell(22).getCellFormula();
            assertTrue(jan.contains("U4") || jan.contains("V4"), jan);

            String y27 = sh.getRow(3).getCell(24).getCellFormula();
            assertTrue(y27.contains("W4") && y27.contains("X4"), y27);
            assertTrue(!y27.contains("U4") && !y27.contains("V4"), "2027Total should roll up month cols, not weeks: " + y27);
        }
    }
}
