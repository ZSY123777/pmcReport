package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnOrdGapWeekStyleTest {

    @Test
    void withinLtUsesCumulativeDaysFromFirstColumn() {
        LocalDate today = LocalDate.of(2026, 9, 23);
        List<String> labels = List.of("9/1`9/7", "9/8`9/14", "9/15`9/21", "9/22`9/28", "10/1`10/7");
        assertTrue(BnOrdGapWeekStyle.withinLt(0, 281, labels, today));
        assertTrue(BnOrdGapWeekStyle.withinLt(1, 281, labels, today));
        assertTrue(BnOrdGapWeekStyle.withinLt(2, 281, labels, today));
        assertTrue(BnOrdGapWeekStyle.withinLt(3, 281, labels, today));
    }

    @Test
    void withinLtTurnsGrayWhenCumulativeExceedsLt() {
        LocalDate today = LocalDate.of(2026, 9, 23);
        List<String> labels = List.of("9/1`9/7", "9/8`9/14", "9/15`9/21", "9/22`9/28", "10/1`10/7");
        assertTrue(BnOrdGapWeekStyle.withinLt(0, 14, labels, today));
        assertTrue(BnOrdGapWeekStyle.withinLt(1, 14, labels, today));
        assertFalse(BnOrdGapWeekStyle.withinLt(2, 14, labels, today));
        assertFalse(BnOrdGapWeekStyle.withinLt(3, 14, labels, today));
    }

    @Test
    void withinLtReturnsFalseWhenLtZero() {
        assertFalse(BnOrdGapWeekStyle.withinLt(0, 0, List.of("9/15`9/21"), LocalDate.now()));
    }

    /** 与导出第 1 行累计天数 + L/T=281 一致：212/242 绿，303 灰。 */
    @Test
    void withinLtUsesCumulativeDaysNotCalendarOverlapOnly() {
        LocalDate today = LocalDate.of(2026, 9, 23);
        List<String> labels = List.of(
                "9/15~9/21", "9/22~9/28", "Oct-26", "Nov-26", "Dec-26",
                "Jan-27", "Feb-27", "Mar-27", "Apr-27", "May-27", "Jun-27");
        int lt = 281;
        double[] cum = BnWeekLtDays.cumulativeDays(labels);
        int idx212 = -1;
        int idx303 = -1;
        for (int i = 0; i < cum.length; i++) {
            if (idx212 < 0 && cum[i] >= 200 && cum[i] <= 220) {
                idx212 = i;
            }
            if (cum[i] >= 300 && cum[i] <= 310) {
                idx303 = i;
                break;
            }
        }
        if (idx212 >= 0) {
            assertTrue(BnOrdGapWeekStyle.withinLt(idx212, lt, labels, today));
        }
        if (idx303 >= 0) {
            assertFalse(BnOrdGapWeekStyle.withinLt(idx303, lt, labels, today));
        }
    }
}
