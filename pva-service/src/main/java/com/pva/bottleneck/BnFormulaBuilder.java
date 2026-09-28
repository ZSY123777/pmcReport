package com.pva.bottleneck;

/**
 * 瓶颈汇总/机种表公式生成（直连 9 张源表，不 evaluate、不写 _L1Meta）。
 */
public final class BnFormulaBuilder {

    private BnFormulaBuilder() {
    }

    private static String shMat(BnExportContext ctx) {
        return BnExcelRef.sheet(BnSheetNames.MATERIAL_MASTER);
    }

    private static String shBom(BnExportContext ctx) {
        return BnExcelRef.sheet(BnSheetNames.BOM_LIST);
    }

    private static String shRd(BnExportContext ctx) {
        return BnExcelRef.sheet(BnSheetNames.RD_DEMAND);
    }

    private static String shStk(BnExportContext ctx) {
        return BnExcelRef.sheet(BnSheetNames.INVENTORY);
    }

    private static String shArr(BnExportContext ctx) {
        return BnExcelRef.sheet(BnSheetNames.ARRIVAL_PLAN);
    }

    private static String shPlan(BnExportContext ctx) {
        return BnExcelRef.sheet(BnSheetNames.PROD_PLAN);
    }

    private static String matCol(BnExportContext ctx, int col) {
        return BnExcelRef.colRange(shMat(ctx), col, BnSourceCols.MAT_DATA_START, ctx.bounds().matEnd);
    }

    private static String bomCol(BnExportContext ctx, int col) {
        return BnExcelRef.colRange(shBom(ctx), col, BnSourceCols.BOM_DATA_START, ctx.bounds().bomEnd);
    }

    private static String rdCol(BnExportContext ctx, int col) {
        return BnExcelRef.colRange(shRd(ctx), col, BnSourceCols.RD_DATA_START, ctx.bounds().rdEnd);
    }

    private static String stkCol(BnExportContext ctx, int col) {
        return BnExcelRef.colRange(shStk(ctx), col, BnSourceCols.STK_DATA_START, ctx.bounds().stkEnd);
    }

    private static String arrCol(BnExportContext ctx, int col) {
        return BnExcelRef.colRange(shArr(ctx), col, BnSourceCols.ARR_DATA_START, ctx.bounds().arrEnd);
    }

    public static String matLookup(BnExportContext ctx, int returnCol, String pnAddr, String ifNotFound) {
        return BnExcelCompat.xlookup(pnAddr, matCol(ctx, BnSourceCols.MAT_PN),
                matCol(ctx, returnCol), ifNotFound);
    }

    public static String matLt(BnExportContext ctx, String pnAddr) {
        String d = matLookup(ctx, BnSourceCols.MAT_DELIVERY, pnAddr, "0");
        String r = matLookup(ctx, BnSourceCols.MAT_RECEIPT, pnAddr, "0");
        return "N(" + d + ")+N(" + r + ")";
    }

    public static String matScrapDisplay(BnExportContext ctx, String pnAddr) {
        String inner = matLookup(ctx, BnSourceCols.MAT_SCRAP, pnAddr, "0");
        return "IF(N(" + inner + ")=0,\"\"," + inner + ")";
    }

    /** 物料主数据装配报废率 → 数值因子（0.05），供 (1+超领) 使用。 */
    public static String matScrapFactor(BnExportContext ctx, String pnAddr) {
        return scrapToFactor(matLookup(ctx, BnSourceCols.MAT_SCRAP, pnAddr, "0"));
    }

    static String scrapToFactor(String rawExpr) {
        return "IFERROR(IF(ISNUMBER(" + rawExpr + "),IF(" + rawExpr + ">1," + rawExpr + "/100," + rawExpr
                + "),IF(RIGHT(" + rawExpr + ",1)=\"%\",--SUBSTITUTE(" + rawExpr + ",\"%\",\"\")/100,"
                + "IF(LEN(TRIM(" + rawExpr + "&\"\"))=0,0,--" + rawExpr + "))),0)";
    }

