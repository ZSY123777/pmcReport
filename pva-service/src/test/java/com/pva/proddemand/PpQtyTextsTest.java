package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpQtyTextsTest {

    @Test
    void dashAndErrorsAreNotValues() {
        assertNull(PpQtyTexts.parseQty(null));
        assertNull(PpQtyTexts.parseQty(""));
        assertNull(PpQtyTexts.parseQty("-"));
        assertNull(PpQtyTexts.parseQty("—"));
        assertNull(PpQtyTexts.parseQty("#N/A"));
        assertNull(PpQtyTexts.parseQty("#VALUE!"));
        assertEquals(0, new BigDecimal("1160").compareTo(PpQtyTexts.parseQty("1,160")));
        assertTrue(PpQtyTexts.formulaFlag(Boolean.TRUE));
        assertTrue(PpQtyTexts.formulaFlag("true"));
    }
}
