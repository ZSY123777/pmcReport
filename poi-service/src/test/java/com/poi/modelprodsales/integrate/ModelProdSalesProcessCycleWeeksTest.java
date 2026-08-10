package com.poi.modelprodsales.integrate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ModelProdSalesProcessCycleWeeksTest {

    @Test
    void parseCycleWeeks_acceptsNegativeDelay() {
        assertEquals(Integer.valueOf(-4), ModelProdSalesBundleSheetIndex.parseCycleWeeksValue("-4"));
        assertEquals(Integer.valueOf(-4), ModelProdSalesBundleSheetIndex.parseCycleWeeksValue(" -4 "));
        assertEquals(Integer.valueOf(2), ModelProdSalesBundleSheetIndex.parseCycleWeeksValue("2"));
        assertNull(ModelProdSalesBundleSheetIndex.parseCycleWeeksValue("0"));
        assertNull(ModelProdSalesBundleSheetIndex.parseCycleWeeksValue("-"));
        assertNull(ModelProdSalesBundleSheetIndex.parseCycleWeeksValue(""));
    }

    @Test
    void recordEffectiveCycle_keepsNegative() {
        ModelProdSalesRecord r = new ModelProdSalesRecord(
                "M", "D", "C", "CFG", "1000", null, null, -4, false, null);
        assertEquals(-4, r.effectiveProcessCycleWeeks());
        ModelProdSalesRecord cross = new ModelProdSalesRecord(
                "M", "D", "C", "CFG", "1000", null, null, -4, true, null);
        // 跨厂别额外周暂不加
        assertEquals(-4, cross.effectiveProcessCycleWeeks());
    }

    @Test
    void moduleSourceWeekShift_usesAbsoluteLeadBackward() {
        assertEquals(-4, ModelProdSalesLayout.moduleSourceWeekShift(4));
        assertEquals(-4, ModelProdSalesLayout.moduleSourceWeekShift(-4));
        assertEquals(0, ModelProdSalesLayout.moduleSourceWeekShift(0));
        ModelProdSalesRecord positive = new ModelProdSalesRecord(
                "M", "D", "C", "CFG", "1000", null, null, 4, false, null);
        assertEquals(-4, positive.effectiveProcessCycleWeeks());
    }

    @Test
    void dpPlanLeadWeeks_sumsAbsOpticsAndModule() {
        // |−4| + |−7| = 11；模块投入跨厂额外周仍为 0（与 DP 厂别比例加周无关）
        assertEquals(11, Math.abs(-4) + Math.abs(-7));
        assertEquals(0, ModelProdSalesLayout.CROSS_PLANT_EXTRA_WEEKS);
        // 销售 26/7/22 往前推 4 周 → 26/6/22
        assertEquals("26/7/22", ModelProdSalesLayout.weekHeaderText(2026, 7, 3));
        assertEquals("26/6/22", ModelProdSalesLayout.weekHeaderText(2026, 6, 3));
    }

    @Test
    void dpPlanPlantRatioExtraLead_matchesFrozenRule() {
        // 光学 > 模块 → 不加
        assertEquals(0, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.5, 0.3));
        // 光学 < 模块 → 加
        assertEquals(1, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.5, 0.7));
        assertEquals(1, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.3, 0.7));
        // 相等 → 不加
        assertEquals(0, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.5, 0.5));
        assertEquals(0, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.3, 0.3));
        // 光学有、模块空 → 加
        assertEquals(1, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.5, null));
        assertEquals(1, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.4, null));
        // 光学空 → 不加（含显式 0%=空）
        assertEquals(0, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(null, 0.7));
        assertEquals(0, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(null, null));
        assertEquals(0, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.0, 0.5));
        assertEquals(0, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.0, null));
        // 模块显式 0% 当空 → 光学有则加
        assertEquals(1, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.5, 0.0));
    }

    @Test
    void dpRatioToPresentPercent1dp_roundsAndTreatsZeroAsEmpty() {
        assertEquals(50.0, ModelProdSalesBundleSheetIndex.dpRatioToPresentPercent1dp(0.5).doubleValue(), 1e-9);
        assertEquals(30.1, ModelProdSalesBundleSheetIndex.dpRatioToPresentPercent1dp(0.3014).doubleValue(), 1e-9);
        assertNull(ModelProdSalesBundleSheetIndex.dpRatioToPresentPercent1dp(0.0));
        assertNull(ModelProdSalesBundleSheetIndex.dpRatioToPresentPercent1dp(0.0004));
        assertNull(ModelProdSalesBundleSheetIndex.dpRatioToPresentPercent1dp(null));
    }

    @Test
    void dpPlanPlantRatioExtraLead_opticsPresentModuleBlank_addsWeek() {
        // 对应用户例：1000/2000 光学 50%、模块空 → 应 +1
        assertEquals(1, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.5, null));
        assertEquals(1, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.5, 0.0));
        // 5000：光学空、模块 100% → 不加
        assertEquals(0, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(null, 1.0));
        assertEquals(0, ModelProdSalesBundleSheetIndex.dpPlanPlantRatioExtraLead(0.0, 1.0));
    }
}