    public static String rdLookup(BnExportContext ctx, int returnCol, String pnAddr, String ifNotFound) {
        return BnExcelCompat.xlookup(pnAddr, rdCol(ctx, BnSourceCols.RD_PN),
                rdCol(ctx, returnCol), ifNotFound);
    }

    public static String processFormula(String processAddr) {
        return "IF(LEFT(" + processAddr + ",3)=\"504\",\"" + BnOutLayout.ITEM_PCBA + "\"," + processAddr + ")";
    }

    public static String bomQtySum(BnExportContext ctx, String modelAddr, String planProc, String pnAddr) {
        String cQ = bomCol(ctx, BnSourceCols.BOM_QTY);
        String cPn = bomCol(ctx, BnSourceCols.BOM_PN);
        String cM = bomCol(ctx, BnSourceCols.BOM_MODEL);
        String modelPat = "\"*\"&" + modelAddr + "&\"*\"";
        if (BnOutLayout.isPcbaProcess(planProc)) {
            String cP = bomCol(ctx, BnSourceCols.BOM_PROC);
            return "SUMIFS(" + cQ + "," + cPn + "," + pnAddr + "," + cM + "," + modelPat
                    + "," + cP + ",\"504-*\")";
        }
        return "SUMIFS(" + cQ + "," + cPn + "," + pnAddr + "," + cM + "," + modelPat + ")";
    }

    public static String bomSupplier(BnExportContext ctx, String modelAddr, String pnAddr) {
        String cRet = bomCol(ctx, BnSourceCols.BOM_SUPP);
        String cPn = bomCol(ctx, BnSourceCols.BOM_PN);
        String cM = bomCol(ctx, BnSourceCols.BOM_MODEL);
        return BnExcelCompat.xlookupOne("(ISNUMBER(SEARCH(" + modelAddr + "," + cM + ")))*("
                + cPn + "=" + pnAddr + ")", cRet, "\"\"");
    }

    public static String stockSum(BnExportContext ctx, int valueCol, String pnAddr, String factory, String lineSide) {
        String stkR = stkCol(ctx, valueCol);
        String pnR = stkCol(ctx, BnSourceCols.STK_PN);
        StringBuilder sb = new StringBuilder("IFERROR(SUMIFS(").append(stkR).append(",").append(pnR).append(",")
                .append(pnAddr);
        if (factory != null && !factory.isEmpty()) {
            sb.append(",").append(stkCol(ctx, BnSourceCols.STK_FACTORY))
                    .append(",").append(BnExcelRef.lit(factory));
        }
        if (lineSide != null && !lineSide.isEmpty()) {
            sb.append(",").append(stkCol(ctx, BnSourceCols.STK_LINE_SIDE))
                    .append(",").append(BnExcelRef.lit(lineSide));
        }
        sb.append("),0)");
        return sb.toString();
    }

    public static String stockRdMfg(BnExportContext ctx, int valueCol, String pnAddr, String factory,
                                    String modelAddr, String planProc) {
        String rd = stockSum(ctx, valueCol, pnAddr, factory, "RD");
        String vDo = BnExcelCompat.xlookupOne("(ISNUMBER(SEARCH(" + modelAddr + ","
                + bomCol(ctx, BnSourceCols.BOM_MODEL) + ")))*("
                + bomCol(ctx, BnSourceCols.BOM_PN) + "=" + pnAddr + ")",
                bomCol(ctx, BnSourceCols.BOM_IS_DO), "\"\"");
        String mfg = stockSum(ctx, valueCol, pnAddr, factory, "MFG");
        return rd + "+IF(" + vDo + "=\"是\"," + mfg + ",0)";
    }

    /** 分机种 RD未清-总：库存 OPO汇总，线边 RD，三厂合计。 */
    public static String stockOpoTotalByPn(BnExportContext ctx, String pnAddr) {
        return stockOpoRdAllFactories(ctx, pnAddr);
    }

    public static String stockOpoTotalAltGroup(BnExportContext ctx, java.util.List<String> members) {
        if (members == null || members.isEmpty()) {
            return "0";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < members.size(); i++) {
            if (i > 0) {
                sb.append('+');
            }
            sb.append(stockOpoRdAllFactories(ctx, BnExcelRef.lit(members.get(i))));
        }
        return sb.toString();
    }

