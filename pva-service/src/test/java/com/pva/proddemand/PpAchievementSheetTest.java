package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpAchievementSheetTest {

    @Test
    void skipsBothZeroAndFullRate() {
        assertFalse(PpAchievementSheet.include(BigDecimal.ZERO, BigDecimal.ZERO));
        assertFalse(PpAchievementSheet.include(new BigDecimal("200"), new BigDecimal("200")));
        assertFalse(PpAchievementSheet.include(new BigDecimal("200"), new BigDecimal("196")));
        assertFalse(PpAchievementSheet.include(null, new BigDecimal("200")));
    }

    @Test
    void keepsRatesBelow98() {
        assertTrue(PpAchievementSheet.include(new BigDecimal("200"), new BigDecimal("195")));
        assertTrue(PpAchievementSheet.include(new BigDecimal("200"), BigDecimal.ZERO));
        assertTrue(PpAchievementSheet.include(new BigDecimal("200"), null));
    }
}
