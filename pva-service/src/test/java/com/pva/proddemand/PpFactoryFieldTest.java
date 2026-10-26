package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpFactoryFieldTest {

    @Test
    void baselineRecognizes1000Variants() {
        assertTrue(PpFactoryField.isBaselineFactory("1000"));
        assertTrue(PpFactoryField.isBaselineFactory("1000-XJY"));
        assertTrue(PpFactoryField.isBaselineFactory("1000-xjy"));
    }

    @Test
    void excelTextKeepsLabel() {
        assertEquals("1000-XJY", PpFactoryField.excelText("1000-XJY"));
        assertEquals("1000", PpFactoryField.excelText(new BigDecimal("1000.0000")));
    }
}
