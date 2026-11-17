package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 图1实表：周期 1+1、模良率 80%、多厂比例 → 测试 B/C 跨份额与落周。
 * 销售预测厂由各测例显式传入（与正式链路 parseExclusiveSalesForecastPlant 一致），禁止写死某一厂别号当业务常量。
 */
class ModelProdSalesDpTestBcFigure1Test {

    private static final List<Integer> YEARS = Arrays.asList(2027);

    private static final String W_FEB1 = ModelProdSalesLayout.weekHeaderText(2027, 2, 0);  // 27/2/1
    private static final String W_CROSS = ModelProdSalesLayout.weekHeaderText(2027, 2, 1); // 27/2/8
    private static final String W_NORMAL = ModelProdSalesLayout.weekHeaderText(2027, 2, 2); // 27/2/15
    private static final String W_FEB22 = ModelProdSalesLayout.weekHeaderText(2027, 2, 3); // 27/2/22
    private static final String SALES = ModelProdSalesLayout.weekHeaderText(2027, 3, 0);   // 27/3/1

    private static final String[] WEEK_LABELS = {W_FEB1, W_CROSS, W_NORMAL, W_FEB22, SALES};

    @AfterEach
    void tearDown() {
        ModelProdSalesBundleSheetIndex.clearDpMultiPlantProducts();
        ModelProdSalesLayout.clearPeriodAnchor();
    }

    @Test
    void figure1_crossShare_staticRules() {
        // 图1-乙：光 30/40/30，模 100/0/0
        assertEquals(0.0, ModelProdSalesBundleSheetIndex.dpPlanCrossShareFraction(0.30, 1.0), 1e-9);
        assertEquals(0.40, ModelProdSalesBundleSheetIndex.dpPlanCrossShareFraction(0.40, null), 1e-9);
        assertEquals(0.30, ModelProdSalesBundleSheetIndex.dpPlanCrossShareFraction(0.30, null), 1e-9);
        // 图1-丙：光 40/60，模 60/40
        assertEquals(0.0, ModelProdSalesBundleSheetIndex.dpPlanCrossShareFraction(0.40, 0.60), 1e-9);
        assertEquals(0.20, ModelProdSalesBundleSheetIndex.dpPlanCrossShareFraction(0.60, 0.40), 1e-9);
        // 图1-甲
        assertEquals(0.0, ModelProdSalesBundleSheetIndex.dpPlanCrossShareFraction(1.0, 1.0), 1e-9);
    }

