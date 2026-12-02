package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 月格和 Total 不能停在常数 0。锚点月之前已有的公式和数字不能被清掉。
 */
class ModelProdSalesPlantMonthSumSupportTest {

    @Test
    void bareZeroMonthAndTotal_becomeSum_historyNumberAndWeekStay() throws Exception {
        YearMonth prev = ModelProdSalesLayout.periodAnchor();
        ModelProdSalesLayout.setPeriodAnchor(YearMonth.of(2026, 6));
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            List<Integer> years = com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport
                    .yearsCoveringRollingWindow(YearMonth.of(2026, 6));
            ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, YearMonth.of(2026, 6));
            Sheet sheet = wb.createSheet("1000");
            ModelProdSalesSheetBuilder.writeHeaders(sheet, years, cols, new ModelProdSalesStyles(wb));
            int row0 = ModelProdSalesLayout.rowDataStart() - 1;
            Row row = sheet.createRow(row0);
            String[] headers = ModelProdSalesHeaderCatalog.plantFixedHeaders();
            int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
            for (int c = 0; c < headers.length; c++) {
                String h = headers[c];
                if ("客户".equals(h) || "大机种".equals(h) || "机种-DP/MRP".equals(h) || "配置".equals(h)) {
                    row.createCell(c).setCellValue("K");
                }
            }
            row.createCell(catCol).setCellValue(ModelProdSalesLayout.ITEM_LABELS[0]);

            int jan = cols.monthCol(0, 1);
            int feb = cols.monthCol(0, 2);
            int june = cols.monthCol(0, 6);
            int janWeek = cols.weekCol(0, 1, 0);
            row.createCell(jan).setCellFormula("0");
            row.createCell(feb).setCellValue(88);
            row.createCell(janWeek).setCellFormula("3+4");
            row.createCell(cols.bridgeTotalCol()).setCellFormula("0");
            row.createCell(june).setCellFormula("SUM(A1)");

            ModelProdSalesPlantMonthSumSupport.rewriteAllPlantSheets(wb, null);

            String janFormula = row.getCell(jan).getCellFormula();
            assertTrue(janFormula.toUpperCase().contains("SUM"), janFormula);
            assertFalse("0".equals(janFormula.trim()), janFormula);
            assertEquals(CellType.NUMERIC, row.getCell(feb).getCellType());
            assertEquals(88d, row.getCell(feb).getNumericCellValue(), 0.01);
            assertEquals("3+4", row.getCell(janWeek).getCellFormula());
            String juneFormula = row.getCell(june).getCellFormula();
            assertTrue(juneFormula.toUpperCase().contains("SUM"), juneFormula);
            String totalFormula = row.getCell(cols.bridgeTotalCol()).getCellFormula();
            assertTrue(totalFormula.toUpperCase().contains("SUM"), totalFormula);
            assertFalse("0".equals(totalFormula.trim()), totalFormula);

            int pmcRow0 = row0 + ModelProdSalesLayout.ITEM_PMC_REPLY;
            Row pmc = sheet.getRow(pmcRow0);
            if (pmc == null) {
                pmc = sheet.createRow(pmcRow0);
            }
            pmc.createCell(catCol).setCellValue(ModelProdSalesLayout.ITEM_LABELS[ModelProdSalesLayout.ITEM_PMC_REPLY]);
            Cell pmcJune = pmc.createCell(june);
            pmcJune.setBlank();
            Cell pmcJan = pmc.createCell(jan);
            pmcJan.setCellFormula("0");
            ModelProdSalesPlantMonthSumSupport.fillBlankHistoryMonths(wb);
            assertEquals(CellType.BLANK, pmc.getCell(june).getCellType(),
                    "当月 PMC 手填空格不能在生成下月时被改掉");
            String pmcJanFormula = pmc.getCell(jan).getCellFormula();
            assertTrue(pmcJanFormula.toUpperCase().contains("SUM"), pmcJanFormula);
            assertNotNull(row.getCell(jan).getCellFormula());
        } finally {
            if (prev != null) {
                ModelProdSalesLayout.setPeriodAnchor(prev);
            } else {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
        }
    }
}