    private static String stockOpoRdAllFactories(BnExportContext ctx, String pnAddr) {
        return stockSum(ctx, BnSourceCols.STK_OPO, pnAddr, BnOutLayout.STK_FAC_1000, "RD")
                + "+" + stockSum(ctx, BnSourceCols.STK_OPO, pnAddr, BnOutLayout.STK_FAC_2000, "RD")
                + "+" + stockSum(ctx, BnSourceCols.STK_OPO, pnAddr, BnOutLayout.STK_FAC_5000, "RD");
    }

    public static String stockAllFactories(BnExportContext ctx, int valueCol, String pnAddr,
                                           String modelAddr, String planProc) {
        return stockRdMfg(ctx, valueCol, pnAddr, BnOutLayout.STK_FAC_1000, modelAddr, planProc)
                + "+" + stockRdMfg(ctx, valueCol, pnAddr, BnOutLayout.STK_FAC_2000, modelAddr, planProc)
                + "+" + stockRdMfg(ctx, valueCol, pnAddr, BnOutLayout.STK_FAC_5000, modelAddr, planProc);
    }

    public static String parentStockQty(BnExportContext ctx, String parentPnAddr) {
        return stockSum(ctx, BnSourceCols.STK_QTY, parentPnAddr, null, null);
    }

    public static String planWeekRef(BnExportContext ctx, int planExcelRow, int weekIndex) {
        int planCol = BnSourceCols.PLAN_WEEK_START + weekIndex - 1;
        return shPlan(ctx) + "!" + BnExcelRef.addrAbs(planCol, planExcelRow);
    }

    public static String arrivalWeek(BnExportContext ctx, int weekIndex, String pnAddr) {
        int weekCol = BnSourceCols.ARR_WEEK_START + weekIndex - 1;
        return BnExcelCompat.xlookup(pnAddr, arrCol(ctx, BnSourceCols.ARR_PN),
                arrCol(ctx, weekCol), "0");
    }

    /** 到料计划周量：INDEX+MATCH 动态行/列（与瓶颈汇总一致，改源表自动联动）。 */
    public static String arrivalWeekIndexed(int pnRow, int weekCol, int weekCount, int pnCol, int hdrRow) {
        String sh = BnExcelRef.sheet(BnSheetNames.ARRIVAL_PLAN);
        int arrHdrRow = BnSheetLayout.ArrivalPlan.HEADER_ROW;
        int pnSrcCol = BnSourceCols.ARR_PN;
        int firstPeriod = BnSourceCols.ARR_WEEK_START;
        int lastPeriod = firstPeriod + Math.max(weekCount, 1) + 10;
        String pnAddr = BnExcelRef.addrAbs(pnCol, pnRow);
        String hdrAddr = BnExcelRef.addrAbsCol(weekCol, hdrRow);
        String pnRange = sh + "!$" + BnExcelRef.colLetter(pnSrcCol) + ":$" + BnExcelRef.colLetter(pnSrcCol);
        String hdrRange = sh + "!$" + BnExcelRef.colLetter(firstPeriod) + "$" + arrHdrRow
                + ":$" + BnExcelRef.colLetter(lastPeriod) + "$" + arrHdrRow;
        String dataRange = sh + "!$" + BnExcelRef.colLetter(firstPeriod) + ":$" + BnExcelRef.colLetter(lastPeriod);
        String rowIdx = "MATCH(" + pnAddr + "," + pnRange + ",0)";
        String colIdx = arrivalPeriodColMatch(hdrAddr, hdrRange);
        return "IFERROR(INDEX(" + dataRange + "," + rowIdx + "," + colIdx + "),0)";
    }

