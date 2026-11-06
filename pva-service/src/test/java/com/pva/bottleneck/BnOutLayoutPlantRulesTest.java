package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnOutLayoutPlantRulesTest {

    @Test
    void narrowPlanFactory_allowsFourPlants() {
        List<String> plants = BnOutLayout.allowedStockPlants("1000");
        assertEquals(List.of("1000", "2000", "2001", "2002"), plants);
        assertTrue(BnOutLayout.isNarrowPlanFactory("1000"));
        assertTrue(BnOutLayout.isNarrowPlanFactory("2002"));
    }

    @Test
    void broadPlanFactory_includes5000() {
        List<String> plants = BnOutLayout.allowedStockPlants("5000");
        assertTrue(plants.contains("5000"));
        assertTrue(plants.contains("5001"));
        assertFalse(BnOutLayout.isNarrowPlanFactory("5000"));
    }

    @Test
    void filterRd5000Column_emptyForNarrow() {
        assertTrue(BnOutLayout.filterPlantsForPlan("1000", BnOutLayout.RD_STK_PLANTS_5000).isEmpty());
        assertFalse(BnOutLayout.filterPlantsForPlan("5000", BnOutLayout.RD_STK_PLANTS_5000).isEmpty());
    }
}
