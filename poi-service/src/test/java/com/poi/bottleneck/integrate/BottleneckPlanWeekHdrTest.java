package com.poi.bottleneck.integrate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BottleneckPlanWeekHdrTest {

    @Test
    void normalizeChineseMonth() {
        assertEquals("Sep-26", BottleneckPlanWeekHdr.normalizeOutputWeekHdrText("26年9月"));
    }

    @Test
    void normalizeWeekRangeKeepsOriginal() {
        String wk = "3/24~3/30";
        assertEquals(wk, BottleneckPlanWeekHdr.normalizeOutputWeekHdrText(wk));
        assertTrue(BottleneckPlanWeekHdr.isPlanWeekHeaderText(wk));
    }

    @Test
    void normalizeAbbMonth() {
        assertEquals("Mar-27", BottleneckPlanWeekHdr.normalizeOutputWeekHdrText("mar-27"));
    }

    @Test
    void normalizeYmdMonth() {
        assertEquals("Mar-27", BottleneckPlanWeekHdr.normalizeOutputWeekHdrText("27/3/1"));
    }
}