    /** 机种/汇总表天数行：表头为日期序列或周区间/月缩写均可累加。 */
    public static String weekCumDaysUniversalRow(int weekStartCol, int hdrRow, int ltDaysRow) {
        String raw = "INDEX($" + hdrRow + ":$" + hdrRow + ",COLUMN())";
        String prev = "IF(COLUMN()=" + weekStartCol + ",0,N(INDEX($" + ltDaysRow + ":$" + ltDaysRow + ",COLUMN()-1)))";
        String dExpr = "IF(ISNUMBER(raw),DAY(EOMONTH(raw,0)),IF(LEN(TRIM(raw))=0,0,LET("
                + BnWeekHdrExpr.periodSpanDaysNestedLet() + ")))";
        return letWrap("raw," + raw + ",p," + prev + ",d," + dExpr + ",p+d");
    }

    private static String arrivalPeriodColMatch(String hdrAddr, String periodHdrRange) {
        String exact = "MATCH(" + hdrAddr + "," + periodHdrRange + ",0)";
        String mmmYy = "MATCH(TEXT(" + hdrAddr + ",\"mmm-yy\")," + periodHdrRange + ",0)";
        return "IFERROR(" + exact + ",IFERROR(" + mmmYy + ",0))";
    }

    private static String letWrap(String body) {
        return "LET(" + body + ")";
    }

    public static String rdProcess(BnExportContext ctx, String pnAddr) {
        String proc = rdLookup(ctx, BnSourceCols.RD_PROC, pnAddr, "\"\"");
        return "IF(LEFT(" + proc + ",3)=\"504\",\"" + BnOutLayout.ITEM_PCBA + "\"," + proc + ")";
    }

    public static String sharedUsage(BnExportContext ctx, String pnAddr, String modelAddr) {
        return "IF(COUNTIFS(" + rdCol(ctx, BnSourceCols.RD_PN) + "," + pnAddr + ","
                + rdCol(ctx, BnSourceCols.RD_MODEL) + ",\"<>\"&" + modelAddr + ")>0,\"公用\",\"专用\")";
    }

    public static String blockedStock(BnExportContext ctx, String pnAddr, String factory) {
        String sh = shBlock(ctx);
        int start = BnSheetLayout.InventoryBlock.DATA_START_ROW;
        return "IFERROR(SUMIFS(" + sh + "!$H$" + start + ":$H$10000," + sh + "!$C$" + start + ":$C$10000," + pnAddr
                + "," + sh + "!$A$" + start + ":$A$10000," + BnExcelRef.lit(factory)
                + "," + sh + "!$S$" + start + ":$S$10000,\"<>否\"),0)";
    }

    private static String shBlock(BnExportContext ctx) {
        return BnExcelRef.sheet(BnSheetNames.INVENTORY_BLOCK);
    }

    /** RD库存-1000/2000/5000：对应工厂、线边=RD 的库存求和 − 禁用库存。 */
    public static String rdStockFactory(BnExportContext ctx, String pnAddr, String factory) {
        return stockSum(ctx, BnSourceCols.STK_QTY, pnAddr, factory, "RD")
                + "-" + blockedStock(ctx, pnAddr, factory);
    }

    public static String rdStock1000(BnExportContext ctx, String pnAddr, String modelAddr, String planProc) {
        return rdStockFactory(ctx, pnAddr, BnOutLayout.STK_FAC_1000);
    }

