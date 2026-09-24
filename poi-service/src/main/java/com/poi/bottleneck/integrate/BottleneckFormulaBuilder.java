package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * LET/XLOOKUP 公式生成：列号与数据区由 {@link BottleneckFormulaContext} 在集成时确定，
 * 公式内不出现 XMATCH 定位字段/月份。
 */
public final class BottleneckFormulaBuilder {

    private static final String NL = "\n";
    private static final String LET_RESULT = "ret";

    private BottleneckFormulaBuilder() {
    }

    private static String letWrap(String body) {
        return "LET(" + NL + body + NL + ")";
    }

    private static String letWithResult(String bindings, String resultExpr) {
        String b = bindings;
        if (!b.isEmpty() && !b.endsWith(NL)) {
            b = b + NL;
        }
        return b + LET_RESULT + "," + resultExpr + "," + NL + LET_RESULT;
    }

    private static BottleneckFormulaContext fc(BottleneckIntegrateContext ctx) {
        return BottleneckFormulaContext.of(ctx);
    }

    public static String l1Xlookup(String keyExpr, int keyCol0, int valCol0, String defaultVal) {
        return "XLOOKUP(" + keyExpr + "," + L1MetaRegions.colRef(keyCol0) + ","
                + L1MetaRegions.colRef(valCol0) + "," + defaultVal + ")";
    }

    /** 用量中间表键：PCBA 用 PCBA；其他制程用真实制程端 CB/COC/BOSA */
    private static String bomQtyCacheKeyExpr(String modelAddr, String planProcLit, String pnAddr) {
        String bucket = isPcbaPlanProcLit(planProcLit) ? "\"PCBA\"" : planProcLit;
        return modelAddr + "&\"|\"&" + bucket + "&\"|\"&" + pnAddr;
    }

    /** _L1Meta V:Z 区 BOM 元数据键（与 {@link BottleneckCacheSheetWriter#writeBomMetaCache} 一致） */
    public static String bomCacheKeyExpr(String modelAddr, String planProcLit, String pnAddr) {
        return bomQtyCacheKeyExpr(modelAddr, planProcLit, pnAddr);
    }

    /**
     * BOM 共享 LET 绑定：列向量直连源表有界区域（集成时烘焙）。
     * <p>用量逻辑：
     * 机种相同（计划机种归属）且 料号相同，Qty 预聚合后落到 _L1Meta。
     * PCBA：不同 504- 制程端行都计入后再相加。
     * 其他制程：制程端必须相同（BOSA 只和 BOSA 加，不能把 CB/COC 混在一起）。
     */
    private static String bomSharedBindings(BottleneckIntegrateContext ctx, Sheet wsBom) {
        String cM = BottleneckFormulaDirectRefs.bomModelCol(ctx);
        String cP = BottleneckFormulaDirectRefs.bomProcCol(ctx);
        String cPn = BottleneckFormulaDirectRefs.bomPnCol(ctx);
        String cQ = BottleneckFormulaDirectRefs.bomQtyCol(ctx);
        StringBuilder b = new StringBuilder();
        b.append("cM,").append(cM).append(",").append(NL)
                .append("cP,").append(cP).append(",").append(NL)
                .append("cPn,").append(cPn).append(",").append(NL)
                .append("cQ,").append(cQ).append(",").append(NL)
                .append("pcba,\"504-*\",").append(NL);
        return b.toString();
    }

    /**
     * 超领/装配报废率：物料主数据按料号 XLOOKUP 取首条（无制程/机种条件）。
     */
    public static String matAssemblyScrapLookup(BottleneckIntegrateContext ctx, String pnAddr) {
        if (ctx.getWsMat() == null || ctx.getMatColAssemblyScrap() < 1
                || pnAddr == null || pnAddr.trim().isEmpty()) {
            return "0";
        }
        String pnR = BottleneckFormulaDirectRefs.matCol(ctx, ctx.getMatColPn());
        String scrapR = BottleneckFormulaDirectRefs.matCol(ctx, ctx.getMatColAssemblyScrap());
        return "XLOOKUP(" + pnAddr + "," + pnR + "," + scrapR + ",0)";
    }

    public static String matAssemblyScrapDisplay(BottleneckIntegrateContext ctx, String pnAddr) {
        String lookup = matAssemblyScrapLookup(ctx, pnAddr);
        return "LET(r," + lookup + ",IF(N(r)=0,\"\",r))";
    }

    /**
     * @deprecated 超领已改读物料主数据 {@link #matAssemblyScrapLookup}
     */
    @Deprecated
    public static String bomScrapLookupDirect(BottleneckIntegrateContext ctx, Sheet wsBom,
                                               String bomProcLit, String pnAddr) {
        return matAssemblyScrapLookup(ctx, pnAddr);
    }

    /**
     * 对齐 VBA {@code FormulaLetBomLookup}：描述/供应商等仍可用 LET+INDEX。
     * 超领请用 {@link #matAssemblyScrapLookup}。
     */
    public static String bomLetLookupDirect(BottleneckIntegrateContext ctx, Sheet wsBom, int returnCol,
                                             String modelAddr, String bomProcLit, String pnAddr,
                                             String ifNotFound) {
        if (returnCol == ctx.getBomColScrap()) {
            return matAssemblyScrapLookup(ctx, pnAddr);
        }
        if (wsBom == null || returnCol < 1 || modelAddr == null || modelAddr.trim().isEmpty()) {
            return ifNotFound;
        }
        String retCol = BottleneckFormulaDirectRefs.bomRetCol(ctx, returnCol);
        String bindings = bomSharedBindings(ctx, wsBom)
                + "cRet," + retCol + "," + NL;
        String match = bomRowMatchDirect(modelAddr, bomProcLit, pnAddr);
        String result = "XLOOKUP(1," + match + ",cRet," + ifNotFound + ")";
        return letWrap(letWithResult(bindings, result));
    }

    /** 输出区直连匹配：机种含 Q / 制程端 / 料号 */
    private static String bomRowMatchDirect(String modelExpr, String bomProcLit, String pnExpr) {
        String model = bomModelMatchForDirect(modelExpr);
        return model + "*(cP=" + bomProcLit + ")*(cPn=" + pnExpr + ")";
    }

