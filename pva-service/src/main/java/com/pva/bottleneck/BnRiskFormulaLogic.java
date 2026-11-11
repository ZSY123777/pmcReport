package com.pva.bottleneck;

/** 风险等级公式（瓶颈汇总备注 / 机种表风险列共用）。 */
final class BnRiskFormulaLogic {

    private BnRiskFormulaLogic() {
    }

    /**
     * 投产缺口 / 汇总总缺口（订单缺口风险见 {@link BnOrdGapRiskFormulaLogic}）。
     * 周列表头含反引号；月份列表头是日期。
     * 1. 周区间与 [今天, 今天+30天] 相交且缺口&lt;0 → 紧急停线风险
     * 2. 其余周列缺口&lt;0 → 高风险预警
     * 3. 月份列缺口&lt;0 且今天+L/T 落在该月 → 潜在风险监控
     */
    static String riskLevel(int ltRow, int ltCol, int gapRow, int hdrRow,
                            int weekStartCol, int lastWeekCol) {
        String wL = BnExcelRef.colLetter(weekStartCol);
        String wR = BnExcelRef.colLetter(lastWeekCol);
        String gapR = wL + gapRow + ":" + wR + gapRow;
        String hdrR = "$" + wL + "$" + hdrRow + ":$" + wR + "$" + hdrRow;
        String lt = "$" + BnExcelRef.colLetter(ltCol) + "$" + ltRow;
        String find = "IFERROR(FIND(CHAR(96)," + hdrR + "),0)";
        String week = "(" + find + ">0)";
        String startD = "IFERROR(DATEVALUE(LEFT(" + hdrR + "," + find + "-1)),0)";
        String endD = "IFERROR(DATEVALUE(MID(" + hdrR + "," + find + "+1,9)),0)";
        String emergency = "SUMPRODUCT(" + week + "*(" + gapR + "<0)*(" + endD + ">=TODAY())*("
                + startD + "<=TODAY()+30))>0";
        String high = "SUMPRODUCT(" + week + "*(" + gapR + "<0))>0";
        String ltDate = "TODAY()+" + lt;
        String potential = "SUMPRODUCT((ISNUMBER(" + hdrR + "))*(" + gapR + "<0)*(DATE(YEAR(" + hdrR
                + "),MONTH(" + hdrR + "),1)<=" + ltDate + ")*(EOMONTH(" + hdrR + ",0)>=" + ltDate + "))>0";
        return "IFERROR(IF(" + emergency + ",\"紧急停线风险\",IF(" + high + ",\"高风险预警\",IF(" + potential
                + ",\"潜在风险监控\",\"\"))),\"\")";
    }
}
