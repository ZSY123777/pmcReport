package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 分机种料号块投产/订单缺口公式（与用户模板 S12 一致）。 */
class BnModelGapFormulaTest {

    @Test
    void prodGapMatchesUserBlockAtRow9() {
        int main = 9;
        int other = 10;
        int arr = 11;
        int ord = 13;
        int colS = BnOutLayout.COL_WEEK_START;
        int colT = colS + 1;
        assertEquals(
                "SUM($O9:$O13)+SUM($F9:$F13)+SUM($E9:$E13)-SUM($S9:S10)+SUM($S11:S11)",
                BnFormulaBuilder.gapProdCumulative(main, other, arr, ord, colS, BnOutLayout.STK_FAC_1000));
        assertEquals(
                "SUM($O9:$O13)+SUM($F9:$F13)+SUM($E9:$E13)-SUM($S9:T10)+SUM($S11:T11)",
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
        assertEquals(
                "SUM($O9:$P13)+SUM($F9:$F13)+SUM($E9:$E13)-SUM($S9:S10)+SUM($G9:$G13)+SUM($S11:S11)",
                BnFormulaBuilder.gapOrdCumulative(main, other, arr, ord, colS, BnOutLayout.STK_FAC_1000));
        assertEquals(
                "SUM($O9:$P13)+SUM($F9:$F13)+SUM($E9:$E13)-SUM($S9:T10)+SUM($G9:$G13)+SUM($S11:T11)",
                BnFormulaBuilder.gapOrdCumulative(main, other, arr, ord, colT, BnOutLayout.STK_FAC_1000));
    }
}