    /**
     * 其他机种周需求：按分机种表头与 RD 总需求表头 MATCH 定位列，再 SUMIFS（已含用量）。
     */
    public static String rdOtherWeek(BnExportContext ctx, int outCol, String pnExpr, String modelExcludeAddr) {
        if (outCol < BnOutLayout.COL_WEEK_START || ctx.weekCount() <= 0) {
            return "0";
        }
        BnRdDemandSheetLayout rd = ctx.rdSheetLayout();
        String sh = shRd(ctx);
        int rdHdrRow = rd.headerRow;
        int dataStart = rd.dataStartRow;
        int rdEnd = rd.rdEndRow;
        int firstPeriod = rd.firstPeriodCol;
        int lastPeriod = Math.max(rd.lastPeriodCol, firstPeriod + ctx.weekCount() + 24);

        String hdrAddr = BnExcelRef.addrAbsCol(outCol, BnOutLayout.ROW_HDR);
        String hdrRange = sh + "!$" + BnExcelRef.colLetter(firstPeriod) + "$" + rdHdrRow
                + ":$" + BnExcelRef.colLetter(lastPeriod) + "$" + rdHdrRow;
        String colIdx = arrivalPeriodColMatch(hdrAddr, hdrRange);

        String cFirst = BnExcelRef.colLetter(firstPeriod);
        String cLast = BnExcelRef.colLetter(lastPeriod);
        String qtyRange = sh + "!$" + cFirst + "$" + dataStart + ":$" + cLast + "$" + rdEnd;
        String qtyCol = "INDEX(" + qtyRange + ",0," + colIdx + ")";

        String pnR = rdColRange(ctx, rd.pnCol, dataStart, rdEnd);
        String modelR = rdColRange(ctx, rd.modelCol, dataStart, rdEnd);
        return "IFERROR(SUMIFS(" + qtyCol + "," + pnR + "," + pnExpr + "," + modelR + ",\"<>\"&"
                + modelExcludeAddr + "),0)";
    }

    private static String rdColRange(BnExportContext ctx, int col, int dataStart, int dataEnd) {
        return BnExcelRef.colRange(shRd(ctx), col, dataStart, dataEnd);
    }

    private static String scrapTimesOver(int mainRow) {
        String over = BnExcelRef.addr(BnOutLayout.COL_OVER_ISSUE, mainRow);
        return "(1+N(" + over + "))";
    }

    /**
     * 其他机种周需求：对齐 xlsm {@code SUMIFS(...,$H,$I4,$C,"<>"&$Q4)}；大替代组按块内各行 I 列料号各 SUMIFS 再相加。
     */
    public static String rdOtherWeekForMaterial(BnExportContext ctx, int outCol, int mainRow,
                                                String modelExcludeAddr, boolean altGroupSiblings,
                                                java.util.List<String> altMembers) {
        if (altMembers == null || altMembers.isEmpty()) {
            return "0";
        }
        if (altMembers.size() == 1) {
            return rdOtherWeek(ctx, outCol, BnExcelRef.addr(BnOutLayout.COL_PN, mainRow), modelExcludeAddr);
        }
        if (altGroupSiblings) {
            StringBuilder sum = new StringBuilder();
            int limit = Math.min(altMembers.size(), BnOutLayout.BLOCK_SIZE);
            for (int i = 0; i < limit; i++) {
                if (i > 0) {
                    sum.append('+');
                }
                int row = mainRow + i;
                sum.append('(').append(rdOtherWeek(ctx, outCol, BnExcelRef.addr(BnOutLayout.COL_PN, row),
                        modelExcludeAddr)).append(')');
            }
            return sum.length() == 0 ? "0" : sum.toString();
        }
        return rdOtherWeekSumForMembers(ctx, outCol, altMembers, modelExcludeAddr);
    }

    private static String rdOtherWeekSumForMembers(BnExportContext ctx, int outCol,
                                                   java.util.List<String> members, String modelExcludeAddr) {
        StringBuilder sum = new StringBuilder();
        for (String member : members) {
            if (member == null || member.isEmpty()) {
                continue;
            }
            if (sum.length() > 0) {
                sum.append('+');
            }
            sum.append('(').append(rdOtherWeek(ctx, outCol, formulaLit(member.trim()), modelExcludeAddr)).append(')');
        }
        return sum.length() == 0 ? "0" : sum.toString();
    }

    /** 到料计划周量：按 BOM 同组号 Priority=1 主料 literal 查表。 */
    public static String arrivalWeekForPn(String pn, int weekCol, int weekCount) {
        if (pn == null || pn.isEmpty()) {
            return "0";
        }
        return arrivalWeekForPnLiteral(pn, weekCol, weekCount);
    }

