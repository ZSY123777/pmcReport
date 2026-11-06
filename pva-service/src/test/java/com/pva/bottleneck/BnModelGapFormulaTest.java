package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 分机种料号块投产/订单缺口公式（含 RD+MFG 库存列）。 */
class BnModelGapFormulaTest {

    @Test
    void prodGapWithContextUsesMfgForGapNotColumnSum() {
        BnExportContext ctx = BnFormulaBuilderTestSupport.stubContext();
        int main = 9;
        int other = 10;
        int arr = 11;
        int ord = 13;
        int colS = BnOutLayout.COL_WEEK_START;
        String f = BnFormulaBuilder.gapProdCumulative(ctx, main, other, arr, ord, colS, BnOutLayout.STK_FAC_1000,
                java.util.List.of("$T$9"));
        org.junit.jupiter.api.Assertions.assertTrue(f.contains("SUM($H") && f.contains("SUM($I"), f);
        org.junit.jupiter.api.Assertions.assertFalse(f.contains("SUM($E"), f);
        org.junit.jupiter.api.Assertions.assertFalse(f.contains("SUM($G"), f);
    }

    @Test
    void prodGapBroadFactoryIncludesRd5000Column() {
        int main = 9;
        int other = 10;
        int arr = 11;
        int ord = 13;
        int colS = BnOutLayout.COL_WEEK_START;
        String f = BnFormulaBuilder.gapProdCumulative(main, other, arr, ord, colS, BnOutLayout.STK_FAC_5000);
        org.junit.jupiter.api.Assertions.assertTrue(f.contains("SUM($E") && f.contains("SUM($G"), f);
    }

    @Test
    void prodGapMatchesUserBlockAtRow9() {
        int main = 9;
        int other = 10;
        int arr = 11;
        int ord = 13;
        int colS = BnOutLayout.COL_WEEK_START;
        int colT = colS + 1;
        String stock = "SUM($Q9:$Q13)+SUM($F9:$F13)+SUM($H9:$H13)+SUM($I9:$I13)";
        assertEquals(
                stock + "-SUM($V9:V10)",
                BnFormulaBuilder.gapProdCumulative(main, other, arr, ord, colS, BnOutLayout.STK_FAC_1000));
        assertEquals(
                stock + "-SUM($V9:W10)",
                BnFormulaBuilder.gapProdCumulative(main, other, arr, ord, colT, BnOutLayout.STK_FAC_1000));
    }

    @Test
    void orderGapMatchesUserBlockAtRow9() {
        int main = 9;
        int other = 10;
        int arr = 11;
        int ord = 13;
        int colS = BnOutLayout.COL_WEEK_START;
        int colT = colS + 1;
        String stock = "SUM($Q9:$Q13)+SUM($F9:$F13)+SUM($H9:$H13)+SUM($I9:$I13)+SUM($R9:$R13)";
        assertEquals(
                stock + "-SUM($V9:V10)+SUM($S9:$S13)",
                BnFormulaBuilder.gapOrdCumulative(main, other, arr, ord, colS, BnOutLayout.STK_FAC_1000));
        assertEquals(
                stock + "-SUM($V9:W10)+SUM($S9:$S13)",
                BnFormulaBuilder.gapOrdCumulative(main, other, arr, ord, colT, BnOutLayout.STK_FAC_1000));
    }
}
