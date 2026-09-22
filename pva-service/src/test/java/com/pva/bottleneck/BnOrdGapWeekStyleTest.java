package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnOrdGapWeekStyleTest {

    @Test
    void withinLtStartsFromTodayColumnNotSheetStart() {
        LocalDate today = LocalDate.of(2026, 9, 21);
        List<String> labels = List.of("9/1`9/7", "9/8`9/14", "9/15`9/21", "9/22`9/28", "10/1`10/7");
        assertFalse(BnOrdGapWeekStyle.withinLt(0, 14, labels, today));
        assertFalse(BnOrdGapWeekStyle.withinLt(1, 14, labels, today));
        assertTrue(BnOrdGapWeekStyle.withinLt(2, 14, labels, today));
        assertTrue(BnOrdGapWeekStyle.withinLt(3, 14, labels, today));
    }

    @Test
    void withinLtReturnsFalseWhenLtZero() {
        assertFalse(BnOrdGapWeekStyle.withinLt(0, 0, List.of("9/15`9/21"), LocalDate.now()));
    }
}
