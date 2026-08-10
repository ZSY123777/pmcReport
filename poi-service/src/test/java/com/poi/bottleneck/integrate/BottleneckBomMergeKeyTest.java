package com.poi.bottleneck.integrate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class BottleneckBomMergeKeyTest {

    @Test
    void prefersGroupLabel_overAlternateGroup() {
        assertEquals("G|A1",
                BottleneckIntegrateModelRunner.buildBomMergeKey("A1", "504-111", "ALT1", "PN"));
    }

    @Test
    void withoutGroupLabel_sameAlt_differentExactProc_notMerged() {
        String k1 = BottleneckIntegrateModelRunner.buildBomMergeKey("", "504-111", "ALT1", "PN-A");
        String k2 = BottleneckIntegrateModelRunner.buildBomMergeKey("", "504-222", "ALT1", "PN-B");
        assertNotEquals(k1, k2);
        assertEquals("G|504-111\u0001ALT1", k1);
        assertEquals("G|504-222\u0001ALT1", k2);
    }

    @Test
    void withoutGroupLabel_sameExactProcAndAlt_sameKey() {
        String k1 = BottleneckIntegrateModelRunner.buildBomMergeKey("", "504-111", "ALT1", "PN-A");
        String k2 = BottleneckIntegrateModelRunner.buildBomMergeKey("", "504-111", "ALT1", "PN-B");
        assertEquals(k1, k2);
    }

    @Test
    void noAlt_fallsBackToPn() {
        assertEquals("P|PN-1",
                BottleneckIntegrateModelRunner.buildBomMergeKey("", "504-111", "", "PN-1"));
    }
}
