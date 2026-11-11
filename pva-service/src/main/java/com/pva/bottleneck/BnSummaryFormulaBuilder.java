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

    /** 「其他机种」汇总：同分配类型「周量×(1+超领)」求和（周量已含用量，不乘用量列）。 */
    public static String sumOtherModelWeeks(int weekCol, int detailStartRow, int otherCount, boolean before) {
        if (otherCount <= 0) {
            return "0";
        }
        int detailEnd = detailStartRow + otherCount * 2 - 1;
        String alloc = before ? BnSummaryLayout.ALLOC_BEFORE : BnSummaryLayout.ALLOC_AFTER;
        String typeCol = BnExcelRef.colLetter(BnSummaryLayout.COL_ROW_TYPE);
        String wCol = BnExcelRef.colLetter(weekCol);
        String oCol = BnExcelRef.colLetter(BnSummaryLayout.COL_OVER);
        String typeRng = typeCol + detailStartRow + ":" + typeCol + detailEnd;
        String weekRng = wCol + detailStartRow + ":" + wCol + detailEnd;
        String overRng = oCol + detailStartRow + ":" + oCol + detailEnd;
        return "IFERROR(SUMPRODUCT((" + typeRng + "=\"" + alloc + "\")*" + weekRng + "*(1+"
                + overRng + ")),0)";
    }

    /** RD 总需求报废率 → 数值因子（0.05），供 (1+超领) 使用。 */
    public static String rdScrapFactor(BnExportContext ctx, String modelAddr, String pnAddr) {
        BnRdDemandSheetLayout rd = ctx.rdSheetLayout();
        String scrapR = rdCol(ctx, rd.scrapCol);
        String pnR = rdCol(ctx, rd.pnCol);
        String modelR = rdCol(ctx, rd.modelCol);
        String raw = BnExcelCompat.xlookupOne("(ISNUMBER(SEARCH(" + modelAddr + "," + modelR + ")))*("
                + pnR + "=" + pnAddr + ")", scrapR, "0");
        return BnFormulaBuilder.scrapToFactor(raw);
    }

    /**
     * 机种行超领：RD 报废率优先，否则物料主数据装配报废率。
     * LET 缓存 RD 结果，避免同一 INDEX/MATCH/SEARCH 在 IF 两侧各算一遍。
     */
    public static String modelScrapFactor(BnExportContext ctx, String modelAddr, String pnAddr) {
        String rd = rdScrapFactor(ctx, modelAddr, pnAddr);
        String mat = BnFormulaBuilder.matScrapFactor(ctx, pnAddr);
        return "LET(rd," + rd + ",IF(rd=0," + mat + ",rd))";
    }

    /** 机种行-分配前：需求汇总周量（已含用量；总需求行只乘 (1+超领)）。 */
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
     * 总需求周量：同分配类型下对各机种行「周量×(1+超领)」求和（周量已含用量，不乘用量列；不含「其他机种」汇总行）。
     */
    public static String totalDemandWeek(int modelStart, int modelEnd, int row, int weekCol) {
        String sCol = BnExcelRef.colLetter(BnSummaryLayout.COL_ROW_TYPE);
        String wCol = BnExcelRef.colLetter(weekCol);
        String overCol = BnExcelRef.colLetter(BnSummaryLayout.COL_OVER);
        String rowType = BnExcelRef.addr(BnSummaryLayout.COL_ROW_TYPE, row);
        String typeRng = sCol + modelStart + ":" + sCol + modelEnd;
        String weekRng = wCol + modelStart + ":" + wCol + modelEnd;
        String overRng = overCol + modelStart + ":" + overCol + modelEnd;
        return "IFERROR(SUMPRODUCT((" + typeRng + "=" + rowType + ")*" + weekRng + "*(1+"
                + overRng + ")),0)";
    }

    /**
     * 总缺口：库存 − 从首周至当周的累计总需求 ± 累计到料/分配后需求（对齐机种表 gapProdCumulative）。
     */
    public static String totalGapWeek(int blockFirst, int modelAfterFirst, int totalBeforeRow, int totalAfterRow,
                                       int arrivalRow, int weekCol, boolean before) {
        return totalGapWeek(blockFirst, modelAfterFirst, totalBeforeRow, totalAfterRow, arrivalRow, weekCol, before,
                false, blockFirst);
    }

    /**
     * 总缺口：单料号用块首 I；大替代组用 SUM(I块首:I块末)，块末一般为分配后订单缺口行。
     */
    public static String totalGapWeek(int blockFirst, int modelAfterFirst, int totalBeforeRow, int totalAfterRow,
                                       int arrivalRow, int weekCol, boolean before, boolean altGroup,
                                       int inventorySumEndRow) {
        String firstW = BnExcelRef.colLetter(BnSummaryLayout.COL_WEEK_START);
        String endW = BnExcelRef.colLetter(weekCol);
        String stock = altGroup
                ? sumColumnInBlock(BnSummaryLayout.COL_STK, blockFirst, inventorySumEndRow)
                : singleStockI(blockFirst);
        if (before) {
            String sub = "SUM($" + firstW + "$" + totalBeforeRow + ":$" + endW + "$" + totalBeforeRow + ")";
            String add = sumRowWeeks(firstW, endW, arrivalRow);
            return "IFERROR(" + stock + "-" + sub + "+" + add + ",0)";
        }
        String sub = "SUM($" + firstW + "$" + totalAfterRow + ":$" + endW + "$" + totalAfterRow + ")";
        String add = "SUM($" + firstW + "$" + arrivalRow + ":$" + endW + "$" + arrivalRow + ")";
        return "IFERROR(" + stock + "-" + sub + "+" + add + ",0)";
    }

    /** 订单缺口：库存+PRPO+PO − 累计总需求 + 累计到料（对齐机种表 gapOrdCumulative 到料项）。 */
    public static String orderGapWeek(int blockFirst, int modelAfterFirst, int totalBeforeRow, int totalAfterRow,
                                       int arrivalRow, int weekCol, boolean before) {
        return orderGapWeek(blockFirst, modelAfterFirst, totalBeforeRow, totalAfterRow, arrivalRow, weekCol, before,
                false, blockFirst);
    }

    /** 大替代组：供应 = SUM(I)+SUM(J)+SUM(K)（块首至块末各料号行已填的 I/J/K）。 */
    public static String orderGapWeek(int blockFirst, int modelAfterFirst, int totalBeforeRow, int totalAfterRow,
                                       int arrivalRow, int weekCol, boolean before, boolean altGroup,
                                       int inventorySumEndRow) {
        String firstW = BnExcelRef.colLetter(BnSummaryLayout.COL_WEEK_START);
        String endW = BnExcelRef.colLetter(weekCol);
        String stock = altGroup
                ? blockSupplyIjkSum(blockFirst, inventorySumEndRow)
                : rowSupplyIjk(blockFirst);
        String add = sumRowWeeks(firstW, endW, arrivalRow);
        if (before) {
            String sub = "SUM($" + firstW + "$" + totalBeforeRow + ":$" + endW + "$" + totalBeforeRow + ")";
            return "IFERROR(" + stock + "-" + sub + "+" + add + ",0)";
        }
        String sub = "SUM($" + firstW + "$" + totalAfterRow + ":$" + endW + "$" + totalAfterRow + ")";
        return "IFERROR(" + stock + "-" + sub + "+" + add + ",0)";
    }

    private static String singleStockI(int row) {
        String iCol = BnExcelRef.colLetter(BnSummaryLayout.COL_STK);
        return "N($" + iCol + row + ")";
    }

    private static String rowSupplyIjk(int row) {
        String iCol = BnExcelRef.colLetter(BnSummaryLayout.COL_STK);
        String jCol = BnExcelRef.colLetter(BnSummaryLayout.COL_PRPO);
        String kCol = BnExcelRef.colLetter(BnSummaryLayout.COL_PO);
        return "N($" + iCol + row + ")+N($" + jCol + row + ")+N($" + kCol + row + ")";
    }

    private static String sumColumnInBlock(int col, int fromRow, int toRow) {
        String c = BnExcelRef.colLetter(col);
        return "SUM($" + c + fromRow + ":$" + c + toRow + ")";
    }

    private static String blockSupplyIjkSum(int fromRow, int toRow) {
        return sumColumnInBlock(BnSummaryLayout.COL_STK, fromRow, toRow)
                + "+" + sumColumnInBlock(BnSummaryLayout.COL_PRPO, fromRow, toRow)
                + "+" + sumColumnInBlock(BnSummaryLayout.COL_PO, fromRow, toRow);
    }

    /** 风险按「分配前总缺口」（投产缺口）行判定，与 {@link #totalGapWeek} before=true 一致。 */
    public static String riskRemarkFormula(int blockFirst, int prodGapBeforeRow, int lastWeekCol) {
        return BnRiskFormulaLogic.riskLevel(blockFirst, BnSummaryLayout.COL_LT, prodGapBeforeRow,
                BnSummaryLayout.ROW_HDR, BnSummaryLayout.COL_WEEK_START, lastWeekCol);
    }

    private static String sumRowWeeks(String firstW, String endW, int row) {
        return "SUM($" + firstW + "$" + row + ":$" + endW + "$" + row + ")";
    }

    private static String rdCol(BnExportContext ctx, int col) {
        BnRdDemandSheetLayout rd = ctx.rdSheetLayout();
        int start = rd.dataStartRow;
        int end = BnFormulaBuilder.rdDataEnd(ctx);
        return BnExcelRef.colRange(BnExcelRef.sheet(BnSheetNames.RD_DEMAND), col, start, end);
    }
}
