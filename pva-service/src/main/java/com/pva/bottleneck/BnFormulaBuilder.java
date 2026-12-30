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

    /** 分机种「版本」：BOM Rev.（第 8 列），按料号取第一条。 */
    public static String bomRevVlookup(BnExportContext ctx, String pnAddr) {
        return vlookupBounded(shBom(ctx), BnSourceCols.BOM_PN, BnSourceCols.BOM_REV,
                BnSourceCols.BOM_DATA_START, ctx.bounds().bomEnd, pnAddr, "\"\"");
    }

    /** 分机种「描述」：BOM Description（第 11 列），取不到时退回物料主数据物料描述。 */
    public static String bomDescVlookup(BnExportContext ctx, String pnAddr) {
        String matDesc = matVlookup(ctx, BnSourceCols.MAT_DESC, pnAddr, "\"\"");
        return vlookupBounded(shBom(ctx), BnSourceCols.BOM_PN, BnSourceCols.BOM_DESC,
                BnSourceCols.BOM_DATA_START, ctx.bounds().bomEnd, pnAddr, matDesc);
    }

    /**
     * 分机种「品类」：优先 BOM Part Type（与原写死值同源），取不到时退回物料主数据二级品类。
     */
    public static String bomPartTypeVlookup(BnExportContext ctx, String pnAddr) {
        String matCat = matVlookup(ctx, BnSourceCols.MAT_CATEGORY, pnAddr, "\"\"");
        return vlookupBounded(shBom(ctx), BnSourceCols.BOM_PN, BnSourceCols.BOM_PART_TYPE,
                BnSourceCols.BOM_DATA_START, ctx.bounds().bomEnd, pnAddr, matCat);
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
        return bomQtySum(ctx, modelAddr, planProc, pnAddr, false, null);
    }

    /**
     * 分机种用量：可选「只算组内主料」。
     *
     * <p><b>为什么需要</b>：同一机种下这颗料可能挂在多个替代组
     * （666 的 {@code 100-0086} 在 A1 组 Priority=1 用量 256、在 A3 组 Priority=4 用量 1184）。
     * 它在 A3 组只是<b>替代料</b>，不构成自己的需求；
     * 直接按「料号+机种」求和会算成 256+1184=1440，实际应为 256。</p>
     *
     * <p><b>不同机种之间不求和</b>：每个机种行独立算，
     * 655（只有一条 1184）得 1184、666 得 256。</p>
     *
     * @param onlyMain true 时追加 {@code Priority=1} 条件（只累加组内主料行）
     */
    public static String bomQtySumInAltGroup(BnExportContext ctx, String modelAddr, String planProc,
                                             String pnAddr, String altGroup, boolean onlyMain) {
        if (altGroup == null || altGroup.trim().isEmpty()) {
            return onlyMain
                    ? bomQtySum(ctx, modelAddr, planProc, pnAddr, false, null, true)
                    : bomQtySum(ctx, modelAddr, planProc, pnAddr);
        }
        return bomQtySum(ctx, modelAddr, planProc, pnAddr, false, altGroup.trim(), onlyMain);
    }

    /** 分机种用量：带替代组过滤，只累加该组下的 BOM 行。 */
    public static String bomQtySumInAltGroup(BnExportContext ctx, String modelAddr, String planProc,
                                             String pnAddr, String altGroup) {
        return bomQtySumInAltGroup(ctx, modelAddr, planProc, pnAddr, altGroup, false);
    }

    /**
     * 分机种用量：与 {@link #bomQtySum} / 汇总一致——同机种+料号求和（多 Parent 行相加）。
     * PCBA 认 {@code 504-*} 与 {@code PCBA} 两种写法；非 PCBA 不再按制程端精确过滤（避免同 CB 多 Parent 只命中一行）。
     */
    public static String bomQtySumForProcess(BnExportContext ctx, String modelAddr, String planProc, String pnAddr) {
        return bomQtySum(ctx, modelAddr, planProc, pnAddr, false, null);
    }

    private static String bomQtySum(BnExportContext ctx, String modelAddr, String planProc, String pnAddr,
                                    boolean matchProcess, String altGroup) {
        return bomQtySum(ctx, modelAddr, planProc, pnAddr, matchProcess, altGroup, false);
    }

    /**
     * 分机种用量：同机种+料号求和（多 Parent 行相加）。
     * <p>PCBA 段要同时认两写：{@code 504-xxxx}（制程端料号）和字面 {@code PCBA}
     * （部分 BOM 就是这么写的）。用 {@code (criteria1 + criteria2)} 组合两次 SUMIFS，
     * 因为 SUMIFS 单条件不支持 "或"。</p>
     *
     * @param onlyMain true 时追加 {@code Priority=1} 条件，只累加组内主料行
     */
    private static String bomQtySum(BnExportContext ctx, String modelAddr, String planProc, String pnAddr,
                                    boolean matchProcess, String altGroup, boolean onlyMain) {
        String cQ = bomCol(ctx, BnSourceCols.BOM_QTY);
        String cPn = bomCol(ctx, BnSourceCols.BOM_PN);
        String cM = bomCol(ctx, BnSourceCols.BOM_MODEL);
        String modelPat = "\"*\"&" + modelAddr + "&\"*\"";
        String cP = bomCol(ctx, BnSourceCols.BOM_PROC);
        // 条件对必须整对追加（区域,条件）；不能只塞一半，否则 SUMIFS 参数错位 → Excel 删公式
        StringBuilder pairs = new StringBuilder();
        if (altGroup != null && !altGroup.isEmpty()) {
            pairs.append(',').append(bomCol(ctx, BnSourceCols.BOM_ALT_GROUP))
                    .append(',').append(BnExcelRef.lit(altGroup));
        }
        if (onlyMain) {
            // Priority 是数字列，用 1 而不是 "1"
            pairs.append(',').append(bomCol(ctx, BnSourceCols.BOM_PRIORITY)).append(",1");
        }
        String extra = pairs.toString();
        if (BnOutLayout.isPcbaProcess(planProc)) {
            // SUMIFS(求和区, 料号区, 料号, 机种区, 机种, 制程区, 制程, [附加条件对…])
            String base = cQ + "," + cPn + "," + pnAddr + "," + cM + "," + modelPat + "," + cP;
            return "SUMIFS(" + base + ",\"504-*\"" + extra + ")"
                    + "+SUMIFS(" + base + ",\"PCBA\"" + extra + ")";
        }
        if (!matchProcess) {
            return "SUMIFS(" + cQ + "," + cPn + "," + pnAddr + "," + cM + "," + modelPat + extra + ")";
        }
        String procLit = "\"" + (planProc == null ? "" : planProc.replace("\"", "\"\"")) + "\"";
        return "SUMIFS(" + cQ + "," + cPn + "," + pnAddr + "," + cM + "," + modelPat
                + "," + cP + "," + procLit + extra + ")";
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

    /**
     * 分机种料号块 MFG/DO：仅看本 Sheet 块内「项目」机种（与 bomQtySum 同口径）。
     *
     * <p>用 {@code COUNTIFS} 通配符代替 {@code SUMPRODUCT+SEARCH} 数组扫描：
     * 同样「机种包含 + 料号相等 + DO=是」，但 COUNTIFS 是标量运算，
     * BOM 上万行时比数组乘积快一个数量级。</p>
     */
    public static String bomIsDoFlagAnyModels(BnExportContext ctx, java.util.List<String> modelAddrList,
                                              String pnAddr) {
        if (modelAddrList == null || modelAddrList.isEmpty()) {
            return bomIsDoFlagForPn(ctx, pnAddr);
        }
        String cPn = bomCol(ctx, BnSourceCols.BOM_PN);
        String cDo = bomCol(ctx, BnSourceCols.BOM_IS_DO);
        String cM = bomCol(ctx, BnSourceCols.BOM_MODEL);
        String doYes = doYesMatchExpr(cDo);
        StringBuilder sb = new StringBuilder("IF((");
        for (int i = 0; i < modelAddrList.size(); i++) {
            if (i > 0) {
                sb.append('+');
            }
            // 机种通配匹配（"*"&机种&"*"），与 SEARCH 语义一致但走标量 COUNTIFS
            sb.append("COUNTIFS(").append(cPn).append(',').append(pnAddr)
                    .append(',').append(cM).append(",\"*\"&").append(modelAddrList.get(i)).append("&\"*\",")
                    .append(cDo).append(',').append(BnExcelRef.lit("是")).append(')');
        }
        sb.append(")>0,").append(BnExcelRef.lit("是")).append(",\"\")");
        return sb.toString();
    }

    /** 是否 DO 只认「是」，其余（空、否、Y、YES）一律不算。 */
    private static String doYesMatchExpr(String cDo) {
        return "(" + cDo + "=" + BnExcelRef.lit("是") + ")";
    }

    /** 汇总等无分机种上下文：BOM 任一行该料号 IsDo=是 即视为 DO。 */
    private static String bomIsDoFlagForPn(BnExportContext ctx, String pnAddr) {
        String cPn = bomCol(ctx, BnSourceCols.BOM_PN);
        String cDo = bomCol(ctx, BnSourceCols.BOM_IS_DO);
        return "IF(SUMPRODUCT((" + cPn + "=" + pnAddr + ")*(" + doYesMatchExpr(cDo) + "))>0,"
                + BnExcelRef.lit("是") + ",\"\")";
    }

    private static String stkPlantsArray() {
        return plantsArray(BnOutLayout.allowedStockPlants(""));
    }

    private static String plantsArray(java.util.List<String> plants) {
        if (plants == null || plants.isEmpty()) {
            return "{\"\"}";
        }
        StringBuilder sb = new StringBuilder("{");
        for (int i = 0; i < plants.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(BnExcelRef.lit(plants.get(i)));
        }
        sb.append('}');
        return sb.toString();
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

    /** 分机种 RD未清-总：库存 OPO汇总，线边 RD（DO 时含 MFG），按生产工厂过滤厂区。 */
    public static String stockOpoTotalByPn(BnExportContext ctx, String pnAddr) {
        return stockOpoTotalByPn(ctx, pnAddr, null, null, null);
    }

    public static String stockOpoTotalByPn(BnExportContext ctx, String pnAddr, String modelAddr, String planProc) {
        return stockOpoTotalByPn(ctx, pnAddr, modelAddr, planProc, null);
    }

    public static String stockOpoTotalByPn(BnExportContext ctx, String pnAddr, String modelAddr, String planProc,
                                          String planFactory) {
        if (modelAddr != null && !modelAddr.isEmpty() && planProc != null) {
            return stockAllFactories(ctx, BnSourceCols.STK_OPO, pnAddr, modelAddr, planProc, planFactory);
        }
        java.util.List<String> plants = BnOutLayout.allowedStockPlants(planFactory);
        String plantsLit = plantsArray(plants);
        String rd = stockSumPlants(ctx, BnSourceCols.STK_OPO, pnAddr, plantsLit, "RD");
        String mfg = stockSumPlants(ctx, BnSourceCols.STK_OPO, pnAddr, plantsLit, "MFG");
        String flag = bomIsDoFlagForPn(ctx, pnAddr);
        return letWrap("flag," + flag + ",rd," + rd + ",mfg,IF(flag=" + BnExcelRef.lit("是") + "," + mfg + ",0),rd+mfg");
    }

    public static String stockOpoTotalAltGroup(BnExportContext ctx, java.util.List<String> members) {
        return stockOpoTotalAltGroup(ctx, members, null);
    }

    public static String stockOpoTotalAltGroup(BnExportContext ctx, java.util.List<String> members,
                                              String planFactory) {
        if (members == null || members.isEmpty()) {
            return "0";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < members.size(); i++) {
            if (i > 0) {
                sb.append('+');
            }
            sb.append(stockOpoRdPlants(ctx, BnExcelRef.lit(members.get(i)), planFactory));
        }
        return sb.toString();
    }

    private static String stockOpoRdAllFactories(BnExportContext ctx, String pnAddr) {
        return stockOpoRdPlants(ctx, pnAddr, null);
    }

    private static String stockOpoRdPlants(BnExportContext ctx, String pnAddr, String planFactory) {
        return stockSumPlants(ctx, BnSourceCols.STK_OPO, pnAddr,
                plantsArray(BnOutLayout.allowedStockPlants(planFactory)), "RD");
    }

    public static String stockAllFactories(BnExportContext ctx, int valueCol, String pnAddr,
                                           String modelAddr, String planProc) {
        return stockAllFactories(ctx, valueCol, pnAddr, modelAddr, planProc, null);
    }

    public static String stockAllFactories(BnExportContext ctx, int valueCol, String pnAddr,
                                           String modelAddr, String planProc, String planFactory) {
        String plants = plantsArray(BnOutLayout.allowedStockPlants(planFactory));
        String rd = stockSumPlants(ctx, valueCol, pnAddr, "plants", "RD");
        String mfgAll = stockSumPlants(ctx, valueCol, pnAddr, "plants", "MFG");
        String flag = bomIsDoFlag(ctx, modelAddr, pnAddr);
        return letWrap("plants," + plants + ",flag," + flag + ",rd," + rd + ",mfg,IF(flag="
                + BnExcelRef.lit("是") + "," + mfgAll + ",0),rd+mfg");
    }

    public static String parentStockQty(BnExportContext ctx, String parentPnAddr) {
        return stockSum(ctx, BnSourceCols.STK_QTY, parentPnAddr, null, null);
    }

    /**
     * 制程组头周量：行按机种 + 制程找，列用本表第 2 行日期去对投产计划第 4 行。
     *
     * <p>投产计划删掉某一周后，剩下的日期仍按文字/日期对上，不会整行错位；
     * 对不上（这周已经删了）则为 0。</p>
     *
     * <p>制程按组头「项目」原文匹配投产计划 F 列，例如 {@code PCBA 母版}/{@code PCBA 子板}。</p>
     *
     * @param modelExpr   机种（字面值或单元格地址）
     * @param procExpr    制程（组头行「项目」列单元格）
     * @param fallbackRow 保留参数，不再回退到固定列（删列后固定列会对错周）
     */
    public static String planWeekRefByKey(BnExportContext ctx, String modelExpr, String procExpr,
                                          int fallbackRow, int weekIndex) {
        return planWeekRefByKey(ctx, modelExpr, procExpr, null, fallbackRow, weekIndex);
    }

    public static String planWeekRefByKey(BnExportContext ctx, String modelExpr, String procExpr,
                                          String procText, int fallbackRow, int weekIndex) {
        int outCol = BnOutLayout.COL_WEEK_START + weekIndex - 1;
        String hdr = BnExcelRef.addrRowLock(outCol, BnOutLayout.ROW_HDR);
        String sh = shPlan(ctx);
        int from = BnSourceCols.PLAN_DATA_START;
        int to = Math.max(ctx.bounds().planEnd, from);
        int c1 = BnSheetLayout.ProdPlan.FIRST_PERIOD_COL;
        int c2 = BnSheetLayout.ProdPlan.MAX_PERIOD_COL;
        int dateRow = BnSheetLayout.ProdPlan.HEADER_ROW;
        String c1Let = BnExcelRef.colLetter(c1);
        String c2Let = BnExcelRef.colLetter(c2);
        String modelR = BnExcelRef.colRange(sh, BnSourceCols.PLAN_MODEL, from, to);
        String procR = BnExcelRef.colRange(sh, BnSourceCols.PLAN_PROC, from, to);
        // 组头「项目」写什么，就对投产计划 F 列同名制程：PCBA 子板对 PCBA 子板，不再拿 PCBA 去套
        String procHit = "(" + procR + "=" + procExpr + ")";
        if (BnOutLayout.isPcbaProcess(procText)) {
            String pcbaLit = BnExcelRef.lit(BnOutLayout.ITEM_PCBA);
            procHit = "((" + procR + "=" + procExpr + ")+(" + procR + "=" + pcbaLit
                    + ")+(LEFT(" + procR + ",4)=\"504-\")>0)";
        }
        String rowHit = "MATCH(1,INDEX((ISNUMBER(SEARCH(" + modelExpr + "," + modelR + ")))*("
                + procHit + ">0),0),0)";
        String dates = sh + "!$" + c1Let + "$" + dateRow + ":$" + c2Let + "$" + dateRow;
        String colHit = "MATCH(" + hdr + "," + dates + ",0)";
        String data = sh + "!$" + c1Let + "$" + from + ":$" + c2Let + "$" + to;
        return "IFERROR(INDEX(" + data + "," + rowHit + "," + colHit + "),0)";
    }

    /**
     * 制程组头周量（固定行号版本）：投产计划!H$17 —— 列不锁、行锁。G 列为良率，不取数。
     * 锁列会给整行周列钉死同一列，删列后也没法从左边拖着补。
     */
    public static String planWeekRef(BnExportContext ctx, int planExcelRow, int weekIndex) {
        int planCol = BnSourceCols.PLAN_WEEK_START + weekIndex - 1;
        return shPlan(ctx) + "!" + BnExcelRef.colLetter(planCol) + "$" + planExcelRow;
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

    /**
     * 块内料号单元格引用：锁列不锁行（{@code $H5}）。
     * 往右拖动列不变（仍是料号列），上下复制行跟随（指向本行的料号）。
     */
    private static String pnCellAddr(int row) {
        return "$" + BnExcelRef.colLetter(BnOutLayout.COL_PN) + row;
    }

    /**
     * 块内料号区域（多颗替代料）：锁列不锁行（{@code $H5:$H9}）。
     * 作为 SUMIFS 的区域条件时，一次匹配整组料号，省掉「每颗料各拼一段公式再相加」。
     */
    private static String pnRangeAddr(int fromRow, int toRow) {
        String col = "$" + BnExcelRef.colLetter(BnOutLayout.COL_PN);
        return col + fromRow + ":" + col + toRow;
    }

    /**
     * 机种/汇总表天数行：表头为日期序列或周区间/月缩写均可累加。
     *
     * <p>同一公式串会填到每个周列，表头只能用 {@code INDEX(行,COLUMN())} 取「本列」；
     * 用整行引用是为了删列后仍自适应（换成写死列号会 #REF）。</p>
     */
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

    /** 分机种：同厂、同料、是否禁用不是「否」，且库位归属部门（线边）匹配。 */
    public static String blockedStock(BnExportContext ctx, String pnAddr, String factory) {
        return blockedStock(ctx, pnAddr, factory, "RD");
    }

    public static String blockedStock(BnExportContext ctx, String pnAddr, String factory, String lineSide) {
        String sh = shBlock(ctx);
        int start = BnSheetLayout.InventoryBlock.DATA_START_ROW;
        int end = ctx == null ? start : ctx.bounds().invBlockEnd;
        String line = BnExcelRef.colLetter(BnInventoryBlockFormulas.COL_LINE);
        String ls = lineSide == null || lineSide.isEmpty() ? "RD" : lineSide;
        return "IFERROR(SUMIFS(" + sh + "!$H$" + start + ":$H$" + end + "," + sh + "!$C$" + start + ":$C$" + end + ","
                + pnAddr + "," + sh + "!$A$" + start + ":$A$" + end + "," + BnExcelRef.lit(factory)
                + "," + sh + "!$S$" + start + ":$S$" + end + ",\"<>否\","
                + sh + "!$" + line + "$" + start + ":$" + line + "$" + end + "," + BnExcelRef.lit(ls) + "),0)";
    }

    private static String shBlock(BnExportContext ctx) {
        return BnExcelRef.sheet(BnSheetNames.INVENTORY_BLOCK);
    }

    /**
     * 分机种 RD 库存列：仅 RD 线边 − 同厂 RD 禁用；多厂求和。
     * MFG 已拆到 MFG库存列，此处不再因 DO 并入。
     */
    public static String rdStockFactory(BnExportContext ctx, String pnAddr, String factory) {
        return stockSum(ctx, BnSourceCols.STK_QTY, pnAddr, factory, "RD")
                + "-" + blockedStock(ctx, pnAddr, factory, "RD");
    }

    public static String rdStockFactory(BnExportContext ctx, String pnAddr, String factory,
                                        String modelAddr, String planProc) {
        return rdStockFactory(ctx, pnAddr, factory);
    }

    /** 按生产工厂过滤后的多厂 RD 库存。 */
    public static String rdStockPlants(BnExportContext ctx, String pnAddr, String planFactory,
                                      java.util.List<String> columnPlants) {
        java.util.List<String> plants = BnOutLayout.filterPlantsForPlan(planFactory, columnPlants);
        if (plants.isEmpty()) {
            return "0";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < plants.size(); i++) {
            if (i > 0) {
                sb.append('+');
            }
            sb.append(rdStockFactory(ctx, pnAddr, plants.get(i)));
        }
        return sb.toString();
    }

    /**
     * 分机种 MFG 库存<strong>展示列</strong>：按列名厂区取 MFG 线边 − 禁用，与 DO 无关。
     * 缺口内是否加计 MFG 见 {@link #mfgStockForGap}、{@link #gapProdStockSum}。
     */
    public static String mfgStockPlants(BnExportContext ctx, String pnAddr, String modelAddr,
                                       String planFactory, java.util.List<String> columnPlants) {
        java.util.List<String> models = modelAddr == null || modelAddr.isEmpty()
                ? java.util.List.of()
                : java.util.List.of(modelAddr);
        return mfgStockPlants(ctx, pnAddr, models, planFactory, columnPlants);
    }

    public static String mfgStockPlants(BnExportContext ctx, String pnAddr,
                                       java.util.List<String> modelAddrList, String planFactory,
                                       java.util.List<String> columnPlants) {
        return mfgStockWithPlants(ctx, pnAddr, modelAddrList, columnPlants);
    }

    /**
     * 投产/订单缺口用 MFG：DO=是 时汇总「生产工厂」允许厂区内 MFG 线边 − 禁用。
     */
    public static String mfgStockForGap(BnExportContext ctx, String pnAddr,
                                      java.util.List<String> modelAddrList, String planFactory) {
        java.util.List<String> plants = BnOutLayout.allowedStockPlants(planFactory);
        String flag = bomIsDoFlagAnyModels(ctx, modelAddrList, pnAddr);
        String mfg = mfgStockPlantsRaw(ctx, pnAddr, plants);
        return letWrap("flag," + flag + ",mfg," + mfg + ",IF(flag=" + BnExcelRef.lit("是") + ",mfg,0)");
    }

    public static String mfgStockForGapAltGroup(BnExportContext ctx, java.util.List<String> members,
                                               java.util.List<String> modelAddrList, String planFactory) {
        return altGroupSum(members,
                pn -> mfgStockForGap(ctx, formulaLit(pn), modelAddrList, planFactory));
    }

    private static String mfgStockWithPlants(BnExportContext ctx, String pnAddr,
                                            java.util.List<String> modelAddrList,
                                            java.util.List<String> plants) {
        return mfgStockPlantsRaw(ctx, pnAddr, plants);
    }

    private static String mfgStockPlantsRaw(BnExportContext ctx, String pnAddr, java.util.List<String> plants) {
        if (plants == null || plants.isEmpty()) {
            return "0";
        }
        StringBuilder mfg = new StringBuilder();
        for (int i = 0; i < plants.size(); i++) {
            if (i > 0) {
                mfg.append('+');
            }
            String fac = plants.get(i);
            mfg.append('(').append(stockSum(ctx, BnSourceCols.STK_QTY, pnAddr, fac, "MFG"))
                    .append('-').append(blockedStock(ctx, pnAddr, fac, "MFG")).append(')');
        }
        return mfg.toString();
    }

    public static String rdStock1000(BnExportContext ctx, String pnAddr, String planFactory) {
        return rdStockPlants(ctx, pnAddr, planFactory, BnOutLayout.RD_STK_PLANTS_1000);
    }

    public static String rdStock2000(BnExportContext ctx, String pnAddr, String planFactory) {
        return rdStockPlants(ctx, pnAddr, planFactory, BnOutLayout.RD_STK_PLANTS_2000);
    }

    public static String rdStock5000(BnExportContext ctx, String pnAddr, String planFactory) {
        return rdStockPlants(ctx, pnAddr, planFactory, BnOutLayout.RD_STK_PLANTS_5000);
    }

    public static String mfgStock1000(BnExportContext ctx, String pnAddr, java.util.List<String> modelAddrList,
                                      String planFactory) {
        return mfgStockPlants(ctx, pnAddr, modelAddrList, planFactory, BnOutLayout.MFG_STK_PLANTS_1000);
    }

    public static String mfgStock2000(BnExportContext ctx, String pnAddr, java.util.List<String> modelAddrList,
                                      String planFactory) {
        return mfgStockPlants(ctx, pnAddr, modelAddrList, planFactory, BnOutLayout.MFG_STK_PLANTS_2000);
    }

    public static String mfgStock5000(BnExportContext ctx, String pnAddr, java.util.List<String> modelAddrList,
                                      String planFactory) {
        return mfgStockPlants(ctx, pnAddr, modelAddrList, planFactory, BnOutLayout.MFG_STK_PLANTS_5000);
    }

    /**
     * 需求汇总 / 瓶颈汇总 I 列：<b>量产+RD 库存全部计入</b>（MFG 线边也计入，不看是否 DO），再扣禁用库存。
     * <p>只有分机种 Sheet 的库存列才按「是否 DO=是」决定 MFG 线边是否计入。</p>
     */
    public static String summaryStockQty(BnExportContext ctx, String pnAddr) {
        String all = stockSum(ctx, BnSourceCols.STK_QTY, pnAddr, null, null);
        return all + "-" + blockedStockAll(ctx, pnAddr);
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

    public static String rdStockPlantsAltGroup(BnExportContext ctx, java.util.List<String> members,
                                              String planFactory, java.util.List<String> columnPlants) {
        return altGroupSum(members, pn -> rdStockPlants(ctx, formulaLit(pn), planFactory, columnPlants));
    }

    public static String mfgStockPlantsAltGroup(BnExportContext ctx, java.util.List<String> members,
                                               java.util.List<String> modelAddrList, String planFactory,
                                               java.util.List<String> columnPlants) {
        return altGroupSum(members,
                pn -> mfgStockPlants(ctx, formulaLit(pn), modelAddrList, planFactory, columnPlants));
    }

    public static String rdOpoAltGroup(BnExportContext ctx, java.util.List<String> members) {
        return rdOpoAltGroup(ctx, members, null);
    }

    public static String rdOpoAltGroup(BnExportContext ctx, java.util.List<String> members, String planFactory) {
        return altGroupSum(members, pn -> stockOpoRdPlants(ctx, formulaLit(pn), planFactory));
    }

    public static String rdOprAltGroup(BnExportContext ctx, String modelAddr, java.util.List<String> members) {
        return rdOprAltGroup(ctx, modelAddr, members, null);
    }

    public static String rdOprAltGroup(BnExportContext ctx, String modelAddr, java.util.List<String> members,
                                       String planFactory) {
        return altGroupSum(members, pn -> stockAllFactories(ctx, BnSourceCols.STK_RD_OPR,
                formulaLit(pn), modelAddr, "", planFactory));
    }

    private static String blockedStockAll(BnExportContext ctx, String pnAddr) {
        String sh = shBlock(ctx);
        int start = BnSheetLayout.InventoryBlock.DATA_START_ROW;
        int end = ctx.bounds().invBlockEnd;
        return "IFERROR(SUMIFS(" + sh + "!$H$" + start + ":$H$" + end + "," + sh + "!$C$" + start + ":$C$" + end + ","
                + pnAddr + "," + sh + "!$S$" + start + ":$S$" + end + ",\"<>否\"),0)";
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

    /**
     * 需求汇总/瓶颈汇总「用量」：整组料号一次算完。
     * {@code IFERROR(SUMPRODUCT(SUMIFS(RD!$Z:$Z,RD!$F:$F,机种,RD!$L:$L,$D$8:$D$100)),0)}
     * <p>料号条件是块内 D 列整组区域（单料号时该列是合并格，只算一次；大替代组各槽位一个料号）。</p>
     */
    public static String rdDemandUsageForPnRange(BnExportContext ctx, String modelAddr, String pnRange) {
        if (pnRange == null || pnRange.isEmpty()) {
            return "0";
        }
        BnRdDemandSheetLayout rd = ctx.rdSheetLayout();
        if (rd.demandUsageCol <= 0) {
            return "0";
        }
        int dataStart = rd.dataStartRow;
        int dataEnd = Math.max(rdDataEnd(ctx), dataStart);
        String qty = BnExcelRef.colRange(shRd(ctx), rd.demandUsageCol, dataStart, dataEnd);
        String modelR = rdColRange(ctx, rd.modelCol, dataStart, dataEnd);
        String pnR = rdColRange(ctx, rd.pnCol, dataStart, dataEnd);
        String single = singleCell(pnRange);
        if (single != null) {
            // 单料号：标量 SUMIFS，不套 SUMPRODUCT（数组条件会把 1 万行 × 块高 的笛卡尔积全算一遍）
            return "IFERROR(SUMIFS(" + qty + "," + modelR + "," + modelAddr + "," + pnR + "," + single + "),0)";
        }
        return "IFERROR(SUMPRODUCT(SUMIFS(" + qty + "," + modelR + "," + modelAddr + "," + pnR + ","
                + pnRange + ")),0)";
    }

    /** {@code $D$8:$D$8} 这类退化成单格（或单料号合并块）；多行返回 null。 */
    private static String singleCell(String range) {
        int colon = range.indexOf(':');
        if (colon < 0) {
            return range;
        }
        String left = range.substring(0, colon);
        String right = range.substring(colon + 1);
        return left.equals(right) ? left : null;
    }

    /**
     * 需求汇总/瓶颈汇总「分配前/后」周列：整组料号一次算完。
     *
     * <p>列号<b>不写死</b>：按「分配类型 + 本列日期」在 RD总需求 第 1/2 行现场匹配。
     * 因此在 RD 表删掉一列（如 AT 变 AU）后，公式仍能找到对应列。</p>
     *
     * @param hdrAddr 本表当前列的日期表头（绝对列、相对行，如 {@code W$8}）
     */
    public static String summaryDemandWeekForPnRange(BnExportContext ctx, String modelAddr, String pnRange,
                                                     String periodGroup, String hdrAddr) {
        if (pnRange == null || pnRange.isEmpty() || periodGroup == null || periodGroup.isEmpty()) {
            return "0";
        }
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
        String groupLit = formulaLit(periodGroup);
        String both = "(" + gRange + "=" + groupLit + ")*(" + hRange + "=" + hdrAddr + ")";
        String month = "(" + gRange + "=" + groupLit + ")*(TEXT(" + hRange + ",\"mmm-yy\")=TEXT(" + hdrAddr
                + ",\"mmm-yy\"))";
        String colIdx = "IFERROR(MATCH(1,INDEX(" + both + ",0),0),"
                + "IFERROR(MATCH(1,INDEX(" + month + ",0),0),0))";
        int dataStart = rd.dataStartRow;
        int dataEnd = Math.max(rdDataEnd(ctx), dataStart);
        String qtyRange = sh + "!$" + c1 + "$" + dataStart + ":$" + c2 + "$" + dataEnd;
        String pnR = rdColRange(ctx, rd.pnCol, dataStart, dataEnd);
        String modelR = rdColRange(ctx, rd.modelCol, dataStart, dataEnd);
        String single = singleCell(pnRange);
        String sumifs = single != null
                ? "SUMIFS(INDEX(" + qtyRange + ",0,c)," + pnR + "," + single + "," + modelR + "," + modelAddr + ")"
                : "SUMPRODUCT(SUMIFS(INDEX(" + qtyRange + ",0,c)," + pnR + "," + pnRange + "," + modelR + ","
                        + modelAddr + "))";
        return letWrap("c," + colIdx + ",IF(c<1,0,IFERROR(" + sumifs + ",0))");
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
     * <p>解析不到列号时走兜底：表头匹配表达式只在 LET 里算一次（{@code _xlpm.c}），
     * 各段 SUMIFS 共用同一个 INDEX 区域，避免每段重复拼表头 MATCH 把公式撑到 9000+ 字符被 Excel 删格。</p>
     */
    /**
     * 分机种机型周量：<b>一律走动态查找</b>——按本表日期在 RD总需求表头里现场定位列，
     * 不在导出时固化列字母。这样用户在 RD 表里把某周从 AC 挪到 AE 后，公式仍能找到对应列。
     *
     * <p>分配类型（瓶颈分配-物料 / 光学投产-DP）也由本表日期动态推导：
     * 周区间列与前 3 个月 → 瓶颈分配；更靠后的月列 → 光学投产-DP。</p>
     */
    public static String modelDemandWeek(BnExportContext ctx, BnDemandSummaryValues demandSummary, int outCol,
                                         int headerRow, String modelAddr, String pnAddr, String periodLabel) {
        // 本列表头必须「列相对、行锁」（W$2）：往右拖动要变成 X$2 取下一周
        String hdr = BnExcelRef.addrRowLock(outCol, headerRow);
        return liveDemandSumifs(ctx, hdr, periodGroupExpr(hdr, firstPeriodHdrAddr(headerRow), 3),
                modelAddr, pnAddr);
    }

    /** 本表首周期列的表头（绝对行列），供 {@link #periodGroupExpr} 计算月份序号。 */
    private static String firstPeriodHdrAddr(int headerRow) {
        return BnExcelRef.addrAbs(BnOutLayout.COL_WEEK_START, headerRow);
    }

    /** 分机种其他机种：同一分配列，料号相同，机种不等于本机种。 */
    public static String modelOtherDemandWeek(BnExportContext ctx, int outCol, int headerRow,
                                              String modelExcludeAddr, String pnExpr) {
        String hdr = BnExcelRef.addrRowLock(outCol, headerRow);
        return liveDemandSumifs(ctx, hdr, periodGroupExpr(hdr, firstPeriodHdrAddr(headerRow), 3),
                "\"<>\"&" + modelExcludeAddr, pnExpr);
    }

    /** 分机种其他机种：与 {@link #modelDemandWeek} 同策略——动态查找列，不固化列字母。 */
    public static String modelOtherDemandWeek(BnExportContext ctx, BnDemandSummaryValues demandSummary, int outCol,
                                              int headerRow, String modelExcludeAddr, String pnExpr,
                                              String periodLabel) {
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
                    pnCellAddr(mainRow), periodLabel);
        }
        if (altGroupSiblings) {
            // 大替代组：把各替代料的料号区（如 $N5:$N9）作为一个整体传下去，
            // 由 SUMIFS 的「区域条件」一次匹配多颗料，只生成 1 段公式，
            // 而不是每颗料各拼一份完整 LET 再相加（那样 5 颗料就是 5 倍长度与 5 倍重算）。
            int limit = Math.min(altMembers.size(), capacity);
            if (limit <= 0) {
                return "0";
            }
            String pnRange = pnRangeAddr(mainRow, mainRow + limit - 1);
            return modelOtherDemandExcluding(ctx, demandSummary, outCol, headerRow,
                    modelExcludeAddrs, pnRange, periodLabel);
        }
        StringBuilder sum = new StringBuilder();
        for (String member : altMembers) {
            if (member == null || member.isEmpty()) {
                continue;
            }
            String part = modelOtherDemandExcluding(ctx, demandSummary, outCol, headerRow,
                    modelExcludeAddrs, formulaLit(member.trim()), periodLabel);
            if (part.isEmpty()) {
                return "";
            }
            if (sum.length() > 0) {
                sum.append('+');
            }
            sum.append('(').append(part).append(')');
        }
        return sum.length() == 0 ? "0" : sum.toString();
    }

    /**
     * 单料号：总需求 − Sheet 内各机种需求；单机种时退回 {@code <>} 排除。
     * <p>多机种时列号只算一次，所有 SUMIFS 共用同一个 INDEX 区域（避免每机种重复拼表头 MATCH）。</p>
     */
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
        String hdr = BnExcelRef.addrRowLock(outCol, headerRow);
        // 动态查找列：列号只算一次，减项也在同一个 LET 内完成（不重复拼表头 MATCH，也不固化列字母）
        return liveDemandSumifsPnOnly(ctx, hdr, periodGroupExpr(hdr, firstPeriodHdrAddr(headerRow), 3),
                pnExpr, modelExcludeAddrs);
    }

    /** 分机种机型周量：固定「瓶颈分配-物料」（分配后）。 */
    public static String modelDemandWeekAllocAfter(BnExportContext ctx, BnDemandSummaryValues demandSummary,
                                                   int outCol, int headerRow, String modelAddr, String pnAddr,
                                                   String periodLabel) {
        if (ctx != null && ctx.rdSheetLayout().demandSummaryFormat) {
            return modelDemandWeekBnAlloc(ctx, outCol, headerRow, modelAddr, pnAddr);
        }
        return summaryDemandWeek(ctx, demandSummary, outCol, headerRow, modelAddr, pnAddr,
                BnDemandSummaryValues.GROUP_BN_ALLOC, periodLabel);
    }

    /** 分机种其他机种：固定「瓶颈分配-物料」，排除本 Sheet 机种。 */
    public static String modelOtherDemandWeekAllocAfterForMaterial(BnExportContext ctx,
                                                                 BnDemandSummaryValues demandSummary,
                                                                 int outCol, int headerRow, int mainRow,
                                                                 java.util.List<String> modelExcludeAddrs,
                                                                 boolean altGroupSiblings,
                                                                 java.util.List<String> altMembers,
                                                                 String periodLabel, int pnRowCapacity) {
        if (altMembers == null || altMembers.isEmpty()) {
            return "0";
        }
        if (ctx != null && ctx.rdSheetLayout().demandSummaryFormat) {
            return modelOtherDemandWeekBnAllocForMaterial(ctx, outCol, headerRow, mainRow, modelExcludeAddrs,
                    altGroupSiblings, altMembers, pnRowCapacity);
        }
        int capacity = Math.max(1, pnRowCapacity);
        if (altMembers.size() == 1) {
            return modelOtherDemandExcludingBnAlloc(ctx, outCol, headerRow, modelExcludeAddrs,
                    pnCellAddr(mainRow));
        }
        if (altGroupSiblings) {
            int limit = Math.min(altMembers.size(), capacity);
            if (limit <= 0) {
                return "0";
            }
            String pnRange = pnRangeAddr(mainRow, mainRow + limit - 1);
            return modelOtherDemandExcludingBnAlloc(ctx, outCol, headerRow, modelExcludeAddrs, pnRange);
        }
        StringBuilder sum = new StringBuilder();
        for (String member : altMembers) {
            if (member == null || member.isEmpty()) {
                continue;
            }
            if (sum.length() > 0) {
                sum.append('+');
            }
            sum.append(modelOtherDemandExcludingBnAlloc(ctx, outCol, headerRow, modelExcludeAddrs,
                    BnExcelRef.lit(member)));
        }
        return sum.length() == 0 ? "0" : "(" + sum + ")";
    }

    private static String minusModels(String sumifParts) {
        return "-(" + sumifParts + ")";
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
        String hdr = BnExcelRef.addrRowLock(outCol, headerRow);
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
     * 按本表日期动态推导「分配类型」：周区间列，或前 {@code monthLimit} 个月 → 瓶颈分配-物料；
     * 更靠后的月列 → 光学投产-DP。
     *
     * <p>月份序号直接从 <b>A 列</b>数到本列：RD 表第 2 行里只有「月列」是数值（日期序列号），
     * 周列和所有固定列表头都是文字，所以 {@code COUNTIF(区间,">0")} 正好等于「本列是第几个月」。
     * A 列是固定表头，永远不会被删；区间用 {@code $A$2:本列$2} 这种「起点固定、终点相对」的写法，
     * 删掉任何日期列都不会产生 {@code #REF!}，且不含易失函数。</p>
     *
     * @param myHdrAddr      本表当前列的日期表头（列相对、行锁，如 {@code W$2}）
     * @param firstHdrAddr   保留参数（兼容调用方），不再参与计算
     */
    public static String periodGroupExpr(String myHdrAddr, String firstHdrAddr, int monthLimit) {
        String col = columnLetters(myHdrAddr);
        String rowPart = rowAbsolutePart(myHdrAddr);
        if (col.isEmpty() || rowPart.isEmpty()) {
            return BnExcelRef.lit(BnDemandSummaryValues.GROUP_BN_ALLOC);
        }
        // 起点锁在 A 列（固定列表头，永不删除），终点是本列 —— 删日期列后自动收缩
        String range = "$A" + rowPart + ":" + col + rowPart;
        // 第 2 行只有月列是数值；数值个数即「本列是第几个月」
        String monthNo = "COUNTIF(" + range + ",\">0\")";
        String isWeek = "ISNUMBER(FIND(\"`\"," + myHdrAddr + "))";
        return "IF(" + isWeek + ","
                + BnExcelRef.lit(BnDemandSummaryValues.GROUP_BN_ALLOC) + ","
                + "IF(" + monthNo + "<=" + monthLimit + ","
                + BnExcelRef.lit(BnDemandSummaryValues.GROUP_BN_ALLOC) + ","
                + BnExcelRef.lit(BnDemandSummaryValues.GROUP_OPTICAL_DP) + "))";
    }

    /** 从单元格地址取列字母（兼容 {@code W$2}、{@code $W$2}、{@code $W2}）。 */
    private static String columnLetters(String addr) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < addr.length(); i++) {
            char c = addr.charAt(i);
            if (Character.isLetter(c)) {
                sb.append(c);
            } else if (sb.length() > 0) {
                break;
            }
        }
        return sb.toString();
    }

    /** 从单元格地址取「行锁 + 行号」部分（如 {@code $2}）。 */
    private static String rowAbsolutePart(String addr) {
        int lastDollar = addr.lastIndexOf('$');
        if (lastDollar >= 0) {
            return addr.substring(lastDollar);
        }
        String digits = addr.replaceAll("\\D", "");
        return digits.isEmpty() ? "" : "$" + digits;
    }

    /**
     * 表头对表头后 SUMIFS。列下标只扫分配类型行和日期行，不扫数据区。
     * 周区间文字精确匹配；对不上再按 mmm-yy 对月份。
     *
     * <p>{@code groupExpr} 可能很长（分机种表要按日期推导分配类型），这里用 LET 缓存成 {@code g}，
     * 避免在「精确匹配」和「月份兜底」两处各算一遍。</p>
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
        String both = "(" + gRange + "=g)*(" + hRange + "=" + hdrAddr + ")";
        String month = "(" + gRange + "=g)*(TEXT(" + hRange + ",\"mmm-yy\")=TEXT(" + hdrAddr
                + ",\"mmm-yy\"))";
        String colIdx = "IFERROR(MATCH(1,INDEX(" + both + ",0),0),IFERROR(MATCH(1,INDEX(" + month + ",0),0),0))";
        int dataStart = rd.dataStartRow;
        int rdEnd = Math.max(rdDataEnd(ctx), dataStart);
        String qtyRange = sh + "!$" + c1 + "$" + dataStart + ":$" + c2 + "$" + rdEnd;
        String pnR = rdColRange(ctx, rd.pnCol, dataStart, rdEnd);
        String modelR = rdColRange(ctx, rd.modelCol, dataStart, rdEnd);
        // 料号条件可能是单格（$N5）也可能整组区域（$N5:$N9）：
        // 区域时 SUMIFS 返回数组求和。必须用 SUMPRODUCT 而不是 SUM 包住——
        // SUM 下 Excel 打开文件会给料号区域加隐式交叉 @（@$N39:$N42 只剩一行，
        // 其他机种抓不全料号）。SUMPRODUCT 是数组上下文，与汇总表同款写法，不会加 @。
        // 单格时 SUMPRODUCT 也只对 1 个数求和，结果不变，但保持 SUM 减少数组开销。
        String agg = pnExpr != null && pnExpr.indexOf(':') >= 0 ? "SUMPRODUCT" : "SUM";
        return "LET(g," + groupExpr + ",c," + colIdx + ",IF(c<1,0,IFERROR(" + agg + "(SUMIFS(INDEX(" + qtyRange + ",0,c),"
                + pnR + "," + pnExpr + "," + modelR + "," + modelCriteria + ")),0)))";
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

    /** 已知列号：多个机种条件的 SUMIFS 相加（料号相同）。 */
    private static String resolvedDemandSumifs(BnExportContext ctx, int rdSheetCol,
                                               java.util.List<String> modelAddrs, String pnExpr) {
        BnRdDemandSheetLayout rd = ctx.rdSheetLayout();
        int dataStart = rd.dataStartRow;
        int rdEnd = Math.max(rdDataEnd(ctx), dataStart);
        String colLet = BnExcelRef.colLetter(rdSheetCol);
        String sh = shRd(ctx);
        String qtyRange = sh + "!$" + colLet + "$" + dataStart + ":$" + colLet + "$" + rdEnd;
        String pnR = rdColRange(ctx, rd.pnCol, dataStart, rdEnd);
        String modelR = rdColRange(ctx, rd.modelCol, dataStart, rdEnd);
        StringBuilder sb = new StringBuilder();
        for (String modelAddr : modelAddrs) {
            if (modelAddr == null || modelAddr.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('+');
            }
            sb.append("IFERROR(SUMIFS(").append(qtyRange).append(',').append(pnR).append(',').append(pnExpr)
                    .append(',').append(modelR).append(',').append(modelAddr).append("),0)");
        }
        return sb.length() == 0 ? "0" : sb.toString();
    }

    /**
     * RD总需求第 1 行「分配类型」动态公式（替代写死文字，删列后自动重算）。
     *
     * <p>规则：周区间列 → 瓶颈分配-物料；月列按顺序，前 {@code monthLimit} 个 → 瓶颈分配-物料，
     * 之后 → 光学投产-DP。</p>
     *
     * <p>判定方式（不依赖单元格是文本还是日期）：
     * 周区间标签含反引号分隔符，用 {@code ISNUMBER(FIND("`",表头))} 识别；
     * 月列序号用 {@code COUNTIF(左侧表头区,">=0")+COUNTIF(左侧表头区,"?*")} 数出「非空单元格」个数，
     * 再减去其中的周区间个数，即得本列是第几个月。</p>
     */
    /**
     * RD总需求第 1 行「分配类型」动态公式（替代写死文字，删列后自动重算）。
     *
     * <p>规则：周区间列 → 瓶颈分配-物料；月列按顺序，前 {@code monthLimit} 个 → 瓶颈分配-物料，
     * 之后 → 光学投产-DP。</p>
     *
     * <p>与 {@link #periodGroupExpr} 同口径：从 A 列数到本列，只有月列是数值，
     * 数值个数即月份序号；起点固定 A 列，删日期列不会 {@code #REF!}，且无易失函数。</p>
     */
    public static String demandGroupByPeriodFormula(int headerRow, int groupRow, int thisCol,
                                                    int firstPeriodCol, int monthLimit) {
        String cur = BnExcelRef.addr(thisCol, headerRow);
        String range = "$A$" + headerRow + ":" + BnExcelRef.colLetter(thisCol) + "$" + headerRow;
        String monthNo = "COUNTIF(" + range + ",\">0\")";
        String isWeek = "ISNUMBER(FIND(\"`\"," + cur + "))";
        return "IF(" + cur + "=\"\",\"\",IF(" + isWeek + ","
                + BnExcelRef.lit(BnDemandSummaryValues.GROUP_BN_ALLOC) + ","
                + "IF(" + monthNo + "<=" + monthLimit + ","
                + BnExcelRef.lit(BnDemandSummaryValues.GROUP_BN_ALLOC) + ","
                + BnExcelRef.lit(BnDemandSummaryValues.GROUP_OPTICAL_DP) + ")))";
    }

    private static String rdDemandWeekSumifs(BnExportContext ctx, int rdSheetCol, String modelCriteria, String pnExpr) {        BnRdDemandSheetLayout rd = ctx.rdSheetLayout();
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
        return liveDemandSumifsPnOnly(ctx, hdrAddr, groupExpr, pnExpr, null);
    }

    /**
     * 兜底：仅按料号取周量；{@code subtractModelAddrs} 非空时用同一个列号再减去这些机种。
     * 列号 {@code c} 只算一次，避免多机种时表头 MATCH 被重复拼 N 遍（会超 8192 被 Excel 删格）。
     */
    private static String liveDemandSumifsPnOnly(BnExportContext ctx, String hdrAddr, String groupExpr,
                                                 String pnExpr, java.util.List<String> subtractModelAddrs) {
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
        // 料号条件可能是单格（$N5）也可能是整组区域（$N5:$N9）。
        // 区域时必须用 SUMPRODUCT 包住 SUMIFS：SUM 会被 Excel 加隐式交叉 @（@$N39:$N42），
        // 其他机种抓不全料号；SUMPRODUCT 是数组上下文，与汇总表同款写法。单格保持 SUM。
        String agg = pnExpr != null && pnExpr.indexOf(':') >= 0 ? "SUMPRODUCT" : "SUM";
        StringBuilder body = new StringBuilder();
        body.append(agg).append("(SUMIFS(INDEX(").append(qtyRange).append(",0,c),").append(pnR).append(',')
                .append(pnExpr).append("))");
        if (subtractModelAddrs != null) {
            for (String modelAddr : subtractModelAddrs) {
                if (modelAddr == null || modelAddr.isEmpty()) {
                    continue;
                }
                body.append('-').append(agg).append("(SUMIFS(INDEX(").append(qtyRange).append(",0,c),").append(pnR)
                        .append(',').append(pnExpr).append(',').append(modelR).append(',').append(modelAddr)
                        .append("))");
            }
        }
        return letWrap("c," + colIdx + ",IF(c<1,0,IFERROR(" + body + ",0))");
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

        String hdrAddr = BnExcelRef.addrRowLock(outCol, BnOutLayout.ROW_HDR);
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
        // 锁列不锁行（$K5）：往右拖动列不变，上下复制行跟随
        String over = "$" + BnExcelRef.colLetter(BnOutLayout.COL_OVER_ISSUE) + mainRow;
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
            return rdOtherWeekExcluding(ctx, outCol, pnCellAddr(mainRow), modelExcludeAddrs);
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
                        pnCellAddr(row), modelExcludeAddrs)).append(')');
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

    /** 分机种到料：表头在第 2 行。 */
    public static String arrivalWeekSumForMembers(java.util.List<String> members, int weekCol, int weekCount) {
        return arrivalWeekSumForMembers(members, weekCol, weekCount, BnOutLayout.ROW_HDR);
    }

    /**
     * 大替代组各料到料相加。
     * 分机种表头在第 2 行；需求汇总/瓶颈汇总表头在第 7 行，必须传入对应行，否则 MATCH 对空行，整行到料变成 0。
     */
    public static String arrivalWeekSumForMembers(java.util.List<String> members, int weekCol, int weekCount,
                                                  int hdrRow) {
        if (members == null || members.isEmpty()) {
            return "0";
        }
        if (members.size() == 1) {
            return arrivalWeekForPnLiteral(members.get(0), weekCol, weekCount, hdrRow);
        }
        StringBuilder sum = new StringBuilder();
        for (String member : members) {
            if (member == null || member.isEmpty()) {
                continue;
            }
            if (sum.length() > 0) {
                sum.append('+');
            }
            sum.append('(').append(arrivalWeekForPnLiteral(member.trim(), weekCol, weekCount, hdrRow)).append(')');
        }
        return sum.length() == 0 ? "0" : sum.toString();
    }

    private static String arrivalWeekForPnLiteral(String pn, int weekCol, int weekCount) {
        return arrivalWeekForPnLiteral(pn, weekCol, weekCount, BnOutLayout.ROW_HDR);
    }

    private static String arrivalWeekForPnLiteral(String pn, int weekCol, int weekCount, int hdrRow) {
        int lastPeriod = resolveArrivalLastPeriodCol(weekCount);
        String pnLit = formulaLit(pn);
        String hdrAddr = BnExcelRef.addrAbsCol(weekCol, hdrRow);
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
        // 锁列不锁行（$V5）：整块复制到别的行时用量/超领跟着走
        String q = "$" + BnExcelRef.colLetter(BnOutLayout.COL_QTY) + qtyRow;
        return q + "*" + scrapTimesOver(scrapRow);
    }

    /** 分机种机型行：上面制程组头数量 × 用量 × (1+超领)。 */
    public static String mainWeekQty(int groupHdrRow, int mainRow, int outCol) {
        return mainWeekQty(groupHdrRow, mainRow, mainRow, outCol);
    }

    /**
     * 多机种合并：用量取本机种行，超领取块首（合并格）；组头取该机种对应黄行。
     * 组头列不锁（{@code S$3}），向右拖曳时列可跟随。
     */
    public static String mainWeekQty(int groupHdrRow, int qtyRow, int scrapRow, int outCol) {
        return BnExcelRef.colLetter(outCol) + "$" + groupHdrRow + "*" + qtyTimesOver(qtyRow, scrapRow);
    }

    /**
     * 分机种机型行周需求（<b>不乘超领</b>）：{@code AK$3*$V6}。
     *
     * <p>组头那行的周量本身就是投产计划的分机种投产数（已含该机种的计划量），
     * 机型行只需按本机种用量换算成这颗料的用量，<b>不再乘 (1+超领)</b>。</p>
     *
     * <p>锁定方式与 {@link #mainWeekQty} 一致：组头列不锁、行锁（{@code AK$3}），
     * 用量锁列、行不锁（{@code $V6}）。</p>
     */
    public static String mainWeekQtyNoOver(int groupHdrRow, int qtyRow, int outCol) {
        String hdr = BnExcelRef.colLetter(outCol) + "$" + groupHdrRow;
        String qty = "$" + BnExcelRef.colLetter(BnOutLayout.COL_QTY) + qtyRow;
        return hdr + "*" + qty;
    }

    /**
     * 投产缺口：SUM(RD 三列块内行) + 缺口专用 MFG（DO+生产工厂厂区）+ 累计到料计划
     * − 机型/其他机种周需求累加。
     *
     * <p><b>累计到料只加在投产缺口</b>：订单缺口不含到料
     * （见 {@link #gapOrdStockSum}）。</p>
     */
    public static String gapProdCumulative(int mainRow, int otherRow, int arrRow, int ordRow,
                                           int endCol, String factory) {
        return gapProdCumulative(null, mainRow, otherRow, arrRow, ordRow, endCol, factory, java.util.List.of());
    }

    public static String gapProdCumulative(BnExportContext ctx, int mainRow, int otherRow, int arrRow, int ordRow,
                                           int endCol, String planFactory,
                                           java.util.List<String> modelAddrList) {
        return gapProdCumulative(ctx, mainRow, otherRow, arrRow, ordRow, endCol, planFactory, modelAddrList, false);
    }

    public static String gapProdCumulative(BnExportContext ctx, int mainRow, int otherRow, int arrRow, int ordRow,
                                           int endCol, String planFactory,
                                           java.util.List<String> modelAddrList, boolean altGroupSiblings) {
        return gapProdStockSum(ctx, mainRow, ordRow, arrRow, planFactory, modelAddrList, altGroupSiblings)
                + "+" + weekArriveCumDynamic(arrRow)
                + "-" + weekDemandCum(mainRow, otherRow);
    }

    /**
     * 分配后投产缺口（风险用）：库存+累计到料 − 需求汇总「瓶颈分配-物料」机型与其他机种周量累加。
     */
    public static String gapProdCumulativeBnAlloc(BnExportContext ctx, int baseRow, int modelCount, int mainRow,
                                                  int otherRow, int arrRow, int ordRow, int outCol,
                                                  String planFactory, java.util.List<String> modelAddrList,
                                                  boolean altGroupSiblings, java.util.List<String> altMembers,
                                                  int pnRowCapacity) {
        if (ctx == null || !ctx.rdSheetLayout().demandSummaryFormat) {
            return gapProdCumulative(ctx, mainRow, otherRow, arrRow, ordRow, outCol, planFactory, modelAddrList,
                    altGroupSiblings);
        }
        String pnExpr = pnCellAddr(mainRow);
        return gapProdStockSum(ctx, mainRow, ordRow, arrRow, planFactory, modelAddrList, altGroupSiblings)
                + "+" + weekArriveCumDynamic(arrRow)
                + "-" + weekDemandCumBnAlloc(ctx, baseRow, modelCount, otherRow, outCol, modelAddrList, mainRow,
                altGroupSiblings, altMembers, pnExpr, pnRowCapacity);
    }

    /** 机型与其他机种：固定「瓶颈分配-物料」。 */
    public static String modelDemandWeekBnAlloc(BnExportContext ctx, int outCol, int headerRow,
                                                String modelAddr, String pnAddr) {
        String hdr = BnExcelRef.addrRowLock(outCol, headerRow);
        return liveDemandSumifs(ctx, hdr, formulaLit(BnDemandSummaryValues.GROUP_BN_ALLOC), modelAddr, pnAddr);
    }

    /**
     * 订单缺口：RD+MFG 库存 + RD未清 − 周需求累加 + RD OPR。
     */
    public static String gapOrdCumulative(int mainRow, int otherRow, int arrRow, int ordRow,
                                          int endCol, String factory) {
        return gapOrdCumulative(null, mainRow, otherRow, arrRow, ordRow, endCol, factory, java.util.List.of());
    }

    public static String gapOrdCumulative(BnExportContext ctx, int mainRow, int otherRow, int arrRow, int ordRow,
                                          int endCol, String planFactory,
                                          java.util.List<String> modelAddrList) {
        return gapOrdCumulative(ctx, mainRow, otherRow, arrRow, ordRow, endCol, planFactory, modelAddrList, false);
    }

    public static String gapOrdCumulative(BnExportContext ctx, int mainRow, int otherRow, int arrRow, int ordRow,
                                          int endCol, String planFactory,
                                          java.util.List<String> modelAddrList, boolean altGroupSiblings) {
        return gapOrdStockSum(ctx, mainRow, ordRow, arrRow, planFactory, modelAddrList, altGroupSiblings)
                + "-" + weekDemandCum(mainRow, otherRow);
    }

    /** 汇总表引用机种表同格（比 INDEX+元数据更稳）。 */
    public static String crossSheetCell(String sheetQuoted, int outCol, int row) {
        return "IFERROR(" + sheetQuoted + "!" + BnExcelRef.addr(outCol, row) + ",0)";
    }

    /**
     * 投产/订单缺口库存：按投产计划该制程行的「生产工厂」选列，与制程名称无关。
     * 工厂为 1000/2000/2002：SUM(Q)+SUM(F)+MFG(H/I 按 DO)。
     * 工厂为 3000/5000/5001/6000/7000：再加 SUM(E)+MFG(G)。
     * G/H/I 只写 MFG 库存。投产缺口和订单缺口公式内：是否DO 恰好为「是」才加上对应 MFG 列，否则加 0。
     */
    private static String gapProdStockSum(BnExportContext ctx, int mainRow, int ordRow, int arrRow,
                                          String planFactory, java.util.List<String> modelAddrList,
                                          boolean altGroupSiblings) {
        String rd = rdStockColsSum(mainRow, ordRow, planFactory);
        String mfg = mfgForGap(ctx, mainRow, ordRow, arrRow, modelAddrList, altGroupSiblings, mfgGapCols(planFactory));
        return joinPlus(rd, mfg);
    }

    private static String rdStockColsSum(int mainRow, int ordRow, String planFactory) {
        if (BnOutLayout.isNarrowPlanFactory(planFactory)) {
            return stockColsSum(mainRow, ordRow,
                    BnOutLayout.COL_RD_STK,
                    BnOutLayout.COL_RD_STK_M2000);
        }
        return stockColsSum(mainRow, ordRow,
                BnOutLayout.COL_RD_STK,
                BnOutLayout.COL_RD_STK_M2000,
                BnOutLayout.COL_RD_STK_M5000);
    }

    private static int[] mfgGapCols(String planFactory) {
        if (BnOutLayout.isNarrowPlanFactory(planFactory)) {
            return new int[]{BnOutLayout.COL_MFG_STK_M2000, BnOutLayout.COL_MFG_STK_M1000};
        }
        return new int[]{BnOutLayout.COL_MFG_STK_M2000, BnOutLayout.COL_MFG_STK_M1000, BnOutLayout.COL_MFG_STK_M5000};
    }

    /**
     * G/H/I 列本身只写 MFG 库存。投产缺口、订单缺口公式里判断是否DO：恰好为「是」才把这些列加进去，否则加 0。
     */
    private static String mfgForGap(BnExportContext ctx, int mainRow, int ordRow, int arrRow,
                                    java.util.List<String> modelAddrList, boolean altGroupSiblings,
                                    int... mfgCols) {
        String mfgSum = mfgBlockSum(mainRow, ordRow, mfgCols);
        if (ctx == null || modelAddrList == null || modelAddrList.isEmpty()) {
            return mfgSum;
        }
        return "IF(" + mfgDoHits(ctx, mainRow, arrRow, modelAddrList, altGroupSiblings) + ">0," + mfgSum + ",0)";
    }

    private static String mfgDoHits(BnExportContext ctx, int mainRow, int arrRow,
                                    java.util.List<String> modelAddrList, boolean altGroupSiblings) {
        if (!altGroupSiblings) {
            String pnMain = "$" + BnExcelRef.colLetter(BnOutLayout.COL_PN) + mainRow;
            return bomDoYesCount(ctx, pnMain, modelAddrList);
        }
        String pnLet = BnExcelRef.colLetter(BnOutLayout.COL_PN);
        // 锁列不锁行：整块复制到别的行时料号区间跟着平移
        String pnRange = "$" + pnLet + mainRow + ":$" + pnLet + arrRow;
        String perPn = bomDoYesCount(ctx, pnRange, modelAddrList);
        return "SUMPRODUCT((" + pnRange + "<>\"\")*(" + perPn + "))";
    }

    /**
     * BOM 上该料号、块内机种、是否DO 恰好为「是」的行数。
     * 机种用「项目」单元格精确匹配，不用 {@code *机种*}：通配符会让每一格都整列扫描。
     */
    private static String bomDoYesCount(BnExportContext ctx, String pnExpr, java.util.List<String> modelAddrList) {
        String cPn = bomCol(ctx, BnSourceCols.BOM_PN);
        String cDo = bomCol(ctx, BnSourceCols.BOM_IS_DO);
        String yes = BnExcelRef.lit("是");
        if (modelAddrList == null || modelAddrList.isEmpty()) {
            return "COUNTIFS(" + cPn + "," + pnExpr + "," + cDo + "," + yes + ")";
        }
        String cM = bomCol(ctx, BnSourceCols.BOM_MODEL);
        StringBuilder sb = new StringBuilder();
        for (String addr : modelAddrList) {
            if (sb.length() > 0) {
                sb.append('+');
            }
            sb.append("COUNTIFS(").append(cPn).append(',').append(pnExpr)
                    .append(',').append(cDo).append(',').append(yes)
                    .append(',').append(cM).append(',').append(addr).append(')');
        }
        return sb.toString();
    }

    /**
     * 订单缺口供应项：先并列 SUM(RD 库存/OPO 等)，再 DO 条件 MFG，最后 RD 未清；与投产块逻辑一致仅多 OPO/未清。
     */
    private static String gapOrdStockSum(BnExportContext ctx, int mainRow, int ordRow, int arrRow, String planFactory,
                                         java.util.List<String> modelAddrList, boolean altGroupSiblings) {
        String rd = rdStockColsSum(mainRow, ordRow, planFactory);
        String opr = rdOprColSum(mainRow, ordRow, BnExcelRef.colLetter(BnOutLayout.COL_RD_OPR));
        String mfg = mfgForGap(ctx, mainRow, ordRow, arrRow, modelAddrList, altGroupSiblings, mfgGapCols(planFactory));
        String rdOpen = rdStkColSum(mainRow, ordRow, BnExcelRef.colLetter(BnOutLayout.COL_RD_OPEN));
        return joinPlus(rd, opr, mfg, rdOpen);
    }

    private static String joinPlus(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('+');
            }
            sb.append(p);
        }
        return sb.toString();
    }

    /** G/H/I 连在一起：5000 档 SUM($G行:$I行)，1000/2000/2002 档 SUM($H行:$I行)。 */
    private static String mfgBlockSum(int mainRow, int ordRow, int... mfgCols) {
        int lo = mfgCols[0];
        int hi = mfgCols[0];
        for (int col : mfgCols) {
            lo = Math.min(lo, col);
            hi = Math.max(hi, col);
        }
        String left = BnExcelRef.colLetter(lo);
        String right = BnExcelRef.colLetter(hi);
        return "SUM($" + left + mainRow + ":$" + right + ordRow + ")";
    }

    private static String stockColsSum(int mainRow, int ordRow, int... cols) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cols.length; i++) {
            if (i > 0) {
                sb.append('+');
            }
            sb.append(rdStkColSum(mainRow, ordRow, BnExcelRef.colLetter(cols[i])));
        }
        return sb.toString();
    }

    /** 块内行区间引用（锁列、不锁行）：整块复制到别的行时引用随之平移。 */
    private static String blockRange(String colLet, int fromRow, int toRow) {
        return "$" + colLet + fromRow + ":$" + colLet + toRow;
    }

    private static String rdStkColSum(int mainRow, int ordRow, String colLet) {
        return "SUM(" + blockRange(colLet, mainRow, ordRow) + ")";
    }

    /**
     * 机种行到其他机种行，从「用量」右侧第一周累加到公式所在列。
     * 不写死第一周列、也不引用左边缺口格，删掉首个时间列不会变成 #REF。
     */
    private static String weekDemandCum(int mainRow, int otherRow) {
        int height = otherRow - mainRow + 1;
        String block = mainRow + ":" + otherRow;
        String anchor = "$" + BnExcelRef.colLetter(BnOutLayout.COL_QTY) + "$" + BnOutLayout.ROW_HDR;
        return "SUM(INDEX(" + block + ",1,COLUMN(" + anchor + ")+1):INDEX(" + block + "," + height + ",COLUMN()))";
    }

    private static String weekDemandCumBnAlloc(BnExportContext ctx, int baseRow, int modelCount, int otherRow,
                                               int outCol, java.util.List<String> modelAddrs, int mainRow,
                                               boolean altGroupSiblings, java.util.List<String> altMembers,
                                               String pnExpr, int pnRowCapacity) {
        StringBuilder sum = new StringBuilder();
        for (int i = 0; i < modelCount; i++) {
            if (sum.length() > 0) {
                sum.append('+');
            }
            int row = baseRow + i;
            sum.append(modelDemandWeekBnAlloc(ctx, outCol, BnOutLayout.ROW_HDR,
                    BnExcelRef.addrAbsCol(BnOutLayout.COL_ITEM, row), pnExpr));
        }
        sum.append('+').append(modelOtherDemandWeekBnAllocForMaterial(ctx, outCol, BnOutLayout.ROW_HDR, mainRow,
                modelAddrs, altGroupSiblings, altMembers, pnRowCapacity));
        return "(" + sum + ")";
    }

    public static String modelOtherDemandWeekBnAllocForMaterial(BnExportContext ctx, int outCol, int headerRow,
                                                                 int mainRow, java.util.List<String> modelExcludeAddrs,
                                                                 boolean altGroupSiblings,
                                                                 java.util.List<String> altMembers, int pnRowCapacity) {
        if (altMembers == null || altMembers.isEmpty()) {
            return "0";
        }
        int capacity = Math.max(1, pnRowCapacity);
        if (altMembers.size() == 1) {
            return modelOtherDemandExcludingBnAlloc(ctx, outCol, headerRow, modelExcludeAddrs,
                    pnCellAddr(mainRow));
        }
        if (altGroupSiblings) {
            int limit = Math.min(altMembers.size(), capacity);
            if (limit <= 0) {
                return "0";
            }
            String pnRange = pnRangeAddr(mainRow, mainRow + limit - 1);
            return modelOtherDemandExcludingBnAlloc(ctx, outCol, headerRow, modelExcludeAddrs, pnRange);
        }
        StringBuilder sum = new StringBuilder();
        for (String member : altMembers) {
            if (member == null || member.isEmpty()) {
                continue;
            }
            if (sum.length() > 0) {
                sum.append('+');
            }
            sum.append(modelOtherDemandExcludingBnAlloc(ctx, outCol, headerRow, modelExcludeAddrs,
                    BnExcelRef.lit(member)));
        }
        return sum.length() == 0 ? "0" : "(" + sum + ")";
    }

    private static String modelOtherDemandExcludingBnAlloc(BnExportContext ctx, int outCol, int headerRow,
                                                           java.util.List<String> modelExcludeAddrs, String pnExpr) {
        String hdr = BnExcelRef.addrRowLock(outCol, headerRow);
        String group = formulaLit(BnDemandSummaryValues.GROUP_BN_ALLOC);
        if (modelExcludeAddrs == null || modelExcludeAddrs.isEmpty()) {
            return liveDemandSumifs(ctx, hdr, group, "\"\"", pnExpr);
        }
        if (modelExcludeAddrs.size() == 1) {
            return liveDemandSumifs(ctx, hdr, group, "\"<>\"&" + modelExcludeAddrs.get(0), pnExpr);
        }
        return liveDemandSumifsPnOnly(ctx, hdr, group, pnExpr, modelExcludeAddrs);
    }

    /**
     * 累计到料计划（动态）：从首个周列累加到「公式所在列」。
     *
     * <p>用 {@code INDEX(行块,1,COLUMN())} 定位单元格再拼区域，与 {@link #weekDemandCum}
     * 完全同一套锚（「用量」列右侧一格为首周）。不写死周列字母 ——
     * 删掉任意时间列后仍自适应，不会变 {@code #REF!}，累计区间也自动收缩。</p>
     */
    private static String weekArriveCumDynamic(int arrRow) {
        String block = arrRow + ":" + arrRow;
        String anchor = "$" + BnExcelRef.colLetter(BnOutLayout.COL_QTY) + "$" + BnOutLayout.ROW_HDR;
        return "SUM(INDEX(" + block + ",1,COLUMN(" + anchor + ")+1):INDEX(" + block + ",1,COLUMN()))";
    }

    private static String rdOprColSum(int mainRow, int ordRow, String colLet) {
        return "SUM(" + blockRange(colLet, mainRow, ordRow) + ")";
    }
}
