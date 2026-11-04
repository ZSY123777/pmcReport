package com.pva.service;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class QuarterlyReportVersionLogicTest {

    @Test
    void onlyJanFeb_allQuartersUseFebruary() {
        List<Integer> m = Arrays.asList(1, 2);
        assertEquals(2, QuarterlyReportVersionLogic.snapshotMonth(m, "q1"));
        assertEquals(2, QuarterlyReportVersionLogic.snapshotMonth(m, "q4"));
        assertEquals("1~2月", QuarterlyReportVersionLogic.monthRangeLabel(2));
    }

    @Test
    void janMarApr_q1UsesMarch_laterQuartersUseApril() {
        List<Integer> m = Arrays.asList(1, 3, 4);
        assertEquals(3, QuarterlyReportVersionLogic.snapshotMonth(m, "q1"));
        assertEquals(4, QuarterlyReportVersionLogic.snapshotMonth(m, "q2"));
        assertEquals(4, QuarterlyReportVersionLogic.snapshotMonth(m, "q3"));
        assertEquals(4, QuarterlyReportVersionLogic.snapshotMonth(m, "q4"));
    }

    @Test
    void throughSeptember_q2CapsJune_q3q4UseSeptember() {
        List<Integer> m = Arrays.asList(1, 3, 6, 9);
        assertEquals(3, QuarterlyReportVersionLogic.snapshotMonth(m, "q1"));
        assertEquals(6, QuarterlyReportVersionLogic.snapshotMonth(m, "q2"));
        assertEquals(9, QuarterlyReportVersionLogic.snapshotMonth(m, "q3"));
        assertEquals(9, QuarterlyReportVersionLogic.snapshotMonth(m, "q4"));
    }

    @Test
    void october_q4UsesTen() {
        List<Integer> m = Arrays.asList(1, 3, 6, 9, 10);
        assertEquals(10, QuarterlyReportVersionLogic.snapshotMonth(m, "q4"));
        assertEquals("1~10月", QuarterlyReportVersionLogic.monthRangeLabel(10));
    }

    @Test
    void emptyMonths_fallsBackToQuarterEnd() {
        assertEquals(3, QuarterlyReportVersionLogic.snapshotMonth(Collections.emptyList(), "q1"));
    }

    @Test
    void onlySeptember_q1StillUsesQuarterEndMarch() {
        assertEquals(3, QuarterlyReportVersionLogic.snapshotMonth(Collections.singletonList(9), "q1"));
        assertEquals("1~3月", QuarterlyReportVersionLogic.monthRangeLabel(3));
    }
}
