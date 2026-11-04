package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class BnBomListHeaderTest {

    @Test
    void bomListUsesBomPnAndDropsInnolightSubHeader() {
        assertEquals("BOM料号", BnSheetHeaders.BOM_LIST[6]);
        for (String h : BnSheetHeaders.BOM_LIST) {
            assertFalse("料号".equals(h), "should not keep bare 料号 header");
            assertFalse(h != null && h.toLowerCase().contains("innolight"), h);
        }
    }
}
