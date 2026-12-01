package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesColumnMap;
import com.poi.modelprodsales.integrate.ModelProdSalesIntegrateEngine;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesWeekAxis;
import com.poi.modelprodsales.rollup.ModelProdSalesRollupEngine;
import com.poi.modelprodsales.rollup.ModelProdSalesRollupResult;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 生成产销表 + 产销汇总：用落周示例 S1–S10 口径做端到端回归。
 * <p>路径：个人「产销数据」→ BundleSourceAdapter → IntegrateEngine →（可选）RollupEngine。</p>
 */
class ModelProdSalesScenarioGenerateAndRollupE2ETest {

    private static final YearMonth ANCHOR = YearMonth.of(2026, 8);
    private static final List<Integer> YEARS = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(ANCHOR);

    @AfterEach
    void tearDown() {
        ModelProdSalesLayout.clearPeriodAnchor();
    }

    static Stream<DpCase> dpCases() {
        return Stream.of(
                // S1
                DpCase.of("S1", "26/9/1", 1100, 4, 1, 0.9, 0.8,
                        1.0, 1.0, null, null, "1000-SZ", false,
                        "1000", "26/7/22", Math.round(1100 / (0.9 * 0.8))),
                // S2 跨厂：光50%/模空 → +1
                DpCase.of("S2", "26/9/1", 1100, 4, 1, 0.9, 0.8,
                        0.5, null, 0.5, 1.0, "1000-SZ", true,
                        "1000", "26/7/15", Math.round(1100 / (0.9 * 0.8) * 0.5)),
                // S3 A=5000 需求，投产比例仅 1000
                DpCase.of("S3", "26/9/8", 1100, 4, 1, 0.9, 0.8,
                        1.0, 1.0, null, null, "5000-TL", false,
                        "1000", "26/8/1", Math.round(1100 / (0.9 * 0.8))),
                // S4 周期 2+2
                DpCase.of("S4", "26/9/1", 1100, 2, 2, 0.9, 0.8,
                        1.0, 1.0, null, null, "1000-SZ", false,
                        "1000", "26/8/1", Math.round(1100 / (0.9 * 0.8))),
                // S5 光30% < 模70% → +1
                DpCase.of("S5", "26/9/1", 2000, 4, 1, 0.9, 0.8,
                        0.3, 0.7, 0.7, 0.3, "1000-SZ", true,
                        "1000", "26/7/15", Math.round(2000 / (0.9 * 0.8) * 0.3)),
                // S8 光=模=100% 不加周
                DpCase.of("S8", "26/9/1", 800, 4, 1, 1.0, 1.0,
                        1.0, 1.0, null, null, "1000-SZ", false,
                        "1000", "26/7/22", 800),
                // S9 同 S1 量，另检瓶颈同周
                DpCase.of("S9", "26/9/1", 1100, 4, 1, 0.9, 0.8,
                        1.0, 1.0, null, null, "1000-SZ", false,
                        "1000", "26/7/22", Math.round(1100 / (0.9 * 0.8)))
                        .withBottleneckCheck(true)
        );
    }

    @ParameterizedTest(name = "{0} 公式版生成 · DP 落周与量")
    @MethodSource("dpCases")
    void generateFormula_dpLandsOnExpectedWeekWithQty(DpCase c) throws Exception {
        byte[] out = generate(c, true);
        try (Workbook wb = open(out, c.id + "-formula")) {
            Sheet plant = wb.getSheet(ModelProdSalesConstants.plantOutputSheetName(c.writePlant));
            assertNotNull(plant, c.id + " 应有厂别表 产销" + c.writePlant);
            double dp = numericAt(plant, ModelProdSalesLayout.ITEM_DP_PLAN, c.expectLand, true);
            assertEquals(c.expectQty, dp, 0.51, c.id + " DP@" + c.expectLand);
            double sales = numericAt(plant, ModelProdSalesLayout.ITEM_SALES_FORECAST, c.salesWeek, true);
            assertEquals(c.expectedPlantSales(), sales, 0.51,
                    c.id + " 销售应按括号厂别整额落项目汇总@" + c.salesWeek);
            if (c.checkBottleneckSameWeek) {
                double bn = numericAt(plant, ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL, c.salesWeek, true);
                // 瓶颈 = 项目汇总瓶颈×光学比例；夹具瓶颈=销售量，比例=1 → 同量
                assertEquals(c.salesQty, bn, 0.51, c.id + " 瓶颈应与销售同周");
            }
        }
    }

