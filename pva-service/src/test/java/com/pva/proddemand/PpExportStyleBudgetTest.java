package com.pva.proddemand;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import org.apache.poi.xssf.usermodel.XSSFSheet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 导出样式不得按单元格膨胀（Excel 上限 64000 CellStyle）。 */
class PpExportStyleBudgetTest {

    @Test
    void metaMergeBorderCleanupUsesBoundedStyles() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("detail");
            Row h = sh.createRow(2);
            h.createCell(4).setCellValue("PC");
            h.createCell(5).setCellValue("Item");
            h.createCell(6).setCellValue("2026/1/1");
            PpSheetLayout layout = PpSheetLayout.forNameMap(
                    java.util.Map.of("PC", 4, "Item", 5, "制程", 7, "优先级", 8), true);
            int stylesBefore = wb.getStylesSource().getNumCellStyles();
            for (int r = 5; r < 505; r += 3) {
                sh.createRow(r - 1).createCell(7).setCellValue("光学");
                sh.createRow(r).createCell(7);
                sh.createRow(r + 1).createCell(7);
                sh.addMergedRegion(new CellRangeAddress(r - 1, r + 1, 7, 7));
            }
            PpExportSheetStyles.finishDetailMetaBorderCleanup(sh, layout, 5, 504);
            int stylesAfter = wb.getStylesSource().getNumCellStyles();
            assertTrue(stylesAfter - stylesBefore < 200,
                    "merge border cleanup added too many styles: " + (stylesAfter - stylesBefore));
        }
    }

    @Test
    void personalScrubRemovesYearTotalAndKeepsWeek() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("detail");
            Row header = sh.createRow(2);
            header.createCell(14).setCellValue("Item");
            header.createCell(15).setCellValue("2026 Total");
            header.createCell(16).setCellValue("2026/10/15");
            header.createCell(17).setCellValue("JAN-27");
            Row data = sh.createRow(3);
            data.createCell(15).setCellValue(100);
            data.createCell(16).setCellValue(7);
            data.createCell(17).setCellValue(9);
            PpExportSheetStyles.scrubPersonalNonWeekColumns(sh, 3, 4, 4, 14);
            assertTrue(sh.isColumnHidden(15), "2026 Total should be hidden");
            assertTrue(sh.isColumnHidden(17), "month rollup should be hidden");
            assertFalse(sh.isColumnHidden(16), "week column must stay");
            assertEquals(7d, sh.getRow(3).getCell(16).getNumericCellValue(), 0.001);
        }
    }

    @Test
    void detailAutoFilterDoesNotIncludeWeekColumns() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("detail");
            PpSheetLayout layout = PpSheetLayout.forNameMap(
                    java.util.Map.of("PC", 4, "Item", 5, "制程", 7, "优先级", 8), true);
            Row h = sh.createRow(2);
            h.createCell(4).setCellValue("PC");
            h.createCell(5).setCellValue("Item");
            h.createCell(6).setCellValue("2026/1/1");
            sh.createRow(3).createCell(4).setCellValue("PC1");
            PpExportSheetStyles.applyDetailSheet(sh, layout, 3, 4, 4, 20, "202610W3");
            XSSFSheet xssf = (XSSFSheet) sh;
            assertNotNull(xssf.getCTWorksheet().getAutoFilter());
            String ref = xssf.getCTWorksheet().getAutoFilter().getRef();
            assertTrue(ref.matches("(?i)[A-Z]+3:[A-Z]+4"),
                    "filter ref should be compact meta cols, got " + ref);
            assertFalse(ref.contains(":M"), "must not span week columns");
        }
    }

    @Test
    void lastDetailRowRestoresBottomBorderAfterMetaMergeCleanup() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("detail");
            PpSheetLayout layout = PpSheetLayout.forNameMap(
                    java.util.Map.of("PC", 4, "Item", 5, "制程", 7, "优先级", 8), true);
            for (int r = 4; r <= 6; r++) {
                sh.createRow(r - 1).createCell(4).setCellValue("PC1");
                sh.getRow(r - 1).createCell(5).setCellValue("Plan Input");
            }
            sh.addMergedRegion(new CellRangeAddress(3, 5, 4, 4));
            PpExportSheetStyles.applyDetailSheet(sh, layout, 3, 4, 6, 12, "202610W3");
            Cell last = sh.getRow(5).getCell(4);
            assertTrue(last.getCellStyle() instanceof XSSFCellStyle);
            assertEquals(BorderStyle.MEDIUM, ((XSSFCellStyle) last.getCellStyle()).getBorderBottom());
        }
    }
}
