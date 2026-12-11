package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesMacroSuiteWeekFormulaTest {

    @Test
    void salesHere_isDirectRef_otherPlant_isZero() {
        assertEquals("'项目'!T15", ModelProdSalesMacroSuiteWeekFormula.salesFormula("'项目'!T15", true));
        String other = ModelProdSalesMacroSuiteWeekFormula.salesFormula("'项目'!T15", false);
        assertTrue(other.startsWith("LET("), other);
        assertTrue(other.contains("0"), other);
        assertTrue(!other.trim().endsWith("T15"), other);
    }

    @Test
    void dpAndModule_useMacroLet() {
        ModelProdSalesMacroSuiteWeekFormula.SuiteRows rows = new ModelProdSalesMacroSuiteWeekFormula.SuiteRows();
        rows.sales = 15;
        rows.bn = 16;
        rows.optYield = 17;
        rows.modYield = 18;
        rows.optCycle = 19;
        rows.modCycle = 20;
        rows.optRatio = 21;
        rows.modRatio = 22;
        int[] weeks = new int[] {30, 31};
        String dp = ModelProdSalesMacroSuiteWeekFormula.dpFormula(
                "'项目'", 3, 2, weeks, 1, rows, false);
        assertTrue(dp.contains("源序, 本序+光周+模周+加周"), dp);
        assertTrue(dp.contains("ROUND(销/(光良*模良)*光比例,0)"), dp);
        assertTrue(dp.contains("加周, 0"), dp);

        String input = ModelProdSalesMacroSuiteWeekFormula.moduleInFormula("'项目'", 1, 2, weeks, 1, rows);
        assertTrue(input.contains("上一笔+这一笔"), input);
        assertTrue(input.contains("MIN(光比,模比)"), input);
        assertTrue(input.contains("MAX(0,模比-光比)"), input);

        String output = ModelProdSalesMacroSuiteWeekFormula.moduleOutFormula(
                "'项目'", 2, 2, weeks, 1, 40, weeks, 1, rows);
        assertTrue(output.contains("ROUND(数量*良率,0)"), output);
        assertTrue(output.contains("本序-模周"), output);
    }

    @Test
    void plantSheet_writesMacroWeeksAndSplitsBottleneck() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet project = wb.createSheet("项目");
            int projHeader = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            String[] fixed = ModelProdSalesHeaderCatalog.fillFixedHeaders();
            Row header = project.createRow(projHeader);
            for (int c = 0; c < fixed.length; c++) {
                header.createCell(c).setCellValue(fixed[c]);
            }
            int weekCol = fixed.length;
            header.createCell(weekCol).setCellValue("26/11/1");
            int bizCol = col(fixed, "业务分类");
            int modelCol = col(fixed, "机种-DP/MRP");
            int customerCol = col(fixed, "客户");
            int configCol = col(fixed, "配置");
            String[] cats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES;
            int start = projHeader + 1;
            for (int i = 0; i < cats.length; i++) {
                Row row = project.createRow(start + i);
                row.createCell(modelCol).setCellValue("DP1");
                if (customerCol >= 0) {
                    row.createCell(customerCol).setCellValue("C1");
                }
                if (configCol >= 0) {
                    row.createCell(configCol).setCellValue("CFG");
                }
                String biz = cats[i];
                if (ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                    biz = "销售预测（1000）";
                }
                row.createCell(bizCol).setCellValue(biz);
                if ("销售预测（1000）".equals(biz)) {
                    row.createCell(weekCol).setCellValue(100);
                }
                if ("瓶颈物料".equals(biz)) {
                    row.createCell(weekCol).setCellValue(80);
                }
                if ("Optics 周期".equals(biz) || "Optics良率".equals(biz) || "Module 周期".equals(biz)
                        || "Module 良率".equals(biz)) {
                    row.createCell(weekCol).setCellValue(1);
                }
                if (biz != null && biz.contains("Optics") && biz.contains("投产厂别") && biz.contains("1000")) {
                    row.createCell(weekCol).setCellValue(0.5);
                }
                if (biz != null && biz.contains("Optics") && biz.contains("投产厂别") && biz.contains("2000")) {
                    row.createCell(weekCol).setCellValue(0.5);
                }
            }

            ModelProdSalesBundleDrivenSupport.Result driven =
                    ModelProdSalesBundleDrivenSupport.build(project, Arrays.asList(Integer.valueOf(2026)));
            ModelProdSalesBundleSheetIndex index =
                    ModelProdSalesBundleSheetIndex.build(project, Arrays.asList(Integer.valueOf(2026)));
            List<ModelProdSalesRecord> records = driven.getRecords();

            XSSFSheet plant = wb.createSheet("1000");
            int plantHeader = ModelProdSalesLayout.rowHeader() - 1;
            int data0 = ModelProdSalesLayout.rowDataStart() - 1;
            String[] plantFixed = ModelProdSalesHeaderCatalog.plantFixedHeaders();
            Row plantHead = plant.createRow(plantHeader);
            for (int c = 0; c < plantFixed.length; c++) {
                plantHead.createCell(c).setCellValue(plantFixed[c]);
            }
            int plantWeek = Math.max(plantFixed.length, weekCol);
            plantHead.createCell(plantWeek).setCellValue("26/11/1");
            int cat = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
            int plantModel = col(plantFixed, "机种-DP/MRP");
            String[] labels = ModelProdSalesLayout.PLANT_SUITE_LABELS;
            for (int i = 0; i < labels.length; i++) {
                Row row = plant.createRow(data0 + i);
                row.createCell(cat).setCellValue(labels[i]);
                if (plantModel >= 0) {
                    row.createCell(plantModel).setCellValue("DP1");
                }
            }

            int written = ModelProdSalesMacroSuiteWeekFormula.apply(wb, project, index, records, null);
            assertTrue(written > 0, "应写入周公式");

            Cell sales = plant.getRow(data0).getCell(plantWeek);
            String salesFormula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(sales);
            assertTrue(salesFormula != null && salesFormula.contains("项目"), salesFormula);
            assertTrue(!salesFormula.contains("LET"), salesFormula);

            Cell bn = plant.getRow(data0 + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL).getCell(plantWeek);
            assertEquals(CellType.NUMERIC, bn.getCellType());
            assertEquals(40d, bn.getNumericCellValue(), 0.001d);

            Cell dp = plant.getRow(data0 + ModelProdSalesLayout.ITEM_DP_PLAN).getCell(plantWeek);
            String dpFormula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(dp);
            assertTrue(dpFormula.contains("源序") && dpFormula.contains("销位"), dpFormula);

            Cell pmc = plant.getRow(data0 + ModelProdSalesLayout.ITEM_PMC_REPLY).getCell(plantWeek);
            assertTrue(pmc == null || pmc.getCellType() == CellType.BLANK);
        }
    }

    private static int col(String[] headers, String name) {
        for (int i = 0; i < headers.length; i++) {
            if (name.equals(headers[i])) {
                return i;
            }
        }
        return -1;
    }
}
