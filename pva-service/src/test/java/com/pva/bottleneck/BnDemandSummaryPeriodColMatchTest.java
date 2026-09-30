package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class BnDemandSummaryPeriodColMatchTest {

    @Test
    void weekHeadersWithDashOrBacktickMatch() {
        assertTrue(BnPeriodUtil.rangeLabelsMatch("9/1`9/7", "9/1-9/7"));
        assertTrue(BnPeriodUtil.rangeLabelsMatch("9/1-9/7", BnPeriodUtil.exportRangeLabel("9/1-9/7")));
    }
}
