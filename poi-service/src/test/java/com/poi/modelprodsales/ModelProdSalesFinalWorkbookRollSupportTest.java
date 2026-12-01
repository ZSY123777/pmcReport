package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesColumnMap;
import com.poi.modelprodsales.integrate.ModelProdSalesGroupSummarySupport;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesSheetTopTotalSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesStyles;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 生成产销表 / 手改「生成下月」：周列表头漂移、周值原样平移、公式列漂移、历史折叠。
 */
class ModelProdSalesFinalWorkbookRollSupportTest {

    @Test
    void rolledFileName_usesTargetPeriodAndMode() {
        assertEquals("产销_公式_8月.xlsm",
                ModelProdSalesFinalWorkbookRollSupport.rolledFileName(YearMonth.of(2026, 8), true));
        assertEquals("产销_数据_8月.xlsm",
                ModelProdSalesFinalWorkbookRollSupport.rolledFileName(YearMonth.of(2026, 8), false));
    }

    @Test
    void isRollableSheetName_coversProjectSummaryAndPlant() {
        assertTrue(ModelProdSalesFinalWorkbookRollSupport.isRollableSheetName("项目汇总"));
        assertTrue(ModelProdSalesFinalWorkbookRollSupport.isRollableSheetName(ModelProdSalesConstants.SUMMARY_SHEET_NAME));
        assertTrue(ModelProdSalesFinalWorkbookRollSupport.isRollableSheetName("1000"));
        assertTrue(ModelProdSalesFinalWorkbookRollSupport.isRollableSheetName("产销6000"));
        assertTrue(ModelProdSalesFinalWorkbookRollSupport.isRollableSheetName("产销汇总"));
        assertFalse(ModelProdSalesFinalWorkbookRollSupport.isRollableSheetName("PCS_DP_DETAIL"));
        assertFalse(ModelProdSalesFinalWorkbookRollSupport.isRollableSheetName("产销数据"));
        assertFalse(ModelProdSalesFinalWorkbookRollSupport.isRollableSheetName(null));
        assertFalse(ModelProdSalesFinalWorkbookRollSupport.isRollableSheetName(""));
    }

