package com.pva.bottleneck;

/**
 * 瓶颈汇总周列公式（对齐「瓶颈汇总格式」样例块）。
 */
public final class BnSummaryFormulaBuilder {

    private BnSummaryFormulaBuilder() {
    }

    public static final String OTHER_MODEL_LABEL = BnSummaryModelPartition.OTHER_MODEL_LABEL;

    public static String copyCell(int col, int fromRow) {
        return BnExcelRef.addr(col, fromRow);
    }

    /** 「其他机种」汇总行：各明细机种周量 × 用量 × (1+超领) 后求和。 */
    public static String sumOtherModelWeeks(int weekCol, int detailStartRow, int otherCount, boolean before) {
        if (otherCount <= 0) {
            return "0";
        }
        String w = BnExcelRef.colLetter(weekCol);
        String q = BnExcelRef.colLetter(BnSummaryLayout.COL_QTY);
        String o = BnExcelRef.colLetter(BnSummaryLayout.COL_OVER);
        StringBuilder terms = new StringBuilder();
        for (int i = 0; i < otherCount; i++) {
            int row = detailStartRow + i * 2 + (before ? 0 : 1);
            if (i > 0) {
                terms.append('+');
            }
            terms.append(w).append(row).append('*').append(q).append(row).append("*(1+").append(o).append(row).append(')');
        }
        return terms.toString();
    }

    /** RD 总需求报废率 → 数值因子（0.05），供 (1+超领) 使用。 */
    public static String rdScrapFactor(BnExportContext ctx, String modelAddr, String pnAddr) {
        String scrapR = rdCol(ctx, BnSourceCols.RD_SCRAP);
        String pnR = rdCol(ctx, BnSourceCols.RD_PN);
        String modelR = rdCol(ctx, BnSourceCols.RD_MODEL);
        String raw = BnExcelCompat.xlookupOne("(ISNUMBER(SEARCH(" + modelAddr + "," + modelR + ")))*("
                + pnR + "=" + pnAddr + ")", scrapR, "0");
        return BnFormulaBuilder.scrapToFactor(raw);
    }

    /** 机种行超领：RD 报废率优先，否则物料主数据装配报废率。 */
    public static String modelScrapFactor(BnExportContext ctx, String modelAddr, String pnAddr) {
        String rd = rdScrapFactor(ctx, modelAddr, pnAddr);
        String mat = BnFormulaBuilder.matScrapFactor(ctx, pnAddr);
        return "IF(" + rd + "=0," + mat + "," + rd + ")";
    }

    /** 机种行-分配前：投产计划周量（用量/超领由总需求行 SUMPRODUCT 乘算）。 */
    public static String modelAllocBeforeWeek(BnExportContext ctx, int weekIndex, String modelAddr, int blockFirst) {
        int planCol = BnSourceCols.PLAN_WEEK_START + weekIndex - 1;
        String weekR = BnExcelRef.colRange(BnExcelRef.sheet(BnSheetNames.PROD_PLAN), planCol,
                BnSourceCols.PLAN_DATA_START, ctx.bounds().planEnd);
        String modelR = BnExcelRef.colRange(BnExcelRef.sheet(BnSheetNames.PROD_PLAN), BnSourceCols.PLAN_MODEL,
                BnSourceCols.PLAN_DATA_START, ctx.bounds().planEnd);
        String procR = BnExcelRef.colRange(BnExcelRef.sheet(BnSheetNames.PROD_PLAN), BnSourceCols.PLAN_PROC,
                BnSourceCols.PLAN_DATA_START, ctx.bounds().planEnd);
        String procAddr = BnExcelRef.addrAbs(BnSummaryLayout.COL_PROC, blockFirst);
        return "IFERROR(SUMIFS(" + weekR + "," + modelR + "," + modelAddr + "," + procR + "," + procAddr + "),0)";
    }

    /** 机种行-分配后：RD 总需求该机种+料号周量。 */
    public static String modelAllocAfterWeek(BnExportContext ctx, int weekIndex, String modelAddr, String pnAddr) {
        int rdCol = BnSourceCols.RD_WEEK_START + weekIndex - 1;
        String weekR = BnExcelRef.colRange(BnExcelRef.sheet(BnSheetNames.RD_DEMAND), rdCol,
                BnSourceCols.RD_DATA_START, ctx.bounds().rdEnd);
        String modelR = BnExcelRef.colRange(BnExcelRef.sheet(BnSheetNames.RD_DEMAND), BnSourceCols.RD_MODEL,
                BnSourceCols.RD_DATA_START, ctx.bounds().rdEnd);
        String pnR = BnExcelRef.colRange(BnExcelRef.sheet(BnSheetNames.RD_DEMAND), BnSourceCols.RD_PN,
                BnSourceCols.RD_DATA_START, ctx.bounds().rdEnd);
        return "IFERROR(SUMIFS(" + weekR + "," + modelR + "," + modelAddr + "," + pnR + "," + pnAddr + "),0)";
    }

