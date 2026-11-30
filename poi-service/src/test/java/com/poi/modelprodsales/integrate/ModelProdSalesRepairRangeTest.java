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

/** 空厂不写返修；有套时 SUMIFS 从数据区第一行起，不含表头。 */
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
            Sheet sheet = wb.createSheet("1000");
            int header0 = ModelProdSalesLayout.rowHeader() - 1;
            int catCol = ModelProdSalesLayout.colItem();
            int weekCol = catCol + 1;
            Row header = sheet.createRow(header0);
            header.createCell(catCol).setCellValue("类别");
            header.createCell(weekCol).setCellValue("26/9/1");
            int data0 = ModelProdSalesLayout.rowDataStart() - 1;
            Row data = sheet.createRow(data0);
            data.createCell(catCol).setCellValue(ModelProdSalesLayout.ITEM_LABELS[0]);
            data.createCell(weekCol).setCellValue(100);
            ModelProdSalesSheetBalanceSupport.writeRdRepair(sheet, null);
            Row repair = sheet.getRow(data0 + 1);
            Cell formula = repair.getCell(weekCol);
            assertEquals(CellType.FORMULA, formula.getCellType());
            String text = formula.getCellFormula();
            assertTrue(text.contains("$41:"), text);
            assertFalse(text.contains("$40"), text);
        }
    }
}
