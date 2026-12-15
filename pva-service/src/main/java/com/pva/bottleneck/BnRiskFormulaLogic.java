package com.pva.bottleneck;

/** 风险等级公式（瓶颈汇总备注 / 机种表风险列共用）。 */
final class BnRiskFormulaLogic {

    private BnRiskFormulaLogic() {
    }

    /**
     * 投产缺口 / 汇总总缺口（订单缺口风险见 {@link BnOrdGapRiskFormulaLogic}）。
     *
     * <p>表头行里：周列是含反引号的文本，月列是日期数值。据此直接分档，<b>不依赖任何辅助行</b>
     * （原先想用第 5 行类型标记，但那行已被数据块占用）。</p>
     *
     * <p>关键点：{@code ISNUMBER(FIND("`",区域))} 在 SUMPRODUCT 内会逐列求值成 TRUE/FALSE 数组，
     * 不能用 {@code IFERROR(FIND(...),0)>0} —— 那样会把整个区域压成一个标量，导致结果恒为 0。</p>
     *
     * <ol>
     *   <li><b>紧急停线风险</b>：周列缺口 &lt; 0，且累计天数 ≤ 30（不看 L/T）</li>
     *   <li><b>高风险预警</b>：其余周列缺口 &lt; 0（拆周缺料，不看 L/T）。L/T 很短、L/T 内没有缺口时仍算拆周</li>
     *   <li><b>潜在风险监控</b>：月列缺口 &lt; 0，且累计天数 ≤ L/T</li>
     * </ol>
     *
     * <p>优先级：一个月内 &gt; 拆周 &gt; L/T。同一周不会同时报两档。</p>
     *
     * @param ltDaysRow 天数累计行。30 天闸门和高风险不看 L/T；潜在风险仍用它和 L/T 比较
     */
    static String riskLevel(int ltRow, int ltCol, int gapRow, int hdrRow, int ltDaysRow,
                            int weekStartCol, int lastWeekCol) {
        String wL = BnExcelRef.colLetter(weekStartCol);
        String wR = BnExcelRef.colLetter(lastWeekCol);
        String gapR = wL + gapRow + ":" + wR + gapRow;
        String hdrR = "$" + wL + "$" + hdrRow + ":$" + wR + "$" + hdrRow;
        String daysR = wL + ltDaysRow + ":" + wR + ltDaysRow;
        String lt = "$" + BnExcelRef.colLetter(ltCol) + "$" + ltRow;
        // 逐列判定周/月：周列含反引号。必须是布尔数组，不能包 IFERROR
        String isWeek = "ISNUMBER(FIND(CHAR(96)," + hdrR + "))";
        String isMonth = "ISNUMBER(" + hdrR + ")";
        String neg = "(" + gapR + "<0)";
        String inLt = "(" + daysR + "<=" + lt + ")";
        // 紧急停线：周列、缺口<0、累计天数 ≤ 30。不看 L/T
        String emergency = "SUMPRODUCT(" + isWeek + "*" + neg + "*(" + daysR + "<=30))>0";
        // 拆周缺料：周列缺口<0 即高风险，不看 L/T。30 天内的周由上面的 IF 先判成紧急停线
        String high = "SUMPRODUCT(" + isWeek + "*" + neg + ")>0";
        // 潜在风险：月列、缺口<0、且累计天数 ≤ L/T
        String potential = "SUMPRODUCT(" + isMonth + "*" + neg + "*" + inLt + ")>0";
        return "IFERROR(IF(" + emergency + ",\"紧急停线风险\",IF(" + high + ",\"高风险预警\",IF(" + potential
                + ",\"潜在风险监控\",\"\"))),\"\")";
    }

    /** 兼容旧签名（无类型标记行/天数行）：退回按表头文字判断，仅测试与旧路径使用。 */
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
        String ltDate = "TODAY()+" + lt;
        String emergency = "SUMPRODUCT(" + week + "*(" + gapR + "<0)*(" + endD + ">=TODAY())*("
                + startD + "<=TODAY()+30))>0";
        String high = "SUMPRODUCT(" + week + "*(" + gapR + "<0))>0";
        String potential = "SUMPRODUCT((ISNUMBER(" + hdrR + "))*(" + gapR + "<0)*(DATE(YEAR(" + hdrR
                + "),MONTH(" + hdrR + "),1)<=" + ltDate + ")*(EOMONTH(" + hdrR + ",0)>=" + ltDate + "))>0";
        return "IFERROR(IF(" + emergency + ",\"紧急停线风险\",IF(" + high + ",\"高风险预警\",IF(" + potential
                + ",\"潜在风险监控\",\"\"))),\"\")";
    }
}
