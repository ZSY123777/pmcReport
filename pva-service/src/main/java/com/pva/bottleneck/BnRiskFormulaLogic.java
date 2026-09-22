package com.pva.bottleneck;

/** 风险等级公式（瓶颈汇总备注 / 机种表风险列共用）。 */
final class BnRiskFormulaLogic {

    private BnRiskFormulaLogic() {
    }

    /**
     * 分配前总缺口行判定（基准日 = TODAY()）：
     * 1. 一个月内周区间有负值 → 紧急停线风险
     * 2. 其余周区间有负值 → 高风险预警
     * 3. 月份列且 TODAY()+L/T 落在该月内有负值 → 潜在风险监控
     */
    static String riskLevel(int blockFirstRow, int ltCol, int gapRow, int kindRow, int hdrRow,
                            int weekStartCol, int lastWeekCol) {
        String wL = BnExcelRef.colLetter(weekStartCol);
        String wR = BnExcelRef.colLetter(lastWeekCol);
        String gapR = wL + gapRow + ":" + wR + gapRow;
        String kindR = "$" + wL + "$" + kindRow + ":$" + wR + "$" + kindRow;
        String hdrR = "$" + wL + "$" + hdrRow + ":$" + wR + "$" + hdrRow;
        String lt = "$" + BnExcelRef.colLetter(ltCol) + "$" + blockFirstRow;
        String ltDate = "TODAY()+" + lt;

        String emergency = "SUMPRODUCT((" + kindR + "=" + BnRiskPeriodFlags.KIND_EMERGENCY_WEEK + ")*("
                + gapR + "<0))>0";
        String high = "SUMPRODUCT((" + kindR + "=" + BnRiskPeriodFlags.KIND_HIGH_WEEK + ")*("
                + gapR + "<0))>0";
        String potential = "SUMPRODUCT((" + kindR + "=" + BnRiskPeriodFlags.KIND_MONTH + ")*(" + gapR + "<0)"
                + "*IF(" + kindR + "=" + BnRiskPeriodFlags.KIND_MONTH + ",DATE(YEAR(" + hdrR + "),MONTH("
                + hdrR + "),1)<=" + ltDate + ",0)"
                + "*IF(" + kindR + "=" + BnRiskPeriodFlags.KIND_MONTH + ",EOMONTH(" + hdrR + ",0)>="
                + ltDate + ",0))>0";

        return "IF(" + emergency + ",\"紧急停线风险\",IF(" + high + ",\"高风险预警\",IF(" + potential
                + ",\"潜在风险监控\",\"\")))";
    }
}
