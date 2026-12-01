package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 两套同键数据 + 中文厂名：月/Total 必须引用本行，集团汇总按套顺序对厂别行，顶部文案是 Total-厂名。
 */
class ModelProdSalesSuiteFormulaAlignTest {

    @Test
    void twoSuites_sameKey_chinesePlant_formulasStayOnOwnRows() throws Exception {
        java.time.YearMonth prev = ModelProdSalesLayout.periodAnchor();
        ModelProdSalesLayout.setPeriodAnchor(java.time.YearMonth.of(2026, 6));
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Map<String, String> fixed = new LinkedHashMap<String, String>();
            fixed.put("部门", "光学");
            fixed.put("量产PC", "深圳");
            fixed.put("客户", "客户甲");
            fixed.put("配置", "标准");
            fixed.put("大机种", "机种甲");
            fixed.put("机种-DP/MRP", "DP-甲");
            List<Integer> years = Arrays.asList(Integer.valueOf(2026));
            ModelProdSalesRecord first = record(fixed);
            ModelProdSalesRecord second = record(fixed);
            ModelProdSalesSheetBuilder.buildOutputSheet(
                    wb, "深圳厂", years, false, true,
                    Arrays.asList(first, second),
                    null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null);

            Sheet plant = wb.getSheet("深圳厂");
            assertEquals("Total-深圳厂", plant.getRow(1).getCell(1).getStringCellValue());
            assertEquals("集团", plant.getRow(1).getCell(0).getStringCellValue());
            assertEquals("Total-深圳厂",
                    plant.getRow(ModelProdSalesLayout.rowReconcile() - 2).getCell(1).getStringCellValue());

            ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
            int data0 = ModelProdSalesLayout.rowDataStart() - 1;
            int rows = ModelProdSalesLayout.ROWS_PER_BLOCK;
            assertOwnRowSums(plant, cols, data0, rows, "第1套");
            assertOwnRowSums(plant, cols, data0 + rows, rows, "第2套");
            assertWeekCellsAreFormulas(plant, cols, data0, rows * 2);

            int inputExcel1 = data0 + ModelProdSalesLayout.ITEM_MODULE_INPUT + 1;
            int inputExcel2 = data0 + rows + ModelProdSalesLayout.ITEM_MODULE_INPUT + 1;
            int outRow1 = data0 + ModelProdSalesLayout.ITEM_MODULE_OUTPUT;
            int outRow2 = data0 + rows + ModelProdSalesLayout.ITEM_MODULE_OUTPUT;
            String f1 = plant.getRow(outRow1).getCell(cols.weekCol(0, 6, 0)).getCellFormula();
            String f2 = plant.getRow(outRow2).getCell(cols.weekCol(0, 6, 0)).getCellFormula();
            assertTrue(hasRow(f1, inputExcel1), "第1套模块产出应引用本套模块投入 " + inputExcel1 + " : " + f1);
            assertFalse(hasRow(f1, inputExcel2), "第1套不应引用第2套模块投入: " + f1);
            assertTrue(hasRow(f2, inputExcel2), "第2套模块产出应引用本套模块投入 " + inputExcel2 + " : " + f2);
            assertFalse(hasRow(f2, inputExcel1), "第2套不应引用第1套模块投入: " + f2);

            ModelProdSalesGroupSummarySupport.buildFromPlants(
                    wb, years, Arrays.asList(first, second),
                    Arrays.asList("深圳厂"), null, null);
            Sheet group = wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            int g0 = ModelProdSalesLayout.groupSummaryDataStartRow0();
            int gRows = ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
            int plantSales1 = data0 + 1;
            int plantSales2 = data0 + rows + 1;
            String g1 = group.getRow(g0).getCell(cols.monthCol(0, 6)).getCellFormula();
            String g2 = group.getRow(g0 + gRows).getCell(cols.monthCol(0, 6)).getCellFormula();
            assertTrue(g1.contains("深圳厂"), g1);
            assertTrue(g2.contains("深圳厂"), g2);
            assertTrue(hasRow(g1, plantSales1), "集团第1套应引用厂别第1套行 " + plantSales1 + " : " + g1);
            assertFalse(hasRow(g1, plantSales2), "集团第1套不应引用厂别第2套: " + g1);
            assertTrue(hasRow(g2, plantSales2), "集团第2套应引用厂别第2套行 " + plantSales2 + " : " + g2);
            assertFalse(hasRow(g2, plantSales1), "集团第2套不应引用厂别第1套: " + g2);

            String gTotal1 = group.getRow(g0).getCell(cols.bridgeTotalCol()).getCellFormula();
            String gTotal2 = group.getRow(g0 + gRows).getCell(cols.bridgeTotalCol()).getCellFormula();
            assertTrue(hasRow(gTotal1, g0 + 1), gTotal1);
            assertFalse(hasRow(gTotal1, g0 + gRows + 1), gTotal1);
            assertTrue(hasRow(gTotal2, g0 + gRows + 1), gTotal2);
            assertFalse(hasRow(gTotal2, g0 + 1), gTotal2);

            int diffRow = g0 + 5;
            String diff = group.getRow(diffRow).getCell(cols.monthCol(0, 6)).getCellFormula();
            assertTrue(hasRow(diff, g0 + 4 + 1), "光学差异应减本套产能行: " + diff);
            assertTrue(hasRow(diff, g0 + 3 + 1), "光学差异应减本套物料行: " + diff);
            assertFalse(hasRow(diff, g0 + gRows + 4 + 1), "差异不应串到下一套: " + diff);
        } finally {
            if (prev != null) {
                ModelProdSalesLayout.setPeriodAnchor(prev);
            } else {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
        }
    }

