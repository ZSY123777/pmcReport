package com.pva.arrivalplanbitable;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ArrivalPlanBitablePeriodsTest {

    @Test
    void fixedTwelveMonthsFortyEightWeekColumns() {
        List<ArrivalPlanBitablePeriods.DataColumn> cols = ArrivalPlanBitablePeriods.buildFixedTwelveMonthColumns(
                LocalDate.of(2026, 12, 4));
        assertEquals(48, cols.size());
        assertEquals("12/22`12/31", cols.get(3).displayLabel);
        assertEquals(2027, cols.get(4).year);
        assertEquals("1/1`1/7", cols.get(4).displayLabel);
    }

    @Test
    void periodFromArrivalDateFourthWeekToMonthEnd() {
        assertEquals("12/22`12/31",
                ArrivalPlanBitablePeriods.periodLabelForArrivalDate(LocalDate.of(2026, 12, 25), 2026));
        assertEquals("3/8`3/14",
                ArrivalPlanBitablePeriods.periodLabelForArrivalDate(LocalDate.of(2026, 3, 10), 2026));
    }

    @Test
    void dataMapsIntoFixedColumnKey() {
        ArrivalPlanBitableStore.ArrivalPlanBitableRow row = new ArrivalPlanBitableStore.ArrivalPlanBitableRow(
                "", "PN1", 2026, "12/15`12/21", BigDecimal.TEN);
        assertEquals("2026|12/15`12/21", ArrivalPlanBitablePeriods.columnKeyForStoredRow(row));
    }

    @Test
    void mergeSameWeek() {
        List<ArrivalPlanBitableStore.ArrivalPlanBitableRow> rows = Arrays.asList(
                row("A", 2026, "12/15`12/21", 100),
                row("A", 2026, "12/15`12/21", 50));
        String key = ArrivalPlanBitablePeriods.columnKeyForStoredRow(rows.get(0));
        Map<String, BigDecimal> agg = new LinkedHashMap<>();
        for (ArrivalPlanBitableStore.ArrivalPlanBitableRow r : rows) {
            agg.merge(ArrivalPlanBitablePeriods.columnKeyForStoredRow(r), r.quantity, BigDecimal::add);
        }
        assertEquals(0, BigDecimal.valueOf(150).compareTo(agg.get(key)));
    }

    private static ArrivalPlanBitableStore.ArrivalPlanBitableRow row(
            String pn, int year, String period, long qty) {
        return new ArrivalPlanBitableStore.ArrivalPlanBitableRow("", pn, year, period, BigDecimal.valueOf(qty));
    }
}