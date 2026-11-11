package com.pva.bottleneck;

/**
 * 机种 Sheet 风险列 Excel 公式（POI 二次灌公式等场景用）。
 * PVA 导出由 {@link BnIntegrateExporter} 用 Java 预写文字，不写公式。
 */
final class BnModelRiskFormula {

    private BnModelRiskFormula() {
    }

    static String prodRiskFormula(int blockMainRow, int prodGapRow, int lastWeekCol) {
        return BnRiskFormulaLogic.riskLevel(blockMainRow, BnOutLayout.COL_LT, prodGapRow,
                BnOutLayout.ROW_HDR, BnOutLayout.COL_WEEK_START, lastWeekCol);
    }

    static String ordRiskFormula(int blockMainRow, int ordGapRow, int lastWeekCol) {
        return BnOrdGapRiskFormulaLogic.riskLevel(blockMainRow, BnOutLayout.COL_LT, ordGapRow,
                BnOutLayout.ROW_HDR, BnOutLayout.COL_WEEK_START, lastWeekCol);
    }

    /** @deprecated 使用 {@link #prodRiskFormula} */
    static String riskFormula(int blockMainRow, int prodGapRow, int lastWeekCol) {
        return prodRiskFormula(blockMainRow, prodGapRow, lastWeekCol);
    }
}
