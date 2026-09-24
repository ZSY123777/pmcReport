package com.pva.bottleneck;

/**
 * 分机种 Sheet 尾部列公式（对齐参考 xlsm {@code docs/samples/bn-summary-ref-tail.xlsm}）。
 * 导出时在 {@link BnIntegrateExporter} 写入，不经 poi-service。
 */
public final class BnTailFormulaBuilder {

    private BnTailFormulaBuilder() {
    }

    /**
     * 缺料天数（数组公式，对齐 666/100-0021）：
     * {@code MIN(IF(订单缺口<0,天数行,MAX(天数行,0)))-L/T}。
     */
    public static String gapDays(int mainRow, int ordRow, int weekCount) {
        PeriodRange pr = periodRange(weekCount);
        String ltDaysRng = pr.ltDaysAbs();
        String ordRng = pr.weekRowAbs(ordRow);
        String ltAddr = BnExcelRef.addr(BnOutLayout.COL_LT, mainRow);
        return "MIN(IF(" + ordRng + "<0," + ltDaysRng + ",MAX(" + ltDaysRng + ",0)))-" + ltAddr;
    }

    /** 项目需求 L/T（数组公式）。 */
    public static String projLtDemand(int mainRow, int otherRow, int weekCount) {
        PeriodRange pr = periodRange(weekCount);
        String ltAddr = BnExcelRef.addr(BnOutLayout.COL_LT, mainRow);
        String mainRng = pr.weekRowRel(mainRow);
        return "SUMPRODUCT((" + pr.ltDaysAbs() + "<=" + ltAddr + ")*(" + mainRng + "))";
    }

    /** 总需求 L/T（数组公式）：机型行 + 其他机种行。 */
    public static String totalLtDemand(int mainRow, int otherRow, int weekCount) {
        PeriodRange pr = periodRange(weekCount);
        String ltAddr = BnExcelRef.addr(BnOutLayout.COL_LT, mainRow);
        String bothRng = pr.weekRowsRel(mainRow, otherRow);
        return "SUMPRODUCT((" + pr.ltDaysAbs() + "<=" + ltAddr + ")*(" + bothRng + "))";
    }

    /** 项目/总需求补单核算：{@code SUM(RD未清+RD库存 块) − L/T 需求}（不含 OPR，对齐 666/100-0021）。 */
    public static String replCalc(int mainRow, int ordRow, String ltDemandAddr) {
        return stkOpenBlockSum(mainRow, ordRow) + "-" + ltDemandAddr;
    }

    /** 补单数量（数组公式，IFS）。 */
    public static String replenQty(String projReplAddr, String totalReplAddr, String moqAddr, String projLtAddr) {
        return "_xlfn.IFS("
                + "AND(" + projReplAddr + "<0," + totalReplAddr + "<0),"
                + "CEILING(ABS(ROUNDUP(MAX(" + projReplAddr + "," + totalReplAddr + "),0))," + moqAddr + "),"
                + "AND(" + projReplAddr + ">0," + totalReplAddr + "<0),"
                + "IF(-" + totalReplAddr + "<" + projLtAddr + ",\"总需求差异待看\",CEILING(" + projLtAddr + "," + moqAddr + ")),"
                + "AND(" + projReplAddr + ">0," + totalReplAddr + ">0),\"ok\","
                + projReplAddr + "=0,IF(" + totalReplAddr + "=0,\"取消/新增/替代\",\"无\"),"
                + "TRUE,0)";
    }

    /** 库存齐套数量：{@code SUM(RD库存-1000 块)/用量}（对齐 666/100-0021）。 */
    public static String stockKitQty(int mainRow, int ordRow) {
        String stk = BnExcelRef.colLetter(BnOutLayout.COL_RD_STK);
        String qtyAddr = BnExcelRef.addr(BnOutLayout.COL_QTY, mainRow);
        return "(SUM(" + stk + mainRow + ":" + stk + ordRow + "))/" + qtyAddr;
    }

    public static String ltRatio(String projLtAddr, String totalLtAddr) {
        return projLtAddr + "/" + totalLtAddr;
    }

    /** 尾部列中需按 xlsm 落盘为单格数组公式的列（缺料天数…补单数量，共 7 列）。 */
    public static boolean isArrayTailColumn(int tailOffset) {
        return tailOffset >= 0 && tailOffset <= 6;
    }

    private static String stkOpenBlockSum(int mainRow, int ordRow) {
        String stk = BnExcelRef.colLetter(BnOutLayout.COL_RD_STK);
        String open = BnExcelRef.colLetter(BnOutLayout.COL_RD_OPEN);
        return "SUM(" + open + mainRow + ":" + open + ordRow + "," + stk + mainRow + ":" + stk + ordRow + ")";
    }

    private static PeriodRange periodRange(int weekCount) {
        int periodEndCol = BnOutLayout.periodEndCol(weekCount);
        if (periodEndCol < BnOutLayout.COL_WEEK_START) {
            periodEndCol = BnOutLayout.COL_WEEK_START;
        }
        return new PeriodRange(BnOutLayout.COL_WEEK_START, periodEndCol);
    }

    private static final class PeriodRange {
        private final String firstWC;
        private final String lastWC;

        PeriodRange(int startCol, int endCol) {
            this.firstWC = BnExcelRef.colLetter(startCol);
            this.lastWC = BnExcelRef.colLetter(endCol);
        }

        String ltDaysAbs() {
            return "$" + firstWC + "$" + BnOutLayout.ROW_LT_DAYS + ":$" + lastWC + "$" + BnOutLayout.ROW_LT_DAYS;
        }

        String weekRowAbs(int row) {
            return "$" + firstWC + row + ":$" + lastWC + row;
        }

        String weekRowRel(int row) {
            return "$" + firstWC + row + ":$" + lastWC + row;
        }

        String weekRowsRel(int mainRow, int otherRow) {
            return "$" + firstWC + mainRow + ":$" + lastWC + otherRow;
        }
    }
}
