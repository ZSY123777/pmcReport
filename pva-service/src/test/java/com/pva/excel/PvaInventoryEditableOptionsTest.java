package com.pva.excel;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PvaInventoryEditableOptionsTest {

    @Test
    void allowsEmptyAndKnownDropdownValues() {
        assertTrue(PvaInventoryEditableOptions.isAllowedAdvice(""));
        assertTrue(PvaInventoryEditableOptions.isAllowedAdvice("继续使用"));
        assertFalse(PvaInventoryEditableOptions.isAllowedAdvice("随便填"));
        assertTrue(PvaInventoryEditableOptions.isAllowedMaterialBelong("BOM内"));
        assertTrue(PvaInventoryEditableOptions.isAllowedSharedType("专用"));
    }
}
