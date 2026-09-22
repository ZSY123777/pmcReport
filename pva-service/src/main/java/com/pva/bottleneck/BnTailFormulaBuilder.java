package com.pva.bottleneck;

/**
 * 机种 Sheet 尾部列公式（缺料天数、L/T 需求、补单核算等）。
 */
public final class BnTailFormulaBuilder {

    private BnTailFormulaBuilder() {
    }

    /**
     * 缺料天数：订单缺口首次为负对应「天数」行 − L/T；无缺口时用最大天数 − L/T（可为负，格式标红）。
     */
    public static String gapDays(int mainRow, int ordRow, int weekCount) {
        int periodEndCol = BnOutLayout.periodEndCol(weekCount);
        if (periodEndCol < BnOutLayout.COL_WEEK_START) {
            periodEndCol = BnOutLayout.COL_WEEK_START;
        }
        String firstWC = BnExcelRef.colLetter(BnOutLayout.COL_WEEK_START);
        String lastWC = BnExcelRef.colLetter(periodEndCol);
        String ltAddr = BnExcelRef.addrAbs(BnOutLayout.COL_LT, mainRow);
        String ordRng = "$" + firstWC + ordRow + ":$" + lastWC + ordRow;
        String ltDaysRng = "$" + firstWC + "$" + BnOutLayout.ROW_LT_DAYS + ":$" + lastWC + "$" + BnOutLayout.ROW_LT_DAYS;
        String negBranch = "LET(neg,_xlfn.FILTER(" + ltDaysRng + "," + ordRng + "<0),ret,IFERROR(MIN(neg)-N("
                + ltAddr + "),0),ret)";
        String posBranch = "IFERROR(MAX(" + ltDaysRng + ")-N(" + ltAddr + "),0)";
        return "IF(COUNTIF(" + ordRng + ",\"<0\")>0," + negBranch + "," + posBranch + ")";
    }

    /** 项目需求 L/T：仅汇总本机种「机型」行（mainRow）在 L/T 窗口内的周量。 */
    public static String projLtDemand(int mainRow, int otherRow, int weekCount) {
        return ltDemand(mainRow, otherRow, weekCount, false);
    }

    /** 总需求 L/T：本机种「机型」行 + 「其他机种」行（mainRow + otherRow）在 L/T 窗口内的周量之和。 */
    public static String totalLtDemand(int mainRow, int otherRow, int weekCount) {
        return ltDemand(mainRow, otherRow, weekCount, true);
    }

    private static String ltDemand(int mainRow, int otherRow, int weekCount, boolean includeOther) {
        int periodEndCol = BnOutLayout.periodEndCol(weekCount);
        String firstWC = BnExcelRef.colLetter(BnOutLayout.COL_WEEK_START);
        String lastWC = BnExcelRef.colLetter(periodEndCol);
        String ltAddr = BnExcelRef.addr(BnOutLayout.COL_LT, mainRow);
        String ltDaysRng = "$" + firstWC + "$" + BnOutLayout.ROW_LT_DAYS + ":$" + lastWC + "$" + BnOutLayout.ROW_LT_DAYS;
        String mainRng = "$" + firstWC + mainRow + ":$" + lastWC + mainRow;
        String firstLt = firstLtDays(ltAddr);
        if (includeOther) {
            String otherRng = "$" + firstWC + otherRow + ":$" + lastWC + otherRow;
            return "SUMPRODUCT((" + ltDaysRng + "<" + firstLt + ")*(" + mainRng + "+" + otherRng + "))";
        }
        return "SUMPRODUCT((" + ltDaysRng + "<" + firstLt + ")*" + mainRng + ")";
    }

    public static String replCalc(int mainRow, int ordRow, String ltDemandAddr) {
        String stk = BnExcelRef.colLetter(BnOutLayout.COL_RD_STK);
        String open = BnExcelRef.colLetter(BnOutLayout.COL_RD_OPEN);
        String opr = BnExcelRef.colLetter(BnOutLayout.COL_RD_OPR);
        String sum = "SUM($" + stk + mainRow + ":$" + stk + ordRow + ")+SUM($" + open + mainRow + ":$" + open + ordRow
                + ")+SUM($" + opr + mainRow + ":$" + opr + ordRow + ")";
        return sum + "-" + ltDemandAddr;
    }

    public static String replenQty(String projReplAddr, String totalReplAddr, String moqAddr, String projLtAddr) {
        return "LET("
                + "av," + projReplAddr + ","
                + "aw," + totalReplAddr + ","
                + "at," + projLtAddr + ","
                + "step," + moqAddr + ","
                + "valNeg,ABS(ROUNDUP(MAX(av,aw),0)),"
                + "rndNeg,IF(step>0,CEILING(valNeg,step),ROUNDUP(valNeg,0)),"
                + "rndAt,IF(step>0,CEILING(at,step),ROUNDUP(at,0)),"
                + "IFS("
                + "AND(av<0,aw<0),rndNeg,"
                + "AND(av>0,aw<0),IF(-aw<at,\"总需求差异较大\",rndAt),"
                + "AND(av>0,aw>0),\"ok\","
                + "av=0,IF(aw=0,\"缺料/待料/待确认\",\"无\"),"
                + "TRUE,\"ok\""
                + "))";
    }

    public static String stockKitQty(int mainRow, int ordRow) {
        String stk = BnExcelRef.colLetter(BnOutLayout.COL_RD_STK);
        String qtyAddr = BnExcelRef.addr(BnOutLayout.COL_QTY, mainRow);
        String overAddr = BnExcelRef.addr(BnOutLayout.COL_OVER_ISSUE, mainRow);
        String effQty = qtyAddr + "*(1+N(" + overAddr + "))";
        return "IF(" + effQty + "=0,\"\",SUM($" + stk + mainRow + ":$" + stk + ordRow + ")/(" + effQty + "))";
    }

    public static String ltRatio(String projLtAddr, String totalLtAddr) {
        return "IF(" + totalLtAddr + "=0,\"\"," + projLtAddr + "/" + totalLtAddr + ")";
    }

    /** 大替代组合并格：取 L/T 首行数值。 */
    private static String firstLtDays(String ltAddr) {
        return "IFERROR(VALUE(TRIM(LEFT(" + ltAddr + "&CHAR(10),FIND(CHAR(10)," + ltAddr + "&CHAR(10))-1))),0)";
    }

    private static final String NL = ",";
}