    @ParameterizedTest(name = "{0} 数据版生成 · 与公式版同值且无活公式")
    @MethodSource("dpCases")
    void generateData_matchesFormulaAndNoLiveFormulaOnPlant(DpCase c) throws Exception {
        byte[] formulaBytes = generate(c, true);
        byte[] dataBytes = generate(c, false);
        try (Workbook fWb = open(formulaBytes, c.id + "-f");
             Workbook dWb = open(dataBytes, c.id + "-d")) {
            Sheet fPlant = fWb.getSheet(ModelProdSalesConstants.plantOutputSheetName(c.writePlant));
            Sheet dPlant = dWb.getSheet(ModelProdSalesConstants.plantOutputSheetName(c.writePlant));
            assertNotNull(fPlant);
            assertNotNull(dPlant);
            double fDp = numericAt(fPlant, ModelProdSalesLayout.ITEM_DP_PLAN, c.expectLand, true);
            Cell dCell = cellAt(dPlant, ModelProdSalesLayout.ITEM_DP_PLAN, c.expectLand);
            assertNotNull(dCell);
            assertTrue(dCell.getCellType() != CellType.FORMULA, c.id + " 数据版 DP 不应保留公式");
            assertEquals(fDp, numericAt(dPlant, ModelProdSalesLayout.ITEM_DP_PLAN, c.expectLand, false), 0.51);
            assertNoFormulaInItemRow(dPlant, ModelProdSalesLayout.ITEM_DP_PLAN);
        }
    }

    @Test
    void generate_s6_moduleInputLandsFourWeeksAfterBottleneck() throws Exception {
        DpCase base = DpCase.of("S6", "26/9/1", 0, 4, 1, 0.9, 0.8,
                1.0, 1.0, null, null, "1000-SZ", false,
                "1000", "26/7/22", 0);
        byte[] bundle = buildBundle(base, weekVals -> {
            // 瓶颈在 8/1；销售可空
            put(weekVals, "26/8/1", 1000, 1000, 0.9, 0.8, 4, 1, 1.0, 1.0, null, null);
        });
        byte[] out = integrate(bundle, true);
        try (Workbook wb = open(out, "S6")) {
            Sheet plant = wb.getSheet("1000");
            Sheet project = wb.getSheet("项目");
            assertNotNull(plant);
            assertNotNull(project);
            String atTarget = formulaAt(plant, ModelProdSalesLayout.ITEM_MODULE_INPUT, "26/9/1");
            String atNext = formulaAt(plant, ModelProdSalesLayout.ITEM_MODULE_INPUT, "26/9/8");
            String bn = projectRef(project, "26/8/1", 1);
            String moduleRatio = projectRef(project, "26/9/1",
                    ModelProdSalesConstants.dateTemplateBizOffset(
                            ModelProdSalesConstants.modulePlantRatioBiz("1000")));
            String opticsRatio = projectRef(project, "26/9/1",
                    ModelProdSalesConstants.dateTemplateBizOffset(
                            ModelProdSalesConstants.opticsPlantRatioBiz("1000")));
            String ratioOnSource = projectRef(project, "26/8/1",
                    ModelProdSalesConstants.dateTemplateBizOffset(
                            ModelProdSalesConstants.modulePlantRatioBiz("1000")));
            assertTrue(atTarget.contains(bn), "应取源周瓶颈 " + bn + " : " + atTarget);
            assertTrue(atTarget.contains("MIN"), "光=模=100% 应走不跨 min: " + atTarget);
            assertTrue(atTarget.contains(moduleRatio), "不跨应取 9/1 模块比例 " + moduleRatio + " : " + atTarget);
            assertTrue(atTarget.contains(opticsRatio), "不跨应取 9/1 光学比例 " + opticsRatio + " : " + atTarget);
            assertFalse(atTarget.contains(ratioOnSource), "不应取源周模块比例 " + ratioOnSource + " : " + atTarget);
            assertFalse(atNext.contains(bn), "没有多出来的模，9/8 不应承接 8/1 这笔: " + atNext);
            String atSrc = formulaAt(plant, ModelProdSalesLayout.ITEM_MODULE_INPUT, "26/8/1");
            assertFalse(atSrc.contains(bn), "源周 8/1 不应承接这笔投入: " + atSrc);
        }
    }

    @Test
    void generate_moduleInput_samePlantSplitsCoveredAndExcess() throws Exception {
        DpCase base = DpCase.of("M5", "26/9/1", 0, 4, 1, 0.9, 0.8,
                1.0, 1.0, null, null, "1000-SZ", false,
                "1000", "26/7/22", 0);
        byte[] bundle = buildBundle(base, weekVals -> {
            put(weekVals, "26/8/1", 0, 1000, 0.9, 0.8, 4, 1, 0.4, 0.6, null, null);
            put(weekVals, "26/9/1", 0, 0, 0.9, 0.8, 4, 1, 0.4, 0.6, null, null);
            put(weekVals, "26/9/8", 0, 0, 0.9, 0.8, 4, 1, 0.4, 0.6, null, null);
        });
        byte[] out = integrate(bundle, true);
        try (Workbook wb = open(out, "M5")) {
            Sheet plant = wb.getSheet("1000");
            Sheet project = wb.getSheet("项目");
            assertNotNull(plant);
            assertNotNull(project);
            String bn = projectRef(project, "26/8/1", 1);
            int moduleOff = ModelProdSalesConstants.dateTemplateBizOffset(
                    ModelProdSalesConstants.modulePlantRatioBiz("1000"));
            int opticsOff = ModelProdSalesConstants.dateTemplateBizOffset(
                    ModelProdSalesConstants.opticsPlantRatioBiz("1000"));
            String atCovered = formulaAt(plant, ModelProdSalesLayout.ITEM_MODULE_INPUT, "26/9/1");
            String atExcess = formulaAt(plant, ModelProdSalesLayout.ITEM_MODULE_INPUT, "26/9/8");
            assertTrue(atCovered.contains(bn), atCovered);
            assertTrue(atCovered.contains("MIN"), atCovered);
            assertTrue(atCovered.contains(projectRef(project, "26/9/1", moduleOff)), atCovered);
            assertTrue(atCovered.contains(projectRef(project, "26/9/1", opticsOff)), atCovered);
            assertTrue(atExcess.contains(bn), atExcess);
            assertTrue(atExcess.contains("MAX"), atExcess);
            assertTrue(atExcess.contains(projectRef(project, "26/9/8", moduleOff)), atExcess);
            assertTrue(atExcess.contains(projectRef(project, "26/9/8", opticsOff)), atExcess);
        }
    }

