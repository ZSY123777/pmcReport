package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 到料列跟投产计划表头走：周对周、月对月合计，飞书没有的格子不写值。
 */
class BnArrivalFromBitableTest {

    @Test
    void headersFollowProdPlanAndWeekMonthDoNotDuplicate() {
        List<BnPeriodCol> prod = List.of(
                col(8, "12/1`12/7"),
                col(9, "12/8`12/14"),
                col(10, "12月-26"),
                col(11, "1/1`1/7"));
        List<BnArrivalFromBitable.SourceRow> source = List.of(
                row("PN1", 2026, "12/1`12/7", 10),
                row("PN1", 2026, "12/8`12/14", 20),
                row("PN1", 2026, "12/15`12/21", 5),
                row("PN1", 2027, "1/1`1/7", 7),
                row("PN2", 2026, "3/1`3/7", 99));

        BnArrivalFromBitable.Filled filled = BnArrivalFromBitable.align(prod, source);

        assertEquals(4, filled.periods.size());
        assertEquals(2, filled.periods.get(0).col);
        assertEquals("12/1`12/7", filled.periods.get(0).label);
        assertEquals("12月-26", filled.periods.get(2).label);
        assertEquals("1/1`1/7", filled.periods.get(3).label);
        assertEquals(1, filled.rows.size());
        assertEquals("PN1", filled.rows.get(0).get("MaterialNo"));
        assertEquals(0, BigDecimal.valueOf(10).compareTo(filled.qty.get("1\t12/1`12/7")));
        assertEquals(0, BigDecimal.valueOf(20).compareTo(filled.qty.get("1\t12/8`12/14")));
        assertEquals(0, BigDecimal.valueOf(35).compareTo(filled.qty.get("1\t12月-26")));
        assertEquals(0, BigDecimal.valueOf(7).compareTo(filled.qty.get("1\t1/1`1/7")));
        assertTrue(filled.qty.keySet().stream().noneMatch(k -> k.contains("3/1")));
    }

    @Test
    void weekMatchesByStartDayWhenEndDayDiffers() {
        List<BnPeriodCol> prod = List.of(col(8, "12/22`12/28"), col(9, "12月-26"));
        List<BnArrivalFromBitable.SourceRow> source = List.of(
                row("PN1", 2026, "12/22`12/31", 40));

        BnArrivalFromBitable.Filled filled = BnArrivalFromBitable.align(prod, source);

        assertEquals(0, BigDecimal.valueOf(40).compareTo(filled.qty.get("1\t12/22`12/28")));
        assertEquals(0, BigDecimal.valueOf(40).compareTo(filled.qty.get("1\t12月-26")));
    }

    @Test
    void unmatchedColumnStaysBlank() {
        List<BnPeriodCol> prod = List.of(col(8, "12/1`12/7"), col(9, "12/8`12/14"), col(10, "12月-26"));
        BnArrivalFromBitable.Filled filled = BnArrivalFromBitable.align(prod, List.of(
                row("PN1", 2026, "12/1`12/7", 3)));

        assertNull(filled.qty.get("1\t12/8`12/14"));
        assertEquals(3, filled.periods.size());
    }

    @Test
    void noFeishuRowsLeavesUploadInPlace() {
        assertNull(BnArrivalFromBitable.align(List.of(col(8, "12/1`12/7")), List.of()));
    }

    private static BnPeriodCol col(int col, String label) {
        return new BnPeriodCol(col, label);
    }

    private static BnArrivalFromBitable.SourceRow row(String pn, int year, String label, int qty) {
        return new BnArrivalFromBitable.SourceRow(pn, year, label, BigDecimal.valueOf(qty));
    }
}
