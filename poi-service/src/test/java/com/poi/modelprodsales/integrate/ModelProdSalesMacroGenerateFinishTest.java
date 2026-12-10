package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesMacroGenerateFinishTest {

    @Test
    void dropDeadSum_keepsLiveArgsAndDropsRef() {
        assertEquals("=SUM(IFERROR('1000'!A1,0))",
                ModelProdSalesMacroGenerateFinish.dropDeadSum("=SUM(IFERROR('1000'!A1,0),#REF!)"));
        assertEquals("", ModelProdSalesMacroGenerateFinish.dropDeadSum("=SUM(#REF!)"));
        assertEquals("", ModelProdSalesMacroGenerateFinish.dropDeadSum("='项目'!A1+#REF!"));
    }

    @Test
    void finish_blanksCapacityWeeksAndClearsDeadProjectFormula() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                    project.createRow(0).createCell(0), "SUM(IFERROR('1000'!A1,0),#REF!)");
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                    project.getRow(0).createCell(1), "'项目'!B2+#REF!");

            XSSFSheet plant = wb.createSheet("1000");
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
                row.createCell(week).setCellValue(i == 0 ? 12d : 0d);
            }

            ModelProdSalesMacroGenerateFinish.apply(wb, null);

            assertEquals(CellType.BLANK, plant.getRow(data0 + ModelProdSalesLayout.ITEM_PMC_REPLY).getCell(week).getCellType());
            assertEquals(CellType.BLANK, plant.getRow(data0 + ModelProdSalesLayout.ITEM_BOTTLENECK_OPTICAL_CAPACITY).getCell(week).getCellType());
            assertEquals(CellType.BLANK, plant.getRow(data0 + ModelProdSalesLayout.ITEM_MODULE_CAPACITY).getCell(week).getCellType());
            assertEquals(12d, plant.getRow(data0).getCell(week).getNumericCellValue(), 0.001d);

            String kept = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(project.getRow(0).getCell(0));
            assertTrue(kept.contains("1000") && !kept.toUpperCase().contains("#REF!"), kept);
            assertEquals(CellType.BLANK, project.getRow(0).getCell(1).getCellType());
        }
    }
}
