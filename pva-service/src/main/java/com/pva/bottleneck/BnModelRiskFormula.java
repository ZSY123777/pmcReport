package com.pva.bottleneck;

/**
 * 机种 Sheet 风险列 Excel 公式。
 * PVA 导出整组每行都写同一条公式，再合并，保证筛选按同一档风险整组留下。
 */
final class BnModelRiskFormula {

    private BnModelRiskFormula() {
    }

    static String prodRiskFormula(int blockMainRow, int prodGapRow, int lastWeekCol) {
        // 表头行区分周/月 + 第 1 行天数做 L/T 闸门，不依赖任何辅助行
        return BnRiskFormulaLogic.riskLevel(blockMainRow, BnOutLayout.COL_LT, prodGapRow,
                BnOutLayout.ROW_HDR, BnOutLayout.ROW_LT_DAYS,
                BnOutLayout.COL_WEEK_START, lastWeekCol);
    }

    static String ordRiskFormula(int blockMainRow, int ordGapRow, int lastWeekCol) {
        return BnOrdGapRiskFormulaLogic.riskLevel(blockMainRow, BnOutLayout.COL_LT, ordGapRow,
                BnOutLayout.ROW_LT_DAYS, BnOutLayout.COL_WEEK_START, lastWeekCol);
    }

    /** @deprecated 使用 {@link #prodRiskFormula} */
    static String riskFormula(int blockMainRow, int prodGapRow, int lastWeekCol) {
        return prodRiskFormula(blockMainRow, prodGapRow, lastWeekCol);
    }
}