    @Test
    void generate_moduleInput_example1_bothPensOnModulePlant() throws Exception {
        DpCase base = DpCase.of("M1", "26/9/1", 0, 4, 1, 0.9, 0.8,
                null, null, null, null, "1000-SZ", false,
                "1000", "26/7/22", 0);
        byte[] bundle = buildBundle(base, weekVals -> {
            put(weekVals, "26/8/1", 0, 1000, 0.9, 0.8, 4, 1, null, null, null, null);
            for (String lab : new String[] {"26/9/1", "26/9/8"}) {
                int col = weekVals.col(lab);
                setRatio(weekVals.sheet, weekVals.dataStart, col, "1000", true, 0.5);
                setRatio(weekVals.sheet, weekVals.dataStart, col, "2000", true, 0.5);
                setRatio(weekVals.sheet, weekVals.dataStart, col, "2000", false, 1.0);
            }
        });
        byte[] out = integrate(bundle, true);
        try (Workbook wb = open(out, "M1")) {
            Sheet plant1000 = wb.getSheet("1000");
            Sheet plant2000 = wb.getSheet("2000");
            Sheet project = wb.getSheet("项目");
            assertNotNull(plant1000);
            assertNotNull(plant2000);
            assertNotNull(project);
            String bn = projectRef(project, "26/8/1", 1);
            int moduleOff = ModelProdSalesConstants.dateTemplateBizOffset(
                    ModelProdSalesConstants.modulePlantRatioBiz("2000"));
            int opticsOff = ModelProdSalesConstants.dateTemplateBizOffset(
                    ModelProdSalesConstants.opticsPlantRatioBiz("2000"));
            String covered = formulaAt(plant2000, ModelProdSalesLayout.ITEM_MODULE_INPUT, "26/9/1");
            String excess = formulaAt(plant2000, ModelProdSalesLayout.ITEM_MODULE_INPUT, "26/9/8");
            assertTrue(covered.contains(bn) && covered.contains("MIN"), covered);
            assertTrue(covered.contains(projectRef(project, "26/9/1", moduleOff)), covered);
            assertTrue(covered.contains(projectRef(project, "26/9/1", opticsOff)), covered);
            assertTrue(excess.contains(bn) && excess.contains("MAX"), excess);
            assertTrue(excess.contains(projectRef(project, "26/9/8", moduleOff)), excess);
            assertTrue(excess.contains(projectRef(project, "26/9/8", opticsOff)), excess);
            String opticsOnly = formulaAt(plant1000, ModelProdSalesLayout.ITEM_MODULE_INPUT, "26/9/1");
            assertFalse(opticsOnly.contains(bn), "1000 没有模，不写这笔: " + opticsOnly);
        }
    }

    @Test
    void generate_moduleInput_moduleRowAbsent_writesZeroAtOpticsCycle() throws Exception {
        DpCase base = DpCase.of("M3", "26/9/1", 0, 4, 1, 0.9, 0.8,
                1.0, null, null, null, "1000-SZ", false,
                "1000", "26/7/22", 0);
        byte[] bundle = buildBundle(base, weekVals -> {
            put(weekVals, "26/8/1", 0, 1000, 0.9, 0.8, 4, 1, 1.0, null, null, null);
        });
        byte[] out = integrate(bundle, true);
        try (Workbook wb = open(out, "M3")) {
            Sheet plant = wb.getSheet("1000");
            Sheet project = wb.getSheet("项目");
            assertNotNull(plant);
            assertNotNull(project);
            String bn = projectRef(project, "26/8/1", 1);
            String moduleRatio = projectRef(project, "26/9/1",
                    ModelProdSalesConstants.dateTemplateBizOffset(
                            ModelProdSalesConstants.modulePlantRatioBiz("1000")));
            String atCycle = formulaAt(plant, ModelProdSalesLayout.ITEM_MODULE_INPUT, "26/9/1");
            String atNext = formulaAt(plant, ModelProdSalesLayout.ITEM_MODULE_INPUT, "26/9/8");
            assertTrue(atCycle.contains(bn), atCycle);
            String flat = atCycle.replace("\r", "").replace("\n", "").replace(" ", "");
            assertTrue(flat.contains("比例,0"), atCycle);
            assertFalse(atCycle.contains(moduleRatio), "模整行没有，不读模%格: " + atCycle);
            assertFalse(atCycle.contains("MIN"), atCycle);
            assertFalse(atNext.contains(bn), "不跨厂，9/8 不承接 8/1: " + atNext);
        }
    }

