package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** Plan Output：以源周相对 INPUT 周判定 RI 实际 vs PI×良率（目标周可在 11/12 月）。 */
class PpPoSourceWeekMappingTest {

    @Test
    void pastRealInputMapsToLaterOutputWeek() {
        List<Integer> cols = List.of(40, 41, 42, 43, 44);
        Map<Integer, LocalDate> dates = Map.of(
                40, LocalDate.of(2026, 10, 15),
                41, LocalDate.of(2026, 10, 22),
                42, LocalDate.of(2026, 11, 15),
                43, LocalDate.of(2026, 12, 1),
                44, LocalDate.of(2026, 12, 8));
        Map<Integer, BigDecimal> ri = Map.of(40, new BigDecimal("100"));
        LocalDate inputWeek = LocalDate.of(2026, 10, 22);
        // Output 11/15 ← 源周 10/15（cycle -4：index 42 + (-4) = 40）
        assertEquals(new BigDecimal("100"), PpPlanOutputValues.compute(4, -4, cols, dates, inputWeek,
                Map.of(), ri, Map.of(), Map.of()));
    }

    @Test
    void futurePlanInputMapsToDecemberOutputWithYield() {
        List<Integer> cols = List.of(42, 43, 44, 45, 46);
        Map<Integer, LocalDate> dates = Map.of(
                42, LocalDate.of(2026, 11, 1),
                43, LocalDate.of(2026, 11, 8),
                44, LocalDate.of(2026, 12, 1),
                45, LocalDate.of(2026, 12, 8),
                46, LocalDate.of(2026, 12, 15));
        Map<Integer, BigDecimal> pi = Map.of(42, new BigDecimal("10"));
        Map<String, Object> po = Map.of(
                "ProjectName", "P1",
                "ProjectCode", "500320-6",
                "BatchQty", "1000",
                "ProcessStage", "光学");
        Map<String, BigDecimal> yields = Map.of(
                "F:P1|500320-6|1000|" + LocalDate.of(2026, 11, 1), new BigDecimal("0.85"));
        LocalDate inputWeek = LocalDate.of(2026, 10, 22);
        assertEquals(0, new BigDecimal("8.5").compareTo(
                PpPlanOutputValues.compute(4, -4, cols, dates, inputWeek, pi, Map.of(), yields, po)));
    }

    @Test
    void futureSourceWithoutPlanInputIsNull() {
        List<Integer> cols = List.of(42, 43, 44, 45);
        Map<Integer, LocalDate> dates = Map.of(
                42, LocalDate.of(2026, 11, 1),
                43, LocalDate.of(2026, 11, 8),
                44, LocalDate.of(2026, 12, 1),
                45, LocalDate.of(2026, 12, 8));
        LocalDate inputWeek = LocalDate.of(2026, 10, 22);
        assertNull(PpPlanOutputValues.compute(3, -4, cols, dates, inputWeek,
                Map.of(), Map.of(), Map.of(), Map.of()));
    }
}
