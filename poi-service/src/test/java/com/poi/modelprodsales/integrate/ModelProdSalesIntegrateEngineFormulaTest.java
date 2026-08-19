package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesIntegrateResult;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 端到端：IntegrateEngine 公式版输出，抽检模块投入等行公式。
 */
class ModelProdSalesIntegrateEngineFormulaTest {

    @Test
    void integrateFormulaMode_moduleInputHasMultiplyFormula() throws Exception {
        byte[] source = buildSourceWorkbookBytes();
        List<Integer> years = Arrays.asList(2026, 2027);

        ModelProdSalesIntegrateEngine engine = new ModelProdSalesIntegrateEngine();
        ModelProdSalesIntegrateResult result = engine.integrate(source, true, years, false);

        assertTrue(result.getWorkbookBytes() != null && result.getWorkbookBytes().length > 0);

        try (XSSFWorkbook out = new XSSFWorkbook(new ByteArrayInputStream(result.getWorkbookBytes()))) {
            XSSFSheet sheet = out.getSheet(ModelProdSalesConstants.plantOutputSheetName("1000"));
            assertTrue(sheet != null, "应有产销1000");

            ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
            int blockStart = ModelProdSalesLayout.ROW_DATA_START - 1;

            int moduleInputRow = blockStart + ModelProdSalesLayout.ITEM_MODULE_INPUT;
            int mayWeekCol = cols.weekCol(0, 5, 0);
            Cell moduleWeek = sheet.getRow(moduleInputRow).getCell(mayWeekCol);
            assertEquals(CellType.FORMULA, moduleWeek.getCellType());
            String moduleFormula = moduleWeek.getCellFormula();
            assertTrue(moduleFormula.contains("ROUND"), "模块投入周: " + moduleFormula);
            assertTrue(!moduleFormula.equals("\"-\""), "模块投入周不应为裸常量");

            int dpRow = blockStart + ModelProdSalesLayout.ITEM_DP_PLAN;
            Cell dpWeek = sheet.getRow(dpRow).getCell(cols.weekCol(0, 1, 0));
            assertEquals(CellType.FORMULA, dpWeek.getCellType());
            String dpFormula = dpWeek.getCellFormula();
            assertTrue(dpFormula.contains("/") || dpFormula.contains("ROUND"),
                    "投产计划-DP周: " + dpFormula);

            int materialRow = blockStart + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL;
            Cell materialWeek = sheet.getRow(materialRow).getCell(cols.weekCol(0, 7, 0));
            assertEquals(CellType.FORMULA, materialWeek.getCellType());

            // 业务行 0,2,3,5,7 全年月周均为公式（C2：项1 PMC回复出货暂留空）
            int[] items = {0, 2, 3, 5, 7};
            for (int item : items) {
                int row0 = blockStart + item;
                for (int m = 1; m <= 12; m++) {
                    assertFormula(sheet, row0, cols.monthCol(0, m), "项" + item + " 月" + m);
                    for (int w = 0; w < 4; w++) {
                        assertFormula(sheet, row0, cols.weekCol(0, m, w), "项" + item + " 周");
                    }
                }
            }

            int sfRow = blockStart + ModelProdSalesLayout.ITEM_SALES_FORECAST;
            String sfMonthFormula = sheet.getRow(sfRow).getCell(cols.monthCol(0, 1)).getCellFormula();
            assertTrue(sfMonthFormula.contains("Q2"), "销售预测应引用源行: " + sfMonthFormula);
            assertFalse(sfMonthFormula.contains("$"), sfMonthFormula);
        }
    }

    private static void assertFormula(XSSFSheet sheet, int row0, int col0, String label) {
        Row row = sheet.getRow(row0);
        Cell cell = row.getCell(col0);
        assertEquals(CellType.FORMULA, cell.getCellType(), label);
        assertTrue(!cell.getCellFormula().equals("\"-\""), label + " 不应为裸常量");
    }

    private static byte[] buildSourceWorkbookBytes() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        List<Integer> years = Arrays.asList(2026, 2027);

