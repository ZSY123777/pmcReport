package com.pva.excel;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class CellValuesDecimalQtyTest {

    @Test
    void decimalQty_usesCachedFormulaResultNotLiveEvaluate() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("s");
            sh.createRow(0).createCell(0).setCellValue(140);
            XSSFCell formula = (XSSFCell) sh.createRow(1).createCell(1);
            formula.setCellFormula("A1");
            formula.getCTCell().setV("140");
            assertEquals(0, new BigDecimal("140").compareTo(CellValues.decimalQty(formula)));
            formula.getCTCell().setV("0");
            assertEquals(0, BigDecimal.ZERO.compareTo(CellValues.decimalQty(formula)));
        }
    }

    @Test
    void pastWeekImportQty_formulaCacheKeepsDecimalWhenFormatIsInteger() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            XSSFCell formula = (XSSFCell) wb.createSheet("s").createRow(0).createCell(0);
            formula.setCellFormula("A1");
            formula.getCTCell().setV("8.5");
            formula.getCellStyle().setDataFormat(wb.createDataFormat().getFormat("0"));
            assertEquals(0, new BigDecimal("8.5").compareTo(CellValues.pastWeekImportQty(formula)));
        }
    }

    @Test
    void pastWeekImportQty_keepsRawDecimalWhenFormatShowsInteger() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            XSSFCell cell = (XSSFCell) wb.createSheet("s").createRow(0).createCell(0);
            cell.setCellValue(53.1);
            cell.getCellStyle().setDataFormat(wb.createDataFormat().getFormat("0"));
            assertEquals(0, new BigDecimal("53.1").compareTo(CellValues.pastWeekImportQty(cell)));
        }
    }

    @Test
    void pastWeekImportQty_staleNumericCacheSkippedWhenShownZero() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("s");
            sh.createRow(0).createCell(0).setCellValue(180);
            XSSFCell formula = (XSSFCell) sh.createRow(1).createCell(1);
            formula.setCellFormula("IF(A1>1000,A1,0)");
            formula.getCTCell().setV("53.1");
            BigDecimal q = CellValues.pastWeekImportQty(formula);
            assertNotNull(q);
            assertEquals(0, new BigDecimal("53.1").compareTo(q));
        }
    }

    @Test
    void pastWeekImportQty_xssfStrEmptyIgnoresNumericV() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            XSSFCell formula = (XSSFCell) wb.createSheet("s").createRow(0).createCell(0);
            formula.setCellFormula("IF(1=0,5,\"\")");
            formula.getCTCell().setT(
                    org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellType.STR);
            formula.getCTCell().setV("");
            assertNull(CellValues.pastWeekImportQty(formula));
        }
    }

    @Test
    void pastWeekImportQty_shownNumberStillImports() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("s");
            sh.createRow(0).createCell(0).setCellValue(430);
            assertNotNull(CellValues.pastWeekImportQty(sh.getRow(0).getCell(0)));
        }
    }

    @Test
    void pastWeekImportQty_emptyStringFormulaResultIsNull() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("s");
            XSSFCell formula = (XSSFCell) sh.createRow(0).createCell(0);
            formula.setCellFormula("IF(1=0,180,\"\")");
            formula.getCTCell().setT(
                    org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellType.STR);
            formula.getCTCell().setV("");
            assertNull(CellValues.pastWeekImportQty(formula));
        }
    }

    @Test
    void decimalQty_blankDashIsNull() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("s");
            sh.createRow(0).createCell(0).setCellValue("-");
            assertNull(CellValues.decimalQty(sh.getRow(0).getCell(0)));
        }
    }
}
