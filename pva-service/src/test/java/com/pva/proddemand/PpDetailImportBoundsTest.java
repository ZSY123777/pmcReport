package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpDetailImportBoundsTest {

    @Test
    void recognizesFillEndMarker() {
        assertTrue(PpDetailImportBounds.isFooterMarker("以上填充"));
        assertTrue(PpDetailImportBounds.isFooterMarker("  以上填充  "));
        assertFalse(PpDetailImportBounds.isFooterMarker("Plan Input"));
    }

    @Test
    void recognizesDetailItems() {
        assertTrue(PpDetailImportBounds.isKnownDetailItem("Plan Input"));
        assertTrue(PpDetailImportBounds.isKnownDetailItem("Real Output"));
        assertFalse(PpDetailImportBounds.isKnownDetailItem("input 达成"));
    }
}
