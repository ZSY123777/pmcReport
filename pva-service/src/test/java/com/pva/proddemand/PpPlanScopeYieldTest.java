package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpPlanScopeYieldTest {

    @Test
    void yieldRowVisible_pcMatchOrLinkedProject() {
        Set<String> projects = Set.of("Sipho");
        assertTrue(PpPlanScope.yieldRowVisible("Alice", "Alice", "X", projects));
        assertTrue(PpPlanScope.yieldRowVisible("Alice", "", "Sipho", projects));
        assertFalse(PpPlanScope.yieldRowVisible("Alice", "Bob", "Sipho", projects));
        assertFalse(PpPlanScope.yieldRowVisible("Alice", "", "Other", projects));
    }
}
