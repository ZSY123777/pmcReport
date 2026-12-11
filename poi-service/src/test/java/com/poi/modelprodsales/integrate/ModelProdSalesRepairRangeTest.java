package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 空厂不写返修；有套时物料月格按厂别系数，模块产出从第二个月乘良率。 */
class ModelProdSalesRepairRangeTest {

    @Test
    void emptyPlantDoesNotKeepRepairRows() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("2000");
            int header0 = ModelProdSalesLayout.rowHeader() - 1;
            int catCol = ModelProdSalesLayout.colItem();
            Row header = sheet.createRow(header0);
            header.createCell(catCol).setCellValue("类别");
            header.createCell(catCol + 1).setCellValue("26/9/1");
            Row leftover = sheet.createRow(header0 + 1);
            leftover.createCell(catCol).setCellValue(
                    ModelProdSalesLayout.ITEM_LABELS[ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL]);
            ModelProdSalesSheetBalanceSupport.writeRdRepair(sheet, null);
            Cell label = sheet.getRow(header0 + 1).getCell(catCol);
            assertTrue(label == null || label.getCellType() == CellType.BLANK
                    || label.getStringCellValue().trim().isEmpty());
            Row second = sheet.getRow(header0 + 2);
            assertTrue(second == null || second.getCell(catCol) == null
                    || second.getCell(catCol).getCellType() == CellType.BLANK);
        }
    }

    @Test
    void repairFormulaStartsAtFirstDataRow() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = plantSheet(wb, "1000");
            ModelProdSalesSheetBalanceSupport.writeRdRepair(sheet, null);
            assertRepair(sheet, "*(1-0.98*0.88)", "*0.57");
        }
    }

    @Test
    void numberedPlantUsesBaseRates() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = plantSheet(wb, "1000_2");
            ModelProdSalesSheetBalanceSupport.writeRdRepair(sheet, null);
            assertRepair(sheet, "*(1-0.98*0.88)", "*0.57");
        }
    }

    @Test
    void groupSummaryUsesDefaultRates() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = plantSheet(wb, "集团汇总");
            ModelProdSalesSheetBalanceSupport.writeRdRepair(sheet, null);
            assertRepair(sheet, "*(1-0.975*0.91)", "*0.57");
        }
    }

    private static Sheet plantSheet(XSSFWorkbook wb, String name) {
        Sheet sheet = wb.createSheet(name);
        int header0 = ModelProdSalesLayout.rowHeader() - 1;
        int catCol = ModelProdSalesLayout.colItem();
        int deptCol = ModelProdSalesLayout.colDept();
        int month1 = catCol + 1;
        int month2 = catCol + 2;
        Row header = sheet.createRow(header0);
        header.createCell(deptCol).setCellValue("部门");
        header.createCell(catCol).setCellValue("类别");
        header.createCell(month1).setCellValue("2026-01");
        header.createCell(month2).setCellValue("2026-02");
        int data0 = ModelProdSalesLayout.rowDataStart() - 1;
        Row data = sheet.createRow(data0);
        data.createCell(deptCol).setCellValue("RD");
        data.createCell(catCol).setCellValue(ModelProdSalesLayout.ITEM_LABELS[0]);
        data.createCell(month1).setCellValue(100);
        data.createCell(month2).setCellValue(80);
        return sheet;
    }

    private static void assertRepair(Sheet sheet, String factor, String yieldTail) {
        int catCol = ModelProdSalesLayout.colItem();
        int deptCol = ModelProdSalesLayout.colDept();
        int month1 = catCol + 1;
        int month2 = catCol + 2;
        int data0 = ModelProdSalesLayout.rowDataStart() - 1;
        int dataExcel = data0 + 1;
        String monthLetter = com.poi.modelprodsales.ModelProdSalesExcelUtils.colLetterFromIndex(month1);
        Row repair = sheet.getRow(data0 + 1);
        assertEquals("瓶颈投产-物料", repair.getCell(catCol).getStringCellValue());
        assertEquals("RD返修", repair.getCell(7).getStringCellValue());
        if (deptCol != 7) {
            assertEquals("RD", repair.getCell(deptCol).getStringCellValue());
        }
        Cell formula = repair.getCell(month1);
        assertEquals(CellType.FORMULA, formula.getCellType());
        String text = formula.getCellFormula();
        assertTrue(text.contains(monthLetter + dataExcel + ":" + monthLetter + dataExcel), text);
        assertTrue(text.contains(factor), text);
        assertFalse(text.contains("$"), text);
        Row module = sheet.getRow(data0 + 2);
        assertEquals("模块产出", module.getCell(catCol).getStringCellValue());
        Cell first = module.getCell(month1);
        assertTrue(first == null || first.getCellType() == CellType.BLANK);
        Cell second = module.getCell(month2);
        assertEquals(CellType.FORMULA, second.getCellType());
        String prev = com.poi.modelprodsales.ModelProdSalesExcelUtils.colLetterFromIndex(month1);
        assertEquals(prev + (data0 + 2) + yieldTail, second.getCellFormula());
        assertEquals(ModelProdSalesLayout.ITEM_LABELS[0],
                sheet.getRow(data0).getCell(catCol).getStringCellValue());
    }
}
