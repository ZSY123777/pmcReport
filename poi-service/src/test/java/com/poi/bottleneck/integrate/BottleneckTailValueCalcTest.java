package com.poi.bottleneck.integrate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BottleneckTailValueCalcTest {

    @Test
    void replenQty_bothPositive_returnsOk() {
        assertEquals("ok", BottleneckTailValueCalc.replenQty(100, 50, 1000, 200));
    }

    @Test
    void replenQty_bothNegative_returnsCeilMoq() {
        assertEquals(2000d, BottleneckTailValueCalc.replenQty(-1500, -1200, 1000, 0));
    }

    @Test
    void replenQty_projPositiveTotalNegative_largeGap_returnsText() {
        assertEquals("总需求差异较大",
                BottleneckTailValueCalc.replenQty(100, -50, 1000, 200));
    }

    @Test
    void replenQty_projPositiveTotalNegative_smallGap_returnsCeilLt() {
        assertEquals(1000d, BottleneckTailValueCalc.replenQty(100, -300, 1000, 200));
    }

    @Test
    void replenQty_zeroProj_zeroTotal_returnsPendingText() {
        assertEquals("缺料/待料/待确认", BottleneckTailValueCalc.replenQty(0, 0, 0, 0));
    }
}
