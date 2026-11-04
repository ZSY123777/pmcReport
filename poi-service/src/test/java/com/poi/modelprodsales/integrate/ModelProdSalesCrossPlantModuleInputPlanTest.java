package com.poi.modelprodsales.integrate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesCrossPlantModuleInputPlanTest {

    @Test
    void decideDelay_example1400_800_800_vs1000() {
        // 临时光学 1400/800/800，模块投入各 1000 → 厂1够，厂2/3缺并延周
        boolean[] delay = ModelProdSalesCrossPlantModuleInputPlan.decideDelayFlags(
                new double[]{1400, 800, 800},
                new double[]{1000, 1000, 1000});
        assertArrayEquals(new boolean[]{false, true, true}, delay);
    }

    @Test
    void decideDelay_allEnough_noDelay() {
        boolean[] delay = ModelProdSalesCrossPlantModuleInputPlan.decideDelayFlags(
                new double[]{1000, 1000, 1000},
                new double[]{800, 900, 700});
        assertArrayEquals(new boolean[]{false, false, false}, delay);
    }

    @Test
    void decideDelay_allDeficit_noDelay() {
        boolean[] delay = ModelProdSalesCrossPlantModuleInputPlan.decideDelayFlags(
                new double[]{500, 500, 500},
                new double[]{1000, 1000, 1000});
        assertArrayEquals(new boolean[]{false, false, false}, delay);
    }

    @Test
    void decideDelay_equalCountsAsEnough() {
        boolean[] delay = ModelProdSalesCrossPlantModuleInputPlan.decideDelayFlags(
                new double[]{1000, 500},
                new double[]{1000, 800});
        assertArrayEquals(new boolean[]{false, true}, delay);
    }

    @Test
    void sumTwoExprs_addsWhenBothPresent() {
        String sum = ModelProdSalesExcelFormula.sumTwoExprs("A", "B");
        assertTrue(sum.contains("A"), sum);
        assertTrue(sum.contains("B"), sum);
        assertTrue(sum.contains("+"), sum);
        assertTrue(sum.contains("\n"), sum);
        assertEquals("A", ModelProdSalesExcelFormula.sumTwoExprs("A", null));
        assertEquals("B", ModelProdSalesExcelFormula.sumTwoExprs("0", "B"));
        assertEquals("0", ModelProdSalesExcelFormula.sumTwoExprs("0", null));
    }

    @Test
    void emptyPlan_shouldNotDelay() {
        ModelProdSalesCrossPlantModuleInputPlan plan = ModelProdSalesCrossPlantModuleInputPlan.empty();
        ModelProdSalesRecord r = new ModelProdSalesRecord(
                "M", "D", "C", "CFG", "1000", null, null, null, true, null);
        assertTrue(plan.isEmpty());
        assertFalse(plan.shouldDelay(r, 0));
    }
}
