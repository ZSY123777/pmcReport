package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnOutLayoutProcHeaderTest {

    @Test
    void resolvePlanProcMaps504ToPcba() {
        assertEquals("PCBA", BnOutLayout.resolvePlanProc("504-2699"));
        assertEquals("COC", BnOutLayout.resolvePlanProc("COC"));
    }

    @Test
    void canonProcMatchesPcbaPrefix() {
        assertTrue(BnOutLayout.canonProcMatches("PCBA", "504-1234"));
    }
}