    /**
     * 分机种到料行：单料号 {@code INDEX+MATCH($I行)}；大替代组块内竖排时对各 I 行求和，否则对组内各料号 literal 求和。
     */
    public static String arrivalWeekForModelBlock(int mainRow, int weekCol, int weekCount, int pnCol, int hdrRow,
                                                  boolean altGroupSiblings, java.util.List<String> altMembers) {
        if (altMembers == null || altMembers.size() <= 1) {
            return arrivalWeekIndexed(mainRow, weekCol, weekCount, pnCol, hdrRow);
        }
        if (altGroupSiblings) {
            StringBuilder sum = new StringBuilder();
            int limit = Math.min(altMembers.size(), BnOutLayout.BLOCK_SIZE);
            for (int i = 0; i < limit; i++) {
                if (i > 0) {
                    sum.append('+');
                }
                int row = mainRow + i;
                sum.append('(').append(arrivalWeekIndexed(row, weekCol, weekCount, pnCol, hdrRow)).append(')');
            }
            return sum.length() == 0 ? "0" : sum.toString();
        }
        return arrivalWeekSumForMembers(altMembers, weekCol, weekCount);
    }

    /** 瓶颈汇总到料行：大替代组各替代料到料周量相加（料号竖排不在连续行时用 literal）。 */
    public static String arrivalWeekSumForMembers(java.util.List<String> members, int weekCol, int weekCount) {
        if (members == null || members.isEmpty()) {
            return "0";
        }
        if (members.size() == 1) {
            return arrivalWeekForPnLiteral(members.get(0), weekCol, weekCount);
        }
        StringBuilder sum = new StringBuilder();
        for (String member : members) {
            if (member == null || member.isEmpty()) {
                continue;
            }
            if (sum.length() > 0) {
                sum.append('+');
            }
            sum.append('(').append(arrivalWeekForPnLiteral(member.trim(), weekCol, weekCount)).append(')');
        }
        return sum.length() == 0 ? "0" : sum.toString();
    }

    private static String arrivalWeekForPnLiteral(String pn, int weekCol, int weekCount) {
        String sh = BnExcelRef.sheet(BnSheetNames.ARRIVAL_PLAN);
        int arrHdrRow = BnSheetLayout.ArrivalPlan.HEADER_ROW;
        int pnSrcCol = BnSourceCols.ARR_PN;
        int firstPeriod = BnSourceCols.ARR_WEEK_START;
        int lastPeriod = firstPeriod + Math.max(weekCount, 1) + 10;
        String pnLit = formulaLit(pn);
        String hdrAddr = BnExcelRef.addrAbsCol(weekCol, BnOutLayout.ROW_HDR);
        String pnRange = sh + "!$" + BnExcelRef.colLetter(pnSrcCol) + ":$" + BnExcelRef.colLetter(pnSrcCol);
        String hdrRange = sh + "!$" + BnExcelRef.colLetter(firstPeriod) + "$" + arrHdrRow
                + ":$" + BnExcelRef.colLetter(lastPeriod) + "$" + arrHdrRow;
        String dataRange = sh + "!$" + BnExcelRef.colLetter(firstPeriod) + ":$" + BnExcelRef.colLetter(lastPeriod);
        String rowIdx = "MATCH(" + pnLit + "," + pnRange + ",0)";
        String colIdx = arrivalPeriodColMatch(hdrAddr, hdrRange);
        return "IFERROR(INDEX(" + dataRange + "," + rowIdx + "," + colIdx + "),0)";
    }

