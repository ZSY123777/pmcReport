package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnTailFormulaBuilderTest {

    @Test
    void projLtDemandUsesMainRowOnly() {
        String formula = BnTailFormulaBuilder.projLtDemand(4, 5, 29);
        assertTrue(formula.contains("$S4:$"));
        assertFalse(formula.contains(":AT5"));
    }

    @Test
    void totalLtDemandIncludesOtherRowRange() {
        String formula = BnTailFormulaBuilder.totalLtDemand(4, 5, 29);
        assertTrue(formula.contains("$S4:$AT5"));
        assertTrue(formula.contains("<=$M4"));
    }

    @Test
    void gapDaysMatchesXlsmMinIfPattern() {
        String formula = BnTailFormulaBuilder.gapDays(4, 8, 29);
        assertTrue(formula.contains("MIN(IF($S8:$AT8<0"), formula);
        assertTrue(formula.contains("MAX($S$1:$AT$1,0)"), formula);
        assertTrue(formula.contains("$S$1:$AT$1"), formula);
        assertTrue(formula.contains("-M4"), formula);
    }

    @Test
    void replenQtyUsesXlsmStatusText() {
        String formula = BnTailFormulaBuilder.replenQty("AZ4", "BA4", "AW4", "AX4");
        assertTrue(formula.contains("总需求差异待看"));
        assertTrue(formula.contains("取消/新增/替代"));
        assertTrue(formula.contains("TRUE,0"));
        assertFalse(formula.contains("总需求差异较大"));
    }

    @Test
    void stockKitUsesRdStkOverQty() {
        String formula = BnTailFormulaBuilder.stockKitQty(4, 8);
        assertTrue(formula.contains("SUM(O4:O8)/R4"));
    }

    @Test
    void replCalcSumsOpenStkOnly() {
        String formula = BnTailFormulaBuilder.replCalc(4, 8, "AX4");
        assertTrue(formula.contains("SUM(P4:P8,O4:O8)-AX4"), formula);
        assertFalse(formula.contains("G4:G8"), formula);
    }
}