    private static String bomModelMatchForDirect(String modelExpr) {
        if (modelExpr.startsWith("\"") && modelExpr.endsWith("\"")) {
            return "(ISNUMBER(SEARCH(" + modelExpr + ",cM)))";
        }
        return "(ISNUMBER(SEARCH(" + modelExpr + ",cM)))";
    }

    /** 机种相同：精确相等或双向包含；空单元格不算（SEARCH("",x)=1） */
    private static String bomModelHit(String modelExpr) {
        return "(LEN(TRIM(cM&\"\"))>0)"
                + "*((TRIM(cM&\"\")=TRIM(" + modelExpr + "&\"\"))"
                + "+(ISNUMBER(SEARCH(" + modelExpr + ",cM)))"
                + "+(ISNUMBER(SEARCH(cM," + modelExpr + ")))>0)";
    }

    /** 料号相同（去空格） */
    private static String bomPnHit(String pnExpr) {
        return "(TRIM(cPn&\"\")=TRIM(" + pnExpr + "&\"\"))";
    }

    /**
     * PCBA：只认 504- 前缀，不同制程端/PCBA料号都要加进来。
     * 其他制程：不判断制程端/PCBA料号。
     */
    private static String bomProcHit(String procLit) {
        if (isPcbaPlanProcLit(procLit)) {
            return "(LEFT(cP,4)=\"504-\")";
        }
        return "1";
    }

    /**
     * 机种+料号+制程。项目代码不在这里比 Q——输出 Q 是机种长名，B 列是 500631-1，对 Q 做 SEARCH 会全 0。
     */
    private static String bomRowMatchOnVectors(BottleneckIntegrateContext ctx,
                                                String modelExpr, String procLit, String pnExpr) {
        return bomModelHit(modelExpr) + "*" + bomProcHit(procLit) + "*" + bomPnHit(pnExpr);
    }

    /** 用量公式里输出区 Q/I 去掉 $，复制到其他料号块时跟着行号走 */
    private static String relOutAddr(String expr) {
        if (expr == null || expr.startsWith("\"")) {
            return expr;
        }
        return expr.replace("$", "");
    }

    /**
     * 用量：先按机种|类别|料号在 {@code _L1Meta!V} 定位行，再把该行 W:AF 十列用 + 加总。
     */
    public static String bomQtySumLet(BottleneckIntegrateContext ctx, Sheet wsBom,
                                       String modelExpr, String planProcLit, String pnExpr) {
        return bomQtySumLet(ctx, wsBom, modelExpr, planProcLit, pnExpr, null, null, null);
    }

    public static String bomQtySumLet(BottleneckIntegrateContext ctx, Sheet wsBom,
                                       String modelExpr, String planProcLit, String pnExpr,
                                       String modelKey, String planProc, String pn) {
        if (wsBom == null || ctx.getBomColQty() < 1 || modelExpr == null || modelExpr.trim().isEmpty()) {
            return "0";
        }
        String model = relOutAddr(modelExpr);
        String part = relOutAddr(pnExpr);
        return bomQtyPlusByMatchedPn(bomQtyCacheKeyExpr(model, planProcLit, part));
    }

    /**
     * {@code LET(k, Q8&"|PCBA|"&I8, r, MATCH(k,V:V,0), INDEX(W,r)+INDEX(X,r)+...)}
     * MATCH/INDEX 都是单值，不会触发数组 @。
     */
    static String bomQtyPlusByMatchedPn(String keyExpr) {
        String v = L1MetaRegions.colRef(L1MetaRegions.BOM_KEY);
        StringBuilder sum = new StringBuilder();
        for (int i = 0; i < L1MetaRegions.BOM_QTY_PART_COUNT; i++) {
            if (i > 0) {
                sum.append("+");
            }
            sum.append("INDEX(")
                    .append(L1MetaRegions.colRef(L1MetaRegions.BOM_QTY_PART_START + i))
                    .append(",r)");
        }
        return letWrap("k," + keyExpr + "," + NL
                + "r,IFERROR(MATCH(k," + v + ",0),0)," + NL
                + "IF(r=0,0," + sum + ")");
    }

    /** 单格：{@code IFERROR(VALUE('BOM清单'!L549&""),0)}，Excel 不会加 @ */
    public static String bomQtyPartCellFormula(Sheet wsBom, int qtyCol, int bomRow1) {
        if (wsBom == null || qtyCol < 1 || bomRow1 < 1) {
            return "0";
        }
        String cell = BottleneckExcelUtils.sheetRefName(wsBom) + "!"
                + BottleneckExcelUtils.colLetter(qtyCol) + bomRow1;
        return "IFERROR(VALUE(" + cell + "&\"\"),0)";
    }

