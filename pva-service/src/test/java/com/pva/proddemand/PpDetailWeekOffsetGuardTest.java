package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpDetailWeekOffsetGuardTest {

    @Test
    void earlyWeekCycleMinusSix_skipsFormula() {
        List<Integer> weeks = List.of(19, 20, 21, 22, 23, 24, 25, 26, 27);
        assertFalse(PpDetailWeekOffsetGuard.allowPlanOutputFormula(22, weeks, "-6"));
    }

    @Test
    void earlyWeekCycleMinusOne_secondWeekAllowsFormula() {
        List<Integer> weeks = List.of(19, 20, 21, 22);
        assertTrue(PpDetailWeekOffsetGuard.allowPlanOutputFormula(20, weeks, "-1"));
        assertFalse(PpDetailWeekOffsetGuard.allowPlanOutputFormula(19, weeks, "-1"));
    }

    @Test
    void afterGuardedCount_alwaysAllowsFormula() {
        List<Integer> weeks = List.of(19, 20, 21, 22, 23, 24, 25, 26, 27, 28);
        assertTrue(PpDetailWeekOffsetGuard.allowPlanOutputFormula(28, weeks, "-6"));
    }

    @Test
    void planOutputDefaultFormula_respectsGuard() {
        PpSheetLayout layout = layout();
        Map<String, Object> meta = Map.of(
                "ProcessStage", "光学",
                "Item", "Plan Output",
                "ProcessSub", "-6");
        List<Integer> weeks = List.of(19, 20, 21, 22, 23, 24, 25, 26, 27, 28);
        assertNull(PpDetailPeriodFormulas.defaultFormula(layout, 6, 21, meta, weeks));
        assertTrue(PpDetailPeriodFormulas.defaultFormula(layout, 6, 28, meta, weeks) != null);
    }

    private static PpSheetLayout layout() {
        java.util.Map<String, Integer> cols = new java.util.LinkedHashMap<>();
        cols.put("PC", 2);
        cols.put("Item", 12);
        cols.put("制程周期", 10);
        return PpSheetLayout.forNameMap(cols, true);
    }
}
