package com.poi.modelprodsales.integrate;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesBottleneckMaterialPeriodTest {

    @AfterEach
    void tearDown() {
        ModelProdSalesBottleneckMaterialPeriod.resetAnchorDateForTest();
    }

    @Test
    void usesWeekSource_currentAndNextTwoMonths() {
        ModelProdSalesBottleneckMaterialPeriod.setAnchorDateForTest(LocalDate.of(2026, 7, 3));
        assertTrue(ModelProdSalesBottleneckMaterialPeriod.usesWeekSource(2026, 7));
        assertTrue(ModelProdSalesBottleneckMaterialPeriod.usesWeekSource(2026, 8));
        assertTrue(ModelProdSalesBottleneckMaterialPeriod.usesWeekSource(2026, 9));
        assertFalse(ModelProdSalesBottleneckMaterialPeriod.usesWeekSource(2026, 6));
        assertFalse(ModelProdSalesBottleneckMaterialPeriod.usesWeekSource(2026, 10));
    }

    @Test
    void excelCondition_embedsThreeMonthWindow() {
        ModelProdSalesBottleneckMaterialPeriod.setAnchorDateForTest(LocalDate.of(2026, 7, 3));
        String cond = ModelProdSalesBottleneckMaterialPeriod.excelWeekSourceCondition(2026, 7);
        assertTrue(cond.contains("24319=24319"));
        assertTrue(cond.contains("24319=24320"));
        assertTrue(cond.contains("24319=24321"));
    }
}