    @Test
    void roll_rejectsWorkbookWithoutRollableSheets() throws Exception {
        byte[] bytes;
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            wb.createSheet("PCS_DP_DETAIL").createRow(0).createCell(0).setCellValue("x");
            wb.write(bos);
            bytes = bos.toByteArray();
        }
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(bytes, YearMonth.of(2026, 7)));
        assertTrue(ex.getMessage().contains("项目") || ex.getMessage().contains("产销"), ex.getMessage());
    }

    @Test
    void roll_rejectsEmptyBytes() {
        assertThrows(IllegalArgumentException.class,
                () -> ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(new byte[0], YearMonth.of(2026, 7)));
        assertThrows(IllegalArgumentException.class,
                () -> ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(null, YearMonth.of(2026, 7)));
    }

    @Test
    void rollJulyToAugust_octoberWeeksCarryAsWritten() throws Exception {
        YearMonth july = YearMonth.of(2026, 7);
        YearMonth august = YearMonth.of(2026, 8);
        Fixture fx = Fixture.julyBase();
        int octJuly = fx.julyCols.weekOnly.indexOf(YearMonth.of(2026, 10));
        for (int w = 0; w < 4; w++) {
            fx.putProjectBizOnCol("销售预测", fx.julyCols.weekCol(octJuly, w), 100 + w);
        }

        ModelProdSalesFinalWorkbookRollSupport.RollResult rolled =
                ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(fx.build(), july);

        assertEquals(august, rolled.targetPeriod);
        try (Workbook wb = open(rolled.bytes)) {
            Sheet project = wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int hr = projectHeaderRow();
            ModelProdSalesPersonalDateTemplateSupport.DateCols aug = fx.augCols;
            YearMonth oct = YearMonth.of(2026, 10);
            int octAug = aug.weekOnly.indexOf(oct);
            assertEquals(2, octAug);
            for (int w = 0; w < 4; w++) {
                assertEquals(100.0 + w, numeric(project, hr + 1, aug.weekCol(octAug, w)), 1e-6,
                        "10 月周" + w + " 应原样平移");
            }
            assertEquals(
                    ModelProdSalesLayout.weekHeaderText(2026, 10, 0),
                    text(project.getRow(hr).getCell(aug.weekCol(octAug, 0))));
        }
    }

    @Test
    void rollJulyToAugust_yieldAndCycleKeepEqual_notDivided() throws Exception {
        YearMonth july = YearMonth.of(2026, 7);
        Fixture fx = Fixture.julyBase();
        int octWeek = fx.julyCols.weekCol(fx.julyCols.weekOnly.indexOf(YearMonth.of(2026, 10)), 0);
        fx.putProjectBiz("销售预测", octWeek, 80);
        fx.putProjectBiz("Optics良率", octWeek, 0.98);
        fx.putProjectBiz("Module 良率", octWeek, 0.95);
        fx.putProjectBiz("Optics 周期", octWeek, -4);
        fx.putProjectBiz("Module 周期", octWeek, 2);
        fx.putProjectBiz("Optics 投产厂别 (1000)", octWeek, 0.6);

        ModelProdSalesFinalWorkbookRollSupport.RollResult rolled =
                ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(fx.build(), july);

        try (Workbook wb = open(rolled.bytes)) {
            Sheet project = wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int hr = projectHeaderRow();
            int octAug = fx.augCols.weekOnly.indexOf(YearMonth.of(2026, 10));
            int octW0 = fx.augCols.weekCol(octAug, 0);
            assertEquals(80.0, numeric(project, hr + 1, octW0), 1e-6);
            assertEquals(0.98, numeric(project, hr + 2, octW0), 1e-9);
            assertEquals(0.95, numeric(project, hr + 3, octW0), 1e-9);
            assertEquals(-4.0, numeric(project, hr + 4, octW0), 1e-9);
            assertEquals(2.0, numeric(project, hr + 5, octW0), 1e-9);
            assertEquals(0.6, numeric(project, hr + 6, octW0), 1e-9);
        }
    }

    @Test
    void rollJulyToAugust_existingWeekValuesPreferredOverMonthSplit() throws Exception {
        YearMonth july = YearMonth.of(2026, 7);
        Fixture fx = Fixture.julyBase();
        // 8 月已是周列：写入四周可识别值，滚到 8 月版后应原样出现
        for (int w = 0; w < 4; w++) {
            fx.putProjectBizOnCol("销售预测", fx.julyCols.weekCol(1, w), 10 + w);
        }
        int octJuly = fx.julyCols.weekOnly.indexOf(YearMonth.of(2026, 10));
        fx.putProjectBiz("瓶颈物料", fx.julyCols.weekCol(octJuly, 0), 40);

        ModelProdSalesFinalWorkbookRollSupport.RollResult rolled =
                ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(fx.build(), july);

        try (Workbook wb = open(rolled.bytes)) {
            Sheet project = wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int hr = projectHeaderRow();
            assertEquals(10.0, numeric(project, hr + 1, fx.augCols.weekCol(0, 0)), 1e-6);
            assertEquals(13.0, numeric(project, hr + 1, fx.augCols.weekCol(0, 3)), 1e-6);
            int octAug = fx.augCols.weekOnly.indexOf(YearMonth.of(2026, 10));
            assertEquals(40.0, numeric(project, hr + 2, fx.augCols.weekCol(octAug, 0)), 1e-6);
        }
    }

    @Test
    void rollJulyToAugust_expiredNearWindowGoesToHiddenHistory() throws Exception {
        YearMonth july = YearMonth.of(2026, 7);
        Fixture fx = Fixture.julyBase();
        for (int w = 0; w < 4; w++) {
            fx.putProjectBizOnCol("销售预测", fx.julyCols.weekCol(0, w), 70 + w);
        }

        ModelProdSalesFinalWorkbookRollSupport.RollResult rolled =
                ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(fx.build(), july);

        try (Workbook wb = open(rolled.bytes)) {
            Sheet project = wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int hr = projectHeaderRow();
            int histJul0 = fx.augCols.historyWeekCol(fx.augCols.historyWeeks.size() - 1, 0);
            assertEquals(YearMonth.of(2026, 7),
                    fx.augCols.historyWeeks.get(fx.augCols.historyWeeks.size() - 1));
            assertEquals(
                    ModelProdSalesLayout.weekHeaderText(2026, 7, 0),
                    text(project.getRow(hr).getCell(histJul0)));
            assertEquals(70.0, numeric(project, hr + 1, histJul0), 1e-6);
            assertEquals(73.0, numeric(project, hr + 1,
                    fx.augCols.historyWeekCol(fx.augCols.historyWeeks.size() - 1, 3)), 1e-6);
            assertTrue(project.isColumnHidden(histJul0), "过期 7 月周列应默认隐藏");
            assertFalse(project.isColumnHidden(fx.augCols.weekStart), "8 月近窗应可见");
        }
    }

    @Test
    void rollJulyToAugust_summaryFormulaDriftsMonthColToFirstWeek() throws Exception {
        YearMonth july = YearMonth.of(2026, 7);
        Fixture fx = Fixture.julyBase();
        int octJulyCol = fx.julyCols.weekCol(fx.julyCols.weekOnly.indexOf(YearMonth.of(2026, 10)), 0);
        fx.putProjectBiz("销售预测", octJulyCol, 100);
        int projectDataRow1 = projectHeaderRow() + 2;
        String monthCol = CellReference.convertNumToColString(octJulyCol);
        fx.addSummaryFormulaLink("销售预测",
                "'项目汇总'!" + monthCol + projectDataRow1);

        ModelProdSalesFinalWorkbookRollSupport.RollResult rolled =
                ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(fx.build(), july);

        try (Workbook wb = open(rolled.bytes)) {
            Sheet summary = wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME);
            String f = formula(summary, ModelProdSalesLayout.rowDataStart() - 1,
                    ModelProdSalesLayout.FIXED_COL_COUNT);
            String expectCol = CellReference.convertNumToColString(
                    fx.augCols.weekCol(fx.augCols.weekOnly.indexOf(YearMonth.of(2026, 10)), 0));
            assertNotNull(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME));
            assertTrue(f.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), f);
            assertTrue(f.contains(expectCol), "formula=" + f + " expectCol=" + expectCol);
            assertFalse(f.contains(monthCol + projectDataRow1) && !expectCol.equals(monthCol),
                    "不应再指向旧月列: " + f);
        }
    }

    @Test
    void rollJulyToAugust_plantSheetFormulaAlsoDrifts() throws Exception {
        YearMonth july = YearMonth.of(2026, 7);
        Fixture fx = Fixture.julyBase();
        int octJulyCol = fx.julyCols.weekCol(fx.julyCols.weekOnly.indexOf(YearMonth.of(2026, 10)), 0);
        fx.putProjectBiz("销售预测", octJulyCol, 200);
        int projectDataRow1 = projectHeaderRow() + 2;
        String monthCol = CellReference.convertNumToColString(octJulyCol);
        fx.addPlant("1000");
        fx.addPlantFormula("1000", "投产计划-DP",
                "'项目汇总'!" + monthCol + projectDataRow1 + "/'项目汇总'!A" + projectDataRow1);

        ModelProdSalesFinalWorkbookRollSupport.RollResult rolled =
                ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(fx.build(), july);

        try (Workbook wb = open(rolled.bytes)) {
            assertNotNull(wb.getSheet("1000"));
            assertEquals(3, rolled.rolledSheetCount);
            Sheet plant = wb.getSheet("1000");
            String f = formula(plant, ModelProdSalesLayout.rowDataStart() - 1,
                    ModelProdSalesLayout.FIXED_COL_COUNT);
            String expectCol = CellReference.convertNumToColString(
                    fx.augCols.weekCol(fx.augCols.weekOnly.indexOf(YearMonth.of(2026, 10)), 0));
            assertTrue(f.contains(expectCol + projectDataRow1), "formula=" + f);
            assertFalse(f.contains("$"), f);
            assertTrue(f.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), f);
        }
    }

    @Test
    void rollJulyToAugust_summarySumOfPlants_rewritesBoth() throws Exception {
        YearMonth july = YearMonth.of(2026, 7);
        Fixture fx = Fixture.julyBase();
        fx.putProjectBiz("销售预测", fx.julyCols.monthStart, 100);
        fx.addPlant("1000");
        fx.addPlant("2000");
        // 产销汇总 = SUM(两厂)，引用厂别固定数据列（结构不变时列字母不变，但应完整保留）
        int dataCol = ModelProdSalesLayout.FIXED_COL_COUNT;
        int dataRow1 = ModelProdSalesLayout.rowDataStart();
        fx.addSummaryFormulaLink("投产计划-DP",
                "SUM('1000'!" + CellReference.convertNumToColString(dataCol) + dataRow1
                        + ",'2000'!" + CellReference.convertNumToColString(dataCol) + dataRow1 + ")");

        ModelProdSalesFinalWorkbookRollSupport.RollResult rolled =
                ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(fx.build(), july);

        try (Workbook wb = open(rolled.bytes)) {
            String f = formula(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME),
                    ModelProdSalesLayout.rowDataStart() - 1, dataCol);
            assertTrue(f.contains("1000"), f);
            assertTrue(f.contains("2000"), f);
            assertTrue(f.startsWith("SUM(") || f.toUpperCase().startsWith("SUM("), f);
        }
    }

    @Test
    void rollJulyToAugust_preservesNonRollablePublicSheet() throws Exception {
        YearMonth july = YearMonth.of(2026, 7);
        Fixture fx = Fixture.julyBase();
        fx.putProjectBiz("销售预测", fx.julyCols.monthStart, 1);
        fx.extraSheets.put("PCS_DP_DETAIL", "keep-me");

        ModelProdSalesFinalWorkbookRollSupport.RollResult rolled =
                ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(fx.build(), july);

        try (Workbook wb = open(rolled.bytes)) {
            Sheet pub = wb.getSheet("PCS_DP_DETAIL");
            assertNotNull(pub);
            assertEquals("keep-me", text(pub.getRow(0).getCell(0)));
            assertNotNull(wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME));
            assertNotNull(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME));
        }
    }

    @Test
    void rollJulyToAugust_laterWeeksCarryWithoutBecomingMonth() throws Exception {
        YearMonth july = YearMonth.of(2026, 7);
        Fixture fx = Fixture.julyBase();
        YearMonth nov = YearMonth.of(2026, 11);
        int novJuly = fx.julyCols.weekOnly.indexOf(nov);
        assertTrue(novJuly >= 0);
        int novColJuly = fx.julyCols.weekCol(novJuly, 0);
        fx.putProjectBiz("销售预测", novColJuly, 88);

        ModelProdSalesFinalWorkbookRollSupport.RollResult rolled =
                ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(fx.build(), july);

        try (Workbook wb = open(rolled.bytes)) {
            Sheet project = wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int hr = projectHeaderRow();
            int novAug = fx.augCols.weekOnly.indexOf(nov);
            assertTrue(novAug >= 0, "11 月应仍是周列");
            int novColAug = fx.augCols.weekCol(novAug, 0);
            assertEquals(
                    ModelProdSalesLayout.weekHeaderText(2026, 11, 0),
                    text(project.getRow(hr).getCell(novColAug)));
            assertEquals(88.0, numeric(project, hr + 1, novColAug), 1e-6);
        }
    }

    @Test
    void rollJulyToAugust_fixedMasterColumnsCarry() throws Exception {
        YearMonth july = YearMonth.of(2026, 7);
        Fixture fx = Fixture.julyBase();
        fx.projectFixedValues.put("量产PC", "1000");
        fx.projectFixedValues.put("机种-DP/MRP", "K-TEST");
        fx.putProjectBiz("销售预测", fx.julyCols.monthStart, 1);

        ModelProdSalesFinalWorkbookRollSupport.RollResult rolled =
                ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(fx.build(), july);

        try (Workbook wb = open(rolled.bytes)) {
            Sheet project = wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int hr = projectHeaderRow();
            Row row = project.getRow(hr + 1);
            int plantCol = indexOfFixed("量产PC");
            int modelCol = indexOfFixed("机种-DP/MRP");
            assertEquals("1000", text(row.getCell(plantCol)));
            assertEquals("K-TEST", text(row.getCell(modelCol)));
            assertEquals("销售预测", text(row.getCell(indexOfFixed("业务分类"))));
        }
    }

    @Test
    void rollJulyToAugust_projectWeekFormulaCarriesWithoutDivide() throws Exception {
        YearMonth july = YearMonth.of(2026, 7);
        Fixture fx = Fixture.julyBase();
        int octJuly = fx.julyCols.weekCol(fx.julyCols.weekOnly.indexOf(YearMonth.of(2026, 10)), 0);
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet project = wb.createSheet("项目汇总");
            int hr = projectHeaderRow();
            project.createRow(hr - 1);
            Row header = project.createRow(hr);
            String[] fixed = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS;
            for (int c = 0; c < fx.julyCols.fixedCount; c++) {
                header.createCell(c).setCellValue(c < fixed.length ? fixed[c] : "");
            }
            writeProjectPeriodHeaders(header, fx.julyCols);
            Row row = project.createRow(hr + 1);
            row.createCell(indexOfFixed("业务分类")).setCellValue("销售预测");
            row.createCell(octJuly).setCellFormula("100+0");
            // 产销汇总占位，保证可滚
            writePlantLikeSheet(wb, ModelProdSalesConstants.SUMMARY_SHEET_NAME, july, List.of());
            wb.write(bos);
            ModelProdSalesFinalWorkbookRollSupport.RollResult rolled =
                    ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(bos.toByteArray(), july);
            try (Workbook out = open(rolled.bytes)) {
                Sheet p = out.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
                int octAug = fx.augCols.weekCol(fx.augCols.weekOnly.indexOf(YearMonth.of(2026, 10)), 0);
                Cell cell = p.getRow(hr + 1).getCell(octAug);
                assertEquals(CellType.FORMULA, cell.getCellType());
                String f = cell.getCellFormula();
                assertFalse(f.contains("/4"), f);
                assertTrue(f.contains("100"), f);
            }
        }
    }

    @Test
    void rollDecemberToJanuary_plantKeepsYearWindow2026And2027() throws Exception {
        YearMonth dec = YearMonth.of(2026, 12);
        YearMonth jan = YearMonth.of(2027, 1);
        byte[] bytes;
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            writePlantLikeSheet(wb, "2000", dec, "投产计划-DP", 10);
            Sheet plant = wb.getSheet("2000");
            List<Integer> decYears = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(dec);
            assertEquals(List.of(2026, 2027), decYears);
            ModelProdSalesColumnMap decCols = new ModelProdSalesColumnMap(decYears, dec);
            ModelProdSalesStyles styles = new ModelProdSalesStyles((XSSFWorkbook) wb);
            ModelProdSalesSheetTopTotalSupport.writeTopTotal(
                    plant, decCols, styles, ModelProdSalesLayout.rowDataStart() - 1, "2000");
            writePlantLikeSheet(wb, ModelProdSalesConstants.SUMMARY_SHEET_NAME, dec, List.of());
            wb.write(bos);
            bytes = bos.toByteArray();
        }

        ModelProdSalesFinalWorkbookRollSupport.RollResult rolled =
                ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(bytes, dec);
        assertEquals(jan, rolled.targetPeriod);

        // 生成下月跨年后仍用源表年份窗口 2026+2027，不扩到 2028
        ModelProdSalesColumnMap keepCols = new ModelProdSalesColumnMap(List.of(2026, 2027), jan);
        String jan2026 = ModelProdSalesLayout.monthHeaderText(2026, 1);
        String jan2027 = ModelProdSalesLayout.monthHeaderText(2027, 1);
        String jan2028 = ModelProdSalesLayout.monthHeaderText(2028, 1);
        int hr = ModelProdSalesLayout.rowHeader() - 1;
        int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();

        try (Workbook wb = open(rolled.bytes)) {
            Sheet plant = wb.getSheet("2000");
            assertNotNull(plant);
            assertEquals(jan2026, text(plant.getRow(hr).getCell(keepCols.monthCol(0, 1))));
            assertEquals(jan2027, text(plant.getRow(hr).getCell(keepCols.monthCol(1, 1))));
            assertEquals(jan2026, text(plant.getRow(0).getCell(keepCols.monthCol(0, 1))));
            assertEquals("Total-2000", text(plant.getRow(1).getCell(ModelProdSalesLayout.COL_RATE)));
            assertEquals(ModelProdSalesLayout.ITEM_LABELS[0], text(plant.getRow(1).getCell(catCol)));
            Row header = plant.getRow(hr);
            for (int c = 0; c < header.getLastCellNum(); c++) {
                assertFalse(jan2028.equals(text(header.getCell(c))),
                        "厂别表不应出现 2028 年表头: col=" + c);
            }
        }
    }

    @Test
    void rollNovemberToDecember_groupSummaryFoldsWeeksByShiftedHeader() throws Exception {
        YearMonth nov = YearMonth.of(2026, 11);
        YearMonth dec = YearMonth.of(2026, 12);
        byte[] bytes;
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            writePlantLikeSheet(wb, ModelProdSalesConstants.SUMMARY_SHEET_NAME, nov, "投产计划-DP", 10);
            Sheet summary = wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME);
            int block0 = ModelProdSalesLayout.rowDataStart() - 1;
            for (int i = 1; i < ModelProdSalesLayout.ROWS_PER_BLOCK; i++) {
                Row extra = summary.getRow(block0 + i);
                if (extra == null) {
                    extra = summary.createRow(block0 + i);
                }
                extra.createCell(ModelProdSalesLayout.COL_ITEM)
                        .setCellValue(ModelProdSalesLayout.ITEM_LABELS[i]);
            }
            summary.getRow(block0).createCell(7).setCellValue("M1");
            ModelProdSalesLayout.setPeriodAnchor(nov);
            try {
                ModelProdSalesGroupSummarySupport.buildFromSummary((XSSFWorkbook) wb, null);
            } finally {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
            Sheet group = wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            assertNotNull(group);
            wb.write(bos);
            bytes = bos.toByteArray();
        }

        ModelProdSalesFinalWorkbookRollSupport.RollResult rolled =
                ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(bytes, nov);
        assertEquals(dec, rolled.targetPeriod);

        int hr = ModelProdSalesLayout.groupSummaryHeaderRow0();

        try (Workbook wb = open(rolled.bytes)) {
            Sheet group = wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            assertNotNull(group);
            String header = rowText(group.getRow(hr));
            assertTrue(header.contains(ModelProdSalesLayout.monthHeaderText(2026, 12)), header);
            assertFalse(header.contains(ModelProdSalesLayout.weekHeaderText(2026, 12, 0)),
                    "集团汇总不留周列");
        }
    }

    @Test
    void rollDecemberToJanuary_keepsDecemberWeeksInHistory() throws Exception {
        YearMonth dec = YearMonth.of(2026, 12);
        YearMonth jan = YearMonth.of(2027, 1);
        ModelProdSalesPersonalDateTemplateSupport.DateCols decCols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(dec);
        ModelProdSalesPersonalDateTemplateSupport.DateCols janCols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(jan);
        byte[] bytes;
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet project = wb.createSheet("项目汇总");
            int hr = projectHeaderRow();
            project.createRow(hr - 1);
            Row header = project.createRow(hr);
            String[] fixed = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS;
            for (int c = 0; c < decCols.fixedCount; c++) {
                header.createCell(c).setCellValue(c < fixed.length ? fixed[c] : "");
            }
            writeProjectPeriodHeaders(header, decCols);
            Row row = project.createRow(hr + 1);
            row.createCell(indexOfFixed("业务分类")).setCellValue("销售预测");
            for (int w = 0; w < 4; w++) {
                row.createCell(decCols.weekCol(0, w)).setCellValue(12 + w);
            }
            writePlantLikeSheet(wb, ModelProdSalesConstants.SUMMARY_SHEET_NAME, dec, List.of());
            wb.write(bos);
            bytes = bos.toByteArray();
        }
        ModelProdSalesFinalWorkbookRollSupport.RollResult rolled =
                ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(bytes, dec);
        assertEquals(jan, rolled.targetPeriod);

        int histIdx = janCols.historyWeeks.indexOf(YearMonth.of(2026, 12));
        assertTrue(histIdx >= 0, "1 月版历史周应含 2026-12: " + janCols.historyWeeks);

        try (Workbook wb = open(rolled.bytes)) {
            Sheet project = wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int hr = projectHeaderRow();
            int hist0 = janCols.historyWeekCol(histIdx, 0);
            assertEquals(12.0, numeric(project, hr + 1, hist0), 1e-6);
            assertEquals(15.0, numeric(project, hr + 1, janCols.historyWeekCol(histIdx, 3)), 1e-6);
            assertTrue(project.isColumnHidden(hist0), "跨年后 12 月周列应默认隐藏");
            assertFalse(project.isColumnHidden(janCols.weekStart), "1 月近窗应可见");
        }
    }

    @Test
    void roll_onlySummaryWithoutProject_stillWorks() throws Exception {
        YearMonth july = YearMonth.of(2026, 7);
        byte[] bytes;
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            writePlantLikeSheet(wb, ModelProdSalesConstants.SUMMARY_SHEET_NAME, july, "销售预测", 42);
            wb.write(bos);
            bytes = bos.toByteArray();
        }
        ModelProdSalesFinalWorkbookRollSupport.RollResult rolled =
                ModelProdSalesFinalWorkbookRollSupport.rollForwardOneMonth(bytes, july);
        assertEquals(1, rolled.rolledSheetCount);
        try (Workbook wb = open(rolled.bytes)) {
            assertNotNull(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME));
            assertEquals(42.0, numeric(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME),
                    ModelProdSalesLayout.rowDataStart() - 1,
                    ModelProdSalesLayout.FIXED_COL_COUNT), 1e-6);
        }
    }

    // ---------- helpers ----------

    private static final class Fixture {
        final YearMonth july = YearMonth.of(2026, 7);
        final YearMonth august = YearMonth.of(2026, 8);
        final ModelProdSalesPersonalDateTemplateSupport.DateCols julyCols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(july);
        final ModelProdSalesPersonalDateTemplateSupport.DateCols augCols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(august);

        /** biz → (col → value) */
        final Map<String, Map<Integer, Double>> projectBizValues = new LinkedHashMap<>();
        final Map<String, String> projectFixedValues = new LinkedHashMap<>();
        final List<String> plants = new ArrayList<>();
        /** sheet → list of (item, formula) placed at first dynamic col */
        final Map<String, List<String[]>> plantFormulas = new LinkedHashMap<>();
        final List<String[]> summaryFormulas = new ArrayList<>();
        final Map<String, String> extraSheets = new LinkedHashMap<>();

        static Fixture julyBase() {
            return new Fixture();
        }

        void putProjectBiz(String biz, int col, double value) {
            putProjectBizOnCol(biz, col, value);
        }

        void putProjectBizOnCol(String biz, int col, double value) {
            projectBizValues.computeIfAbsent(biz, k -> new LinkedHashMap<>()).put(col, value);
        }

        void addSummaryFormulaLink(String item, String formula) {
            summaryFormulas.add(new String[]{item, formula});
        }

        void addPlant(String name) {
            if (!plants.contains(name)) {
                plants.add(name);
            }
        }

        void addPlantFormula(String sheet, String item, String formula) {
            addPlant(sheet);
            plantFormulas.computeIfAbsent(sheet, k -> new ArrayList<>()).add(new String[]{item, formula});
        }

        byte[] build() throws Exception {
            try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                writeProjectSheet(wb);
                writePlantLikeSheet(wb, ModelProdSalesConstants.SUMMARY_SHEET_NAME, july, summaryFormulas);
                for (String plant : plants) {
                    writePlantLikeSheet(wb, plant, july, plantFormulas.getOrDefault(plant, List.of()));
                }
                for (Map.Entry<String, String> e : extraSheets.entrySet()) {
                    Sheet s = wb.createSheet(e.getKey());
                    s.createRow(0).createCell(0).setCellValue(e.getValue());
                }
                wb.write(bos);
                return bos.toByteArray();
            }
        }

        private void writeProjectSheet(Workbook wb) {
            Sheet project = wb.createSheet("项目汇总");
            int hr = projectHeaderRow();
            project.createRow(hr - 1);
            Row header = project.createRow(hr);
            String[] fixed = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS;
            for (int c = 0; c < julyCols.fixedCount; c++) {
                header.createCell(c).setCellValue(c < fixed.length ? fixed[c] : "");
            }
            writeProjectPeriodHeaders(header, julyCols);

            int rowIdx = hr + 1;
            if (projectBizValues.isEmpty()) {
                Row row = project.createRow(rowIdx);
                row.createCell(indexOfFixed("业务分类")).setCellValue("销售预测");
                applyFixed(row);
                return;
            }
            for (Map.Entry<String, Map<Integer, Double>> e : projectBizValues.entrySet()) {
                Row row = project.createRow(rowIdx++);
                applyFixed(row);
                row.createCell(indexOfFixed("业务分类")).setCellValue(e.getKey());
                for (Map.Entry<Integer, Double> cv : e.getValue().entrySet()) {
                    row.createCell(cv.getKey()).setCellValue(cv.getValue());
                }
            }
        }

        private void applyFixed(Row row) {
            for (Map.Entry<String, String> e : projectFixedValues.entrySet()) {
                row.createCell(indexOfFixed(e.getKey())).setCellValue(e.getValue());
            }
        }
    }

    private static void writeProjectPeriodHeaders(Row header,
                                                  ModelProdSalesPersonalDateTemplateSupport.DateCols cols) {
        for (int mi = 0; mi < cols.historyWeeks.size(); mi++) {
            YearMonth ym = cols.historyWeeks.get(mi);
            for (int w = 0; w < 4; w++) {
                header.createCell(cols.historyWeekCol(mi, w)).setCellValue(
                        ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), w));
            }
        }
        for (int mi = 0; mi < cols.weekOnly.size(); mi++) {
            YearMonth ym = cols.weekOnly.get(mi);
            for (int w = 0; w < 4; w++) {
                header.createCell(cols.weekCol(mi, w)).setCellValue(
                        ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), w));
            }
        }
        for (int mi = 0; mi < cols.monthOnly.size(); mi++) {
            YearMonth ym = cols.monthOnly.get(mi);
            header.createCell(cols.monthStart + mi).setCellValue(
                    ModelProdSalesLayout.monthHeaderText(ym.getYear(), ym.getMonthValue()));
        }
    }

    private static void writePlantLikeSheet(Workbook wb, String name, YearMonth period,
                                            String item, double value) {
        writePlantLikeSheet(wb, name, period, List.of());
        Sheet sheet = wb.getSheet(name);
        Row data = sheet.getRow(ModelProdSalesLayout.rowDataStart() - 1);
        if (data == null) {
            data = sheet.createRow(ModelProdSalesLayout.rowDataStart() - 1);
        }
        data.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue(item);
        data.createCell(ModelProdSalesLayout.FIXED_COL_COUNT).setCellValue(value);
    }

    private static void writePlantLikeSheet(Workbook wb, String name, YearMonth period,
                                            List<String[]> formulas) {
        Sheet sheet = wb.getSheet(name);
        if (sheet == null) {
            sheet = wb.createSheet(name);
        }
        int phr = ModelProdSalesLayout.rowHeader() - 1;
        sheet.createRow(ModelProdSalesLayout.rowWeekGroup() - 1);
        Row pHeader = sheet.createRow(phr);
        for (int c = 0; c < ModelProdSalesLayout.FIXED_HEADERS.length; c++) {
            pHeader.createCell(c).setCellValue(ModelProdSalesLayout.FIXED_HEADERS[c]);
        }
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(period);
        ModelProdSalesColumnMapStub.writeMonthWeekHeaders(pHeader, years);

        int row0 = ModelProdSalesLayout.rowDataStart() - 1;
        if (formulas == null || formulas.isEmpty()) {
            Row data = sheet.createRow(row0);
            data.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue("销售预测");
            return;
        }
        for (int i = 0; i < formulas.size(); i++) {
            Row data = sheet.createRow(row0 + i);
            data.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue(formulas.get(i)[0]);
            data.createCell(ModelProdSalesLayout.FIXED_COL_COUNT).setCellFormula(formulas.get(i)[1]);
        }
    }

    /** 避免依赖 package-private ColumnMap 写表头：只写月+周标签供滚动按标签对齐 */
    private static final class ModelProdSalesColumnMapStub {
        static void writeMonthWeekHeaders(Row header, List<Integer> years) {
            int col = ModelProdSalesLayout.FIXED_COL_COUNT;
            for (int year : years) {
                for (int m = 1; m <= 12; m++) {
                    header.createCell(col++).setCellValue(
                            ModelProdSalesLayout.monthHeaderText(year, m));
                }
            }
            // spacer + bridge + spacer（标签供校验/对齐）
            if (ModelProdSalesLayout.BRIDGE_SPACER_COUNT > 0) {
                header.createCell(col++);
            }
            for (String b : ModelProdSalesLayout.BRIDGE_HEADERS) {
                header.createCell(col++).setCellValue(b);
            }
            if (ModelProdSalesLayout.BRIDGE_SPACER_COUNT > 0) {
                header.createCell(col++);
            }
            for (int year : years) {
                for (int m = 1; m <= 12; m++) {
                    for (int w = 0; w < 4; w++) {
                        header.createCell(col++).setCellValue(
                                ModelProdSalesLayout.weekHeaderText(year, m, w));
                    }
                }
            }
        }
    }

    private static int projectHeaderRow() {
        return ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
    }

    private static int indexOfFixed(String name) {
        String[] fixed = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS;
        for (int i = 0; i < fixed.length; i++) {
            if (name.equals(fixed[i])) {
                return i;
            }
        }
        throw new IllegalStateException(name);
    }

    private static Workbook open(byte[] bytes) throws Exception {
        return new XSSFWorkbook(new ByteArrayInputStream(bytes));
    }

    private static double numeric(Sheet sheet, int row0, int col0) {
        Cell cell = sheet.getRow(row0).getCell(col0);
        assertNotNull(cell, "missing cell r=" + row0 + " c=" + col0);
        if (cell.getCellType() == CellType.NUMERIC) {
            return cell.getNumericCellValue();
        }
        if (cell.getCellType() == CellType.STRING) {
            return Double.parseDouble(cell.getStringCellValue().trim());
        }
        return Double.parseDouble(cell.toString().trim());
    }

    private static String formula(Sheet sheet, int row0, int col0) {
        Cell cell = sheet.getRow(row0).getCell(col0);
        assertNotNull(cell);
        assertEquals(CellType.FORMULA, cell.getCellType());
        return cell.getCellFormula();
    }

    private static String rowText(Row row) {
        if (row == null) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if (c > 0) {
                out.append('|');
            }
            out.append(text(row.getCell(c)));
        }
        return out.toString();
    }

    private static String text(Cell cell) {
        if (cell == null) {
            return "";
        }
        return cell.toString().trim();
    }
}
