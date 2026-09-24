package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 拆月前月份列识别（与 {@link BnSplitMonthService} 内 sameMonthLabel 规则一致）。 */
class BnSplitMonthMonthMatchTest {

    private static boolean sameMonthLabel(String a, String b) {
        return BnPeriodUtil.canonicalPeriodLabel(a).equals(BnPeriodUtil.canonicalPeriodLabel(b));
    }

    @Test
    void sameMonthLabel_cnAndCanonical() {
        assertTrue(sameMonthLabel("1月-27", "1月-27"));
        assertTrue(sameMonthLabel("１月－27", "1月-27"));
    }

    @Test
    void sameMonthLabel_notWeekRange() {
        assertFalse(sameMonthLabel("1月-27", "1/1`1/7"));
    }
}
