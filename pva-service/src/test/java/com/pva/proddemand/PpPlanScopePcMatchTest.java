package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpPlanScopePcMatchTest {

    @Test
    void shortPcNameMatchesLoginName() {
        assertTrue(PpPlanScope.pcMatches("孙海霞", "海霞"));
        assertTrue(PpPlanScope.pcMatches("孙海霞", "孙海霞"));
        assertTrue(PpPlanScope.pcMatches("左洪芹", "左洪芹"));
        assertFalse(PpPlanScope.pcMatches("孙海霞", "婷婷"));
        assertFalse(PpPlanScope.pcMatches("孙海霞", "霞"));
        assertFalse(PpPlanScope.pcMatches("孙海霞", ""));
    }
}
