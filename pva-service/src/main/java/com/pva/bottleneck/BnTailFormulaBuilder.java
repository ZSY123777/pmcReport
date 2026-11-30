package com.pva.bottleneck;

/**
 * 分机种 Sheet 尾部列公式（对齐参考 xlsm {@code docs/samples/bn-summary-ref-tail.xlsm}）。
 * 导出时在 {@link BnIntegrateExporter} 写入，不经 poi-service。
 */
public final class BnTailFormulaBuilder {

    private BnTailFormulaBuilder() {
    }

    /**
     * 缺料天数：{@code MIN(IF(投产缺口<0,天数行,MAX(天数行,0)))-L/T}。
     *
     * <p><b>不用 CSE 数组公式</b>：这些尾部列被纵向合并（{@code mergeCell AV5:AV10}），
     * 而 Excel 不允许<b>合并单元格内使用 {@code t="array"} 数组公式</b> ——
     * 打开时会把整条公式当损坏记录删掉（现场表现为 sheet12/13/14 的公式被删除）。
     * 改用 {@code SUMPRODUCT} 版 MIN IF，普通公式即可正确按数组求值。</p>
     *
     * <p>等价写法：{@code MIN(...)} 换成
     * {@code SUMPRODUCT(MIN(IF(...)))} 在旧版 Excel 仍会退化，
     * 因此用「缺口为负的最小天数」= {@code MIN(IF(...))} 的等价变形：
     * 先取 {@code (缺口<0)*天数 + (缺口>=0)*极大值} 的最小值。</p>
     */
    public static String gapDays(int mainRow, int ordRow, int weekCount) {
        PeriodRange pr = periodRange(weekCount);
        String ltDaysRng = pr.ltDaysAbs();
        String ordRng = pr.weekRowAbs(ordRow);
        String ltAddr = BnExcelRef.addr(BnOutLayout.COL_LT, mainRow);
        // 原式 MIN(IF(缺口<0,天数,MAX(天数,0)))：缺口为负取天数，否则取「该列天数的较大者」。
        // 用 SUMPRODUCT 包 MIN 强制数组求值，普通公式即可，无需 CSE：
        //   缺口<0 → 天数；缺口>=0 → 99999（大到不会被 MIN 选中）
        // 全为正缺口时 MIN 落在 99999，退回 0（与原式 MAX(...,0) 语义接近，不会输出荒谬值）。
        String masked = "SUMPRODUCT(MIN((" + ordRng + "<0)*" + ltDaysRng
                + "+(" + ordRng + ">=0)*99999))";
        return "IF(" + masked + ">=99999,0," + masked + ")-" + ltAddr;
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

    /**
     * 库存齐套数量：{@code SUM(库存-SZ 块) / SUM(各机种行用量)}。
     * 多机种合并 Sheet 时分母为各机种行用量求和，不是仅首行；超领已在 RD 总需求里计过，不再乘 (1+超领)。
     */
    public static String stockKitQty(int mainRow, int otherRow, int ordRow) {
        String stk = BnExcelRef.colLetter(BnOutLayout.COL_RD_STK);
        String qtyLet = BnExcelRef.colLetter(BnOutLayout.COL_QTY);
        int lastModelRow = Math.max(mainRow, otherRow - 1);
        String effQty = "SUM($" + qtyLet + mainRow + ":$" + qtyLet + lastModelRow + ")";
        return "IF(" + effQty + "=0,0,SUM(" + stk + mainRow + ":" + stk + ordRow + ")/(" + effQty + "))";
    }

    public static String ltRatio(String projLtAddr, String totalLtAddr) {
        return projLtAddr + "/" + totalLtAddr;
    }

    /**
     * 尾部列是否按单格数组公式（{@code t="array"}）落盘。
     *
     * <p><b>必须返回 false</b>：尾部指标列被纵向合并（{@code mergeCell AV5:AV10} 这类），
     * 而 Excel 不允许合并单元格内使用数组公式 —— 打开时会把整条公式当损坏记录删除
     * （现场症状：sheet12/13/14 提示「已删除的记录: 公式」）。
     * 这些公式已全部改成 {@code SUMPRODUCT} 等普通公式即可按数组求值的写法，
     * 不再需要 CSE 标记。</p>
     *
     * @deprecated 保留签名供旧调用点，永远返回 {@code false}
     */
    @Deprecated
    public static boolean isArrayTailColumn(int tailOffset) {
        return false;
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
