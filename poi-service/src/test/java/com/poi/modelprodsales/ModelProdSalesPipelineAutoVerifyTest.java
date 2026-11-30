package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesColumnMap;
import com.poi.modelprodsales.integrate.ModelProdSalesIntegrateEngine;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesPlantColBind;
import com.poi.modelprodsales.integrate.ModelProdSalesWeekAxis;
import com.poi.modelprodsales.rollup.ModelProdSalesRollupEngine;
import com.poi.modelprodsales.rollup.ModelProdSalesRollupResult;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 自动流水线验收：个人填报 → 适配 → 数据版生成（厂别表数值、汇总保留公式）→ 纯数据汇总。
 * <p>脚本：{@code poi-service/scripts/verify-mps-pipeline.ps1}</p>
 */
class ModelProdSalesPipelineAutoVerifyTest {

    private static final YearMonth ANCHOR = YearMonth.of(2026, 8);
    private static final List<Integer> YEARS =
            ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(ANCHOR);

    /** S1 预期：销售 1100@26/9/1 → DP@26/7/22 = round(1100/(0.9*0.8)) */
    private static final String SALES_WEEK = "26/9/1";
    private static final String EXPECT_LAND = "26/7/22";
    private static final double SALES_QTY = 1100;
    private static final double EXPECT_DP = Math.round(1100 / (0.9 * 0.8));
    private static final String PLANT = "1000";

    @AfterEach
    void tearDown() {
        ModelProdSalesLayout.clearPeriodAnchor();
        ModelProdSalesLayout.clearPlantColumnBind();
    }

    @Test
    void autoBind_reorderedHeaders_updatesColIndices() {
        String[] reordered = Arrays.copyOf(ModelProdSalesLayout.FIXED_HEADERS,
                ModelProdSalesLayout.FIXED_HEADERS.length);
        String tmp = reordered[ModelProdSalesLayout.COL_CUSTOMER];
        reordered[ModelProdSalesLayout.COL_CUSTOMER] = reordered[ModelProdSalesLayout.COL_PROJECT_NO];
        reordered[ModelProdSalesLayout.COL_PROJECT_NO] = tmp;

        ModelProdSalesPlantColBind.Bound b = ModelProdSalesLayout.bindPlantColumns(reordered);
        assertEquals(ModelProdSalesLayout.COL_PROJECT_NO, b.colCustomer);
        assertEquals(ModelProdSalesLayout.COL_CUSTOMER, b.colProjectNo);
        assertEquals(reordered.length - 1, b.colItem);
        assertEquals(reordered.length, ModelProdSalesLayout.fixedColCount());
    }

    @Test
    void pipeline_dataGenerate_noFormula_matchesExpected_thenDataRollup() throws Exception {
        byte[] generated = generateDataS1();
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(generated, "pipeline-gen")) {
            Sheet plant = wb.getSheet(ModelProdSalesConstants.plantOutputSheetName(PLANT));
            assertNotNull(plant, "应有厂别表 产销" + PLANT);
            assertNull(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME), "汇总由宏生成，代码不再写出");

            assertNoFormulaInDynArea(plant, "厂别表");
            Sheet group = wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            assertNotNull(group, "应有集团汇总");
            assertHasFormulaInDynArea(group, "集团汇总");

            double dp = numericAt(plant, ModelProdSalesLayout.ITEM_DP_PLAN, EXPECT_LAND);
            assertEquals(EXPECT_DP, dp, 0.51, "DP@" + EXPECT_LAND);