    private static ModelProdSalesRecord record(Map<String, String> fixed) {
        return new ModelProdSalesRecord(
                "机种甲", "DP-甲", "客户甲", "标准", "深圳厂",
                null, null, null, false, fixed);
    }

    private static void assertOwnRowSums(Sheet sheet, ModelProdSalesColumnMap cols,
                                         int blockStart, int rows, String label) {
        for (int i = 0; i < rows; i++) {
            int row0 = blockStart + i;
            int excel = row0 + 1;
            Cell month = sheet.getRow(row0).getCell(cols.monthCol(0, 6));
            Cell total = sheet.getRow(row0).getCell(cols.bridgeTotalCol());
            assertEquals(CellType.FORMULA, total.getCellType(), label + " Total");
            assertTrue(hasRow(total.getCellFormula(), excel),
                    label + " Total 公式应含本行 " + excel + " : " + total.getCellFormula());
            // PMC 月格是手填空格，周格是 0。其它行月、周都是公式。
            if (i == ModelProdSalesLayout.ITEM_PMC_REPLY) {
                continue;
            }
            assertEquals(CellType.FORMULA, month.getCellType(), label + " 月");
            if (ModelProdSalesLayout.isSuiteDiffItem(i)) {
                int minuend = blockStart + ModelProdSalesLayout.suiteDiffMinuend(i) + 1;
                int sub = blockStart + ModelProdSalesLayout.suiteDiffSubtrahend(i) + 1;
                assertTrue(hasRow(month.getCellFormula(), minuend), month.getCellFormula());
                assertTrue(hasRow(month.getCellFormula(), sub), month.getCellFormula());
                assertFalse(month.getCellFormula().contains("$"), month.getCellFormula());
                continue;
            }
            assertTrue(hasRow(month.getCellFormula(), excel),
                    label + " 月公式应含本行 " + excel + " : " + month.getCellFormula());
            assertTrue(hasRow(total.getCellFormula(), excel),
                    label + " Total 公式应含本行 " + excel + " : " + total.getCellFormula());
            int other = blockStart + (i == 0 ? rows : -rows) + 1;
            if (other > 0 && other != excel) {
                assertFalse(hasRow(month.getCellFormula(), other),
                        label + " 月不应含另一套行 " + other + " : " + month.getCellFormula());
            }
        }
    }

    private static void assertWeekCellsAreFormulas(Sheet sheet, ModelProdSalesColumnMap cols,
                                                   int row0, int rowCount) {
        for (int r = 0; r < rowCount; r++) {
            if (r % ModelProdSalesLayout.ROWS_PER_BLOCK == ModelProdSalesLayout.ITEM_PMC_REPLY) {
                continue;
            }
            Row row = sheet.getRow(row0 + r);
            for (int w = 0; w < 4; w++) {
                Cell cell = row.getCell(cols.weekCol(0, 6, w));
                assertEquals(CellType.FORMULA, cell.getCellType(),
                        "周格应为公式 r=" + (row0 + r) + " w=" + w);
            }
        }
    }

    private static boolean hasRow(String formula, int excelRow) {
        if (formula == null) {
            return false;
        }
        Matcher m = Pattern.compile("(?<![0-9])" + excelRow + "(?![0-9])").matcher(formula);
        return m.find();
    }
}