    @Test
    void figure1_scenarioYi_threePlant_resolveBC() throws Exception {
        ModelProdSalesLayout.setPeriodAnchor(YearMonth.of(2027, 2));
        // 光 30/40/30；模 1000=100%
        double[] o1000 = {0.30, 0.30, 0.30, 0.30, 0.30};
        double[] o2000 = {0.40, 0.40, 0.40, 0.40, 0.40};
        double[] o5000 = {0.30, 0.30, 0.30, 0.30, 0.30};
        double[] m1000 = {1.0, 1.0, 1.0, 1.0, 1.0};
        Double[] m2000 = {null, null, null, null, null};
        Double[] m5000 = {null, null, null, null, null};

        String salesPlant = "2000"; // 本场景夹具：图1上块销售预测厂
        try (XSSFWorkbook wb = buildFigure1Workbook(salesPlant, o1000, o2000, o5000, m1000, m2000, m5000)) {
            Sheet sheet = wb.getSheetAt(0);
            ModelProdSalesBundleSheetIndex idx = ModelProdSalesBundleSheetIndex.build(sheet, YEARS);
            List<ModelProdSalesRecord> plants = plantRecords(salesPlant, true, "1000", "2000", "5000");
            ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(plants);

            ModelProdSalesBundleWeekNumericFacts nums =
                    ModelProdSalesBundleWeekNumericFacts.of(idx, sheet);
            assertEquals(0.40, ModelProdSalesBundleSheetIndex.dpPlanCrossShareFraction(
                    nums.ratioIfPresent(plants.get(1), "Optics 投产厂别 (2000)", W_CROSS),
                    nums.ratioIfPresent(plants.get(1), "Module 投产厂别 (2000)", W_CROSS)), 1e-9);
            assertEquals(0.30, ModelProdSalesBundleSheetIndex.dpPlanCrossShareFraction(
                    nums.ratioIfPresent(plants.get(2), "Optics 投产厂别 (5000)", W_CROSS),
                    nums.ratioIfPresent(plants.get(2), "Module 投产厂别 (5000)", W_CROSS)), 1e-9);
            assertEquals(0.0, ModelProdSalesBundleSheetIndex.dpPlanCrossShareFraction(
                    nums.ratioIfPresent(plants.get(0), "Optics 投产厂别 (1000)", W_CROSS),
                    nums.ratioIfPresent(plants.get(0), "Module 投产厂别 (1000)", W_CROSS)), 1e-9);
            assertTrue(plants.get(1).salesPlantMatchesRatio());
            assertTrue(!plants.get(0).salesPlantMatchesRatio());
            assertTrue(!plants.get(2).salesPlantMatchesRatio());

            assertEquals(2, idx.dpPlanBaseLeadWeeksForLabel(sheet, plants.get(0), SALES));

            ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(ModelProdSalesLayout.columnMap(YEARS));
            int salesIdx = indexOf(axis, SALES);
            int crossIdx = indexOf(axis, W_CROSS);
            int normalIdx = indexOf(axis, W_NORMAL);
            assertTrue(salesIdx >= 0 && crossIdx >= 0 && normalIdx >= 0);
            assertEquals(salesIdx, crossIdx + 3);
            assertEquals(salesIdx, normalIdx + 2);

            // B：2000/5000 在 W_cross 有跨；三厂皆接 W_normal
            assertContains(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(1), axis, crossIdx, false), salesIdx);
            assertContains(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(2), axis, crossIdx, false), salesIdx);
            assertEmpty(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(0), axis, crossIdx, false));

            for (ModelProdSalesRecord p : plants) {
                assertContains(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                        sheet, p, axis, normalIdx, false), salesIdx);
            }

            // C：跨段同 B（2000/5000）；非跨仅销售预测厂 2000
            assertContains(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(1), axis, normalIdx, true), salesIdx);
            assertEmpty(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(0), axis, normalIdx, true));
            assertEmpty(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(2), axis, normalIdx, true));
            assertContains(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(1), axis, crossIdx, true), salesIdx);
            assertContains(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(2), axis, crossIdx, true), salesIdx);

            assertEquals(625, roundDp(1000, 0.80, 0.80, 0.40));
            assertEquals(469, roundDp(1000, 0.80, 0.80, 0.30));
            assertEquals(125, roundDp(300, 0.90, 0.80, 0.30));
            assertEquals(167, roundDp(300, 0.90, 0.80, 0.40));
            assertEquals(417, roundDp(300, 0.90, 0.80, 1.0));
        }
    }

    @Test
    void figure1_scenarioBing_twoPlant_resolveBC() throws Exception {
        ModelProdSalesLayout.setPeriodAnchor(YearMonth.of(2027, 2));
        double[] o1000 = {0.40, 0.40, 0.40, 0.40, 0.40};
        double[] o2000 = {0.60, 0.60, 0.60, 0.60, 0.60};
        Double[] o5000 = {null, null, null, null, null};
        double[] m1000 = {0.60, 0.60, 0.60, 0.60, 0.60};
        double[] m2000 = {0.40, 0.40, 0.40, 0.40, 0.40};
        Double[] m5000 = {null, null, null, null, null};

        String salesPlant = "2000"; // 本场景夹具
        try (XSSFWorkbook wb = buildFigure1Workbook(salesPlant, o1000, o2000, o5000, m1000, m2000, m5000)) {
            Sheet sheet = wb.getSheetAt(0);
            ModelProdSalesBundleSheetIndex idx = ModelProdSalesBundleSheetIndex.build(sheet, YEARS);
            List<ModelProdSalesRecord> plants = plantRecords(salesPlant, true, "1000", "2000");
            ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(plants);

            ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(ModelProdSalesLayout.columnMap(YEARS));
            int salesIdx = indexOf(axis, SALES);
            int crossIdx = indexOf(axis, W_CROSS);
            int normalIdx = indexOf(axis, W_NORMAL);

            // 仅 2000 有跨份额 20%
            assertContains(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(1), axis, crossIdx, false), salesIdx);
            assertEmpty(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(0), axis, crossIdx, false));

            // B：两厂都接剩余；C：跨段同 B，非跨仅销售厂 2000
            assertContains(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(0), axis, normalIdx, false), salesIdx);
            assertContains(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(1), axis, normalIdx, false), salesIdx);
            assertEmpty(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(0), axis, normalIdx, true));
            assertContains(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(1), axis, normalIdx, true), salesIdx);
            assertContains(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(1), axis, crossIdx, true), salesIdx);

            assertEquals(313, roundDp(1000, 0.80, 0.80, 0.20));
            assertEquals(444, roundDp(800, 0.90, 0.80, 0.40));
            assertEquals(667, roundDp(800, 0.90, 0.80, 0.60));
            assertEquals(1111, roundDp(800, 0.90, 0.80, 1.0));
        }
    }

    /**
     * 用户图：销售预测(2000)=1000@26/11/22；光 1000/5000 各 50%；模 2000=100%；周期 1+1。
     * C/B 跨段：1000、5000 各 50% 落 26/11/1（893）；Σ跨=100% → 2000 无剩余。
     */
    @Test
    void figure1_nov_sales2000_c_crossToOpticsPlants() throws Exception {
        ModelProdSalesLayout.setPeriodAnchor(YearMonth.of(2026, 11));
        String wCross = ModelProdSalesLayout.weekHeaderText(2026, 11, 0);   // 26/11/1
        String wNormal = ModelProdSalesLayout.weekHeaderText(2026, 11, 1);  // 26/11/8
        String w15 = ModelProdSalesLayout.weekHeaderText(2026, 11, 2);
        String sales = ModelProdSalesLayout.weekHeaderText(2026, 11, 3);    // 26/11/22
        String[] weeks = {wCross, wNormal, w15, sales};

        double[] o1000 = {0.50, 0.50, 0.50, 0.50};
        Double[] o2000 = {null, null, null, null};
        double[] o5000 = {0.50, 0.50, 0.50, 0.50};
        Double[] m1000 = {null, null, null, null};
        double[] m2000 = {1.0, 1.0, 1.0, 1.0};
        Double[] m5000 = {null, null, null, null};

        List<Integer> years = Arrays.asList(2026);
        String salesPlant = "2000";
        try (XSSFWorkbook wb = buildCustomWeeksWorkbook(salesPlant, weeks, o1000, o2000, o5000, m1000, m2000, m5000,
                new double[]{0.70, 0.80, 0.90, 0.94}, 1000, 3)) {
            Sheet sheet = wb.getSheetAt(0);
            ModelProdSalesBundleSheetIndex idx = ModelProdSalesBundleSheetIndex.build(sheet, years);
            List<ModelProdSalesRecord> plants = plantRecords(salesPlant, true, "1000", "2000", "5000");
            ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(plants);

            ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(ModelProdSalesLayout.columnMap(years));
            int salesIdx = indexOf(axis, sales);
            int crossIdx = indexOf(axis, wCross);
            int normalIdx = indexOf(axis, wNormal);

            // C/B：1000、5000 跨到 26/11/1；2000 无跨份额
            assertContains(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(0), axis, crossIdx, true), salesIdx);
            assertContains(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(2), axis, crossIdx, true), salesIdx);
            assertEmpty(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(1), axis, crossIdx, true));
            // C：Σ跨=100%，剩余为 0，但销售厂仍挂 W_normal 源（数量式为 0）
            assertContains(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(1), axis, normalIdx, true), salesIdx);
            assertEmpty(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(0), axis, normalIdx, true));
            assertEmpty(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(2), axis, normalIdx, true));

            assertEquals(893, roundDp(1000, 0.70, 0.80, 0.50));
        }
    }

    @Test
    void figure1_scenarioJia_singlePlant_noCross() throws Exception {
        ModelProdSalesLayout.setPeriodAnchor(YearMonth.of(2027, 2));
        double[] o1000 = {1.0, 1.0, 1.0, 1.0, 1.0};
        Double[] empty = {null, null, null, null, null};
        double[] m1000 = {1.0, 1.0, 1.0, 1.0, 1.0};

        String salesPlant = "2000"; // 本场景夹具
        try (XSSFWorkbook wb = buildFigure1Workbook(salesPlant, o1000, empty, empty, m1000, empty, empty)) {
            Sheet sheet = wb.getSheetAt(0);
            ModelProdSalesBundleSheetIndex idx = ModelProdSalesBundleSheetIndex.build(sheet, YEARS);
            // 单厂不跨：crossPlant=false，且仅一厂
            List<ModelProdSalesRecord> plants = plantRecords(salesPlant, false, "1000");
            ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(plants);

            ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(ModelProdSalesLayout.columnMap(YEARS));
            int salesIdx = indexOf(axis, SALES);
            int crossIdx = indexOf(axis, W_CROSS);
            int normalIdx = indexOf(axis, W_NORMAL);

            assertEquals(0.0, ModelProdSalesBundleSheetIndex.dpPlanCrossShareFraction(1.0, 1.0), 1e-9);
            assertEmpty(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(0), axis, crossIdx, false));
            assertContains(idx.resolveAllDpPlanSourceWeekIndicesTestBC(
                    sheet, plants.get(0), axis, normalIdx, false), salesIdx);
            assertEquals(1389, roundDp(1000, 0.90, 0.80, 1.0));
        }
    }

    @Test
    void weekLandingWriter_confirmedSlices_onCycleOnePlusOne() throws Exception {
        ModelProdSalesLayout.setPeriodAnchor(YearMonth.of(2027, 2));
        double[] oy = {0.70, 0.80, 0.90, 0.94, 0.70};
        double[] p30 = {0.30, 0.30, 0.30, 0.30, 0.30};
        double[] p40 = {0.40, 0.40, 0.40, 0.40, 0.40};
        double[] p50 = {0.50, 0.50, 0.50, 0.50, 0.50};
        double[] p60 = {0.60, 0.60, 0.60, 0.60, 0.60};
        double[] all1 = {1, 1, 1, 1, 1};

        // 例4：光 30/40/30，模只有 2000=100%。销售 27/3/1，周期 1+1 → 跨 27/2/8，不跨 27/2/15
        try (XSSFWorkbook wb = buildCustomWeeksWorkbook(
                "5000", WEEK_LABELS, p30, p40, p30, null, all1, null, oy, 1000, 4)) {
            Map<String, Double> v = landFebruary(wb, "5000");
            assertEquals(3, v.size(), v.toString());
            assertEquals(469, v.get("1000@1"), 0.01);
            assertEquals(556, v.get("2000@2"), 0.01);
            assertEquals(469, v.get("5000@1"), 0.01);
            assertTrue(formulaAt(wb, "1000", 1).contains("MAX"));
            assertTrue(formulaAt(wb, "2000", 2).contains("MIN"));
        }

        // 图1-乙：模集中在 1000
        try (XSSFWorkbook wb = buildCustomWeeksWorkbook(
                "2000", WEEK_LABELS, p30, p40, p30, all1, null, null, oy, 1000, 4)) {
            Map<String, Double> v = landFebruary(wb, "2000");
            assertEquals(3, v.size(), v.toString());
            assertEquals(625, v.get("2000@1"), 0.01);
            assertEquals(469, v.get("5000@1"), 0.01);
            assertEquals(417, v.get("1000@2"), 0.01);
        }

        // 例5：1000 光40模60 只不跨；2000 光60模40 拆成跨 20% + 不跨 40%
        try (XSSFWorkbook wb = buildCustomWeeksWorkbook(
                "1000", WEEK_LABELS, p40, p60, null, p60, p40, null, oy, 1000, 4)) {
            Map<String, Double> v = landFebruary(wb, "1000");
            assertEquals(3, v.size(), v.toString());
            assertEquals(556, v.get("1000@2"), 0.01);
            assertEquals(313, v.get("2000@1"), 0.01);
            assertEquals(556, v.get("2000@2"), 0.01);
        }

        // 例6：跨厂周仍 40/60 与 60/40；不跨周光%改成 30/70，模%不变
        double[] o1000 = {0.40, 0.40, 0.30, 0.30, 0.30};
        double[] o2000 = {0.60, 0.60, 0.70, 0.70, 0.70};
        try (XSSFWorkbook wb = buildCustomWeeksWorkbook(
                "1000", WEEK_LABELS, o1000, o2000, null, p60, p40, null, oy, 1000, 4)) {
            Map<String, Double> v = landFebruary(wb, "1000");
            assertEquals(3, v.size(), v.toString());
            assertEquals(417, v.get("1000@2"), 0.01);
            assertEquals(313, v.get("2000@1"), 0.01);
            assertEquals(556, v.get("2000@2"), 0.01);
        }

        // 例3甲：模整行没有，销售预测（1000），光 1000=100% → 不跨 100%
        try (XSSFWorkbook wb = buildCustomWeeksWorkbook(
                "1000", WEEK_LABELS, all1, null, null, null, null, null, oy, 1000, 4)) {
            Map<String, Double> v = landFebruary(wb, "1000");
            assertEquals(1, v.size(), v.toString());
            assertEquals(1389, v.get("1000@2"), 0.01);
        }

        // 例3乙：模整行没有，销售预测（2000），光只有 1000 → 1000 整笔跨
        try (XSSFWorkbook wb = buildCustomWeeksWorkbook(
                "2000", WEEK_LABELS, all1, null, null, null, null, null, oy, 1000, 4)) {
            Map<String, Double> v = landFebruary(wb, "2000");
            assertEquals(1, v.size(), v.toString());
            assertEquals(1563, v.get("1000@1"), 0.01);
        }

        // 模没有，光 1000=50%、5000=50%，销售厂 5000
        try (XSSFWorkbook wb = buildCustomWeeksWorkbook(
                "5000", WEEK_LABELS, p50, null, p50, null, null, null, oy, 1000, 4)) {
            Map<String, Double> v = landFebruary(wb, "5000");
            assertEquals(2, v.size(), v.toString());
            assertEquals(781, v.get("1000@1"), 0.01);
            assertEquals(694, v.get("5000@2"), 0.01);
        }

        // 例10：没有光比例
        try (XSSFWorkbook wb = buildCustomWeeksWorkbook(
                "1000", WEEK_LABELS, null, null, null, p60, p40, null, oy, 1000, 4)) {
            Map<String, Double> v = landFebruary(wb, "1000");
            assertEquals(0, v.size(), v.toString());
        }
    }

    @Test
    void salesWeek_9_1_cycleOnePlusOne_landsAugust_notJuly() {
        ModelProdSalesLayout.setPeriodAnchor(YearMonth.of(2026, 7));
        ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(
                ModelProdSalesLayout.columnMap(Arrays.asList(Integer.valueOf(2026))));
        int sales = indexOf(axis, ModelProdSalesLayout.weekHeaderText(2026, 9, 0));
        int[] back = ModelProdSalesDpWeekLandingWriter.landingBackWeeks(2);
        assertEquals("26/8/8", axis.weekLabelAt(sales - back[0]));
        assertEquals("26/8/15", axis.weekLabelAt(sales - back[1]));
    }

    // --- helpers ---

    /** 键：厂@2月周序（0=2/1，1=2/8，2=2/15，3=2/22）。只收录写出了数量缓存的格。 */
    private static Map<String, Double> landFebruary(XSSFWorkbook projectWb, String salesPlant) throws Exception {
        Sheet project = projectWb.getSheetAt(0);
        ModelProdSalesBundleSheetIndex idx = ModelProdSalesBundleSheetIndex.build(project, YEARS);
        List<ModelProdSalesRecord> plants = plantRecords(salesPlant, true, "1000", "2000", "5000");
        ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(plants);
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(YEARS);
        ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(cols);
        Map<String, Double> out = new HashMap<String, Double>();
        try (XSSFWorkbook outWb = new XSSFWorkbook()) {
            Sheet outSheet = outWb.createSheet("out");
            ModelProdSalesStyles styles = new ModelProdSalesStyles(outWb);
            for (ModelProdSalesRecord plant : plants) {
                ModelProdSalesExcelFormula.clearRemembered();
                ModelProdSalesDpWeekLandingWriter.writeMonthWeek(
                        outSheet, axis, 2, 1, 2027, 2,
                        cols.monthCol(0, 2),
                        cols.weekCol(0, 2, 0),
                        cols.weekCol(0, 2, 3),
                        styles, true, false,
                        plant, null, null, null, idx, project, null);
                Row row = outSheet.getRow(1);
                for (int w = 0; w < 4; w++) {
                    Cell cell = row.getCell(cols.weekCol(0, 2, w));
                    Double n = ModelProdSalesExcelFormula.rememberedNumeric(cell);
                    if (n != null) {
                        out.put(plant.getRatio() + "@" + w, n);
                    }
                }
            }
        }
        return out;
    }

    private static String formulaAt(XSSFWorkbook projectWb, String plantId, int febWeek) throws Exception {
        Sheet project = projectWb.getSheetAt(0);
        ModelProdSalesBundleSheetIndex idx = ModelProdSalesBundleSheetIndex.build(project, YEARS);
        List<ModelProdSalesRecord> plants = plantRecords("5000", true, "1000", "2000", "5000");
        ModelProdSalesBundleSheetIndex.installDpMultiPlantProducts(plants);
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(YEARS);
        ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(cols);
        ModelProdSalesRecord plant = null;
        for (ModelProdSalesRecord p : plants) {
            if (plantId.equals(p.getRatio())) {
                plant = p;
            }
        }
        try (XSSFWorkbook outWb = new XSSFWorkbook()) {
            Sheet outSheet = outWb.createSheet("out");
            ModelProdSalesStyles styles = new ModelProdSalesStyles(outWb);
            ModelProdSalesExcelFormula.clearRemembered();
            ModelProdSalesDpWeekLandingWriter.writeMonthWeek(
                    outSheet, axis, 2, 1, 2027, 2,
                    cols.monthCol(0, 2),
                    cols.weekCol(0, 2, 0),
                    cols.weekCol(0, 2, 3),
                    styles, true, false,
                    plant, null, null, null, idx, project, null);
            return outSheet.getRow(1).getCell(cols.weekCol(0, 2, febWeek)).getCellFormula();
        }
    }

    private static int roundDp(double salesBase, double oy, double my, double share) {
        return (int) Math.round(salesBase / (oy * my) * share);
    }

    private static int indexOf(ModelProdSalesWeekAxis axis, String label) {
        for (int i = 0; i < axis.size(); i++) {
            if (label.equals(axis.weekLabelAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private static void assertContains(int[] arr, int expected) {
        for (int v : arr) {
            if (v == expected) {
                return;
            }
        }
        throw new AssertionError("expected " + expected + " in " + Arrays.toString(arr));
    }

    private static void assertEmpty(int[] arr) {
        assertEquals(0, arr.length, Arrays.toString(arr));
    }

    /**
     * 与正式 BundleDrivenSupport 一致：仅「比例厂别 == 销售预测厂」的那套带 salesPlantId，其余为 null。
     */
    private static List<ModelProdSalesRecord> plantRecords(
            String salesPlantId, boolean cross, String... plantIds) {
        if (salesPlantId == null || salesPlantId.trim().isEmpty()) {
            throw new IllegalArgumentException("salesPlantId required");
        }
        Map<String, String> fixed = new HashMap<String, String>();
        fixed.put("量产PC", salesPlantId + "-SZ");
        fixed.put("客户", "客户A");
        fixed.put("机种-DP/MRP", "机种A");
        fixed.put("大机种", "机种A");
        fixed.put("项目号", "P001");
        fixed.put("配置", "配置A");
        fixed.put("PIC版本", "PIC");
        Integer suiteStart = Integer.valueOf(ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW);
        List<ModelProdSalesRecord> out = new ArrayList<ModelProdSalesRecord>();
        for (String p : plantIds) {
            String salesForPlant = p.equals(salesPlantId) ? salesPlantId : null;
            out.add(new ModelProdSalesRecord(
                    "机种A", "机种A", "客户A", "配置A",
                    p, suiteStart, null, null, cross, fixed, salesForPlant));
        }
        return out;
    }

    private static XSSFWorkbook buildCustomWeeksWorkbook(
            String salesPlantId,
            String[] weekLabels,
            Object o1000, Object o2000, Object o5000,
            Object m1000, Object m2000, Object m5000,
            double[] opticsYields, double salesQty, int salesWeekIndex) {
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sheet = createBareSheet(wb);
        int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int firstDyn = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
        Row hr = sheet.getRow(header);
        for (int i = 0; i < weekLabels.length; i++) {
            hr.createCell(firstDyn + i).setCellValue(weekLabels[i]);
        }
        int start = header + 1;
        writeBizBlock(sheet, start, salesPlantId);
        for (int w = 0; w < weekLabels.length; w++) {
            double oy = (opticsYields != null && w < opticsYields.length) ? opticsYields[w] : 0.80;
            sheet.getRow(start + 2).createCell(firstDyn + w).setCellValue(oy);
            sheet.getRow(start + 3).createCell(firstDyn + w).setCellValue(0.80);
            sheet.getRow(start + 4).createCell(firstDyn + w).setCellValue(1);
            sheet.getRow(start + 5).createCell(firstDyn + w).setCellValue(1);
            sheet.getRow(start).createCell(firstDyn + w);
        }
        sheet.getRow(start).getCell(firstDyn + salesWeekIndex).setCellValue(salesQty);
        writeRatioRow(sheet, ratioRow(start, "1000", true), firstDyn, o1000);
        writeRatioRow(sheet, ratioRow(start, "2000", true), firstDyn, o2000);
        writeRatioRow(sheet, ratioRow(start, "5000", true), firstDyn, o5000);
        writeRatioRow(sheet, ratioRow(start, "1000", false), firstDyn, m1000);
        writeRatioRow(sheet, ratioRow(start, "2000", false), firstDyn, m2000);
        writeRatioRow(sheet, ratioRow(start, "5000", false), firstDyn, m5000);
        return wb;
    }

    private static XSSFWorkbook buildFigure1Workbook(
            String salesPlantId,
            double[] o1000, Object o2000, Object o5000,
            double[] m1000, Object m2000, Object m5000) {
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sheet = createBareSheet(wb);
        int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int firstDyn = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
        Row hr = sheet.getRow(header);
        for (int i = 0; i < WEEK_LABELS.length; i++) {
            hr.createCell(firstDyn + i).setCellValue(WEEK_LABELS[i]);
        }
        int start = header + 1;
        writeBizBlock(sheet, start, salesPlantId);

        // 良率：70/80/90/94/70；模 80%；周期 1/1
        double[] oy = {0.70, 0.80, 0.90, 0.94, 0.70};
        for (int w = 0; w < WEEK_LABELS.length; w++) {
            sheet.getRow(start + 2).createCell(firstDyn + w).setCellValue(oy[w]);
            sheet.getRow(start + 3).createCell(firstDyn + w).setCellValue(0.80);
            sheet.getRow(start + 4).createCell(firstDyn + w).setCellValue(1);
            sheet.getRow(start + 5).createCell(firstDyn + w).setCellValue(1);
            sheet.getRow(start).createCell(firstDyn + w); // sales row present
        }
        sheet.getRow(start).getCell(firstDyn + 4).setCellValue(1000); // 27/3/1

        writeRatioRow(sheet, ratioRow(start, "1000", true), firstDyn, o1000);
        writeRatioRow(sheet, ratioRow(start, "2000", true), firstDyn, o2000);
        writeRatioRow(sheet, ratioRow(start, "5000", true), firstDyn, o5000);
        writeRatioRow(sheet, ratioRow(start, "1000", false), firstDyn, m1000);
        writeRatioRow(sheet, ratioRow(start, "2000", false), firstDyn, m2000);
        writeRatioRow(sheet, ratioRow(start, "5000", false), firstDyn, m5000);
        return wb;
    }

    /** 套内 Optics/Module 投产厂别行绝对行号（随扩厂自动移位） */
    private static int ratioRow(int suiteStart, String plantId, boolean optics) {
        String biz = optics
                ? ModelProdSalesConstants.opticsPlantRatioBiz(plantId)
                : ModelProdSalesConstants.modulePlantRatioBiz(plantId);
        int off = ModelProdSalesConstants.dateTemplateBizOffset(biz);
        if (off < 0) {
            throw new IllegalStateException("模板缺业务分类: " + biz);
        }
        return suiteStart + off;
    }

    private static void writeRatioRow(Sheet sheet, int row0, int firstDyn, Object vals) {
        if (vals == null) {
            return;
        }
        Row row = sheet.getRow(row0);
        if (vals instanceof double[]) {
            double[] d = (double[]) vals;
            for (int w = 0; w < d.length; w++) {
                row.createCell(firstDyn + w).setCellValue(d[w]);
            }
            return;
        }
        if (vals instanceof Double[]) {
            Double[] d = (Double[]) vals;
            for (int w = 0; w < d.length; w++) {
                if (d[w] != null) {
                    row.createCell(firstDyn + w).setCellValue(d[w].doubleValue());
                }
            }
        }
    }

    private static Sheet createBareSheet(XSSFWorkbook wb) {
        Sheet sheet = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
        int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        for (int r = 0; r <= header + ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length; r++) {
            sheet.createRow(r);
        }
        Row hr = sheet.getRow(header);
        String[] fixed = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS;
        for (int c = 0; c < fixed.length; c++) {
            hr.createCell(c).setCellValue(fixed[c]);
        }
        return sheet;
    }

    private static void writeBizBlock(Sheet sheet, int startRow0, String salesPlantId) {
        String[] cats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES;
        int bizCol = -1;
        String[] fixed = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS;
        for (int i = 0; i < fixed.length; i++) {
            if ("业务分类".equals(fixed[i])) {
                bizCol = i;
                break;
            }
        }
        assertTrue(bizCol >= 0);
        for (int i = 0; i < cats.length; i++) {
            Row row = sheet.getRow(startRow0 + i);
            if (row == null) {
                row = sheet.createRow(startRow0 + i);
            }
            row.createCell(2).setCellValue(salesPlantId + "-SZ");
            row.createCell(9).setCellValue("客户A");
            row.createCell(8).setCellValue("机种A");
            row.createCell(7).setCellValue("机种A");
            row.createCell(3).setCellValue("P001");
            row.createCell(10).setCellValue("配置A");
            row.createCell(17).setCellValue("PIC");
            if (i == 0) {
                row.createCell(bizCol).setCellValue("销售预测（" + salesPlantId + "）");
            } else {
                row.createCell(bizCol).setCellValue(cats[i]);
            }
        }
    }
}