            double sales = numericAt(plant, ModelProdSalesLayout.ITEM_SALES_FORECAST, SALES_WEEK);
            assertEquals(SALES_QTY, sales, 0.51, "销售@" + SALES_WEEK);
        }

        ModelProdSalesRollupResult rollup = ModelProdSalesRollupEngine.rollup(
                Arrays.asList(
                        new ModelProdSalesRollupEngine.NamedBytes("a-data.xlsx", generated),
                        new ModelProdSalesRollupEngine.NamedBytes("b-data.xlsx", generated)),
                ANCHOR, null, false);
        assertTrue(rollup.getWarnings() == null || rollup.getWarnings().isEmpty(),
                String.valueOf(rollup.getWarnings()));
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(rollup.getBytes(), "pipeline-rollup")) {
            Sheet plant = wb.getSheet(ModelProdSalesConstants.plantOutputSheetName(PLANT));
            assertNotNull(plant);
            assertNull(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME), "汇总由宏生成，代码不再写出");
            assertNotNull(wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME));
            assertNoFormulaInDynArea(plant, "汇总后厂别表");
            assertEquals(EXPECT_DP,
                    numericAtBlock(plant, 0, ModelProdSalesLayout.ITEM_DP_PLAN, EXPECT_LAND), 0.51);
            assertEquals(EXPECT_DP,
                    numericAtBlock(plant, 1, ModelProdSalesLayout.ITEM_DP_PLAN, EXPECT_LAND), 0.51);
        }
    }

    private static byte[] generateDataS1() throws Exception {
        byte[] bundle = buildS1Bundle();
        byte[] adapted = ModelProdSalesBundleSourceAdapter.adapt(bundle, YEARS);
        try {
            ModelProdSalesLayout.setPeriodAnchor(ANCHOR);
            return new ModelProdSalesIntegrateEngine()
                    .integrate(adapted, false, YEARS, false)
                    .getWorkbookBytes();
        } finally {
            ModelProdSalesLayout.clearPeriodAnchor();
        }
    }

    private static byte[] buildS1Bundle() throws Exception {
        String[] cats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES;
        List<String[]> rows = new ArrayList<String[]>();
        for (String cat : cats) {
            String[] row = new String[ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length];
            row[2] = "1000-SZ";
            row[3] = "P001";
            row[7] = "大机种A";
            row[8] = "大机种A";
            row[9] = "客户A";
            row[10] = "配置A";
            row[17] = "PIC";
            row[18] = cat;
            rows.add(row);
        }
        byte[] styled = ModelProdSalesPersonalDateTemplateSupport.buildStyledFromDataRows(ANCHOR, rows);
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(styled, "pipeline-s1");
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row header = sheet.getRow(headerRow0);
            int firstDyn = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
            int dataStart = headerRow0 + 1;

            for (int m = 7; m <= 10; m++) {
                for (int wi = 0; wi < 4; wi++) {
                    String lab = ModelProdSalesLayout.weekHeaderText(2026, m, wi);
                    int col = findWeekCol(header, firstDyn, lab);
                    if (col < 0) {
                        continue;
                    }
                    sheet.getRow(dataStart + 2).createCell(col).setCellValue(0.9);
                    sheet.getRow(dataStart + 3).createCell(col).setCellValue(0.8);
                    sheet.getRow(dataStart + 4).createCell(col).setCellValue(4);
                    sheet.getRow(dataStart + 5).createCell(col).setCellValue(1);
                    sheet.getRow(dataStart + 6).createCell(col).setCellValue(1.0);
                    sheet.getRow(dataStart + 10).createCell(col).setCellValue(1.0);
                }
            }
            int sc = findWeekCol(header, firstDyn, SALES_WEEK);
            assertTrue(sc >= 0, "缺销售周列");
            sheet.getRow(dataStart).getCell(ModelProdSalesHeaderCatalog.fillBizCategoryColIndex())
                    .setCellValue("销售预测（1000）");
            sheet.getRow(dataStart).createCell(sc).setCellValue(SALES_QTY);
            sheet.getRow(dataStart + 1).createCell(sc).setCellValue(SALES_QTY);
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static int findWeekCol(Row header, int firstDyn, String weekLabel) {
        for (int c = firstDyn; c < header.getLastCellNum(); c++) {
            Cell cell = header.getCell(c);
            if (cell != null && weekLabel.equals(cell.getStringCellValue())) {
                return c;
            }
        }
        return -1;
    }

    private static void assertNoFormulaInDynArea(Sheet sheet, String label) {
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(YEARS);
        int firstDyn = ModelProdSalesHeaderCatalog.plantFixedCount();
        if (firstDyn <= 0) {
            firstDyn = cols.monthStart();
        }
        int lastCol = cols.totalCols() - 1;
        int start = ModelProdSalesLayout.rowDataStart() - 1;
        int formulas = 0;
        for (int r = start; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = firstDyn; c <= lastCol; c++) {
                Cell cell = row.getCell(c);
                if (cell != null && cell.getCellType() == CellType.FORMULA) {
                    formulas++;
                }
            }
        }
        // 数据版刻意保留月格/Total 的 SUM；周格应已固化
        ModelProdSalesColumnMap map = ModelProdSalesLayout.columnMap(YEARS);
        int weekFormulas = 0;
        for (int r = start; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = map.weekStart(); c <= map.weekEnd(); c++) {
                Cell cell = row.getCell(c);
                if (cell != null && cell.getCellType() == CellType.FORMULA) {
                    weekFormulas++;
                }
            }
        }
        assertEquals(0, weekFormulas, label + " 周区不应有活公式，实际=" + weekFormulas
                + "（动态区公式含月/Total 保留=" + formulas + "）");
    }

    private static void assertHasFormulaInDynArea(Sheet sheet, String label) {
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(YEARS);
        int firstDyn = ModelProdSalesHeaderCatalog.plantFixedCount();
        if (firstDyn <= 0) {
            firstDyn = cols.monthStart();
        }
        int lastCol = cols.totalCols() - 1;
        int start = ModelProdSalesLayout.rowDataStart() - 1;
        int formulas = 0;
        for (int r = start; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = firstDyn; c <= lastCol; c++) {
                Cell cell = row.getCell(c);
                if (cell != null && cell.getCellType() == CellType.FORMULA) {
                    formulas++;
                }
            }
        }
        assertTrue(formulas > 0, label + " 动态区应保留活公式");
    }

    private static double numericAt(Sheet sheet, int itemIdx, String weekLabel) {
        return numericAtBlock(sheet, 0, itemIdx, weekLabel);
    }

    private static double numericAtBlock(Sheet sheet, int blockIdx, int itemIdx, String weekLabel) {
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(YEARS);
        ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(cols);
        int col = -1;
        for (int i = 0; i < axis.size(); i++) {
            if (weekLabel.equals(axis.weekLabelAt(i))) {
                col = axis.colAt(i);
                break;
            }
        }
        assertTrue(col >= 0, "找不到周列 " + weekLabel);
        int row0 = ModelProdSalesLayout.rowDataStart() - 1
                + blockIdx * ModelProdSalesLayout.ROWS_PER_BLOCK
                + itemIdx;
        Row row = sheet.getRow(row0);
        assertNotNull(row, "缺行 " + row0);
        Cell cell = row.getCell(col);
        assertNotNull(cell, "缺格 r=" + row0 + " c=" + col);
        if (cell.getCellType() == CellType.NUMERIC) {
            return cell.getNumericCellValue();
        }
        if (cell.getCellType() == CellType.STRING) {
            String s = cell.getStringCellValue();
            if (s == null || s.isEmpty() || "-".equals(s.trim())) {
                return 0.0;
            }
            return Double.parseDouble(s.trim());
        }
        if (cell.getCellType() == CellType.FORMULA) {
            try {
                return cell.getNumericCellValue();
            } catch (Exception e) {
                return 0.0;
            }
        }
        return 0.0;
    }
}
