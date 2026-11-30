package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnTailFormulaBuilderTest {

    @Test
    void projLtDemandUsesMainRowOnly() {
        String formula = BnTailFormulaBuilder.projLtDemand(4, 5, 29);
        assertTrue(formula.contains("$W4:$"), formula);
        assertFalse(formula.contains(":AY5"), formula);
        assertTrue(formula.contains("<=R4"), formula);
    }

    @Test
    void totalLtDemandIncludesOtherRowRange() {
        String formula = BnTailFormulaBuilder.totalLtDemand(4, 5, 29);
        assertTrue(formula.contains("$W4:$AY5"), formula);
        assertTrue(formula.contains("<=R4"), formula);
    }

    @Test
    void gapDaysMatchesXlsmMinIfPattern() {
        String formula = BnTailFormulaBuilder.gapDays(4, 8, 29);
        assertTrue(formula.contains("MIN(($W8:$AY8<0)"), formula);
        assertTrue(formula.contains(">=0)*99999"), formula);
        assertTrue(formula.contains("$W$1:$AY$1"), formula);
        assertTrue(formula.contains("-R4"), formula);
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
    void stockKitUsesRdStkBlockOverQtyBlockSum() {
        String formula = BnTailFormulaBuilder.stockKitQty(4, 6, 8);
        assertTrue(formula.contains("SUM(S4:S8)"), formula);
        assertTrue(formula.contains("SUM($V4:$V5)"), formula);
        assertFalse(formula.contains("N(K4)"), formula);
        assertFalse(formula.contains("COUNTIFS"), formula);
        assertFalse(formula.contains("SUMPRODUCT"), formula);
    }

    @Test
    void replCalcSumsOpenStkOnly() {
        String formula = BnTailFormulaBuilder.replCalc(4, 8, "AX4");
        assertTrue(formula.contains("SUM(T4:T8,S4:S8)-AX4"), formula);
        assertFalse(formula.contains("G4:G8"), formula);
    }
}
