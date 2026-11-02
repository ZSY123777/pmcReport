package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnWeekHdrExprTest {

    @Test
    void periodColMatchNormalizesWeekSeparatorsAndSkipsBlindMmmYyOnText() {
        String f = BnWeekHdrExpr.periodColIndexMatch("$S$2", "'到料计划'!$B$1:$X$1");
        assertTrue(f.contains("CHAR(96)"), f);
        assertTrue(f.contains("IF(ISNUMBER($S$2)"), f);
        assertFalse(f.contains("IFERROR(MATCH(TEXT($S$2,\"mmm-yy\")," + "'到料计划'!$B$1:$X$1"), f);
    }
}