        XSSFSheet sf = wb.createSheet(ModelProdSalesConstants.SHEET_SALES_FORECAST);
        Row sfH = sf.createRow(0);
        sfH.createCell(0).setCellValue("大机种");
        sfH.createCell(1).setCellValue("机种-DP/MRP");
        sfH.createCell(2).setCellValue("客户");
        sfH.createCell(3).setCellValue("配置");
        sfH.createCell(4).setCellValue("Item");
        sfH.createCell(5).setCellValue("业务分类");
        for (int m = 1; m <= 12; m++) {
            sfH.createCell(15 + m).setCellValue(ModelProdSalesLayout.monthHeaderText(2026, m));
        }
        Row sfD = sf.createRow(1);
        sfD.createCell(0).setCellValue("M1");
        sfD.createCell(1).setCellValue("DP1");
        sfD.createCell(2).setCellValue("C1");
        sfD.createCell(3).setCellValue("CFG1");
        sfD.createCell(4).setCellValue("销售预测");
        sfD.createCell(16).setCellValue(400);
        Row sfPmc = sf.createRow(2);
        sfPmc.createCell(0).setCellValue("M1");
        sfPmc.createCell(1).setCellValue("DP1");
        sfPmc.createCell(2).setCellValue("C1");
        sfPmc.createCell(3).setCellValue("CFG1");
        sfPmc.createCell(4).setCellValue("销售预测");
        sfPmc.createCell(5).setCellValue(ModelProdSalesConstants.BIZ_CATEGORY_PLAN_REPLY);
        sfPmc.createCell(16).setCellValue(80);

        XSSFSheet plant = wb.createSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER);
        Row pH = plant.createRow(0);
        pH.createCell(0).setCellValue("大机种");
        pH.createCell(1).setCellValue("机种-DP/MRP");
        pH.createCell(2).setCellValue("客户");
        pH.createCell(3).setCellValue("配置");
        pH.createCell(4).setCellValue("比例");
        pH.createCell(16).setCellValue("Jan-26");
        pH.createCell(20).setCellValue("26/1/1");
        pH.createCell(21).setCellValue("26/5/1");
        pH.createCell(22).setCellValue("26/7/1");
        Row pD = plant.createRow(1);
        pD.createCell(0).setCellValue("M1");
        pD.createCell(1).setCellValue("DP1");
        pD.createCell(2).setCellValue("C1");
        pD.createCell(3).setCellValue("CFG1");
        pD.createCell(4).setCellValue("1000");
        pD.createCell(16).setCellValue(100);
        pD.createCell(21).setCellValue(13750);
        pD.createCell(22).setCellValue(25);

        XSSFSheet yield = wb.createSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE);
        Row yH = yield.createRow(0);
        yH.createCell(0).setCellValue("大机种");
        yH.createCell(1).setCellValue("机种-DP/MRP");
        yH.createCell(2).setCellValue("客户");
        yH.createCell(3).setCellValue("配置");
        yH.createCell(4).setCellValue("Item");
        yH.createCell(5).setCellValue("制程");
        yH.createCell(6).setCellValue("制程周期");
        yH.createCell(7).setCellValue("AVG");
        yH.createCell(8).setCellValue("2026/1/1");
        yH.createCell(9).setCellValue("2026/5/1");
        yH.createCell(10).setCellValue("2026/7/1");
        Row yYield = yield.createRow(1);
        yYield.createCell(0).setCellValue("M1");
        yYield.createCell(1).setCellValue("DP1");
        yYield.createCell(2).setCellValue("C1");
        yYield.createCell(3).setCellValue("CFG1");
        yYield.createCell(4).setCellValue(ModelProdSalesConstants.YIELD_ITEM_LABEL);
        yYield.createCell(7).setCellValue(0.8);
        yYield.createCell(8).setCellValue(0.8);
        yYield.createCell(9).setCellValue(0.85);
        Row yOpt = yield.createRow(2);
        yOpt.createCell(0).setCellValue("M1");
        yOpt.createCell(1).setCellValue("DP1");
        yOpt.createCell(2).setCellValue("C1");
        yOpt.createCell(3).setCellValue("CFG1");
        yOpt.createCell(5).setCellValue(ModelProdSalesConstants.PROCESS_OPTICAL);
        yOpt.createCell(6).setCellValue(-4);
        yOpt.createCell(9).setCellValue(0.9);
        yOpt.createCell(10).setCellValue(0.88);

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        wb.write(bos);
        wb.close();
        return bos.toByteArray();
    }
}