    public static String bomQtyPlusMetaRow(int metaRow1) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < L1MetaRegions.BOM_QTY_PART_COUNT; i++) {
            if (i > 0) {
                sb.append("+");
            }
            sb.append("'").append(L1MetaRegions.SHEET).append("'!")
                    .append(L1MetaRegions.colLetter(L1MetaRegions.BOM_QTY_PART_START + i))
                    .append(metaRow1);
        }
        return sb.toString();
    }

    public static String bomQtyPlusBomRows(Sheet wsBom, int qtyCol, java.util.List<Integer> bomRows) {
        StringBuilder sb = new StringBuilder();
        int n = L1MetaRegions.BOM_QTY_PART_COUNT;
        for (int i = 0; i < n; i++) {
            if (i > 0) {
                sb.append("+");
            }
            if (bomRows != null && i < bomRows.size()) {
                sb.append(bomQtyPartCellFormula(wsBom, qtyCol, bomRows.get(i)));
            } else {
                sb.append("0");
            }
        }
        return sb.toString();
    }

    /** 供应商：仅 BOM 机种+料号取首条（无制程、不回退物料主数据），公式尽量短 */
    public static String bomSuppByModelPn(BottleneckIntegrateContext ctx, Sheet wsBom,
                                          String modelExpr, String pnExpr) {
        if (wsBom == null || ctx.getBomColSupp() < 1
                || modelExpr == null || modelExpr.trim().isEmpty()
                || pnExpr == null || pnExpr.trim().isEmpty()) {
            return "\"\"";
        }
        String model = relOutAddr(modelExpr);
        String pn = relOutAddr(pnExpr);
        String cM = BottleneckFormulaDirectRefs.bomModelCol(ctx);
        String cPn = BottleneckFormulaDirectRefs.bomPnCol(ctx);
        String cRet = BottleneckFormulaDirectRefs.bomRetCol(ctx, ctx.getBomColSupp());
        String bindings = "cM," + cM + "," + NL
                + "cPn," + cPn + "," + NL
                + "cRet," + cRet + "," + NL;
        String match = bomModelHit(model) + "*" + bomPnHit(pn);
        return letWrap(letWithResult(bindings, "XLOOKUP(1," + match + ",cRet,\"\")"));
    }

    /** 直连 BOM：LET + XLOOKUP 取首条匹配（描述等；供应商请用 {@link #bomSuppByModelPn}） */
    public static String bomFirstMatchLet(BottleneckIntegrateContext ctx, Sheet wsBom, int returnCol,
                                           String modelExpr, String planProcLit, String pnExpr, String ifNotFound) {
        if (wsBom == null || returnCol < 1 || modelExpr == null || modelExpr.trim().isEmpty()) {
            return ifNotFound;
        }
        String retCol = BottleneckFormulaDirectRefs.bomRetCol(ctx, returnCol);
        String bindings = bomSharedBindings(ctx, wsBom)
                + "cRet," + retCol + "," + NL;
        String match = bomRowMatchOnVectors(ctx, modelExpr, planProcLit, pnExpr);
        String result = "XLOOKUP(1," + match + ",cRet," + ifNotFound + ")";
        return letWrap(letWithResult(bindings, result));
    }

    private static String bomModelWildcardFromExpr(String modelExpr) {
        if (modelExpr.startsWith("\"") && modelExpr.endsWith("\"")) {
            return bomModelWildcardFromLit(modelExpr);
        }
        return bomModelWildcardFromAddr(modelExpr);
    }

    private static boolean isPcbaPlanProcLit(String planProcLit) {
        return BottleneckExcelUtils.formulaLit(BottleneckConstants.ITEM_PCBA).equals(planProcLit);
    }

    /** 机种模糊：BOM 机种列包含项目列文本（如 Q=2699 匹配 504-2699） */
    private static String bomModelWildcardFromAddr(String modelAddr) {
        return "\"*\"&" + modelAddr + "&\"*\"";
    }

    private static String bomModelWildcardFromLit(String modelLit) {
        return "\"*\"&" + modelLit + "&\"*\"";
    }

    /** 输出区用量：LET 内共享 BOM 绑定后对匹配行求和 */
    public static String bomQtySumByAddrs(BottleneckIntegrateContext ctx, Sheet wsBom,
                                          String modelAddr, String planProcLit, String pnAddr) {
        if (modelAddr == null || modelAddr.trim().isEmpty()) {
            return "0";
        }
        return bomQtySumLet(ctx, wsBom, modelAddr, planProcLit, pnAddr);
    }

    public static String letPlanLookup(BottleneckIntegrateContext ctx, Sheet wsPlan, int returnCol,
                                       String modelLit, String procLit, String ifNotFound) {
        if (wsPlan == null || returnCol < 1) {
            return ifNotFound;
        }
        String cM = BottleneckFormulaDirectRefs.planModelCol(ctx);
        String cP = BottleneckFormulaDirectRefs.planProcCol(ctx);
        String retR = BottleneckFormulaDirectRefs.colRng(ctx, wsPlan, returnCol, 0);
        return "XLOOKUP(1,(" + cM + "=" + modelLit + ")*(" + cP + "=" + procLit + ")," + retR + "," + ifNotFound + ")";
    }

    public static String letPlanWeekLookup(BottleneckIntegrateContext ctx, Sheet wsPlan,
                                            String modelLit, String procLit, int outCol) {
        if (wsPlan == null || outCol < 1) {
            return "0";
        }
        int planCol = resolvePlanWeekCol(ctx, outCol);
        if (planCol < 1) {
            return "0";
        }
        String cM = BottleneckFormulaDirectRefs.planModelCol(ctx);
        String cP = BottleneckFormulaDirectRefs.planProcCol(ctx);
        String weekR = BottleneckFormulaDirectRefs.colRng(ctx, wsPlan, planCol, 0);
        String model = "(LEN(TRIM(cM&\"\"))>0)*((ISNUMBER(SEARCH(" + modelLit + ",cM)))"
                + "+(ISNUMBER(SEARCH(cM," + modelLit + ")))>0)";
        String bindings = "cM," + cM + "," + NL + "cP," + cP + "," + NL;
        String result = "XLOOKUP(1,(" + model + ")*(" + cP + "=" + procLit + ")," + weekR + ",0)";
        return letWrap(letWithResult(bindings, result));
    }

    /**
     * 制程组头周列：直连投产计划已解析行/列（对齐数值版 {@link BottleneckProcGroupHeaderValueWriter}）。
     */
    public static String planWeekCellRef(BottleneckIntegrateContext ctx, int planRowOnPlanSheet, int outCol) {
        Sheet wsPlan = ctx.getWsPlan();
        if (wsPlan == null || planRowOnPlanSheet < 1 || outCol < 1) {
            return "0";
        }
        int planCol = resolvePlanWeekCol(ctx, outCol);
        if (planCol < 1) {
            return "0";
        }
        return BottleneckExcelUtils.sheetRefName(wsPlan) + "!"
                + BottleneckExcelUtils.colAddrRowAbs(planCol, planRowOnPlanSheet);
    }

    private static int resolvePlanWeekCol(BottleneckIntegrateContext ctx, int outCol) {
        BottleneckWeekColMap map = ctx.getWeekColMap();
        if (map != null) {
            int c = map.planCol(outCol);
            if (c > 0) {
                return c;
            }
        }
        return BottleneckIntegrateLookup.planWeekColForOutputCol(ctx, outCol);
    }

    /** @deprecated 使用 {@link #letPlanWeekLookup(BottleneckIntegrateContext, Sheet, String, String, int)} */
    @Deprecated
    public static String letPlanWeekLookup(BottleneckIntegrateContext ctx, Sheet wsPlan,
                                            String modelLit, String procLit, String outWeekHdrAddr) {
        int outCol = outColFromWeekHdrAddr(outWeekHdrAddr);
        if (outCol < 1) {
            return "0";
        }
        return letPlanWeekLookup(ctx, wsPlan, modelLit, procLit, outCol);
    }

    public static String letPnLookup(BottleneckIntegrateContext ctx, Sheet ws, int pnCol, int returnCol,
                                      String pnAddr, String ifNotFound) {
        if (pnAddr == null || pnAddr.trim().isEmpty() || returnCol < 1 || ws == null || pnCol < 1) {
            return ifNotFound;
        }
        String pnR = BottleneckFormulaDirectRefs.matCol(ctx, pnCol);
        String retR = BottleneckFormulaDirectRefs.matCol(ctx, returnCol);
        if (pnR.isEmpty() || retR.isEmpty()) {
            return ifNotFound;
        }
        return "XLOOKUP(" + pnAddr + "," + pnR + "," + retR + "," + ifNotFound + ")";
    }

    public static String letBomLookup(BottleneckIntegrateContext ctx, Sheet wsBom, int returnCol,
                                       String modelAddr, String planProcLit, String pnAddr, String ifNotFound) {
        if (modelAddr == null || modelAddr.trim().isEmpty() || returnCol < 1) {
            return ifNotFound;
        }
        if (returnCol == ctx.getBomColScrap()) {
            return matAssemblyScrapLookup(ctx, pnAddr);
        }
        return bomFirstMatchLet(ctx, wsBom, returnCol, modelAddr, planProcLit, pnAddr, ifNotFound);
    }

    /** BOM 数值列：用量按匹配行求和；其它列仍多行求和 */
    public static String letBomLookupSum(BottleneckIntegrateContext ctx, Sheet wsBom, int returnCol,
                                         String modelAddr, String planProcLit, String pnAddr) {
        if (wsBom == null || returnCol < 1 || modelAddr == null || modelAddr.trim().isEmpty()) {
            return "0";
        }
        if (returnCol == ctx.getBomColQty()) {
            return bomQtySumLet(ctx, wsBom, modelAddr, planProcLit, pnAddr);
        }
        String retCol = BottleneckFormulaDirectRefs.bomRetCol(ctx, returnCol);
        String bindings = bomSharedBindings(ctx, wsBom)
                + "cRet," + retCol + "," + NL;
        String match = bomRowMatchOnVectors(ctx, modelAddr, planProcLit, pnAddr);
        String result = "SUMPRODUCT(" + match + ",cRet)";
        return letWrap(letWithResult(bindings, result));
    }

    public static String letArrivalLookup(BottleneckIntegrateContext ctx, Sheet wsArr, int outCol, String pnAddr) {
        if (outCol < 1 || pnAddr == null || pnAddr.isEmpty() || wsArr == null || ctx.getArrColPn() < 1) {
            return "0";
        }
        int arrWeekCol = resolveArriveWeekCol(ctx, outCol);
        if (arrWeekCol < 1) {
            return "0";
        }
        String pnR = BottleneckFormulaDirectRefs.arrCol(ctx, ctx.getArrColPn());
        String weekR = BottleneckFormulaDirectRefs.arrCol(ctx, arrWeekCol);
        return "XLOOKUP(" + pnAddr + "," + pnR + "," + weekR + ",0)";
    }

    public static String letRdOtherWeekSum(BottleneckIntegrateContext ctx, Sheet wsRd, int outCol,
                                            String pnAddr, String modelExcludeAddr) {
        return letRdOtherWeekSum(ctx, wsRd, outCol, java.util.List.of(pnAddr), modelExcludeAddr);
    }

    /**
     * 其他机种周需求：组内每个料号各一条 SUMIFS（料号=该行，机种≠当前机种），再相加。
     * 例：两料号 → SUMIFS(...,$I419,...,"<>"&$Q419)+SUMIFS(...,$I420,...,"<>"&$Q419)
     */
    public static String letRdOtherWeekSum(BottleneckIntegrateContext ctx, Sheet wsRd, int outCol,
                                            java.util.List<String> pnAddrs, String modelExcludeAddr) {
        if (outCol < 1 || pnAddrs == null || pnAddrs.isEmpty() || wsRd == null || ctx.getRdColPn() < 1) {
            return "0";
        }
        int rdWeekCol = resolveRdWeekCol(ctx, outCol);
        if (rdWeekCol < 1 || ctx.getRdColModel() < 1) {
            return "0";
        }
        String pnR = BottleneckFormulaDirectRefs.rdCol(ctx, ctx.getRdColPn());
        String modelR = BottleneckFormulaDirectRefs.rdCol(ctx, ctx.getRdColModel());
        String weekR = BottleneckFormulaDirectRefs.rdCol(ctx, rdWeekCol);
        StringBuilder sb = new StringBuilder();
        for (String pnAddr : pnAddrs) {
            if (pnAddr == null || pnAddr.isEmpty()) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append("+");
            }
            sb.append("SUMIFS(").append(weekR)
                    .append(",").append(pnR).append(",").append(pnAddr)
                    .append(",").append(modelR).append(",\"<>\"&").append(modelExcludeAddr)
                    .append(")");
        }
        return sb.length() == 0 ? "0" : sb.toString();
    }

    private static int resolveArriveWeekCol(BottleneckIntegrateContext ctx, int outCol) {
        BottleneckWeekColMap map = ctx.getWeekColMap();
        if (map != null) {
            int c = map.arriveCol(outCol);
            if (c > 0) {
                return c;
            }
        }
        return BottleneckFormulaContext.of(ctx).arriveWeekCol(outCol);
    }

    private static int resolveRdWeekCol(BottleneckIntegrateContext ctx, int outCol) {
        BottleneckWeekColMap map = ctx.getWeekColMap();
        if (map != null) {
            int c = map.rdCol(outCol);
            if (c > 0) {
                return c;
            }
        }
        return BottleneckFormulaContext.of(ctx).rdWeekCol(outCol);
    }

    public static String letBomLookupNum(BottleneckIntegrateContext ctx, Sheet wsBom, int returnCol,
                                          String modelAddr, String planProcLit, String pnAddr) {
        return letBomLookupNum(ctx, wsBom, returnCol, modelAddr, planProcLit, pnAddr, null, null, null);
    }

    public static String letBomLookupNum(BottleneckIntegrateContext ctx, Sheet wsBom, int returnCol,
                                          String modelAddr, String planProcLit, String pnAddr,
                                          String modelKey, String planProc, String pn) {
        if (modelAddr == null || modelAddr.trim().isEmpty()) {
            return "0";
        }
        if (wsBom == null || returnCol < 1) {
            return "0";
        }
        return bomQtySumLet(ctx, wsBom, modelAddr, planProcLit, pnAddr, modelKey, planProc, pn);
    }

    /** 用量列：与输出区相同的 LET+SUMPRODUCT 求和 */
    public static String bomQtySumFormula(BottleneckIntegrateContext ctx, Sheet wsBom,
                                           String modelLit, String planProcLit, String pnLit) {
        return bomQtySumLet(ctx, wsBom, modelLit, planProcLit, pnLit);
    }

    public static String bomScrapDisplay(BottleneckIntegrateContext ctx, Sheet wsBom, int scrapCol,
                                          String modelAddr, String bomProcLit, String pnAddr) {
        return matAssemblyScrapDisplay(ctx, pnAddr);
    }

    /** 周列用量 ×(1+超领)：套内只取第一行用量（不 SUM 互替行）；超领文本/空白 N()→0 */
    static String overIssueFactor(String overAddr) {
        return "N(" + overAddr + ")";
    }

    public static String qtyBlockTimesOver(BottleneckOutputColumnMap cols, int mainR, int ordR) {
        String qLet = BottleneckExcelUtils.colLetter(cols.qty());
        // ordR 保留以兼容调用方；互替分组用量只取套内首行
        String qtyFirst = "$" + qLet + mainR;
        String overAddr = BottleneckExcelUtils.colAddr(cols.overIssue(), mainR);
        return qtyFirst + "*(1+" + overIssueFactor(overAddr) + ")";
    }

    public static String mainWeekQty(int planDataRow, int mainR, int ordR, int outCol,
                                      BottleneckOutputColumnMap cols) {
        return BottleneckExcelUtils.colAddrRowAbs(outCol, planDataRow) + NL
                + "*" + qtyBlockTimesOver(cols, mainR, ordR);
    }

    public static String gapProdCumulative(BottleneckOutputColumnMap cols, int mainR, int otherR, int arrR,
                                            int ordR, String endColLet, String factory) {
        String firstWC = BottleneckExcelUtils.colLetter(cols.weekStart());
        return gapProdStockSum(cols, mainR, ordR, factory) + NL
                + "-" + weekDemandCumRect(mainR, otherR, firstWC, endColLet) + NL
                + "+" + weekArriveCumRect(arrR, firstWC, endColLet);
    }

    public static String gapOrdCumulative(BottleneckOutputColumnMap cols, int mainR, int otherR, int arrR, int ordR,
                                           String endColLet, String factory) {
        String firstWC = BottleneckExcelUtils.colLetter(cols.weekStart());
        String rdOprLet = BottleneckExcelUtils.colLetter(cols.rdOpr());
        return gapOrdStockSum(cols, mainR, ordR, factory) + NL
                + "-" + weekDemandCumRect(mainR, otherR, firstWC, endColLet) + NL
                + "+" + rdOprColSum(mainR, ordR, rdOprLet) + NL
                + "+" + weekArriveCumRect(arrR, firstWC, endColLet);
    }

    public static String weekCumDays(int outCol) {
        String hdr = BottleneckExcelUtils.colAddr(outCol, BottleneckConstants.ROW_HDR);
        String days = BottleneckExcelUtils.colAddr(outCol, BottleneckConstants.ROW_LT_DAYS);
        String prevHdr = "OFFSET(" + hdr + ",0,-1)";
        return "IF(LEN(TRIM(" + hdr + "))=0,0,BottleneckPeriodSpanDays(" + hdr + ")+IF(BottleneckIsPeriodHdr("
                + prevHdr + "),N(OFFSET(" + days + ",0,-1)),0))";
    }

    public static final int EXCEL_MAX_FORMULA_LEN = 8192;

    /**
     * 公式版天数行最终版：整行同一条 LET（{@code p+d} 累计，不区分 S/T/U）。
     * 周区间 {@code 6/22`6/30} 用日数字相减；月表头 {@code Jan-25} 用 SWITCH 固定天数。
     *
     * @param weekStartCol 首周输出列号（锚定 {@code COLUMN()=19} 等字面量，无单元格引用）
     */
    public static String weekCumDaysUniversalRow(int weekStartCol) {
        int hdrR = BottleneckConstants.ROW_HDR;
        int ltR = BottleneckConstants.ROW_LT_DAYS;
        String dExpr = "IF(LEN(TRIM(h))=0,0," + BottleneckWeekHdrExpr.periodSpanDaysCompact("h") + ")";
        String prev = "IF(COLUMN()=" + weekStartCol + ",0,INDEX(" + ltR + ":" + ltR + ",COLUMN()-1))";
        return letWrap(
                "h,INDEX(" + hdrR + ":" + hdrR + ",COLUMN())," + NL
                + "p," + prev + "," + NL
                + "d," + dExpr + "," + NL
                + "p+d");
    }

    /** @see #weekCumDaysUniversalRow(int) */
    public static String weekCumDaysForOutput(int weekStartCol) {
        return weekCumDaysUniversalRow(weekStartCol);
    }

    public static String weekCumDaysBuiltIn(int outCol) {
        String hdr = BottleneckExcelUtils.colAddr(outCol, BottleneckConstants.ROW_HDR);
        String days = BottleneckExcelUtils.colAddr(outCol, BottleneckConstants.ROW_LT_DAYS);
        String prevHdr = "OFFSET(" + hdr + ",0,-1)";
        return "IF(LEN(TRIM(" + hdr + "))=0,0,"
                + BottleneckWeekHdrExpr.periodSpanDays(hdr) + "+"
                + "IF(" + BottleneckWeekHdrExpr.looksLikePeriodHdr(prevHdr) + ",N(OFFSET(" + days + ",0,-1)),0))";
    }

    public static String tailGapDays(BottleneckOutputColumnMap cols, int mainR, int ordR, int gapEndCol) {
        if (gapEndCol < BottleneckConstants.COL_WEEK_START) {
            gapEndCol = BottleneckConstants.COL_TAIL_START - 1;
        }
        String firstWC = BottleneckExcelUtils.colLetter(BottleneckConstants.COL_WEEK_START);
        String lastWC = BottleneckExcelUtils.colLetter(gapEndCol);
        String ltAddr = BottleneckExcelUtils.colAddr(cols.lt(), mainR);
        String ltDaysRng = BottleneckExcelUtils.rangeAddrColRowAbs(firstWC, BottleneckConstants.ROW_LT_DAYS, lastWC,
                BottleneckConstants.ROW_LT_DAYS);
        String ordRng = BottleneckExcelUtils.rangeAddrColRowAbs(firstWC, ordR, lastWC, ordR);
        String negBranch = letWrap(letWithResult(
                "neg,_xlfn.FILTER(" + ltDaysRng + "," + ordRng + "<0)," + NL,
                "IFERROR(MIN(neg)-N(" + ltAddr + "),0)"));
        String posBranch = "IFERROR(MAX(" + ltDaysRng + ")-N(" + ltAddr + "),0)";
        return "IF(COUNTIF(" + ordRng + ",\"<0\")>0," + NL
                + negBranch + "," + NL
                + posBranch + ")";
    }

    public static String tailGapDaysIndexAggregate(BottleneckOutputColumnMap cols, int mainR, int ordR, int gapEndCol) {
        if (gapEndCol < BottleneckConstants.COL_WEEK_START) {
            gapEndCol = BottleneckConstants.COL_TAIL_START - 1;
        }
        String firstWC = BottleneckExcelUtils.colLetter(BottleneckConstants.COL_WEEK_START);
        String lastWC = BottleneckExcelUtils.colLetter(gapEndCol);
        String ltAddr = BottleneckExcelUtils.colAddr(cols.lt(), mainR);
        String ordRng = BottleneckExcelUtils.rangeAddrColRowAbs(firstWC, ordR, lastWC, ordR);
        String ltDaysRng = BottleneckExcelUtils.rangeAddrColRowAbs(firstWC, BottleneckConstants.ROW_LT_DAYS, lastWC,
                BottleneckConstants.ROW_LT_DAYS);
        String anchor = "$" + firstWC + "$" + BottleneckConstants.ROW_LT_DAYS;
        String minNegLt = indexAggregateMinWhere(ltDaysRng, ordRng, anchor);
        String maxLt = indexAggregateMaxCol(ltDaysRng, anchor);
        String ltExpr = "IFERROR(" + ltAddr + ",0)";
        return "IF(COUNTIF(" + ordRng + ",\"<0\")>0," + NL
                + "IFERROR(" + minNegLt + "-" + ltExpr + ",0)," + NL
                + "IFERROR(" + maxLt + "-" + ltExpr + ",0))";
    }

    private static String indexAggregateMinWhere(String valueRng, String condRng, String rangeAnchor) {
        return "INDEX(" + valueRng + ",AGGREGATE(15,6," + columnIndexInRange(valueRng, rangeAnchor)
                + "/(" + condRng + "<0),1))";
    }

    private static String indexAggregateMaxCol(String valueRng, String rangeAnchor) {
        return "INDEX(" + valueRng + ",AGGREGATE(4,6," + columnIndexInRange(valueRng, rangeAnchor) + ",1))";
    }

    private static String columnIndexInRange(String rangeRng, String anchorCell) {
        return "(COLUMN(" + rangeRng + ")-COLUMN(" + anchorCell + ")+1)";
    }

    private static int outColFromWeekHdrAddr(String weekHdrAddr) {
        if (weekHdrAddr == null || weekHdrAddr.isEmpty()) {
            return 0;
        }
        int dollar = weekHdrAddr.lastIndexOf('$');
        if (dollar < 0) {
            return 0;
        }
        String colPart = weekHdrAddr.substring(dollar + 1).replaceAll("\\d", "");
        if (colPart.isEmpty()) {
            return 0;
        }
        return BottleneckExcelUtils.colLetterToNum(colPart) + 1;
    }

    private static String gapProdStockSum(BottleneckOutputColumnMap cols, int mainR, int ordR, String factory) {
        String stk1000 = BottleneckExcelUtils.colLetter(cols.rdStk());
        String stk2000 = BottleneckExcelUtils.colLetter(cols.rdStkM2000());
        String stk5000 = BottleneckExcelUtils.colLetter(cols.rdStkM5000());
        if (BottleneckConstants.STK_FAC_5000.equalsIgnoreCase(factory == null ? "" : factory.trim())) {
            return rdStkColSum(mainR, ordR, stk5000);
        }
        return rdStkColSum(mainR, ordR, stk1000) + "+" + NL + rdStkColSum(mainR, ordR, stk2000);
    }

    private static String gapOrdStockSum(BottleneckOutputColumnMap cols, int mainR, int ordR, String factory) {
        String rdStk = BottleneckExcelUtils.colLetter(cols.rdStk());
        String rdOpen = BottleneckExcelUtils.colLetter(cols.rdOpen());
        String m2000 = BottleneckExcelUtils.colLetter(cols.rdStkM2000());
        String m5000 = BottleneckExcelUtils.colLetter(cols.rdStkM5000());
        String s = stkBlockSum(mainR, ordR, rdStk, rdOpen) + NL + "+" + rdStkColSum(mainR, ordR, m2000);
        if (BottleneckConstants.STK_FAC_5000.equalsIgnoreCase(factory == null ? "" : factory.trim())) {
            s = s + NL + "+" + rdStkColSum(mainR, ordR, m5000);
        }
        return s;
    }

    private static String stkBlockSum(int mainR, int ordR, String rdStkLet, String rdOpenLet) {
        return "SUM($" + rdStkLet + mainR + ":$" + rdOpenLet + ordR + ")";
    }

    private static String rdStkColSum(int mainR, int ordR, String colLet) {
        return "SUM($" + colLet + mainR + ":$" + colLet + ordR + ")";
    }

    private static String weekDemandCumRect(int mainR, int otherR, String firstWC, String endColLet) {
        return "SUM($" + firstWC + mainR + ":" + endColLet + otherR + ")";
    }

    private static String weekArriveCumRect(int arrR, String firstWC, String endColLet) {
        return "SUM($" + firstWC + arrR + ":" + endColLet + arrR + ")";
    }

    private static String rdOprColSum(int mainR, int ordR, String colLet) {
        return "SUM($" + colLet + mainR + ":$" + colLet + ordR + ")";
    }

    public static String letStockRdMfg(BottleneckIntegrateContext ctx, Sheet wsStk, Sheet wsBom,
                                        int returnCol, String pnAddr, String factory,
                                        String modelAddr, String planProcLit) {
        if (pnAddr == null || pnAddr.isEmpty() || wsStk == null || ctx.getStkColPn() < 1 || returnCol < 1) {
            return "0";
        }
        String fac = factory == null ? "" : factory.trim();
        String rd = stockSumDirect(ctx, wsStk, returnCol, pnAddr, fac, "RD");
        if (ctx.getStkColLineSide() < 1 || wsBom == null || ctx.getBomColDo() < 1
                || modelAddr == null || modelAddr.trim().isEmpty()) {
            return rd;
        }
        String yesLit = BottleneckExcelUtils.formulaLit("是");
        String vDo = bomFirstMatchLet(ctx, wsBom, ctx.getBomColDo(), modelAddr, planProcLit, pnAddr, "\"\"");
        String mfg = stockSumDirect(ctx, wsStk, returnCol, pnAddr, fac, "MFG");
        return letWrap(letWithResult(
                "rd," + rd + "," + NL
                        + "vDo," + vDo + "," + NL
                        + "mfg," + mfg + "," + NL,
                "rd+IF(vDo=" + yesLit + ",mfg,0)"));
    }

    public static String letStockRdMfgAllFactories(BottleneckIntegrateContext ctx, Sheet wsStk, Sheet wsBom,
                                                    int returnCol, String pnAddr, String modelAddr, String planProcLit) {
        if (pnAddr == null || pnAddr.isEmpty() || wsStk == null || ctx.getStkColPn() < 1 || returnCol < 1) {
            return "0";
        }
        String rd = stockSumDirect(ctx, wsStk, returnCol, pnAddr, BottleneckConstants.STK_FAC_1000, "RD")
                + "+" + stockSumDirect(ctx, wsStk, returnCol, pnAddr, BottleneckConstants.STK_FAC_2000, "RD")
                + "+" + stockSumDirect(ctx, wsStk, returnCol, pnAddr, BottleneckConstants.STK_FAC_5000, "RD");
        if (ctx.getStkColLineSide() < 1 || wsBom == null || ctx.getBomColDo() < 1
                || modelAddr == null || modelAddr.trim().isEmpty()) {
            return rd;
        }
        String yesLit = BottleneckExcelUtils.formulaLit("是");
        String vDo = bomFirstMatchLet(ctx, wsBom, ctx.getBomColDo(), modelAddr, planProcLit, pnAddr, "\"\"");
        String mfg = stockSumDirect(ctx, wsStk, returnCol, pnAddr, BottleneckConstants.STK_FAC_1000, "MFG")
                + "+" + stockSumDirect(ctx, wsStk, returnCol, pnAddr, BottleneckConstants.STK_FAC_2000, "MFG")
                + "+" + stockSumDirect(ctx, wsStk, returnCol, pnAddr, BottleneckConstants.STK_FAC_5000, "MFG");
        return letWrap(letWithResult(
                "rd," + rd + "," + NL
                        + "vDo," + vDo + "," + NL
                        + "mfg," + mfg + "," + NL,
                "rd+IF(vDo=" + yesLit + ",mfg,0)"));
    }

    private static String stockSumDirect(BottleneckIntegrateContext ctx, Sheet wsStk, int stkValueCol,
                                          String pnAddr, String factory, String lineSide) {
        String pnR = BottleneckFormulaDirectRefs.stkCol(ctx, ctx.getStkColPn());
        String stkR = BottleneckFormulaDirectRefs.stkCol(ctx, stkValueCol);
        StringBuilder s = new StringBuilder("IFERROR(SUMIFS(").append(stkR).append(",").append(pnR).append(",").append(pnAddr);
        if (ctx.getStkColFactory() > 0 && factory != null && !factory.isEmpty()) {
            s.append(",").append(BottleneckFormulaDirectRefs.stkCol(ctx, ctx.getStkColFactory()))
                    .append(",\"").append(factory.replace("\"", "\"\"")).append("\"");
        }
        if (ctx.getStkColLineSide() > 0 && lineSide != null && !lineSide.isEmpty()) {
            s.append(",").append(BottleneckFormulaDirectRefs.stkCol(ctx, ctx.getStkColLineSide()))
                    .append(",\"").append(lineSide.replace("\"", "\"\"")).append("\"");
        }
        return s.append("),0)").toString();
    }

    /**
     * 公用/专用：项目代码从 BOM 动态取（机种+计划制程+料号），不写死集成时常量。
     */
    public static String letSharedUsage(BottleneckIntegrateContext ctx, Sheet wsRd, String pnAddr,
                                         String modelAddr, String planProcLit) {
        if (wsRd == null || pnAddr == null || pnAddr.trim().isEmpty()
                || modelAddr == null || modelAddr.trim().isEmpty()
                || ctx.getWsBom() == null || ctx.getBomColProject() < 1) {
            return "\"专用\"";
        }
        String bomBindings = bomSharedBindings(ctx, ctx.getWsBom());
        String projRet = BottleneckFormulaDirectRefs.bomRetCol(ctx, ctx.getBomColProject());
        String projMatch = bomRowMatchOnVectors(ctx, modelAddr, planProcLit, pnAddr);
        String projExpr = "XLOOKUP(1," + projMatch + "," + projRet + ",\"\")";
        String rdPn = BottleneckFormulaDirectRefs.rdCol(ctx, ctx.getRdColPn());
        String rdProj = BottleneckFormulaDirectRefs.rdCol(ctx, ctx.getRdColProj());
        String rdCheck = "IF(COUNTIFS(" + rdPn + "," + pnAddr + "," + rdProj
                + ",\"<>\"&proj)>0,\"公用\",\"专用\")";
        return letWrap(letWithResult(
                bomBindings + "proj," + projExpr + "," + NL,
                rdCheck));
    }

    public static String tailLtDemand(BottleneckOutputColumnMap cols, int mainR, int otherR,
                                       int periodEndCol, boolean includeOther) {
        String firstWC = BottleneckExcelUtils.colLetter(BottleneckConstants.COL_WEEK_START);
        String lastWC = BottleneckExcelUtils.colLetter(periodEndCol);
        String ltAddr = BottleneckExcelUtils.colAddr(cols.lt(), mainR);
        String ltDaysRng = BottleneckExcelUtils.rangeAddrColRowAbs(firstWC, BottleneckConstants.ROW_LT_DAYS, lastWC,
                BottleneckConstants.ROW_LT_DAYS);
        String mainRng = BottleneckExcelUtils.rangeAddrRel(firstWC, mainR, lastWC, mainR);
        String firstLt = "VALUE(TRIM(LEFT(" + ltAddr + "&CHAR(10),FIND(CHAR(10)," + ltAddr + "&CHAR(10))-1)))";
        if (includeOther) {
            String otherRng = BottleneckExcelUtils.rangeAddrRel(firstWC, otherR, lastWC, otherR);
            return "SUMPRODUCT((" + ltDaysRng + "<" + firstLt + ")*(" + mainRng + "+" + otherRng + "))";
        }
        return "SUMPRODUCT((" + ltDaysRng + "<" + firstLt + ")*" + mainRng + ")";
    }

    public static String tailRdAllSum(BottleneckOutputColumnMap cols, int mainR, int ordR) {
        String stk = BottleneckExcelUtils.colLetter(cols.rdStk());
        String open = BottleneckExcelUtils.colLetter(cols.rdOpen());
        String opr = BottleneckExcelUtils.colLetter(cols.rdOpr());
        return "SUM(" + BottleneckExcelUtils.rangeAddrRel(stk, mainR, stk, ordR) + ")+" + NL
                + "SUM(" + BottleneckExcelUtils.rangeAddrRel(open, mainR, open, ordR) + ")+" + NL
                + "SUM(" + BottleneckExcelUtils.rangeAddrRel(opr, mainR, opr, ordR) + ")";
    }

    public static String tailReplCalc(BottleneckOutputColumnMap cols, int mainR, int ordR, String ltDemandAddr) {
        return tailRdAllSum(cols, mainR, ordR) + NL + "-" + ltDemandAddr;
    }

    public static String moqCeiling(String qtyExpr, String moqAddr) {
        return "IF(" + moqAddr + ">0,CEILING(" + qtyExpr + "," + moqAddr + "),ROUNDUP(" + qtyExpr + ",0))";
    }

    public static String tailReplenQty(String projReplAddr, String totalReplAddr, String moqAddr, String projLtAddr) {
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

    public static String tailStockKitQty(BottleneckOutputColumnMap cols, int mainR, int ordR) {
        String stk = BottleneckExcelUtils.colLetter(cols.rdStk());
        String qtyAddr = BottleneckExcelUtils.colAddrRel(cols.qty(), mainR);
        String overAddr = BottleneckExcelUtils.colAddrRel(cols.overIssue(), mainR);
        String effQty = qtyAddr + "*(1+N(" + overAddr + "))";
        return "IF(" + effQty + "=0,\"\",SUM(" + BottleneckExcelUtils.rangeAddrRel(stk, mainR, stk, ordR)
                + ")/(" + effQty + "))";
    }

    public static String tailLtRatio(String projLtAddr, String totalLtAddr) {
        return "IF(" + totalLtAddr + "=0,\"\"," + projLtAddr + "/" + totalLtAddr + ")";
    }

    private static String stockSumExpr(String dataVar, int pnCol, int stkCol, int facCol, int lsCol,
                                        String pnAddr, String factory, String lineSide) {
        // 保留供测试/兼容；生产路径用 stockSumDirect 直连库存源表
        String cPn = BottleneckFormulaContext.col(pnCol);
        String cStk = BottleneckFormulaContext.col(stkCol);
        StringBuilder s = new StringBuilder();
        s.append("IFERROR(SUMIFS(INDEX(").append(dataVar).append(",,").append(cStk).append("),INDEX(")
                .append(dataVar).append(",,").append(cPn).append("),").append(pnAddr);
        if (factory != null && !factory.isEmpty() && facCol > 0) {
            s.append(",INDEX(").append(dataVar).append(",,").append(BottleneckFormulaContext.col(facCol))
                    .append("),\"").append(factory).append("\"");
        }
        if (lineSide != null && !lineSide.isEmpty() && lsCol > 0) {
            s.append(",INDEX(").append(dataVar).append(",,").append(BottleneckFormulaContext.col(lsCol))
                    .append("),\"").append(lineSide).append("\"");
        }
        s.append("),0)");
        return s.toString();
    }
}
