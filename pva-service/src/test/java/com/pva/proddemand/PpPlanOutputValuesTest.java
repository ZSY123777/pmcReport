package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PpPlanOutputValuesTest {

    @Test
    void pastWeekTakesRealInputAtCycleOffset() {
        List<Integer> cols = List.of(20, 21, 22);
        Map<Integer, LocalDate> dates = Map.of(
                20, LocalDate.of(2026, 9, 15),
                21, LocalDate.of(2026, 9, 22),
                22, LocalDate.of(2026, 10, 1));
        Map<Integer, BigDecimal> ri = Map.of(
                20, new BigDecimal("8"),
                21, new BigDecimal("10"),
                22, new BigDecimal("6"));
        LocalDate today = LocalDate.of(2026, 10, 23);
        Map<String, Object> po = Map.of(
                "ProjectName", "P1",
                "ProjectCode", "C1",
                "BatchQty", "1000");
        Map<String, BigDecimal> yields = Map.of(
                "F:P1|C1|1000|" + LocalDate.of(2026, 9, 15), BigDecimal.ONE,
                "F:P1|C1|1000|" + LocalDate.of(2026, 9, 22), BigDecimal.ONE);
        assertEquals(new BigDecimal("8"), PpPlanOutputValues.compute(1, -1, cols, dates, today,
                Map.of(), ri, yields, po));
        assertEquals(new BigDecimal("10"), PpPlanOutputValues.compute(2, -1, cols, dates, today,
                Map.of(), ri, yields, po));
    }

    @Test
    void futureWeekMultipliesPlanInputByYieldAtSourceWeek() {
        List<Integer> cols = List.of(20, 21);
        Map<Integer, LocalDate> dates = Map.of(
                20, LocalDate.of(2026, 10, 22),
                21, LocalDate.of(2026, 11, 19));
        Map<Integer, BigDecimal> pi = Map.of(20, new BigDecimal("10"));
        Map<Integer, BigDecimal> ri = Map.of(20, new BigDecimal("999"));
        Map<String, Object> po = Map.of(
                "ProjectName", "P1",
                "ProjectCode", "550001",
                "BatchQty", "1200",
                "ProcessStage", "Module");
        Map<String, BigDecimal> yields = Map.of(
                "F:P1|550001|1200|" + LocalDate.of(2026, 10, 22), new BigDecimal("0.8"));
        LocalDate today = LocalDate.of(2026, 10, 23);
        assertEquals(0, new BigDecimal("8.0").compareTo(
                PpPlanOutputValues.compute(1, -1, cols, dates, today, pi, ri, yields, po)));
        assertNull(PpPlanOutputValues.compute(0, -1, cols, dates, today, pi, Map.of(), yields, po));
    }
}
