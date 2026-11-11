package com.pva.bottleneck;

/**
 * 订单缺口风险 Excel 公式：{@code TODAY()+L/T} 为截止日，读表头区间结束日（与第 1 行累计天数无关）。
 * 任一 qualifying 列为负：先判高再中再低（同口径多列并存取最重档）。
 */
final class BnOrdGapRiskFormulaLogic {

    private BnOrdGapRiskFormulaLogic() {
    }

    static String riskLevel(int ltRow, int ltCol, int ordGapRow, int hdrRow,
                            int weekStartCol, int lastWeekCol) {
        String wL = BnExcelRef.colLetter(weekStartCol);
        String wR = BnExcelRef.colLetter(lastWeekCol);
        String lt = "$" + BnExcelRef.colLetter(ltCol) + "$" + ltRow;
        String ltEnd = "(TODAY()+" + lt + ")";
        String gapR = wL + ordGapRow + ":" + wR + ordGapRow;
        String hdrR = "$" + wL + "$" + hdrRow + ":$" + wR + "$" + hdrRow;
        String find = "IFERROR(FIND(CHAR(96)," + hdrR + "),0)";
        String week = "(" + find + ">0)";
        String endW = "IFERROR(DATEVALUE(MID(" + hdrR + "," + find + "+1,9)),0)";
        String endM = "IFERROR(EOMONTH(" + hdrR + ",0),0)";
        String endD = "IF(" + week + "," + endW + "," + endM + ")";
        String neg = "(" + gapR + "<0)";
        String eligible = neg + "*(" + endD + ">0)*(" + endD + "<=" + ltEnd + ")";
        int d14 = BnOrdGapRiskCalendar.DAYS_LOW_BEFORE_LT;
        int d28 = BnOrdGapRiskCalendar.DAYS_LOW_OUTER;
        int d56 = BnOrdGapRiskCalendar.DAYS_HIGH_BEFORE_LT;
        String lowBand = eligible + "*(" + endD + ">" + ltEnd + "-" + d28 + ")*(" + endD + "<" + ltEnd + "-" + d14 + ")";
        String medBand = eligible + "*(" + endD + ">" + ltEnd + "-" + d56 + ")*(" + endD + "<=" + ltEnd + "-" + d28 + ")";
        String highBand = eligible + "*(" + endD + "<=" + ltEnd + "-" + d56 + ")";
        String high = "SUMPRODUCT(" + highBand + ")>0";
        String med = "SUMPRODUCT(" + medBand + ")>0";
        String low = "SUMPRODUCT(" + lowBand + ")>0";
        return "IFERROR(IF(" + high + ",\"" + BnOrdGapRiskLabels.HIGH + "\",IF(" + med + ",\""
                + BnOrdGapRiskLabels.MEDIUM + "\",IF(" + low + ",\"" + BnOrdGapRiskLabels.LOW + "\",\"\"))),\"\")";
    }
}
