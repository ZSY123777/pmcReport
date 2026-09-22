package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnTailFormulaBuilderTest {

    @Test
    void projLtDemandUsesMainRowOnly() {
        String formula = BnTailFormulaBuilder.projLtDemand(10, 11, 12);
        assertTrue(formula.contains("$S10:$"));
        assertFalse(formula.contains("$S11:$"));
        assertFalse(formula.contains("+$S11"));
    }

    @Test
    void totalLtDemandIncludesOtherRow() {
        String formula = BnTailFormulaBuilder.totalLtDemand(10, 11, 12);
        assertTrue(formula.contains("$S10:$"));
        assertTrue(formula.contains("$S11:$"));
        assertTrue(formula.contains("+$S11"));
    }

    @Test
    void gapDaysUsesFilterLetMinNeg() {
        String formula = BnTailFormulaBuilder.gapDays(4, 8, 29);
        assertTrue(formula.contains("COUNTIF($S8:$"), formula);
        assertTrue(formula.contains("LET(neg,_xlfn.FILTER($S$1:$"), formula);
        assertTrue(formula.contains("IFERROR(MIN(neg)-N($M$4)"), formula);
        assertTrue(formula.contains("IFERROR(MAX($S$1:$"), formula);
        assertFalse(formula.contains("AGGREGATE"), formula);
    }

    @Test
    void gapDaysSanitizesToXlfnLetAndXlpmVars() {
        String stored = BnOoxmlFormulaSanitizer.prepareForStorage(
                BnTailFormulaBuilder.gapDays(4, 8, 29));
        assertTrue(stored.contains("_xlfn.FILTER"), stored);
        assertTrue(stored.contains("_xlfn.LET"), stored);
        assertTrue(stored.contains("_xlpm.neg"), stored);
        assertTrue(stored.contains("_xlpm.ret"), stored);
        assertFalse(stored.contains("@"), stored);
    }

    @Test
    void ltDemandUsesFirstLtLine() {
        String formula = BnTailFormulaBuilder.projLtDemand(10, 11, 12);
        assertTrue(formula.contains("FIND(CHAR(10)"));
    }

    @Test
    void replenQtyReturnsOkWhenNoReplenishment() {
        String formula = BnTailFormulaBuilder.replenQty("AV10", "AW10", "AX10", "AY10");
        assertTrue(formula.contains("AND(av>0,aw>0),\"ok\""));
        assertTrue(formula.contains("TRUE,\"ok\""));
    }
}