    private static String formulaAt(Sheet sheet, int itemIndex, String weekLabel) {
        Cell cell = cellAt(sheet, itemIndex, weekLabel);
        assertNotNull(cell, weekLabel);
        assertEquals(CellType.FORMULA, cell.getCellType(), weekLabel);
        return cell.getCellFormula();
    }

    /** 项目表数据行偏移（0=销售预测，1=瓶颈物料）对应的单元格引用。 */
    private static String projectRef(Sheet project, String weekLabel, int dataOffset) {
        Row header = project.getRow(ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1);
        assertNotNull(header);
        int col = -1;
        for (int c = 0; c < header.getLastCellNum(); c++) {
            Cell cell = header.getCell(c);
            if (cell != null && weekLabel.equals(cell.toString().trim())) {
                col = c;
                break;
            }
        }
        assertTrue(col >= 0, "项目表没有周列 " + weekLabel);
        int excelRow = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW + 1 + dataOffset;
        return ModelProdSalesExcelUtils.cellRef(col, excelRow);
    }

    @Test
    void generate_s7_moduleOutputLandsOneWeekAfterInput() throws Exception {
        DpCase base = DpCase.of("S7", "26/9/1", 0, 4, 1, 0.9, 0.8,
                1.0, 1.0, null, null, "1000-SZ", false,
                "1000", "26/7/22", 0);
        byte[] bundle = buildBundle(base, weekVals -> {
            put(weekVals, "26/8/1", 1000, 1000, 0.9, 0.8, 4, 1, 1.0, 1.0, null, null);
        });
        byte[] out = integrate(bundle, true);
        try (Workbook wb = open(out, "S7")) {
            Sheet plant = wb.getSheet("1000");
            assertNotNull(plant);
            double outAt = numericAt(plant, ModelProdSalesLayout.ITEM_MODULE_OUTPUT, "26/9/8", true);
            assertTrue(outAt > 0, "S7 模块产出应落在 26/9/8，实际=" + outAt);
        }
    }

    @Test
    void generate_s10_multiSourceDpKeepsAug1AndSep8() throws Exception {
        byte[] bundle = buildS10Bundle();
        byte[] formulaOut = integrate(bundle, true);
        byte[] dataOut = integrate(bundle, false);
        for (String label : new String[]{"formula", "data"}) {
            byte[] bytes = "formula".equals(label) ? formulaOut : dataOut;
            try (Workbook wb = open(bytes, "S10-" + label)) {
                Sheet plant = wb.getSheet("1000");
                assertNotNull(plant);
                boolean eval = "formula".equals(label);
                double aug1 = numericAt(plant, ModelProdSalesLayout.ITEM_DP_PLAN, "26/8/1", eval);
                double sep8 = numericAt(plant, ModelProdSalesLayout.ITEM_DP_PLAN, "26/9/8", eval);
                assertEquals(1528, aug1, 1.0, "S10 " + label + " 8/1≈1528");
                assertEquals(4444, sep8, 1.0, "S10 " + label + " 9/8≈4444");
                if ("data".equals(label)) {
                    Cell c = cellAt(plant, ModelProdSalesLayout.ITEM_DP_PLAN, "26/8/1");
                    assertTrue(c.getCellType() != CellType.FORMULA);
                }
            }
        }
    }

