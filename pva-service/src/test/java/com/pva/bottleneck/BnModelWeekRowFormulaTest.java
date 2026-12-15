package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 对齐 bn-summary-ref-tail.xlsm 666 sheet 100-0021 块第 5–6 行周列公式形态。 */
class BnModelWeekRowFormulaTest {

    @Test
    void otherModelUsesPnAndModelCellRefs() {
        BnExportContext ctx = BnExportContext.testInstance(
                new BnExportBounds(100, 80, 200, 150, 60, 40),
                java.util.List.of("12/1~12/7", "12/8~12/14"));
        int mainRow = 4;
        int outCol = BnOutLayout.COL_WEEK_START;
        String f = BnFormulaBuilder.rdOtherWeekForMaterial(ctx, outCol, mainRow, "$Q4", false,
                java.util.List.of("100-0021"));
        assertTrue(f.contains("I4"), f);
        assertTrue(f.contains("<>\"&$Q4"), f);
        assertTrue(f.contains("SUMIFS"), f);
    }

    @Test
    void arrivalUsesIndexedMatchOnPnRowAndWeekHeader() {
        int mainRow = 4;
        int weekCol = BnOutLayout.COL_WEEK_START;
        String f = BnFormulaBuilder.arrivalWeekForModelBlock(mainRow, weekCol, 12, BnOutLayout.COL_PN,
                BnOutLayout.ROW_HDR, false, java.util.List.of("100-0021"));
        assertTrue(f.contains("MATCH($I$4"), f);
        assertTrue(f.contains(BnExcelRef.addrAbsCol(weekCol, BnOutLayout.ROW_HDR)), f);
        assertTrue(f.contains(BnArrivalPlan.lastDataRowRef()), f);
        assertFalse(f.contains("MATCH(" + BnExcelRef.lit(BnArrivalPlan.CAP_MARKER)), f);
        assertTrue(f.contains("LET("), f);
        assertTrue(f.contains("IFERROR(IF(c<1,0,INDEX("), f);
        assertTrue(f.contains(BnSheetNames.ARRIVAL_PLAN + "!$B$2:INDEX(" + BnSheetNames.ARRIVAL_PLAN), f);
        assertEquals(f, BnFormulaBuilder.arrivalWeekIndexed(mainRow, weekCol, 12, BnOutLayout.COL_PN,
                BnOutLayout.ROW_HDR));
    }

    @Test
    void arrivalSumsAltGroupMembersLiterals() {
        int weekCol = BnOutLayout.COL_WEEK_START;
        String f = BnFormulaBuilder.arrivalWeekSumForMembers(java.util.List.of("PN-A", "PN-B"), weekCol, 8);
        assertTrue(f.contains("\"PN-A\""), f);
        assertTrue(f.contains("\"PN-B\""), f);
        assertTrue(f.contains("+"), f);
        assertTrue(f.contains(BnExcelRef.addrAbsCol(weekCol, BnOutLayout.ROW_HDR)), f);
    }

    /** 需求汇总表头在第 7 行。对第 2 行会 MATCH 空单元格，三颗料到料加总变成 0。 */
    @Test
    void summaryArrivalSumsMembersAgainstHeaderRow() {
        int weekCol = BnSummaryLayout.COL_WEEK_START;
        String f = BnFormulaBuilder.arrivalWeekSumForMembers(java.util.List.of("140-1473", "140-1694", "140-1319"),
                weekCol, 8, BnSummaryLayout.ROW_HDR);
        assertTrue(f.contains("\"140-1473\""), f);
        assertTrue(f.contains("\"140-1694\""), f);
        assertTrue(f.contains("\"140-1319\""), f);
        assertTrue(f.contains(BnExcelRef.addrAbsCol(weekCol, BnSummaryLayout.ROW_HDR)), f);
        assertFalse(f.contains(BnExcelRef.addrAbsCol(weekCol, BnOutLayout.ROW_HDR)), f);
    }
}
