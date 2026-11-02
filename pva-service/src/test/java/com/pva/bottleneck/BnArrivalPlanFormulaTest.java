package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnArrivalPlanFormulaTest {

    @Test
    void summaryAndModelShareCappedArrivalLookup() {
        int weekCol = BnOutLayout.COL_WEEK_START;
        String modelF = BnFormulaBuilder.arrivalWeekIndexed(10, weekCol, 12, BnOutLayout.COL_PN,
                BnOutLayout.ROW_HDR);
        String summaryF = BnSummaryFormulaBuilder.arrivalWeekIndexed(10, weekCol, 12);
        assertTrue(modelF.contains(BnArrivalPlan.CAP_MARKER), modelF);
        assertTrue(modelF.contains(BnSheetNames.ARRIVAL_PLAN + "!$A:$A"), modelF);
        assertFalse(modelF.contains("LET("), modelF);
        assertFalse(summaryF.contains("LET("), summaryF);
        assertTrue(modelF.contains("IFERROR(MATCH("), modelF);
        assertTrue(modelF.contains(BnSheetNames.ARRIVAL_PLAN + "!$B$2:INDEX(" + BnSheetNames.ARRIVAL_PLAN),
                modelF);
    }

    @Test
    void capMarkerTextAndHelperFormula() {
        assertTrue(BnArrivalPlan.isCapMarker(BnArrivalPlan.CAP_MARKER));
        assertTrue(BnArrivalPlan.isCapMarker("以上此列填充"));
        String ab1 = BnArrivalPlan.lastDataRowMatchExpr("'" + BnSheetNames.ARRIVAL_PLAN + "'");
        assertTrue(ab1.contains(BnArrivalPlan.CAP_MARKER), ab1);
        assertTrue(ab1.contains("以上此列填充"), ab1);
    }
}
