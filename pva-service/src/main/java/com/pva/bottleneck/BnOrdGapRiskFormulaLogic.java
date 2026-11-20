package com.pva.bottleneck;

/**
 * 订单缺口风险 Excel 公式（A 列）。
 *
 * <p><b>与投产风险同口径</b>：读第 1 行「天数」（累计天，随日期自动重算）与 L/T 比较，
 * 不再解析表头文字日期。原实现用 {@code DATEVALUE}/{@code EOMONTH} 逐列拆 {@code 10/15`10/21}，
 * 公式约 700 字符，且外层 {@code IFERROR} 会把任何解析失败吞成空串 —— 表现就是整列空白。</p>
 *
 * <p>分档（缺口为负 + 天数落在窗口内，取最重档）：</p>
 * <ol>
 *   <li><b>高风险</b>：天数 ≤ L/T − 56</li>
 *   <li><b>中风险</b>：L/T − 56 &lt; 天数 ≤ L/T − 28</li>
 *   <li><b>低风险</b>：L/T − 28 &lt; 天数 &lt; L/T − 14</li>
 * </ol>
 */
final class BnOrdGapRiskFormulaLogic {

    private BnOrdGapRiskFormulaLogic() {
    }

    /**
     * @param ltRow      L/T 所在行（块首行，L/T 为块级合并值）
     * @param ltCol      L/T 所在列
     * @param ordGapRow  订单缺口行
     * @param ltDaysRow  第 1 行「天数」累计行（与投产风险共用）
     */
    static String riskLevel(int ltRow, int ltCol, int ordGapRow, int ltDaysRow,
                            int weekStartCol, int lastWeekCol) {
        String wL = BnExcelRef.colLetter(weekStartCol);
        String wR = BnExcelRef.colLetter(lastWeekCol);
        String lt = "$" + BnExcelRef.colLetter(ltCol) + "$" + ltRow;
        String gapR = wL + ordGapRow + ":" + wR + ordGapRow;
        String daysR = wL + ltDaysRow + ":" + wR + ltDaysRow;
        String neg = "(" + gapR + "<0)";
        int d14 = BnOrdGapRiskCalendar.DAYS_LOW_BEFORE_LT;
        int d28 = BnOrdGapRiskCalendar.DAYS_LOW_OUTER;
        int d56 = BnOrdGapRiskCalendar.DAYS_HIGH_BEFORE_LT;
        // 天数行是数值（L/T 闸门），月列/周列都有值，不需要再按表头类型分周/月
        String high = "SUMPRODUCT(" + neg + "*(" + daysR + "<=" + lt + "-" + d56 + "))>0";
        String med = "SUMPRODUCT(" + neg + "*(" + daysR + ">" + lt + "-" + d56
                + ")*(" + daysR + "<=" + lt + "-" + d28 + "))>0";
        String low = "SUMPRODUCT(" + neg + "*(" + daysR + ">" + lt + "-" + d28
                + ")*(" + daysR + "<" + lt + "-" + d14 + "))>0";
        return "IFERROR(IF(" + high + ",\"" + BnOrdGapRiskLabels.HIGH + "\",IF(" + med + ",\""
                + BnOrdGapRiskLabels.MEDIUM + "\",IF(" + low + ",\"" + BnOrdGapRiskLabels.LOW
                + "\",\"\"))),\"\")";
    }
}
