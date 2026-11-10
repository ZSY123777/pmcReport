package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 落盘公式为紧凑单行（可读生成器可含换行，写入时压平）。
 */
class ModelProdSalesFormulaNewlinePreserveTest {

    @Test
    void setCellFormulaPreservingNewlines_writesCompactFormula() throws Exception {
        String pretty = ModelProdSalesExcelFormula.safeDpPlanWeek(
                "'项目'!BO15", "'项目'!BI17", "'项目'!BN18", "'项目'!BO21");
        assertTrue(pretty.contains("\n"), "生成器内部可含换行: " + pretty);

        byte[] bytes;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("t");
            Cell cell = sheet.createRow(0).createCell(0);
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, pretty);
            assertEquals(CellType.FORMULA, cell.getCellType());
            assertFalse(cell.getCellFormula().contains("\n"),
                    "POI 读到的公式应已紧凑: " + cell.getCellFormula());
            wb.write(bos);
            bytes = bos.toByteArray();
        }

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Cell cell = wb.getSheetAt(0).getRow(0).getCell(0);
            String back = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
            assertTrue(back != null && !back.isBlank(), "读回应有公式");
            assertFalse(back.contains("\n"), "落盘后应为紧凑单行，实际: " + back);
            assertTrue(back.contains("BO15") || back.contains("BI17"), back);
        }
    }
}
