package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpFactoryFieldTest {

    @Test
    void baselineRecognizes1000Variants() {
        assertTrue(PpFactoryField.isBaselineFactory("1000"));
        assertTrue(PpFactoryField.isBaselineFactory("1000-XJY"));
        assertTrue(PpFactoryField.isBaselineFactory("1000-xjy"));
        assertTrue(PpFactoryField.isBaselineFactory("1000厂"));
        assertTrue(PpFactoryField.isBaselineFactory("1000-XJY厂"));
    }

    @Test
    void sameFactoryMatches1000Family() {
        assertTrue(PpFactoryField.sameFactory("1000", "1000-XJY"));
        assertTrue(PpFactoryField.sameFactory("1000厂", "1000"));
        assertTrue(PpFactoryField.sameFactory("1000-XJY", "1000厂"));
        assertFalse(PpFactoryField.sameFactory("1000", "2000"));
    }

    @Test
    void excelTextKeepsLabel() {
        assertEquals("1000-XJY", PpFactoryField.excelText("1000-XJY"));
        assertEquals("1000", PpFactoryField.excelText(new BigDecimal("1000.0000")));
    }
}
