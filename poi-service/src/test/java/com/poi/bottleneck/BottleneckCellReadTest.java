package com.poi.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FormulaError;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BottleneckCellReadTest {

    @Test
    void cellString_formulaErrorCached_returnsEmpty() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet();
            XSSFCell cell = (XSSFCell) sh.createRow(0).createCell(0);
            cell.setCellFormula("NA()");
            cell.getCTCell().setV(FormulaError.NA.getString());
            assertEquals(CellType.FORMULA, cell.getCellType());
            assertEquals("", BottleneckExcelUtils.cellString(sh, 0, 0));
        }
    }

    @Test
    void cellString_directError_returnsEmpty() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet();
            Cell cell = sh.createRow(0).createCell(0);
            cell.setCellErrorValue((byte) 42);
            assertEquals(CellType.ERROR, cell.getCellType());
            assertEquals("", BottleneckExcelUtils.cellString(sh, 0, 0));
        }
    }

    @Test
    void cellDouble_formulaErrorCached_returnsZero() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet();
            XSSFCell cell = (XSSFCell) sh.createRow(0).createCell(0);
            cell.setCellFormula("NA()");
            cell.getCTCell().setV(FormulaError.NA.getString());
            assertEquals(0, BottleneckExcelUtils.cellDouble(sh, 0, 0), 0.001);
        }
    }
}
