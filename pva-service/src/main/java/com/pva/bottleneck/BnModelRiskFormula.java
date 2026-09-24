package com.pva.bottleneck;

/** 机种 Sheet 风险列：与瓶颈汇总同一套判定逻辑。 */
final class BnModelRiskFormula {

    private BnModelRiskFormula() {
    }

    static String riskFormula(int blockMainRow, int orderGapRow, int lastWeekCol) {
        return BnRiskFormulaLogic.riskLevel(blockMainRow, BnOutLayout.COL_LT, orderGapRow,
                BnOutLayout.ROW_RISK_KIND, BnOutLayout.ROW_HDR,
                BnOutLayout.COL_WEEK_START, lastWeekCol);
    }
}
