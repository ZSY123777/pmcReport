package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnMonthWeekSplitterTest {

    @Test
    void decemberWeekRanges() {
        List<String> weeks = BnMonthWeekSplitter.weekLabelsForMonth("12月-26");
        assertEquals("12/1`12/7", weeks.get(0));
        assertEquals("12/8`12/14", weeks.get(1));
        assertEquals("12/15`12/21", weeks.get(2));
        assertEquals("12/22`12/31", weeks.get(3));
    }

    @Test
    void april30DayMonth() {
        List<String> weeks = BnMonthWeekSplitter.weekLabelsForMonth("4月-26");
        assertEquals("4/22`4/30", weeks.get(3));
    }
}