    @Test
    void rollup_formulaMode_keepsRewrittenFormulas_inStackOrder() throws Exception {
        DpCase c = dpCases().findFirst().orElseThrow();
        byte[] first = generate(c, true);
        byte[] second = generate(c.withSalesQty(2200).withExpectQty(Math.round(2200 / (0.9 * 0.8))), true);

        ModelProdSalesRollupResult result;
        try {
            ModelProdSalesLayout.setPeriodAnchor(ANCHOR);
            result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                    new ModelProdSalesRollupEngine.NamedBytes("s1-a.xlsx", first),
                    new ModelProdSalesRollupEngine.NamedBytes("s1-b.xlsx", second)),
                    ANCHOR, null, true);
        } finally {
            ModelProdSalesLayout.clearPeriodAnchor();
        }

        try (Workbook wb = open(result.getBytes(), "rollup-formula")) {
            Sheet plant = wb.getSheet("1000");
            assertNotNull(plant);
            assertEquals(Integer.valueOf(2), result.getSetCounts().get("1000"));
            int firstDpRow = ModelProdSalesLayout.rowDataStart() - 1 + ModelProdSalesLayout.ITEM_DP_PLAN;
            int secondDpRow = firstDpRow + ModelProdSalesLayout.ROWS_PER_BLOCK;
            Cell firstCell = cellAtRow(plant, firstDpRow, c.expectLand);
            Cell secondCell = cellAtRow(plant, secondDpRow, c.expectLand);
            assertEquals(CellType.FORMULA, firstCell.getCellType());
            assertEquals(CellType.FORMULA, secondCell.getCellType());
            // 第二套公式行号应落到第二套区间（≥ secondDpRow+1 的 Excel 行，或跨表映射）
            String f2 = secondCell.getCellFormula();
            assertFalse(f2.isEmpty());
            double v1 = numericAtRow(plant, firstDpRow, c.expectLand, true);
            double v2 = numericAtRow(plant, secondDpRow, c.expectLand, true);
            assertEquals(c.expectQty, v1, 0.51);
            assertEquals(Math.round(2200 / (0.9 * 0.8)), v2, 0.51);
        }
    }

    @Test
    void rollup_dataMode_stacksValuesWithoutFormulas_inOrder() throws Exception {
        DpCase c = dpCases().findFirst().orElseThrow();
        // 纯数据汇总：源用数据版。厂别表已是数值；汇总公式带求值缓存，叠表时落缓存值
        byte[] first = generate(c, false);
        byte[] second = generate(c.withSalesQty(2200).withExpectQty(Math.round(2200 / (0.9 * 0.8))), false);

        ModelProdSalesRollupResult result;
        try {
            ModelProdSalesLayout.setPeriodAnchor(ANCHOR);
            result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                    new ModelProdSalesRollupEngine.NamedBytes("s1-a.xlsx", first),
                    new ModelProdSalesRollupEngine.NamedBytes("s1-b.xlsx", second)),
                    ANCHOR, null, false);
        } finally {
            ModelProdSalesLayout.clearPeriodAnchor();
        }

        try (Workbook wb = open(result.getBytes(), "rollup-data")) {
            Sheet plant = wb.getSheet("1000");
            assertNotNull(plant);
            assertNull(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME), "汇总由宏生成，代码不再写出");
            assertNotNull(wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME));
            int firstDpRow = ModelProdSalesLayout.rowDataStart() - 1 + ModelProdSalesLayout.ITEM_DP_PLAN;
            int secondDpRow = firstDpRow + ModelProdSalesLayout.ROWS_PER_BLOCK;
            Cell a = cellAtRow(plant, firstDpRow, c.expectLand);
            Cell b = cellAtRow(plant, secondDpRow, c.expectLand);
            assertTrue(a.getCellType() != CellType.FORMULA);
            assertTrue(b.getCellType() != CellType.FORMULA);
            assertEquals(c.expectQty, a.getNumericCellValue(), 0.51);
            assertEquals(Math.round(2200 / (0.9 * 0.8)), b.getNumericCellValue(), 0.51);
            assertNoFormulaInDataArea(plant);
        }
    }

    @Test
    void generateData_withPublicSheetPresent_stillFlattensPlant() throws Exception {
        DpCase c = dpCases().findFirst().orElseThrow();
        byte[] adapted = ModelProdSalesBundleSourceAdapter.adapt(buildBundle(c, null), YEARS);
        try (XSSFWorkbook wb = (XSSFWorkbook) ModelProdSalesPoiBootstrap.openWorkbook(adapted, "with-public");
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet pcs = wb.createSheet("PCS_DP_DETAIL");
            Row r = pcs.createRow(0);
            r.createCell(0).setCellFormula("1/0"); // 故意坏公式；不应拖垮相关表求值
            wb.write(bos);
            ModelProdSalesIntegrateResult result;
            try {
                ModelProdSalesLayout.setPeriodAnchor(ANCHOR);
                result = new ModelProdSalesIntegrateEngine().integrate(bos.toByteArray(), false, YEARS, false);
            } finally {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
            try (Workbook out = open(result.getWorkbookBytes(), "data-public")) {
                Sheet plant = out.getSheet("1000");
                assertNotNull(plant);
                Cell dp = cellAt(plant, ModelProdSalesLayout.ITEM_DP_PLAN, c.expectLand);
                assertNotNull(dp);
                assertTrue(dp.getCellType() != CellType.FORMULA);
                assertEquals(c.expectQty, dp.getNumericCellValue(), 0.51);
            }
        }
    }

    // ---------- generate helpers ----------

    private static byte[] generate(DpCase c, boolean formulaMode) throws Exception {
        return integrate(buildBundle(c, null), formulaMode);
    }

    private static byte[] integrate(byte[] bundle, boolean formulaMode) throws Exception {
        byte[] adapted = ModelProdSalesBundleSourceAdapter.adapt(bundle, YEARS);
        try {
            ModelProdSalesLayout.setPeriodAnchor(ANCHOR);
            return new ModelProdSalesIntegrateEngine()
                    .integrate(adapted, formulaMode, YEARS, false)
                    .getWorkbookBytes();
        } finally {
            ModelProdSalesLayout.clearPeriodAnchor();
        }
    }

    private interface WeekFill {
        void fill(WeekBag vals) throws Exception;
    }

    private static final class WeekBag {
        final Sheet sheet;
        final int dataStart;
        final int firstDyn;
        final Row header;

        WeekBag(Sheet sheet, int dataStart, int firstDyn, Row header) {
            this.sheet = sheet;
            this.dataStart = dataStart;
            this.firstDyn = firstDyn;
            this.header = header;
        }

        int col(String weekLabel) {
            for (int c = firstDyn; c < header.getLastCellNum(); c++) {
                Cell cell = header.getCell(c);
                if (cell != null && weekLabel.equals(cell.getStringCellValue())) {
                    return c;
                }
            }
            throw new AssertionError("找不到周列 " + weekLabel);
        }
    }


    private static int ratioOff(String plantId, boolean optics) {
        String biz = optics
                ? ModelProdSalesConstants.opticsPlantRatioBiz(plantId)
                : ModelProdSalesConstants.modulePlantRatioBiz(plantId);
        int off = ModelProdSalesConstants.dateTemplateBizOffset(biz);
        if (off < 0) {
            throw new IllegalStateException("缺比例行 " + biz);
        }
        return off;
    }

    private static void setRatio(Sheet sheet, int dataStart, int col, String plantId, boolean optics, double val) {
        sheet.getRow(dataStart + ratioOff(plantId, optics)).createCell(col).setCellValue(val);
    }

    private static void put(WeekBag w, String week,
                            double sales, double bottleneck,
                            double oYield, double mYield,
                            double oCycle, double mCycle,
                            Double o1000, Double m1000, Double o5000, Double m5000) {
        int c = w.col(week);
        w.sheet.getRow(w.dataStart).createCell(c).setCellValue(sales);
        w.sheet.getRow(w.dataStart + 1).createCell(c).setCellValue(bottleneck);
        w.sheet.getRow(w.dataStart + 2).createCell(c).setCellValue(oYield);
        w.sheet.getRow(w.dataStart + 3).createCell(c).setCellValue(mYield);
        w.sheet.getRow(w.dataStart + 4).createCell(c).setCellValue(oCycle);
        w.sheet.getRow(w.dataStart + 5).createCell(c).setCellValue(mCycle);
        if (o1000 != null) {
            setRatio(w.sheet, w.dataStart, c, "1000", true, o1000);
        }
        if (o5000 != null) {
            setRatio(w.sheet, w.dataStart, c, "5000", true, o5000);
        }
        if (m1000 != null) {
            setRatio(w.sheet, w.dataStart, c, "1000", false, m1000);
        }
        if (m5000 != null) {
            setRatio(w.sheet, w.dataStart, c, "5000", false, m5000);
        }
    }

    private static byte[] buildBundle(DpCase c, WeekFill extra) throws Exception {
        String[] cats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES;
        List<String[]> rows = new ArrayList<String[]>();
        for (String cat : cats) {
            String[] row = new String[ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length];
            row[2] = c.plantDp;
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
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(styled, "scenario");
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row header = sheet.getRow(headerRow0);
            int firstDyn = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
            int dataStart = headerRow0 + 1;
            WeekBag ctx = new WeekBag(sheet, dataStart, firstDyn, header);

            // 销售预测业务分类填写目标厂别（生成校验要求）
            String salesPlant = c.writePlant != null && !c.writePlant.isEmpty() ? c.writePlant : "1000";
            sheet.getRow(dataStart).getCell(ModelProdSalesHeaderCatalog.fillBizCategoryColIndex())
                    .setCellValue("销售预测（" + salesPlant + "）");

            // 在 Jul–Oct 周窗铺满良率/周期/比例，再写销售周销量
            for (int m = 7; m <= 10; m++) {
                for (int wi = 0; wi < 4; wi++) {
                    String lab = ModelProdSalesLayout.weekHeaderText(2026, m, wi);
                    int col;
                    try {
                        col = ctx.col(lab);
                    } catch (AssertionError ignored) {
                        continue;
                    }
                    sheet.getRow(dataStart + 2).createCell(col).setCellValue(c.opticsYield);
                    sheet.getRow(dataStart + 3).createCell(col).setCellValue(c.moduleYield);
                    sheet.getRow(dataStart + 4).createCell(col).setCellValue(c.opticsCycle);
                    sheet.getRow(dataStart + 5).createCell(col).setCellValue(c.moduleCycle);
                    if (c.o1000 != null) {
                        setRatio(sheet, dataStart, col, "1000", true, c.o1000);
                    }
                    if (c.o5000 != null) {
                        setRatio(sheet, dataStart, col, "5000", true, c.o5000);
                    }
                    if (c.m1000 != null) {
                        setRatio(sheet, dataStart, col, "1000", false, c.m1000);
                    }
                    if (c.m5000 != null) {
                        setRatio(sheet, dataStart, col, "5000", false, c.m5000);
                    }
                    if (c.crossPlant && c.o5000 == null && c.m5000 == null) {
                        // 占位第二厂，触发多厂判定
                        setRatio(sheet, dataStart, col, "2000", true, 0.01);
                    }
                }
            }
            if (c.salesQty > 0) {
                int sc = ctx.col(c.salesWeek);
                sheet.getRow(dataStart).createCell(sc).setCellValue(c.salesQty);
                // 瓶颈默认与销售同周同量，便于 S9
                sheet.getRow(dataStart + 1).createCell(sc).setCellValue(c.salesQty);
            }
            if (extra != null) {
                extra.fill(ctx);
            }
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static byte[] buildS10Bundle() throws Exception {
        DpCase base = DpCase.of("S10", "26/9/8", 0, 4, 1, 0.9, 0.8,
                1.0, null, null, null, "5000-TL", true,
                "1000", "26/8/1", 1528);
        return buildBundle(base, w -> {
            // Optics1000=100% 全窗；Module1000 至 9/8；Module5000 自 9/15
            for (int m = 7; m <= 10; m++) {
                for (int wi = 0; wi < 4; wi++) {
                    String lab = ModelProdSalesLayout.weekHeaderText(2026, m, wi);
                    int col;
                    try {
                        col = w.col(lab);
                    } catch (AssertionError ignored) {
                        continue;
                    }
                    w.sheet.getRow(w.dataStart + 2).createCell(col).setCellValue(0.9);
                    w.sheet.getRow(w.dataStart + 3).createCell(col).setCellValue(0.8);
                    w.sheet.getRow(w.dataStart + 4).createCell(col).setCellValue(4);
                    w.sheet.getRow(w.dataStart + 5).createCell(col).setCellValue(1);
                    setRatio(w.sheet, w.dataStart, col, "1000", true, 1.0);
                    if (weekOnOrBefore(lab, "26/9/8")) {
                        setRatio(w.sheet, w.dataStart, col, "1000", false, 1.0);
                    }
                    if (weekOnOrAfter(lab, "26/9/15")) {
                        setRatio(w.sheet, w.dataStart, col, "5000", false, 1.0);
                    }
                }
            }
            w.sheet.getRow(w.dataStart).createCell(w.col("26/9/8")).setCellValue(1100);
            w.sheet.getRow(w.dataStart).createCell(w.col("26/10/22")).setCellValue(3200);
        });
    }

    private static boolean weekOnOrBefore(String lab, String bound) {
        return compareWeek(lab, bound) <= 0;
    }

    private static boolean weekOnOrAfter(String lab, String bound) {
        return compareWeek(lab, bound) >= 0;
    }

    private static int compareWeek(String a, String b) {
        // yy/M/d
        String[] pa = a.split("/");
        String[] pb = b.split("/");
        int ya = 2000 + Integer.parseInt(pa[0]);
        int yb = 2000 + Integer.parseInt(pb[0]);
        if (ya != yb) {
            return Integer.compare(ya, yb);
        }
        int ma = Integer.parseInt(pa[1]);
        int mb = Integer.parseInt(pb[1]);
        if (ma != mb) {
            return Integer.compare(ma, mb);
        }
        return Integer.compare(Integer.parseInt(pa[2]), Integer.parseInt(pb[2]));
    }

    // ---------- cell helpers ----------

    private static Workbook open(byte[] bytes, String label) throws Exception {
        return ModelProdSalesPoiBootstrap.openWorkbook(bytes, label);
    }

    private static double numericAt(Sheet sheet, int itemIndex, String weekLabel, boolean evaluate)
            throws Exception {
        int row0 = ModelProdSalesLayout.rowDataStart() - 1 + itemIndex;
        return numericAtRow(sheet, row0, weekLabel, evaluate);
    }

    private static double numericAtRow(Sheet sheet, int row0, String weekLabel, boolean evaluate)
            throws Exception {
        Cell cell = cellAtRow(sheet, row0, weekLabel);
        assertNotNull(cell, "缺格 row=" + row0 + " week=" + weekLabel);
        if (evaluate && cell.getCellType() == CellType.FORMULA) {
            FormulaEvaluator ev = sheet.getWorkbook().getCreationHelper().createFormulaEvaluator();
            org.apache.poi.ss.usermodel.CellValue cv = ev.evaluate(cell);
            assertNotNull(cv);
            if (cv.getCellType() == CellType.NUMERIC) {
                return cv.getNumberValue();
            }
            return 0;
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return cell.getNumericCellValue();
        }
        if (cell.getCellType() == CellType.FORMULA) {
            try {
                return cell.getNumericCellValue();
            } catch (Exception ignored) {
                return 0;
            }
        }
        return 0;
    }

    private static Cell cellAt(Sheet sheet, int itemIndex, String weekLabel) {
        int row0 = ModelProdSalesLayout.rowDataStart() - 1 + itemIndex;
        return cellAtRow(sheet, row0, weekLabel);
    }

    private static Cell cellAtRow(Sheet sheet, int row0, String weekLabel) {
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(YEARS);
        ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(cols);
        int idx = -1;
        for (int i = 0; i < axis.size(); i++) {
            if (weekLabel.equals(axis.weekLabelAt(i))) {
                idx = i;
                break;
            }
        }
        assertTrue(idx >= 0, "周轴无 " + weekLabel);
        int col = axis.colAt(idx);
        Row row = sheet.getRow(row0);
        return row == null ? null : row.getCell(col);
    }

    private static void assertNoFormulaInItemRow(Sheet sheet, int itemIndex) {
        int row0 = ModelProdSalesLayout.rowDataStart() - 1 + itemIndex;
        Row row = sheet.getRow(row0);
        if (row == null) {
            return;
        }
        for (int c = 0; c < row.getLastCellNum(); c++) {
            Cell cell = row.getCell(c);
            if (cell != null) {
                assertTrue(cell.getCellType() != CellType.FORMULA,
                        sheet.getSheetName() + " R" + (row0 + 1) + "C" + (c + 1));
            }
        }
    }

    private static void assertNoFormulaInDataArea(Sheet sheet) {
        for (int r = ModelProdSalesLayout.rowDataStart() - 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = 0; c < row.getLastCellNum(); c++) {
                Cell cell = row.getCell(c);
                if (cell != null) {
                    assertTrue(cell.getCellType() != CellType.FORMULA,
                            sheet.getSheetName() + " R" + (r + 1) + "C" + (c + 1));
                }
            }
        }
    }

    // ---------- case model ----------

    static final class DpCase {
        final String id;
        final String salesWeek;
        final double salesQty;
        final double opticsCycle;
        final double moduleCycle;
        final double opticsYield;
        final double moduleYield;
        final Double o1000;
        final Double m1000;
        final Double o5000;
        final Double m5000;
        final String plantDp;
        final boolean crossPlant;
        final String writePlant;
        final String expectLand;
        final double expectQty;
        final boolean checkBottleneckSameWeek;

        private DpCase(String id, String salesWeek, double salesQty,
                       double opticsCycle, double moduleCycle,
                       double opticsYield, double moduleYield,
                       Double o1000, Double m1000, Double o5000, Double m5000,
                       String plantDp, boolean crossPlant, String writePlant,
                       String expectLand, double expectQty, boolean checkBottleneckSameWeek) {
            this.id = id;
            this.salesWeek = salesWeek;
            this.salesQty = salesQty;
            this.opticsCycle = opticsCycle;
            this.moduleCycle = moduleCycle;
            this.opticsYield = opticsYield;
            this.moduleYield = moduleYield;
            this.o1000 = o1000;
            this.m1000 = m1000;
            this.o5000 = o5000;
            this.m5000 = m5000;
            this.plantDp = plantDp;
            this.crossPlant = crossPlant;
            this.writePlant = writePlant;
            this.expectLand = expectLand;
            this.expectQty = expectQty;
            this.checkBottleneckSameWeek = checkBottleneckSameWeek;
        }

        static DpCase of(String id, String salesWeek, double salesQty,
                         double opticsCycle, double moduleCycle,
                         double opticsYield, double moduleYield,
                         Double o1000, Double m1000, Double o5000, Double m5000,
                         String plantDp, boolean crossPlant, String writePlant,
                         String expectLand, double expectQty) {
            return new DpCase(id, salesWeek, salesQty, opticsCycle, moduleCycle,
                    opticsYield, moduleYield, o1000, m1000, o5000, m5000,
                    plantDp, crossPlant, writePlant, expectLand, expectQty, false);
        }

        DpCase withBottleneckCheck(boolean v) {
            return new DpCase(id, salesWeek, salesQty, opticsCycle, moduleCycle,
                    opticsYield, moduleYield, o1000, m1000, o5000, m5000,
                    plantDp, crossPlant, writePlant, expectLand, expectQty, v);
        }

        DpCase withSalesQty(double qty) {
            return new DpCase(id, salesWeek, qty, opticsCycle, moduleCycle,
                    opticsYield, moduleYield, o1000, m1000, o5000, m5000,
                    plantDp, crossPlant, writePlant, expectLand, expectQty, checkBottleneckSameWeek);
        }

        DpCase withExpectQty(double qty) {
            return new DpCase(id, salesWeek, salesQty, opticsCycle, moduleCycle,
                    opticsYield, moduleYield, o1000, m1000, o5000, m5000,
                    plantDp, crossPlant, writePlant, expectLand, qty, checkBottleneckSameWeek);
        }

        /** 厂别销售预测 = 业务分类括号匹配本厂时整额落位，否则 0 */
        double expectedPlantSales() {
            String salesPlant = writePlant != null && !writePlant.isEmpty() ? writePlant : "1000";
            if (writePlant == null || !writePlant.equals(salesPlant)) {
                return 0.0;
            }
            return salesQty;
        }

        @Override
        public String toString() {
            return id;
        }
    }
}
