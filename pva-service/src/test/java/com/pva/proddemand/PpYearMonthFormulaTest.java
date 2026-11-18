package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 月/年合计：月列加周；年/TOTAL 优先加月列。 */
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
            // 无 2026 月列时回退周列；连续周用 SUM(K4:L4)（空串当 0）
            assertTrue(y26.startsWith("SUM("), y26);
            assertTrue(y26.contains("K4") || y26.contains("L4"), y26);
            assertTrue(y26.contains(":"), "prefer range form SUM(K4:L4): " + y26);

            String jan = sh.getRow(3).getCell(22).getCellFormula();
            assertTrue(jan.contains("U4") || jan.contains("V4"), jan);

            String y27 = sh.getRow(3).getCell(24).getCellFormula();
            assertTrue(y27.contains("W4") && y27.contains("X4"), y27);
            assertTrue(!y27.contains("U4") && !y27.contains("V4"), "2027Total should roll up month cols, not weeks: " + y27);
        }
    }

    @Test
    void yearTotalPrefersMonthColumnsWhenPresent() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("detail");
            Row band = sh.createRow(0);
            Row head = sh.createRow(2);
            band.createCell(10).setCellValue(" 2026/7/1");
            head.createCell(10).setCellValue(0);
            band.createCell(11).setCellValue(" 2026/7/8");
            head.createCell(11).setCellValue(0);
            head.createCell(12).setCellValue("Jul-26");
            head.createCell(13).setCellValue("Aug-26");
            head.createCell(14).setCellValue("2026 Total");
            sh.createRow(3);

            PpExportSheetStyles.writeYearTotalFormulas(sh, 3, 4, 4);

            String y26 = sh.getRow(3).getCell(14).getCellFormula();
            assertNotNull(y26);
            assertTrue(y26.contains("M4") && y26.contains("N4"), "year should sum month cols: " + y26);
            assertTrue(!y26.contains("K4") && !y26.contains("L4"), "year should not rescan weeks: " + y26);
        }
    }

    /** 模版形态：周日期在第 1 行，第 2 行空，第 3 行占位 0，年度合计在第 1 行。 */
    @Test
    void yearTotalSumsAll2026WeeksFromRow1DateBand() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("detail");
            Row band = sh.createRow(0);
            Row head = sh.createRow(2);
            int col = 19;
            for (int m = 1; m <= 12; m++) {
                for (int d : new int[] { 1, 8, 15, 22 }) {
                    band.createCell(col).setCellValue(" 2026/" + m + "/" + d);
                    head.createCell(col).setCellValue(0);
                    col++;
                }
            }
            int totalCol = col;
            band.createCell(totalCol).setCellValue("Y26 total");
            head.createCell(totalCol).setCellValue(0);
            sh.createRow(3);

            PpExportSheetStyles.writeYearTotalFormulas(sh, 3, 4, 4);

            String formula = sh.getRow(3).getCell(totalCol).getCellFormula();
            assertNotNull(formula);
            assertTrue(formula.startsWith("SUM("), formula);
            assertTrue(formula.contains("S4:") || formula.contains("T4:"), formula);
            String lastWeek = PpExportTemplateTrim.columnName(totalCol) + "4";
            assertTrue(formula.contains(lastWeek), "should sum through last 2026 week: " + formula);
            String totalColRef = PpExportTemplateTrim.columnName(totalCol + 1) + "4";
            assertTrue(!formula.contains(totalColRef), "year total must not include itself: " + formula);
        }
    }
}