    private static String formulaLit(String text) {
        if (text == null) {
            return "\"\"";
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }

    public static String qtyTimesOver(int mainRow) {
        String q = BnExcelRef.addrAbs(BnOutLayout.COL_QTY, mainRow);
        return q + "*" + scrapTimesOver(mainRow);
    }

    /**
     * 制程组头×用量×(1+超领)：仅用于<strong>非</strong> RD/需求汇总数据源（如纯投产计划产量）。
     */
    public static String mainWeekQty(int groupHdrRow, int mainRow, int outCol) {
        return BnExcelRef.addrAbs(outCol, groupHdrRow) + "*" + qtyTimesOver(mainRow);
    }

    /**
     * 投产缺口（如 S12）：{@code SUM(O)+SUM(F)+SUM(E) − SUM(机型:其他机种周累加) + SUM(到料周累加)}，
     * 块内行 mainRow..ordRow；E/F/O 为 RD 库存 5000/2000/1000。
     */
    public static String gapProdCumulative(int mainRow, int otherRow, int arrRow, int ordRow,
                                           int endCol, String factory) {
        String endLet = BnExcelRef.colLetter(endCol);
        String firstWC = BnExcelRef.colLetter(BnOutLayout.COL_WEEK_START);
        return gapProdStockSum(mainRow, ordRow)
                + "-" + weekDemandCum(mainRow, otherRow, firstWC, endLet);
    }

    /**
     * 订单缺口：{@code SUM(O:P)+SUM(F)+SUM(E) − 周需求累加 + SUM(G)}（不含到料计划行/表）。
     */
    public static String gapOrdCumulative(int mainRow, int otherRow, int arrRow, int ordRow,
                                          int endCol, String factory) {
        String endLet = BnExcelRef.colLetter(endCol);
        String firstWC = BnExcelRef.colLetter(BnOutLayout.COL_WEEK_START);
        String rdOpr = BnExcelRef.colLetter(BnOutLayout.COL_RD_OPR);
        return gapOrdStockSum(mainRow, ordRow)
                + "-" + weekDemandCum(mainRow, otherRow, firstWC, endLet)
                + "+" + rdOprColSum(mainRow, ordRow, rdOpr);
    }

    /** 汇总表引用机种表同格（比 INDEX+元数据更稳）。 */
    public static String crossSheetCell(String sheetQuoted, int outCol, int row) {
        return "IFERROR(" + sheetQuoted + "!" + BnExcelRef.addr(outCol, row) + ",0)";
    }

    /** {@code SUM($O:$O)+SUM($F:$F)+SUM($E:$E)} 块内五行。 */
    private static String gapProdStockSum(int mainRow, int ordRow) {
        String o = BnExcelRef.colLetter(BnOutLayout.COL_RD_STK);
        String f = BnExcelRef.colLetter(BnOutLayout.COL_RD_STK_M2000);
        String e = BnExcelRef.colLetter(BnOutLayout.COL_RD_STK_M5000);
        return rdStkColSum(mainRow, ordRow, o)
                + "+SUM($" + f + mainRow + ":$" + f + ordRow + ")"
                + "+SUM($" + e + mainRow + ":$" + e + ordRow + ")";
    }

    /** {@code SUM($O:$P)+SUM($F:$F)+SUM($E:$E)}。 */
    private static String gapOrdStockSum(int mainRow, int ordRow) {
        String o = BnExcelRef.colLetter(BnOutLayout.COL_RD_STK);
        String p = BnExcelRef.colLetter(BnOutLayout.COL_RD_OPEN);
        String f = BnExcelRef.colLetter(BnOutLayout.COL_RD_STK_M2000);
        String e = BnExcelRef.colLetter(BnOutLayout.COL_RD_STK_M5000);
        return stkBlockSum(mainRow, ordRow, o, p)
                + "+SUM($" + f + mainRow + ":$" + f + ordRow + ")"
                + "+SUM($" + e + mainRow + ":$" + e + ordRow + ")";
    }

    private static String stkBlockSum(int mainRow, int ordRow, String rdStkLet, String rdOpenLet) {
        return "SUM($" + rdStkLet + mainRow + ":$" + rdOpenLet + ordRow + ")";
    }

    private static String rdStkColSum(int mainRow, int ordRow, String colLet) {
        return "SUM($" + colLet + mainRow + ":$" + colLet + ordRow + ")";
    }

    /** 机型+其他机种周需求矩形累加：{@code SUM($S4:T5)}。 */
    private static String weekDemandCum(int mainRow, int otherRow, String firstWC, String endColLet) {
        return "SUM($" + firstWC + mainRow + ":" + endColLet + otherRow + ")";
    }

    private static String weekArriveCum(int arrRow, String firstWC, String endColLet) {
        return "SUM($" + firstWC + arrRow + ":" + endColLet + arrRow + ")";
    }

    private static String rdOprColSum(int mainRow, int ordRow, String colLet) {
        return "SUM($" + colLet + mainRow + ":$" + colLet + ordRow + ")";
    }
}
