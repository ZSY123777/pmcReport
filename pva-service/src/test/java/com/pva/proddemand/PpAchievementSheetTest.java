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
    void keepsRatesBelow97() {
        // 97% 整不进（只列 <97%）
        assertFalse(PpAchievementSheet.include(new BigDecimal("200"), new BigDecimal("194")));
        assertTrue(PpAchievementSheet.include(new BigDecimal("200"), new BigDecimal("193")));
        assertTrue(PpAchievementSheet.include(new BigDecimal("100"), new BigDecimal("42")));
        assertTrue(PpAchievementSheet.include(new BigDecimal("200"), BigDecimal.ZERO));
        assertTrue(PpAchievementSheet.include(new BigDecimal("200"), null));
    }
}
