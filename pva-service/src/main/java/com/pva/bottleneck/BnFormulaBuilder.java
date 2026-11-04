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
        BnRdDemandSheetLayout rd = ctx.rdSheetLayout();
        int start = rd.dataStartRow;
        int end = Math.max(Math.max(ctx.bounds().rdEnd, rd.rdEndRow), start);
        return BnExcelRef.colRange(shRd(ctx), col, start, end);
    }

    /** RD 数据末行（取 layout 与 bounds 较大者），避免导出写成 $B$3:$B$3。 */
    static int rdDataEnd(BnExportContext ctx) {
        BnRdDemandSheetLayout rd = ctx.rdSheetLayout();
        return Math.max(Math.max(ctx.bounds().rdEnd, rd.rdEndRow), rd.dataStartRow);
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

    /**
     * 单键有界 VLOOKUP（查找列必须在返回列左侧）。
     * 不用 INDEX/MATCH：汇总/分机种行数多时，MATCH 对区域逐格扫描，打开重算明显更慢。
     */
    public static String vlookupBounded(String sheetQuoted, int keyCol, int returnCol, int rowStart, int rowEnd,
                                        String keyAddr, String ifNotFound) {
        int idx = returnCol - keyCol + 1;
        if (idx < 1) {
            throw new IllegalArgumentException("vlookup returnCol " + returnCol + " < keyCol " + keyCol);
        }
        String c1 = BnExcelRef.colLetter(keyCol);
        String c2 = BnExcelRef.colLetter(returnCol);
        String range = sheetQuoted + "!$" + c1 + "$" + rowStart + ":$" + c2 + "$" + rowEnd;
        return "IFERROR(VLOOKUP(" + keyAddr + "," + range + "," + idx + ",0)," + ifNotFound + ")";
    }

    /** 物料主数据单键查找（采购、交期等）。已有 {@link #matLookup} 的格子不改。 */
    public static String matVlookup(BnExportContext ctx, int returnCol, String pnAddr, String ifNotFound) {
        return vlookupBounded(shMat(ctx), BnSourceCols.MAT_PN, returnCol,
                BnSourceCols.MAT_DATA_START, ctx.bounds().matEnd, pnAddr, ifNotFound);
    }

    /** L/T = 交货时间 + 收货处理时间，两次有界 VLOOKUP（与汇总一致，不用 LET/MATCH）。 */
    public static String matLtVlookup(BnExportContext ctx, String pnAddr) {
        String d = matVlookup(ctx, BnSourceCols.MAT_DELIVERY, pnAddr, "0");
        String r = matVlookup(ctx, BnSourceCols.MAT_RECEIPT, pnAddr, "0");
        return "N(" + d + ")+N(" + r + ")";
    }

    /** BOM 供应商：按料号 VLOOKUP 取第一条，避免双条件 MATCH 数组。 */
    public static String bomSupplierVlookup(BnExportContext ctx, String pnAddr) {
        return vlookupBounded(shBom(ctx), BnSourceCols.BOM_PN, BnSourceCols.BOM_SUPP,
                BnSourceCols.BOM_DATA_START, ctx.bounds().bomEnd, pnAddr, "\"\"");
    }

    /** 分机种 L/T：与 {@link #matLtVlookup} 相同，避免 LET+MATCH 出 0/`-` 且更慢。 */
    public static String matLt(BnExportContext ctx, String pnAddr) {
        return matLtVlookup(ctx, pnAddr);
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
        return letWrap("r," + rawExpr + ",IFERROR(IF(ISNUMBER(r),IF(r>1,r/100,r),IF(RIGHT(r,1)=\"%\","
                + "--SUBSTITUTE(r,\"%\",\"\")/100,IF(r=\"\",0,--r))),0)");
    }

    public static String rdLookup(BnExportContext ctx, int returnCol, String pnAddr, String ifNotFound) {
        return BnExcelCompat.xlookup(pnAddr, rdCol(ctx, BnSourceCols.RD_PN),
                rdCol(ctx, returnCol), ifNotFound);
    }

    public static String processFormula(String processAddr) {
        return "IF(LEFT(" + processAddr + ",3)=\"504\",\"" + BnOutLayout.ITEM_PCBA + "\"," + processAddr + ")";
    }

    public static String bomQtySum(BnExportContext ctx, String modelAddr, String planProc, String pnAddr) {
        return bomQtySum(ctx, modelAddr, planProc, pnAddr, false);
    }

    /**
     * 分机种用量：与 {@link #bomQtySum} / 汇总一致——同机种+料号求和（多 Parent 行相加）。
     * PCBA 仍只认 504-*；非 PCBA 不再按制程端精确过滤（避免同 CB 多 Parent 只命中一行）。
     */
    public static String bomQtySumForProcess(BnExportContext ctx, String modelAddr, String planProc, String pnAddr) {
        return bomQtySum(ctx, modelAddr, planProc, pnAddr, false);
    }

    private static String bomQtySum(BnExportContext ctx, String modelAddr, String planProc, String pnAddr,
                                    boolean matchProcess) {
        String cQ = bomCol(ctx, BnSourceCols.BOM_QTY);
        String cPn = bomCol(ctx, BnSourceCols.BOM_PN);
        String cM = bomCol(ctx, BnSourceCols.BOM_MODEL);
        String modelPat = "\"*\"&" + modelAddr + "&\"*\"";
        String cP = bomCol(ctx, BnSourceCols.BOM_PROC);
        if (BnOutLayout.isPcbaProcess(planProc)) {
            return "SUMIFS(" + cQ + "," + cPn + "," + pnAddr + "," + cM + "," + modelPat
                    + "," + cP + ",\"504-*\")";
        }
        if (!matchProcess) {
            return "SUMIFS(" + cQ + "," + cPn + "," + pnAddr + "," + cM + "," + modelPat + ")";
        }
        String procLit = "\"" + (planProc == null ? "" : planProc.replace("\"", "\"\"")) + "\"";
        return "SUMIFS(" + cQ + "," + cPn + "," + pnAddr + "," + cM + "," + modelPat
                + "," + cP + "," + procLit + ")";
    }

    public static String bomSupplier(BnExportContext ctx, String modelAddr, String pnAddr) {
        return bomModelPnLookup(ctx, modelAddr, pnAddr, BnSourceCols.BOM_SUPP, "\"\"");
    }

    private static String bomModelPnMatch(BnExportContext ctx, String modelAddr, String pnAddr) {
        String cPn = bomCol(ctx, BnSourceCols.BOM_PN);
        String cM = bomCol(ctx, BnSourceCols.BOM_MODEL);
        return "(ISNUMBER(SEARCH(" + modelAddr + "," + cM + ")))*(" + cPn + "=" + pnAddr + ")";
    }

    private static String bomModelPnLookup(BnExportContext ctx, String modelAddr, String pnAddr, int returnCol,
                                           String ifNotFound) {
        return BnExcelCompat.xlookupOne(bomModelPnMatch(ctx, modelAddr, pnAddr),
                bomCol(ctx, returnCol), ifNotFound);
    }

    private static String bomIsDoFlag(BnExportContext ctx, String modelAddr, String pnAddr) {
        return bomModelPnLookup(ctx, modelAddr, pnAddr, BnSourceCols.BOM_IS_DO, "\"\"");
    }

    /** 汇总等无分机种上下文：BOM 任一行该料号 IsDo=是 即视为 DO。 */
    private static String bomIsDoFlagForPn(BnExportContext ctx, String pnAddr) {
        String cPn = bomCol(ctx, BnSourceCols.BOM_PN);
        String cDo = bomCol(ctx, BnSourceCols.BOM_IS_DO);
        return "IF(COUNTIFS(" + cPn + "," + pnAddr + "," + cDo + "," + BnExcelRef.lit("是") + ")>0,"
                + BnExcelRef.lit("是") + ",\"\")";
    }

    private static String stkPlantsArray() {
        return "{\"" + BnOutLayout.STK_FAC_1000 + "\",\""
                + BnOutLayout.STK_FAC_2000 + "\",\""
                + BnOutLayout.STK_FAC_5000 + "\"}";
    }

    /** 三厂线边合计：criteria 为 plants 数组或 LET 变量名。 */
    private static String stockSumPlants(BnExportContext ctx, int valueCol, String pnAddr, String plantsCriteria,
                                         String lineSide) {
        String stkR = stkCol(ctx, valueCol);
        String pnR = stkCol(ctx, BnSourceCols.STK_PN);
        String facR = stkCol(ctx, BnSourceCols.STK_FACTORY);
        String lsR = stkCol(ctx, BnSourceCols.STK_LINE_SIDE);
        return "SUM(IFERROR(SUMIFS(" + stkR + "," + pnR + "," + pnAddr + "," + facR + "," + plantsCriteria
                + "," + lsR + "," + BnExcelRef.lit(lineSide) + "),0))";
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
        String mfg = stockSum(ctx, valueCol, pnAddr, factory, "MFG");
        String flag = bomIsDoFlag(ctx, modelAddr, pnAddr);
        return letWrap("flag," + flag + ",rd," + rd + ",mfg," + mfg
                + ",rd+IF(flag=" + BnExcelRef.lit("是") + ",mfg,0)");
    }

    /** 分机种 RD未清-总：库存 OPO汇总，线边 RD，三厂合计。 */
    public static String stockOpoTotalByPn(BnExportContext ctx, String pnAddr) {
        return stockOpoTotalByPn(ctx, pnAddr, null, null);
    }

    public static String stockOpoTotalByPn(BnExportContext ctx, String pnAddr, String modelAddr, String planProc) {
        if (modelAddr != null && !modelAddr.isEmpty() && planProc != null) {
            return stockAllFactories(ctx, BnSourceCols.STK_OPO, pnAddr, modelAddr, planProc);
        }
        String rd = stockOpoRdAllFactories(ctx, pnAddr);
        String mfg = stockSumPlants(ctx, BnSourceCols.STK_OPO, pnAddr, stkPlantsArray(), "MFG");
        String flag = bomIsDoFlagForPn(ctx, pnAddr);
        return letWrap("flag," + flag + ",rd," + rd + ",mfg,IF(flag=" + BnExcelRef.lit("是") + "," + mfg + ",0),rd+mfg");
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
        return stockSumPlants(ctx, BnSourceCols.STK_OPO, pnAddr, stkPlantsArray(), "RD");
    }

    public static String stockAllFactories(BnExportContext ctx, int valueCol, String pnAddr,
                                           String modelAddr, String planProc) {
        String plants = stkPlantsArray();
        String rd = stockSumPlants(ctx, valueCol, pnAddr, "plants", "RD");
        String mfgAll = stockSumPlants(ctx, valueCol, pnAddr, "plants", "MFG");
        String flag = bomIsDoFlag(ctx, modelAddr, pnAddr);
        return letWrap("plants," + plants + ",flag," + flag + ",rd," + rd + ",mfg,IF(flag="
                + BnExcelRef.lit("是") + "," + mfgAll + ",0),rd+mfg");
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

    /** 到料计划周量：有界 INDEX+MATCH（仅统计截止标记「以上此行填充」上一行及之上的行）。 */
    public static String arrivalWeekIndexed(int pnRow, int weekCol, int weekCount, int pnCol, int hdrRow) {
        int lastPeriod = resolveArrivalLastPeriodCol(weekCount);
        String pnAddr = BnExcelRef.addrAbs(pnCol, pnRow);
        String hdrAddr = BnExcelRef.addrAbsCol(weekCol, hdrRow);
        return arrivalWeekCore(pnAddr, hdrAddr, lastPeriod);
    }

    /** 机种/汇总表天数行：表头为日期序列或周区间/月缩写均可累加。 */
    public static String weekCumDaysUniversalRow(int weekStartCol, int hdrRow, int ltDaysRow) {
        String raw = "INDEX($" + hdrRow + ":$" + hdrRow + ",COLUMN())";
        String prev = "IF(COLUMN()=" + weekStartCol + ",0,--INDEX($" + ltDaysRow + ":$" + ltDaysRow + ",COLUMN()-1))";
        String dVal = "IF(ISNUMBER(raw),DAY(EOMONTH(raw,0)),IF(h=\"\",0,IF(span>0,span,"
                + BnWeekHdrExpr.monthDaysFallback() + ")))";
        return letWrap("raw," + raw + ",p," + prev + "," + BnWeekHdrExpr.periodSpanDaysFlatArgs()
                + ",d," + dVal + ",p+d");
    }

    /** 到料周列：精确表头匹配；仅允许 ~→` 一种兼容，禁止 mmm-yy（同月多周会错位）。 */
    private static String arrivalPeriodColMatch(String hdrAddr, String periodHdrRange) {
        String exact = "MATCH(" + hdrAddr + "," + periodHdrRange + ",0)";
        String tilde = "MATCH(SUBSTITUTE(" + hdrAddr + ",\"~\",CHAR(96))," + periodHdrRange + ",0)";
        return "IFERROR(" + exact + ",IFERROR(" + tilde + ",0))";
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

    /** 分机种：同厂、同料、是否禁用不是「否」，且库位归属部门（线边）为 RD。 */
    public static String blockedStock(BnExportContext ctx, String pnAddr, String factory) {
        String sh = shBlock(ctx);
        int start = BnSheetLayout.InventoryBlock.DATA_START_ROW;
        String line = BnExcelRef.colLetter(BnInventoryBlockFormulas.COL_LINE);
        return "IFERROR(SUMIFS(" + sh + "!$H$" + start + ":$H$10000," + sh + "!$C$" + start + ":$C$10000," + pnAddr
                + "," + sh + "!$A$" + start + ":$A$10000," + BnExcelRef.lit(factory)
                + "," + sh + "!$S$" + start + ":$S$10000,\"<>否\","
                + sh + "!$" + line + "$" + start + ":$" + line + "$10000,\"RD\"),0)";
    }

    private static String shBlock(BnExportContext ctx) {
        return BnExcelRef.sheet(BnSheetNames.INVENTORY_BLOCK);
    }

    /** RD库存-1000/2000/5000：RD 线边求和；BOM 是否 DO=是 时再加同厂 MFG，再减 RD 禁用库存。 */
    public static String rdStockFactory(BnExportContext ctx, String pnAddr, String factory) {
        return rdStockFactory(ctx, pnAddr, factory, null, null);
    }

    public static String rdStockFactory(BnExportContext ctx, String pnAddr, String factory,
                                        String modelAddr, String planProc) {
        String qtyPart;
        if (modelAddr != null && !modelAddr.isEmpty() && planProc != null) {
            qtyPart = stockRdMfg(ctx, BnSourceCols.STK_QTY, pnAddr, factory, modelAddr, planProc);
        } else {
            qtyPart = stockSum(ctx, BnSourceCols.STK_QTY, pnAddr, factory, "RD");
        }
        return qtyPart + "-" + blockedStock(ctx, pnAddr, factory);
    }

    public static String rdStock1000(BnExportContext ctx, String pnAddr, String modelAddr, String planProc) {
        return rdStockFactory(ctx, pnAddr, BnOutLayout.STK_FAC_1000, modelAddr, planProc);
    }

    public static String rdStock2000(BnExportContext ctx, String pnAddr, String modelAddr, String planProc) {
        return rdStockFactory(ctx, pnAddr, BnOutLayout.STK_FAC_2000, modelAddr, planProc);
    }

    public static String rdStock5000(BnExportContext ctx, String pnAddr, String modelAddr, String planProc) {
        return rdStockFactory(ctx, pnAddr, BnOutLayout.STK_FAC_5000, modelAddr, planProc);
    }

    /**
     * 瓶颈汇总 I 列：全行库存 − 非 DO 时的 MFG 线边 − 禁用库存（与分机种一致：量产=线边 MFG 仅 DO=是 计入）。
     */
    public static String summaryStockQty(BnExportContext ctx, String pnAddr) {
        String all = stockSum(ctx, BnSourceCols.STK_QTY, pnAddr, null, null);
        String mfg = stockSum(ctx, BnSourceCols.STK_QTY, pnAddr, null, "MFG");
        String flag = bomIsDoFlagForPn(ctx, pnAddr);
        return all + "-IF(" + flag + "=" + BnExcelRef.lit("是") + ",0," + mfg + ")"
                + "-" + blockedStockAll(ctx, pnAddr);
    }

    public static String summaryPrPo(BnExportContext ctx, String pnAddr) {
        return stockSum(ctx, BnSourceCols.STK_PR_PO, pnAddr, null, null);
    }

    public static String summaryPoExec(BnExportContext ctx, String pnAddr) {
        return stockSum(ctx, BnSourceCols.STK_PO_EXEC, pnAddr, null, null);
    }

    public static String summaryStockQtyAltGroup(BnExportContext ctx, java.util.List<String> members) {
        return altGroupSum(members, pn -> summaryStockQty(ctx, pn));
    }

    public static String summaryPrPoAltGroup(BnExportContext ctx, java.util.List<String> members) {
        return altGroupSum(members, pn -> summaryPrPo(ctx, pn));
    }

    public static String summaryPoExecAltGroup(BnExportContext ctx, java.util.List<String> members) {
        return altGroupSum(members, pn -> summaryPoExec(ctx, pn));
    }

    public static String rdStockFactoryAltGroup(BnExportContext ctx, java.util.List<String> members, String factory) {
        return altGroupSum(members, pn -> rdStockFactory(ctx, formulaLit(pn), factory));
    }

    public static String rdOpoAltGroup(BnExportContext ctx, java.util.List<String> members) {
        return altGroupSum(members, pn -> stockOpoRdAllFactories(ctx, formulaLit(pn)));
    }

    public static String rdOprAltGroup(BnExportContext ctx, String modelAddr, java.util.List<String> members) {
        return altGroupSum(members, pn -> stockAllFactories(ctx, BnSourceCols.STK_RD_OPR,
                formulaLit(pn), modelAddr, ""));
    }

    private static String blockedStockAll(BnExportContext ctx, String pnAddr) {
        String sh = shBlock(ctx);
        int start = BnSheetLayout.InventoryBlock.DATA_START_ROW;
        return "IFERROR(SUMIFS(" + sh + "!$H$" + start + ":$H$10000," + sh + "!$C$" + start + ":$C$10000," + pnAddr
                + "," + sh + "!$S$" + start + ":$S$10000,\"<>否\"),0)";
    }

    private static String altGroupSum(java.util.List<String> members, java.util.function.Function<String, String> perPn) {
        if (members == null || members.isEmpty()) {
            return "0";
        }
        StringBuilder sb = new StringBuilder();
        for (String pn : members) {
            if (pn == null || pn.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('+');
            }
            sb.append('(').append(perPn.apply(pn.trim())).append(')');
        }
        return sb.length() == 0 ? "0" : sb.toString();
    }

    /**
     * 该机种+料号周需求（RD总需求 sheet，已含用量）；需求汇总版式按表头 MATCH 列。
     */
    public static String rdModelWeekQty(BnExportContext ctx, int weekOutCol, String modelAddr, String pnAddr) {
        if (weekOutCol < BnOutLayout.COL_WEEK_START || ctx.weekCount() <= 0) {
            return "0";
        }
        BnRdDemandSheetLayout rd = ctx.rdSheetLayout();
        String sh = shRd(ctx);
        int rdHdrRow = rd.headerRow;
        int dataStart = rd.dataStartRow;
        int rdEnd = rd.rdEndRow;
        int firstPeriod = rd.firstPeriodCol;
        int lastPeriod = Math.max(rd.lastPeriodCol, firstPeriod + ctx.weekCount() + 24);

        String hdrAddr = BnExcelRef.addrAbsCol(weekOutCol, BnOutLayout.ROW_HDR);
        String hdrRange = sh + "!$" + BnExcelRef.colLetter(firstPeriod) + "$" + rdHdrRow
                + ":$" + BnExcelRef.colLetter(lastPeriod) + "$" + rdHdrRow;
        String colIdx = BnWeekHdrExpr.periodColIndexMatch(hdrAddr, hdrRange);

        String cFirst = BnExcelRef.colLetter(firstPeriod);
        String cLast = BnExcelRef.colLetter(lastPeriod);
        String qtyRange = sh + "!$" + cFirst + "$" + dataStart + ":$" + cLast + "$" + rdEnd;
        String qtyCol = "INDEX(" + qtyRange + ",0," + colIdx + ")";

        String pnR = rdColRange(ctx, rd.pnCol, dataStart, rdEnd);
        String modelR = rdColRange(ctx, rd.modelCol, dataStart, rdEnd);
        return "IFERROR(SUMIFS(" + qtyCol + "," + pnR + "," + pnAddr + "," + modelR + "," + modelAddr + "),0)";
    }

    /** 需求汇总/RD 总需求：指定导出列上的机种+料号周量（单列表头，无数组 MATCH）。 */
    public static String rdDemandWeekAtCol(BnExportContext ctx, int rdSheetCol, String modelAddr, String pnAddr) {
        if (rdSheetCol <= 0) {
            return "0";
        }
        return rdDemandWeekSumifs(ctx, rdSheetCol, modelAddr, pnAddr);
    }

    /**
     * 按本 Sheet 表头单元格（周区间/月份显示格式）+ 分配类型，在 RD总需求 表头行匹配列后 SUMIFS。
     */
    public static String rdDemandWeekMatchHeader(BnExportContext ctx, int weekCol, int headerRow, String modelAddr,
                                                 String pnAddr, String periodGroup) {
        if (periodGroup == null || periodGroup.isEmpty()) {
            return "0";
        }
        if (!ctx.rdSheetLayout().demandSummaryFormat) {
            return "0";
        }
        String colIdx = rdPeriodColIndexByGroupAndHeader(ctx, headerRow, weekCol, periodGroup);
        return "IF(" + colIdx + "=0,0," + rdDemandWeekSumifsIndexed(ctx, colIdx, modelAddr, pnAddr) + ")";
    }

    /**
     * 分机种机型：本表日期 → 投产计划第 4 行 → 第 1 行分配类型 → RD总需求第 1 行+第 2 行 → SUMIFS 机种+料号。
     * 若导出现场已能解析列号，直接 SUMIFS 单列，避免每格数组 MATCH。
     */
    public static String modelDemandWeek(BnExportContext ctx, BnDemandSummaryValues demandSummary, int outCol,
                                         int headerRow, String modelAddr, String pnAddr, String periodLabel) {
        String group = ctx.planDemandGroupForPeriod(periodLabel);
        int resolved = rdColForPeriod(ctx, demandSummary, periodLabel, group);
        if (resolved > 0) {
            return rdDemandWeekAtCol(ctx, resolved, modelAddr, pnAddr);
        }
        String hdr = BnExcelRef.addrAbs(outCol, headerRow);
        return liveDemandSumifs(ctx, hdr, planGroupForHeader(hdr), modelAddr, pnAddr);
    }

    /** 分机种其他机种：同一分配列，料号相同，机种不等于本机种。 */
    public static String modelOtherDemandWeek(BnExportContext ctx, int outCol, int headerRow,
                                              String modelExcludeAddr, String pnExpr) {
        String hdr = BnExcelRef.addrAbs(outCol, headerRow);
        return liveDemandSumifs(ctx, hdr, planGroupForHeader(hdr), "\"<>\"&" + modelExcludeAddr, pnExpr);
    }

    /** 分机种其他机种：能解析列号时走单列 SUMIFS（与 {@link #modelDemandWeek} 同策略）。 */
    public static String modelOtherDemandWeek(BnExportContext ctx, BnDemandSummaryValues demandSummary, int outCol,
                                              int headerRow, String modelExcludeAddr, String pnExpr,
                                              String periodLabel) {
        String group = ctx.planDemandGroupForPeriod(periodLabel);
        int resolved = rdColForPeriod(ctx, demandSummary, periodLabel, group);
        if (resolved > 0) {
            return rdDemandWeekAtCol(ctx, resolved, "\"<>\"&" + modelExcludeAddr, pnExpr);
        }
        return modelOtherDemandWeek(ctx, outCol, headerRow, modelExcludeAddr, pnExpr);
    }

    public static String modelOtherDemandWeekForMaterial(BnExportContext ctx, int outCol, int headerRow, int mainRow,
                                                         String modelExcludeAddr, boolean altGroupSiblings,
                                                         java.util.List<String> altMembers) {
        return modelOtherDemandWeekForMaterial(ctx, null, outCol, headerRow, mainRow, modelExcludeAddr,
                altGroupSiblings, altMembers, null);
    }

    public static String modelOtherDemandWeekForMaterial(BnExportContext ctx, BnDemandSummaryValues demandSummary,
                                                         int outCol, int headerRow, int mainRow,
                                                         String modelExcludeAddr, boolean altGroupSiblings,
                                                         java.util.List<String> altMembers, String periodLabel) {
        return modelOtherDemandWeekForMaterial(ctx, demandSummary, outCol, headerRow, mainRow,
                java.util.List.of(modelExcludeAddr), altGroupSiblings, altMembers, periodLabel,
                BnOutLayout.BLOCK_SIZE);
    }

    /**
     * 其他机种周需求：排除 Sheet 内全部机种（合并分机种时）。
     * 多机种排除 = 料号总需求 − 各机种行需求。
     */
    public static String modelOtherDemandWeekForMaterial(BnExportContext ctx, BnDemandSummaryValues demandSummary,
                                                         int outCol, int headerRow, int mainRow,
                                                         java.util.List<String> modelExcludeAddrs,
                                                         boolean altGroupSiblings,
                                                         java.util.List<String> altMembers, String periodLabel,
                                                         int pnRowCapacity) {
        if (altMembers == null || altMembers.isEmpty()) {
            return "0";
        }
        int capacity = Math.max(1, pnRowCapacity);
        if (altMembers.size() == 1) {
            return modelOtherDemandExcluding(ctx, demandSummary, outCol, headerRow, modelExcludeAddrs,
                    BnExcelRef.addr(BnOutLayout.COL_PN, mainRow), periodLabel);
        }
        if (altGroupSiblings) {
            StringBuilder sum = new StringBuilder();
            int limit = Math.min(altMembers.size(), capacity);
            for (int i = 0; i < limit; i++) {
                if (sum.length() > 0) {
                    sum.append('+');
                }
                sum.append('(').append(modelOtherDemandExcluding(ctx, demandSummary, outCol, headerRow,
                        modelExcludeAddrs, BnExcelRef.addr(BnOutLayout.COL_PN, mainRow + i), periodLabel))
                        .append(')');
            }
            return sum.length() == 0 ? "0" : sum.toString();
        }
        StringBuilder sum = new StringBuilder();
        for (String member : altMembers) {
            if (member == null || member.isEmpty()) {
                continue;
            }
            if (sum.length() > 0) {
                sum.append('+');
            }
            sum.append('(').append(modelOtherDemandExcluding(ctx, demandSummary, outCol, headerRow,
                    modelExcludeAddrs, formulaLit(member.trim()), periodLabel)).append(')');
        }
        return sum.length() == 0 ? "0" : sum.toString();
    }

    /** 单料号：总需求 − Sheet 内各机种需求；单机种时退回 {@code <>} 排除。 */
    public static String modelOtherDemandExcluding(BnExportContext ctx, BnDemandSummaryValues demandSummary,
                                                   int outCol, int headerRow,
                                                   java.util.List<String> modelExcludeAddrs, String pnExpr,
                                                   String periodLabel) {
        if (modelExcludeAddrs == null || modelExcludeAddrs.isEmpty()) {
            return modelOtherDemandWeek(ctx, demandSummary, outCol, headerRow, "\"\"", pnExpr, periodLabel);
        }
        if (modelExcludeAddrs.size() == 1) {
            return modelOtherDemandWeek(ctx, demandSummary, outCol, headerRow, modelExcludeAddrs.get(0),
                    pnExpr, periodLabel);
        }
        String group = ctx.planDemandGroupForPeriod(periodLabel);
        int resolved = rdColForPeriod(ctx, demandSummary, periodLabel, group);
        String total;
        if (resolved > 0) {
            total = rdDemandWeekSumifsPnOnly(ctx, resolved, pnExpr);
        } else {
            String hdr = BnExcelRef.addrAbs(outCol, headerRow);
            total = liveDemandSumifsPnOnly(ctx, hdr, planGroupForHeader(hdr), pnExpr);
        }
        StringBuilder sb = new StringBuilder(total);
        for (String modelAddr : modelExcludeAddrs) {
            if (modelAddr == null || modelAddr.isEmpty()) {
                continue;
            }
            sb.append("-(").append(modelDemandWeek(ctx, demandSummary, outCol, headerRow, modelAddr, pnExpr,
                    periodLabel)).append(')');
        }
        return sb.toString();
    }

    /** 汇总分配前/后：固定分配类型 + 本列表头日期，对 RD总需求第 1、2 行后 SUMIFS。 */
    public static String summaryDemandWeek(BnExportContext ctx, BnDemandSummaryValues demandSummary, int outCol,
                                           int headerRow, String modelAddr, String pnAddr, String periodGroup,
                                           String periodLabel) {
        if (periodGroup == null || periodGroup.isEmpty()) {
            return "0";
        }
        int resolved = rdColForPeriod(ctx, demandSummary, periodLabel, periodGroup);
        if (resolved > 0) {
            return rdDemandWeekAtCol(ctx, resolved, modelAddr, pnAddr);
        }
        String hdr = BnExcelRef.addrAbs(outCol, headerRow);
        return liveDemandSumifs(ctx, hdr, formulaLit(periodGroup), modelAddr, pnAddr);
    }

    /** 投产计划：日期在第 4 行，对应列第 1 行是分配类型。 */
    static String planGroupForHeader(String hdrAddr) {
        String sh = BnExcelRef.sheet(BnSheetNames.PROD_PLAN);
        String c1 = BnExcelRef.colLetter(BnSheetLayout.ProdPlan.FIRST_PERIOD_COL);
        String c2 = BnExcelRef.colLetter(BnSheetLayout.ProdPlan.MAX_PERIOD_COL);
        int dateRow = BnSheetLayout.ProdPlan.HEADER_ROW;
        String dates = sh + "!$" + c1 + "$" + dateRow + ":$" + c2 + "$" + dateRow;
        String groups = sh + "!$" + c1 + "$1:$" + c2 + "$1";
        return "IFERROR(INDEX(" + groups + ",MATCH(" + hdrAddr + "," + dates + ",0)),\"\")";
    }

    /**
     * 表头对表头后 SUMIFS。列下标只扫分配类型行和日期行，不扫数据区。
     * 周区间文字精确匹配；对不上再按 mmm-yy 对月份。用 LET 缓存列号，避免 INDEX/MATCH 重复求值。
     */
    private static String liveDemandSumifs(BnExportContext ctx, String hdrAddr, String groupExpr,
                                           String modelCriteria, String pnExpr) {
        BnRdDemandSheetLayout rd = ctx.rdSheetLayout();
        if (!rd.demandSummaryFormat) {
            return "0";
        }
        int first = rd.firstPeriodCol;
        int last = Math.max(rd.lastPeriodCol, DemandSummaryLayout.MAX_PERIOD_COL);
        String c1 = BnExcelRef.colLetter(first);
        String c2 = BnExcelRef.colLetter(last);
        String sh = shRd(ctx);
        String gRange = sh + "!$" + c1 + "$" + rd.groupRow + ":$" + c2 + "$" + rd.groupRow;
        String hRange = sh + "!$" + c1 + "$" + rd.headerRow + ":$" + c2 + "$" + rd.headerRow;
        String both = "(" + gRange + "=" + groupExpr + ")*(" + hRange + "=" + hdrAddr + ")";
        String month = "(" + gRange + "=" + groupExpr + ")*(TEXT(" + hRange + ",\"mmm-yy\")=TEXT(" + hdrAddr
                + ",\"mmm-yy\"))";
        String colIdx = "IFERROR(MATCH(1,INDEX(" + both + ",0),0),IFERROR(MATCH(1,INDEX(" + month + ",0),0),0))";
        int dataStart = rd.dataStartRow;
        int rdEnd = Math.max(rdDataEnd(ctx), dataStart);
        String qtyRange = sh + "!$" + c1 + "$" + dataStart + ":$" + c2 + "$" + rdEnd;
        String pnR = rdColRange(ctx, rd.pnCol, dataStart, rdEnd);
        String modelR = rdColRange(ctx, rd.modelCol, dataStart, rdEnd);
        return letWrap("c," + colIdx + ",IF(c<1,0,IFERROR(SUMIFS(INDEX(" + qtyRange + ",0,c)," + pnR + ","
                + pnExpr + "," + modelR + "," + modelCriteria + "),0))");
    }

    /** 日期区间 + 分配类型（瓶颈分配-物料 / 光学投产-DP）→ RD 需求汇总上的那一列。 */
    private static int rdColForPeriod(BnExportContext ctx, BnDemandSummaryValues demandSummary, String periodLabel,
                                      String periodGroup) {
        if (demandSummary == null || periodGroup == null || periodGroup.isEmpty()
                || periodLabel == null || periodLabel.isEmpty()) {
            return 0;
        }
        return demandSummary.rdExportColFor(periodGroup, periodLabel);
    }

    private static String rdDemandWeekSumifsIndexed(BnExportContext ctx, String colIdxExpr, String modelAddr,
                                                    String pnAddr) {
        BnRdDemandSheetLayout rd = ctx.rdSheetLayout();
        int dataStart = rd.dataStartRow;
        int rdEnd = rd.rdEndRow;
        int firstPeriod = rd.firstPeriodCol;
        int lastPeriod = Math.max(rd.lastPeriodCol, firstPeriod + ctx.weekCount() + 24);
        String cFirst = BnExcelRef.colLetter(firstPeriod);
        String cLast = BnExcelRef.colLetter(lastPeriod);
        String sh = shRd(ctx);
        String qtyRange = sh + "!$" + cFirst + "$" + dataStart + ":$" + cLast + "$" + rdEnd;
        String qtyCol = "INDEX(" + qtyRange + ",0," + colIdxExpr + ")";
        String pnR = rdColRange(ctx, rd.pnCol, dataStart, rdEnd);
        String modelR = rdColRange(ctx, rd.modelCol, dataStart, rdEnd);
        return "IFERROR(SUMIFS(" + qtyCol + "," + pnR + "," + pnAddr + "," + modelR + "," + modelAddr + "),0)";
    }

    private static String rdDemandWeekSumifs(BnExportContext ctx, int rdSheetCol, String modelCriteria, String pnExpr) {
        BnRdDemandSheetLayout rd = ctx.rdSheetLayout();
        int dataStart = rd.dataStartRow;
        int rdEnd = Math.max(rdDataEnd(ctx), dataStart);
        String colLet = BnExcelRef.colLetter(rdSheetCol);
        String sh = shRd(ctx);
        String qtyRange = sh + "!$" + colLet + "$" + dataStart + ":$" + colLet + "$" + rdEnd;
        String pnR = rdColRange(ctx, rd.pnCol, dataStart, rdEnd);
        String modelR = rdColRange(ctx, rd.modelCol, dataStart, rdEnd);
        return "IFERROR(SUMIFS(" + qtyRange + "," + pnR + "," + pnExpr + "," + modelR + "," + modelCriteria + "),0)";
    }

    /** 仅按料号汇总（不含机种条件），用于多机种排除：总需求 − 各机种。 */
    private static String rdDemandWeekSumifsPnOnly(BnExportContext ctx, int rdSheetCol, String pnExpr) {
        BnRdDemandSheetLayout rd = ctx.rdSheetLayout();
        int dataStart = rd.dataStartRow;
        int rdEnd = Math.max(rdDataEnd(ctx), dataStart);
        String colLet = BnExcelRef.colLetter(rdSheetCol);
        String sh = shRd(ctx);
        String qtyRange = sh + "!$" + colLet + "$" + dataStart + ":$" + colLet + "$" + rdEnd;
        String pnR = rdColRange(ctx, rd.pnCol, dataStart, rdEnd);
        return "IFERROR(SUMIFS(" + qtyRange + "," + pnR + "," + pnExpr + "),0)";
    }

    private static String liveDemandSumifsPnOnly(BnExportContext ctx, String hdrAddr, String groupExpr,
                                                 String pnExpr) {
        BnRdDemandSheetLayout rd = ctx.rdSheetLayout();
        if (!rd.demandSummaryFormat) {
            return "0";
        }
        int first = rd.firstPeriodCol;
        int last = Math.max(rd.lastPeriodCol, DemandSummaryLayout.MAX_PERIOD_COL);
        String c1 = BnExcelRef.colLetter(first);
        String c2 = BnExcelRef.colLetter(last);
        String sh = shRd(ctx);
        String gRange = sh + "!$" + c1 + "$" + rd.groupRow + ":$" + c2 + "$" + rd.groupRow;
        String hRange = sh + "!$" + c1 + "$" + rd.headerRow + ":$" + c2 + "$" + rd.headerRow;
        String both = "(" + gRange + "=" + groupExpr + ")*(" + hRange + "=" + hdrAddr + ")";
        String month = "(" + gRange + "=" + groupExpr + ")*(TEXT(" + hRange + ",\"mmm-yy\")=TEXT(" + hdrAddr
                + ",\"mmm-yy\"))";
        String colIdx = "IFERROR(MATCH(1,INDEX(" + both + ",0),0),IFERROR(MATCH(1,INDEX(" + month + ",0),0),0))";
        int dataStart = rd.dataStartRow;
        int rdEnd = Math.max(rdDataEnd(ctx), dataStart);
        String qtyRange = sh + "!$" + c1 + "$" + dataStart + ":$" + c2 + "$" + rdEnd;
        String pnR = rdColRange(ctx, rd.pnCol, dataStart, rdEnd);
        return letWrap("c," + colIdx + ",IF(c<1,0,IFERROR(SUMIFS(INDEX(" + qtyRange + ",0,c)," + pnR + ","
                + pnExpr + "),0))");
    }

    /** RD 总需求：仅料号、不限机种。 */
    private static String rdModelWeekQtyAllModels(BnExportContext ctx, int weekOutCol, String pnAddr) {
        if (weekOutCol < BnOutLayout.COL_WEEK_START || ctx.weekCount() <= 0) {
            return "0";
        }
        BnRdDemandSheetLayout rd = ctx.rdSheetLayout();
        String sh = shRd(ctx);
        int rdHdrRow = rd.headerRow;
        int dataStart = rd.dataStartRow;
        int rdEnd = rd.rdEndRow;
        int firstPeriod = rd.firstPeriodCol;
        int lastPeriod = Math.max(rd.lastPeriodCol, firstPeriod + ctx.weekCount() + 24);
        String hdrAddr = BnExcelRef.addrAbsCol(weekOutCol, BnOutLayout.ROW_HDR);
        String hdrRange = sh + "!$" + BnExcelRef.colLetter(firstPeriod) + "$" + rdHdrRow
                + ":$" + BnExcelRef.colLetter(lastPeriod) + "$" + rdHdrRow;
        String colIdx = BnWeekHdrExpr.periodColIndexMatch(hdrAddr, hdrRange);
        String cFirst = BnExcelRef.colLetter(firstPeriod);
        String cLast = BnExcelRef.colLetter(lastPeriod);
        String qtyRange = sh + "!$" + cFirst + "$" + dataStart + ":$" + cLast + "$" + rdEnd;
        String qtyCol = "INDEX(" + qtyRange + ",0," + colIdx + ")";
        String pnR = rdColRange(ctx, rd.pnCol, dataStart, rdEnd);
        return "IFERROR(SUMIFS(" + qtyCol + "," + pnR + "," + pnAddr + "),0)";
    }

    /** RD 需求汇总版式：第 1 行分配类型 + 第 2 行表头与当前列表头一致（含 mmm-yy 月份）。 */
    private static String rdPeriodColIndexByGroupAndHeader(BnExportContext ctx, int headerRow, int weekCol,
                                                           String periodGroup) {
        BnRdDemandSheetLayout rd = ctx.rdSheetLayout();
        String sh = shRd(ctx);
        int groupRow = rd.groupRow;
        int hdrRow = rd.headerRow;
        int firstPeriod = rd.firstPeriodCol;
        int lastPeriod = Math.max(rd.lastPeriodCol, firstPeriod + ctx.weekCount() + 24);
        String hdrAddr = BnExcelRef.addrAbsCol(weekCol, headerRow);
        String cFirst = BnExcelRef.colLetter(firstPeriod);
        String cLast = BnExcelRef.colLetter(lastPeriod);
        String groupRange = sh + "!$" + cFirst + "$" + groupRow + ":$" + cLast + "$" + groupRow;
        String hdrRange = sh + "!$" + cFirst + "$" + hdrRow + ":$" + cLast + "$" + hdrRow;
        String groupLit = formulaLit(periodGroup);
        String gEq = groupRange + "=" + groupLit;
        String exact = "MATCH(1,INDEX((g)*(" + hdrRange + "=" + hdrAddr + "),0),0)";
        String mmm = "MATCH(1,INDEX((g)*(TEXT(" + hdrRange + ",\"mmm-yy\")=TEXT(" + hdrAddr + ",\"mmm-yy\")),0),0)";
        return letWrap("g," + gEq + ",IFERROR(" + exact + ",IFERROR(" + mmm + ",0))");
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
        String colIdx = BnWeekHdrExpr.periodColIndexMatch(hdrAddr, hdrRange);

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
        return rdOtherWeekForMaterial(ctx, outCol, mainRow, java.util.List.of(modelExcludeAddr),
                altGroupSiblings, altMembers, BnOutLayout.BLOCK_SIZE);
    }

    public static String rdOtherWeekForMaterial(BnExportContext ctx, int outCol, int mainRow,
                                                java.util.List<String> modelExcludeAddrs,
                                                boolean altGroupSiblings,
                                                java.util.List<String> altMembers, int pnRowCapacity) {
        if (altMembers == null || altMembers.isEmpty()) {
            return "0";
        }
        int capacity = Math.max(1, pnRowCapacity);
        if (altMembers.size() == 1) {
            return rdOtherWeekExcluding(ctx, outCol, BnExcelRef.addr(BnOutLayout.COL_PN, mainRow),
                    modelExcludeAddrs);
        }
        if (altGroupSiblings) {
            StringBuilder sum = new StringBuilder();
            int limit = Math.min(altMembers.size(), capacity);
            for (int i = 0; i < limit; i++) {
                if (i > 0) {
                    sum.append('+');
                }
                int row = mainRow + i;
                sum.append('(').append(rdOtherWeekExcluding(ctx, outCol,
                        BnExcelRef.addr(BnOutLayout.COL_PN, row), modelExcludeAddrs)).append(')');
            }
            return sum.length() == 0 ? "0" : sum.toString();
        }
        return rdOtherWeekSumForMembers(ctx, outCol, altMembers, modelExcludeAddrs);
    }

    private static String rdOtherWeekExcluding(BnExportContext ctx, int outCol, String pnExpr,
                                               java.util.List<String> modelExcludeAddrs) {
        if (modelExcludeAddrs == null || modelExcludeAddrs.isEmpty()) {
            return rdOtherWeek(ctx, outCol, pnExpr, "\"\"");
        }
        if (modelExcludeAddrs.size() == 1) {
            return rdOtherWeek(ctx, outCol, pnExpr, modelExcludeAddrs.get(0));
        }
        String total = rdModelWeekQtyAllModels(ctx, outCol, pnExpr);
        StringBuilder sb = new StringBuilder(total);
        for (String modelAddr : modelExcludeAddrs) {
            if (modelAddr == null || modelAddr.isEmpty()) {
                continue;
            }
            sb.append("-(").append(rdModelWeekQty(ctx, outCol, modelAddr, pnExpr)).append(')');
        }
        return sb.toString();
    }

    private static String rdOtherWeekSumForMembers(BnExportContext ctx, int outCol,
                                                   java.util.List<String> members,
                                                   java.util.List<String> modelExcludeAddrs) {
        StringBuilder sum = new StringBuilder();
        for (String member : members) {
            if (member == null || member.isEmpty()) {
                continue;
            }
            if (sum.length() > 0) {
                sum.append('+');
            }
            sum.append('(').append(rdOtherWeekExcluding(ctx, outCol, formulaLit(member.trim()),
                    modelExcludeAddrs)).append(')');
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
        return arrivalWeekForModelBlock(mainRow, weekCol, weekCount, pnCol, hdrRow, altGroupSiblings, altMembers,
                BnOutLayout.BLOCK_SIZE);
    }

    public static String arrivalWeekForModelBlock(int mainRow, int weekCol, int weekCount, int pnCol, int hdrRow,
                                                  boolean altGroupSiblings, java.util.List<String> altMembers,
                                                  int pnRowCapacity) {
        if (altMembers == null || altMembers.size() <= 1) {
            return arrivalWeekIndexed(mainRow, weekCol, weekCount, pnCol, hdrRow);
        }
        if (altGroupSiblings) {
            StringBuilder sum = new StringBuilder();
            int limit = Math.min(altMembers.size(), Math.max(1, pnRowCapacity));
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
        int lastPeriod = resolveArrivalLastPeriodCol(weekCount);
        String pnLit = formulaLit(pn);
        String hdrAddr = BnExcelRef.addrAbsCol(weekCol, BnOutLayout.ROW_HDR);
        return arrivalWeekCore(pnLit, hdrAddr, lastPeriod);
    }

    private static int resolveArrivalLastPeriodCol(int weekCount) {
        Integer fromExport = BnExportSession.arrivalExportLastPeriodCol();
        if (fromExport != null && fromExport > 0) {
            return fromExport;
        }
        return arrivalLastPeriodColFallback(weekCount);
    }

    static int arrivalLastPeriodColFallback(int weekCount) {
        int firstPeriod = BnSourceCols.ARR_WEEK_START;
        return Math.min(firstPeriod + Math.max(weekCount, 1) + 10, BnSheetLayout.ArrivalPlan.MAX_PERIOD_COL);
    }

    private static String arrivalWeekCore(String pnExpr, String hdrAddr, int lastPeriodCol1) {
        String sh = BnExcelRef.sheet(BnSheetNames.ARRIVAL_PLAN);
        int arrHdrRow = BnSheetLayout.ArrivalPlan.HEADER_ROW;
        int pnSrcCol = BnSourceCols.ARR_PN;
        int firstPeriod = BnSheetLayout.ArrivalPlan.FIRST_PERIOD_COL;
        int start = BnSheetLayout.ArrivalPlan.DATA_START_ROW;
        String cFirst = BnExcelRef.colLetter(firstPeriod);
        String cLast = BnExcelRef.colLetter(lastPeriodCol1);
        String pnCol = BnExcelRef.colLetter(pnSrcCol);
        // 截止行只算一次写在到料计划!$AB$1，避免每格内嵌 MATCH($A:$A) 整列扫描
        String last = BnArrivalPlan.lastDataRowRef();
        String pnRange = sh + "!$" + pnCol + "$" + start + ":INDEX(" + sh + "!$" + pnCol + ":$" + pnCol + "," + last
                + ")";
        String hdrRange = sh + "!$" + cFirst + "$" + arrHdrRow + ":$" + cLast + "$" + arrHdrRow;
        String dataRange = sh + "!$" + cFirst + "$" + start + ":INDEX(" + sh + "!$" + cLast + ":$" + cLast + ","
                + last + ")";
        String rowIdx = "MATCH(" + pnExpr + "," + pnRange + ",0)";
        String colIdx = arrivalPeriodColMatch(hdrAddr, hdrRange);
        // 到料表无对应周表头时 col=0；INDEX(...,0) 在 Excel 会取整行首列，必须短路为 0
        return letWrap("c," + colIdx + ",r," + rowIdx + ",IFERROR(IF(c<1,0,INDEX(" + dataRange + ",r,c)),0)");
    }

    private static String formulaLit(String text) {
        if (text == null) {
            return "\"\"";
        }
        return "\"" + text.replace("\"", "\"\"") + "\"";
    }

    public static String qtyTimesOver(int mainRow) {
        return qtyTimesOver(mainRow, mainRow);
    }

    public static String qtyTimesOver(int qtyRow, int scrapRow) {
        String q = BnExcelRef.addrAbs(BnOutLayout.COL_QTY, qtyRow);
        return q + "*" + scrapTimesOver(scrapRow);
    }

    /** 分机种机型行：上面制程组头数量 × 用量 × (1+超领)。 */
    public static String mainWeekQty(int groupHdrRow, int mainRow, int outCol) {
        return mainWeekQty(groupHdrRow, mainRow, mainRow, outCol);
    }

    /**
     * 多机种合并：用量取本机种行，超领取块首（合并格）；组头取该机种对应黄行。
     */
    public static String mainWeekQty(int groupHdrRow, int qtyRow, int scrapRow, int outCol) {
        return BnExcelRef.addrAbs(outCol, groupHdrRow) + "*" + qtyTimesOver(qtyRow, scrapRow);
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
