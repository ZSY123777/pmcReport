package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesDiffRowGuardTest {

    @Test
    void dataMode_keepsDiffWeekAndMonthFormulas() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet("1000");
            ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(Collections.singletonList(Integer.valueOf(2026)));
            int header0 = ModelProdSalesLayout.rowHeader() - 1;
            int catCol = ModelProdSalesLayout.colItem();
            int monthCol = cols.monthCol(0, 11);
            int weekCol = cols.weekCol(0, 11, 0);
            Row header = sheet.createRow(header0);
            header.createCell(catCol).setCellValue(ModelProdSalesLayout.HEADER_CATEGORY);
            header.createCell(monthCol).setCellValue("2026-11");
            header.createCell(weekCol).setCellValue("26/11/1");

            int diffRow = header0 + 2;
            Row diff = sheet.createRow(diffRow);
            diff.createCell(catCol).setCellValue(ModelProdSalesLayout.ITEM_LABEL_OPTICAL_DIFF);
            diff.createCell(monthCol).setCellFormula("C" + (diffRow + 1) + "-D" + (diffRow + 1));
            diff.createCell(weekCol).setCellFormula("C" + (diffRow + 1) + "-D" + (diffRow + 1));

            Row sales = sheet.createRow(header0 + 3);
            sales.createCell(catCol).setCellValue("销售预测");
            sales.createCell(weekCol).setCellFormula("1+1");

            ModelProdSalesFormulaValueFlattener.flattenOutputSheets(wb, null);

            assertEquals(CellType.FORMULA, diff.getCell(monthCol).getCellType());
            assertEquals(CellType.FORMULA, diff.getCell(weekCol).getCellType());
            assertFalse(diff.getCell(weekCol).getCellFormula().contains("$"));
            assertEquals(CellType.NUMERIC, sales.getCell(weekCol).getCellType());
        }
    }

    @Test
    void diffLabel_graysEveryWeekAndMonth() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet("1000");
            int header0 = ModelProdSalesLayout.rowHeader() - 1;
            int catCol = ModelProdSalesLayout.colItem();
            Row header = sheet.createRow(header0);
            header.createCell(catCol).setCellValue(ModelProdSalesLayout.HEADER_CATEGORY);
            header.createCell(20).setCellValue("2026-11");
            header.createCell(21).setCellValue("26/11/1");
            header.createCell(22).setCellValue("26/11/8");

            int row0 = 3;
            Row diff = sheet.createRow(row0);
            diff.createCell(catCol).setCellValue(ModelProdSalesLayout.ITEM_LABEL_MODULE_DIFF);
            diff.createCell(20).setCellFormula("A4-B4");
            diff.createCell(21).setCellFormula("A4-B4");
            diff.createCell(22).setCellFormula("A4-B4");

            ModelProdSalesPlantEditLockSupport.apply(sheet);

            assertTrue(grayLocked(diff.getCell(20)));
            assertTrue(grayLocked(diff.getCell(21)));
            assertTrue(grayLocked(diff.getCell(22)));
            assertEquals(CellType.FORMULA, diff.getCell(21).getCellType());
        }
    }

    private static boolean grayLocked(Cell cell) {
        if (!cell.getCellStyle().getLocked()) {
            return false;
        }
        if (!(cell.getCellStyle() instanceof XSSFCellStyle)) {
            return false;
        }
        XSSFCellStyle style = (XSSFCellStyle) cell.getCellStyle();
        if (style.getFillPattern() != FillPatternType.SOLID_FOREGROUND) {
            return false;
        }
        byte[] rgb = style.getFillForegroundColorColor().getRGB();
        int o = rgb.length >= 4 ? rgb.length - 3 : 0;
        return (rgb[o] & 0xFF) == 0xD9 && (rgb[o + 1] & 0xFF) == 0xD9 && (rgb[o + 2] & 0xFF) == 0xD9;
    }
}