    /** 到料计划周量：INDEX+MATCH 动态行/列。 */
    public static String arrivalWeekIndexed(int blockFirst, int weekCol, int weekCount) {
        return BnFormulaBuilder.arrivalWeekIndexed(blockFirst, weekCol, weekCount,
                BnSummaryLayout.COL_PN, BnSummaryLayout.ROW_HDR);
    }

    /**
     * 总需求周量：同分配类型下，对各机种行「周量 × 用量 × (1+超领)」求和（不含「其他机种」汇总行）。
     */
    public static String totalDemandWeek(int modelStart, int modelEnd, int row, int weekCol) {
        String sCol = BnExcelRef.colLetter(BnSummaryLayout.COL_ROW_TYPE);
        String wCol = BnExcelRef.colLetter(weekCol);
        String qtyCol = BnExcelRef.colLetter(BnSummaryLayout.COL_QTY);
        String overCol = BnExcelRef.colLetter(BnSummaryLayout.COL_OVER);
        String rowType = BnExcelRef.addr(BnSummaryLayout.COL_ROW_TYPE, row);
        String typeRng = sCol + modelStart + ":" + sCol + modelEnd;
        String weekRng = wCol + modelStart + ":" + wCol + modelEnd;
        String qtyRng = qtyCol + modelStart + ":" + qtyCol + modelEnd;
        String overRng = overCol + modelStart + ":" + overCol + modelEnd;
        return "IFERROR(SUMPRODUCT((" + typeRng + "=" + rowType + ")*" + weekRng + "*" + qtyRng + "*(1+"
                + overRng + ")),0)";
    }

    /**
     * 总缺口：库存 − 从首周至当周的累计总需求 ± 累计到料/分配后需求（对齐机种表 gapProdCumulative）。
     */
    public static String totalGapWeek(int blockFirst, int modelAfterFirst, int totalBeforeRow, int totalAfterRow,
                                       int arrivalRow, int weekCol, boolean before) {
        String firstW = BnExcelRef.colLetter(BnSummaryLayout.COL_WEEK_START);
        String endW = BnExcelRef.colLetter(weekCol);
        String iCol = BnExcelRef.colLetter(BnSummaryLayout.COL_STK);
        String stock = "N($" + iCol + blockFirst + ")";
        if (before) {
            String sub = "SUM($" + firstW + "$" + totalBeforeRow + ":$" + endW + "$" + totalBeforeRow + ")";
            String add = "SUM($" + firstW + "$" + totalAfterRow + ":$" + endW + "$" + arrivalRow + ")";
            return "IFERROR(" + stock + "-" + sub + "+" + add + ",0)";
        }
        String sub = "SUM($" + firstW + "$" + totalAfterRow + ":$" + endW + "$" + totalAfterRow + ")";
        String add = "SUM($" + firstW + "$" + arrivalRow + ":$" + endW + "$" + arrivalRow + ")";
        return "IFERROR(" + stock + "-" + sub + "+" + add + ",0)";
    }

    /** 订单缺口：库存+PRPO+PO − 从首周至当周的累计总需求。 */
    public static String orderGapWeek(int blockFirst, int modelAfterFirst, int totalBeforeRow, int totalAfterRow,
                                       int weekCol, boolean before) {
        String firstW = BnExcelRef.colLetter(BnSummaryLayout.COL_WEEK_START);
        String endW = BnExcelRef.colLetter(weekCol);
        String iCol = BnExcelRef.colLetter(BnSummaryLayout.COL_STK);
        String jCol = BnExcelRef.colLetter(BnSummaryLayout.COL_PRPO);
        String kCol = BnExcelRef.colLetter(BnSummaryLayout.COL_PO);
        String stock = "N($" + iCol + blockFirst + ")+N($" + jCol + blockFirst + ")+N($" + kCol + blockFirst + ")";
        if (before) {
            String sub = "SUM($" + firstW + "$" + totalBeforeRow + ":$" + endW + "$" + totalBeforeRow + ")";
            return "IFERROR(" + stock + "-" + sub + ",0)";
        }
        String sub = "SUM($" + firstW + "$" + totalAfterRow + ":$" + endW + "$" + totalAfterRow + ")";
        return "IFERROR(" + stock + "-" + sub + ",0)";
    }

    public static String riskRemarkFormula(int blockFirst, int gapBeforeRow, int lastWeekCol) {
        return BnRiskFormulaLogic.riskLevel(blockFirst, BnSummaryLayout.COL_LT, gapBeforeRow,
                BnSummaryLayout.ROW_DAYS, BnSummaryLayout.ROW_HDR,
                BnSummaryLayout.COL_WEEK_START, lastWeekCol);
    }

    private static String rdCol(BnExportContext ctx, int col) {
        return BnExcelRef.colRange(BnExcelRef.sheet(BnSheetNames.RD_DEMAND), col,
                BnSourceCols.RD_DATA_START, ctx.bounds().rdEnd);
    }
}
