package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpExportRollupHeaderTest {

    @Test
    void rollupHeadersMatchHomeGridLabels() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("detail");
            Row band = sh.createRow(1);
            Row head = sh.createRow(2);
            int c = 10;
            band.createCell(c).setCellValue(12);
            head.createCell(c++).setCellValue(java.sql.Date.valueOf(LocalDate.of(2027, 12, 22)));
            head.createCell(c++).setCellValue("");
            head.createCell(c++).setCellValue("");
            for (int m = 1; m <= 12; m++) {
                head.createCell(c++).setCellValue(m);
            }
            head.createCell(c).setCellValue("Y6 total");

            PpExportSheetStyles.mergeDetailMonthHeader(sh, 3);
            PpExportSheetStyles.applyDetailRollupHeaderLabels(sh, 3, "202612W4", c + 30);

            assertEquals("", text(head, 11));
            assertEquals("", text(head, 12));
            assertEquals("JAN-26", text(head, 13));
            assertEquals("DEC-26", text(head, 24));
            assertEquals("2026 Total", text(head, 25));
            assertEquals("JAN-27", text(head, 26));
            assertEquals("DEC-27", text(head, 37));
            assertEquals("2027 Total", text(head, 38));
            int tailCol = PpExportSheetStyles.detailRollupEndCol0(sh, 3) + 1;
            head.createCell(tailCol).setCellValue("字段1");
            sh.createRow(4).createCell(tailCol).setCellValue(157);
            PpExportSheetStyles.scrubDetailColumnsAfterRollup(sh, 3, 5, 10, "202612W4");
            assertEquals("", text(sh.getRow(4), tailCol));
        }
    }

    @Test
    void templateTailJunkColumnsRemovedBeforeHiddenMeta() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("detail");
            Row band = sh.createRow(1);
            Row head = sh.createRow(2);
            int c = 10;
            band.createCell(c).setCellValue(12);
            head.createCell(c++).setCellValue(java.sql.Date.valueOf(LocalDate.of(2027, 12, 22)));
            head.createCell(c++).setCellValue("");
            head.createCell(c++).setCellValue("");
            for (int m = 1; m <= 12; m++) {
                head.createCell(c++).setCellValue(m);
            }
            head.createCell(c).setCellValue("Y6 total");
            PpExportSheetStyles.applyDetailRollupHeaderLabels(sh, 3, "202612W4", c + 30);
            int rollupEnd = PpExportSheetStyles.detailRollupEndCol0(sh, 3);
            head.createCell(rollupEnd + 1).setCellValue("junk1");
            head.createCell(rollupEnd + 2).setCellValue("junk2");
            head.createCell(rollupEnd + 3).setCellValue(PpPlanScope.HIDDEN_ROW_NO);
            head.createCell(rollupEnd + 4).setCellValue(PpPlanScope.HIDDEN_VERSION);
            head.createCell(rollupEnd + 5).setCellValue(PpPlanScope.HIDDEN_STAMP);
            sh.createRow(4).createCell(rollupEnd + 1).setCellValue(999);

            PpExportSheetStyles.hideDetailTemplateTailAfterRollup(sh, 3, 10);

            Row headAfter = sh.getRow(2);
            assertEquals(PpPlanScope.HIDDEN_ROW_NO, text(headAfter, rollupEnd + 1));
            assertEquals(PpPlanScope.HIDDEN_VERSION, text(headAfter, rollupEnd + 2));
            assertEquals(PpPlanScope.HIDDEN_STAMP, text(headAfter, rollupEnd + 3));
            assertEquals("", text(sh.getRow(4), rollupEnd + 1));
            assertTrue(sh.isColumnHidden(rollupEnd + 1));
        }
    }

    @Test
    void rollupHeaderUsesGreenAndPeachBands() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("detail");
            Row band = sh.createRow(1);
            Row head = sh.createRow(2);
            int c = 10;
            band.createCell(c).setCellValue(12);
            head.createCell(c++).setCellValue(java.sql.Date.valueOf(LocalDate.of(2027, 12, 22)));
            head.createCell(c++).setCellValue("");
            head.createCell(c++).setCellValue("");
            for (int m = 1; m <= 12; m++) {
                head.createCell(c++).setCellValue(m);
            }
            head.createCell(c).setCellValue("Y6 total");
            sh.createRow(3).createCell(5).setCellValue("Plan Input");
            sh.createRow(4).createCell(5).setCellValue("Real Input");
            PpSheetLayout layout = PpSheetLayout.forNameMap(
                    java.util.Map.of("PC", 4, "Item", 5, "制程", 7, "优先级", 8), true);
            PpExportSheetStyles.applyDetailSheet(sh, layout, 3, 4, 5, c + 30, "202612W4");

            assertFill(head.getCell(25), new Color(217, 234, 211));
            assertFill(head.getCell(26), new Color(252, 228, 214));
            assertFill(head.getCell(38), new Color(252, 228, 214));
            assertFill(sh.getRow(3).getCell(26), new Color(252, 228, 214));
            String dec27 = sh.getRow(3).getCell(37).getCellFormula();
            assertFalse(dec27.contains("AL4"), "month sum must not include itself: " + dec27);
            assertEquals(sh.getColumnWidth(13), sh.getColumnWidth(37));
        }
    }

    private static void assertFill(org.apache.poi.ss.usermodel.Cell cell, Color want) {
        assertNotNull(cell);
        assertNotNull(cell.getCellStyle());
        XSSFColor got = ((XSSFCellStyle) cell.getCellStyle()).getFillForegroundColorColor();
        assertNotNull(got);
        byte[] rgb = got.getRGB();
        assertEquals(want.getRed(), rgb[0] & 0xFF);
        assertEquals(want.getGreen(), rgb[1] & 0xFF);
        assertEquals(want.getBlue(), rgb[2] & 0xFF);
    }

    private static String text(Row row, int col0) {
        if (row == null || row.getCell(col0) == null) {
            return "";
        }
        return com.pva.excel.CellValues.rawCellText(row.getCell(col0)).trim();
    }
}
