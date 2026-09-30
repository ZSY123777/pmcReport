package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnLetFormulaTransformTest {

    @Test
    void doesNotPrefixInsideStringLiterals() {
        String in = "LET(plants,{\"1000\",\"2000\",\"5000\"},flag,\"是\",rd,1,mfg,0,rd+mfg)";
        String out = BnLetFormulaTransform.transformLetXlpm(in);
        assertTrue(out.contains("{\"1000\",\"2000\",\"5000\"}"), out);
        assertFalse(out.contains("_xlpm.\"2000\""), out);
        assertFalse(out.contains("_xlpm.2000"), out);
    }

    @Test
    void letArgsSplitKeepsPlantArrayIntact() {
        String in = "plants,{\"1000\",\"2000\",\"5000\"},flag,\"是\",rd,1,mfg,0,rd+mfg";
        String out = BnLetFormulaTransform.transformLetXlpm("LET(" + in + ")");
        assertTrue(out.contains("_xlpm.plants,{\"1000\",\"2000\",\"5000\"}"), out);
        assertFalse(out.contains("_xlpm.\"2000\""), out);
    }

    @Test
    void switchMonthSepStaysLiteral() {
        String in = "LET(h,raw,sep,1,d,SWITCH(LEFT(h,3),\"jan\",31,\"sep\",30,0),p+d)";
        String out = BnLetFormulaTransform.transformLetXlpm(in);
        assertTrue(out.contains("\"sep\",30"), out);
        assertFalse(out.contains("\"_xlpm.sep\""), out);
    }
}
