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
        // 截止行只引用到料计划!$AB$1；不再在每格内嵌 MATCH(标记,$A:$A)
        assertTrue(modelF.contains(BnArrivalPlan.lastDataRowRef()), modelF);
        assertFalse(modelF.contains("MATCH(" + BnExcelRef.lit(BnArrivalPlan.CAP_MARKER)), modelF);
        assertFalse(modelF.contains("MATCH(" + BnSheetNames.ARRIVAL_PLAN + "!$A:$A,0)"), modelF);
        assertTrue(modelF.contains("LET("), modelF);
        assertTrue(summaryF.contains(BnArrivalPlan.lastDataRowRef()), summaryF);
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
        assertTrue(ab1.contains("$A:$A"), ab1);
    }
}
