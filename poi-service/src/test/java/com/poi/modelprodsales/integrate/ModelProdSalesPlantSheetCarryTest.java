package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesPlantSheetCarryTest {

    @Test
    void secondGenerate_renamesOldPlantAndCopiesBottleneckOntoNewSheet() throws Exception {
        byte[] previous = workbookBytes(7d, false);
        byte[] fresh = workbookBytes(99d, true);
        byte[] out = ModelProdSalesOutputReconcileSupport.reconcile(previous, fresh);
        try (XSSFWorkbook wb = new XSSFWorkbook(new java.io.ByteArrayInputStream(out))) {
            XSSFSheet current = wb.getSheet("1000");
            XSSFSheet archived = wb.getSheet("1000_旧");
            assertNotNull(current);
            assertNotNull(archived);
            assertTrue(wb.getSheet("1000_2") == null);
            int data0 = ModelProdSalesLayout.rowDataStart() - 1;
            int week = weekCol();
            Cell bn = current.getRow(data0 + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL).getCell(week);
            assertEquals(7d, bn.getNumericCellValue(), 0.001d);
            Cell sales = current.getRow(data0).getCell(week);
            assertEquals(99d, sales.getNumericCellValue(), 0.001d);
            String formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(
                    wb.getSheet("项目").getRow(0).getCell(0));
            assertTrue(formula.contains("'1000'!"), formula);
            assertTrue(!formula.contains("1000_旧"), formula);
            String archivedFormula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(
                    archived.getRow(0).getCell(0));
            assertTrue(archivedFormula.contains("'1000_旧'!"), archivedFormula);
        }
    }

    private static byte[] workbookBytes(double bottleneck, boolean withProjectFormula) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            if (withProjectFormula) {
                XSSFSheet project = wb.createSheet("项目");
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                        project.createRow(0).createCell(0), "'1000'!A1");
            }
            XSSFSheet plant = wb.createSheet("1000");
            if (!withProjectFormula) {
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                        plant.createRow(0).createCell(0), "'1000'!A1");
            }
            int header0 = ModelProdSalesLayout.rowHeader() - 1;
            int data0 = ModelProdSalesLayout.rowDataStart() - 1;
            String[] fixed = ModelProdSalesHeaderCatalog.plantFixedHeaders();
            Row header = plant.createRow(header0);
            for (int c = 0; c < fixed.length; c++) {
                header.createCell(c).setCellValue(fixed[c]);
            }
            int week = Math.max(fixed.length, 30);
            header.createCell(week).setCellValue("26/11/1");
            int cat = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
            int model = -1;
            for (int i = 0; i < fixed.length; i++) {
                if ("机种-DP/MRP".equals(fixed[i])) {
                    model = i;
                }
            }
            String[] labels = ModelProdSalesLayout.PLANT_SUITE_LABELS;
            for (int i = 0; i < labels.length; i++) {
                Row row = plant.createRow(data0 + i);
                row.createCell(cat).setCellValue(labels[i]);
                if (model >= 0) {
                    row.createCell(model).setCellValue("DP1");
                }
                if (i == 0) {
                    row.createCell(week).setCellValue(withProjectFormula ? 99d : 1d);
                }
                if (i == ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL) {
                    row.createCell(week).setCellValue(bottleneck);
                }
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    private static int weekCol() {
        String[] fixed = ModelProdSalesHeaderCatalog.plantFixedHeaders();
        return Math.max(fixed.length, 30);
    }
}
