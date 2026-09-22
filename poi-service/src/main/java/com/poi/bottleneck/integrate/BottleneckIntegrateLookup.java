package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 源表数值查找（对齐 LET/XLOOKUP/SUMIFS 公式语义，供缺料天数等落盘为数值）。
 */
public final class BottleneckIntegrateLookup {

    private BottleneckIntegrateLookup() {
    }

    public static double lookupBomNum(BottleneckIntegrateContext ctx, String model, String proc, String pn, int returnCol) {
        if (returnCol < 1 || pn == null || pn.isEmpty()) {
            return 0;
        }
        String key = "bomN|" + model + "|" + proc + "|" + pn + "|" + returnCol;
        Double cached = ctx.cachedLookupNum(key);
        if (cached != null) {
            return cached;
        }
        Sheet ws = ctx.getWsBom();
        if (ws == null) {
            return 0;
        }
        for (int r : bomCandidateRows(ctx, pn)) {
            if (!rowMatchesBom(ctx, ws, r, model, proc, pn)) {
                continue;
            }
            double v = BottleneckExcelUtils.cellDouble(ws, r - 1, returnCol - 1);
            ctx.putLookupNumCache(key, v);
            return v;
        }
        ctx.putLookupNumCache(key, 0d);
        return 0;
    }

    public static String lookupBomText(BottleneckIntegrateContext ctx, String model, String proc, String pn, int returnCol) {
        if (returnCol < 1 || pn == null || pn.isEmpty()) {
            return "";
        }
        String key = "bomT|" + model + "|" + proc + "|" + pn + "|" + returnCol;
        String cached = ctx.cachedLookupText(key);
        if (cached != null) {
            return cached;
        }
        Sheet ws = ctx.getWsBom();
        if (ws == null) {
            return "";
        }
        for (int r : bomCandidateRows(ctx, pn)) {
            if (!rowMatchesBom(ctx, ws, r, model, proc, pn)) {
                continue;
            }
            String v = BottleneckExcelUtils.cellString(ws, r - 1, returnCol - 1);
            ctx.putLookupTextCache(key, v);
            return v;
        }
        ctx.putLookupTextCache(key, "");
        return "";
    }

    /** 按机种+料号取 BOM 文本列首条（不比制程；供应商用） */
    public static String lookupBomTextByModelPn(BottleneckIntegrateContext ctx, String model,
                                                 String pn, int returnCol) {
        if (returnCol < 1 || pn == null || pn.isEmpty()) {
            return "";
        }
        String key = "bomTmp|" + model + "|" + pn + "|" + returnCol;
        String cached = ctx.cachedLookupText(key);
        if (cached != null) {
            return cached;
        }
        Sheet ws = ctx.getWsBom();
        if (ws == null) {
            return "";
        }
        for (int r : bomCandidateRows(ctx, pn)) {
            if (!rowMatchesBomModelPn(ctx, ws, r, model, pn)) {
                continue;
            }
            String v = BottleneckExcelUtils.cellString(ws, r - 1, returnCol - 1);
            ctx.putLookupTextCache(key, v);
            return v;
        }
        ctx.putLookupTextCache(key, "");
        return "";
    }

    /** 按机种+计划制程+料号取 BOM 文本列首条（PCBA 时制程端 504-*），对齐公式版缓存语义 */
    public static String lookupBomTextByPlanProc(BottleneckIntegrateContext ctx, String model,
                                                  String planProc, String pn, int returnCol) {
        if (returnCol < 1 || pn == null || pn.isEmpty()) {
            return "";
        }
        String plan = planProc == null ? "" : planProc.trim();
        String key = "bomTp|" + model + "|" + plan + "|" + pn + "|" + returnCol;
        String cached = ctx.cachedLookupText(key);
        if (cached != null) {
            return cached;
        }
        Sheet ws = ctx.getWsBom();
        if (ws == null) {
            return "";
        }
        for (int r : bomCandidateRows(ctx, pn)) {
            if (!rowMatchesBomByPlanProc(ctx, ws, r, model, plan, pn)) {
                continue;
            }
            String v = BottleneckExcelUtils.cellString(ws, r - 1, returnCol - 1);
            ctx.putLookupTextCache(key, v);
            return v;
        }
        ctx.putLookupTextCache(key, "");
        return "";
    }

    /** 按机种+料号对 BOM 用量求和。PCBA 只认 504- 且不同制程端都加；其他制程不看制程端。 */
    public static double sumBomQtyByPlanProc(BottleneckIntegrateContext ctx, String model,
                                              String planProc, String pn) {
        if (ctx.getBomColQty() < 1 || pn == null || pn.isEmpty()) {
            return 0;
        }
        String plan = planProc == null ? "" : planProc.trim();
        String key = "bomSumQ|" + model + "|" + plan + "|" + pn;
        Double cached = ctx.cachedLookupNum(key);
        if (cached != null) {
            return cached;
        }
        Sheet ws = ctx.getWsBom();
        if (ws == null) {
            return 0;
        }
        double sum = 0;
        for (int r : bomCandidateRows(ctx, pn)) {
            if (!rowMatchesBomByPlanProc(ctx, ws, r, model, plan, pn)) {
                continue;
            }
            sum += BottleneckExcelUtils.cellDouble(ws, r - 1, ctx.getBomColQty() - 1);
        }
        ctx.putLookupNumCache(key, sum);
        return sum;
    }

    /**
     * 用量匹配到的 BOM 行（Excel 1-based），最多 {@code max} 条。
     * PCBA 只认 504- 且不同制程端都收录；其他制程不看制程端。
     */
    public static java.util.List<Integer> listBomQtyMatchRows(BottleneckIntegrateContext ctx, String model,
                                                               String planProc, String pn, int max) {
        java.util.List<Integer> rows = new java.util.ArrayList<>();
        if (ctx == null || ctx.getWsBom() == null || pn == null || pn.isEmpty() || max < 1) {
            return rows;
        }
        String plan = planProc == null ? "" : planProc.trim();
        Sheet ws = ctx.getWsBom();
        for (int r : bomCandidateRows(ctx, pn)) {
            if (!rowMatchesBomByPlanProc(ctx, ws, r, model, plan, pn)) {
                continue;
            }
            rows.add(r);
            if (rows.size() >= max) {
                break;
            }
        }
        return rows;
    }

    /** 有索引时只扫该 PN 的 BOM 行；无索引才回退全表 */
    private static Iterable<Integer> bomCandidateRows(BottleneckIntegrateContext ctx, String pn) {
        BottleneckSourceDataStore store = ctx.getSourceData();
        if (store != null && store.isGlobalLoaded()) {
            String want = pn == null ? "" : pn.trim();
            java.util.List<Integer> indexed = store.bomRows(want);
            if (indexed.isEmpty() && !want.isEmpty()) {
                for (String k : store.getBomRowsByPn().keySet()) {
                    if (k.equalsIgnoreCase(want)) {
                        indexed = store.bomRows(k);
                        break;
                    }
                }
            }
            if (!indexed.isEmpty()) {
                return indexed;
            }
            // 索引已建但该 PN 无行 → 不必全表扫
            if (!store.getBomRowsByPn().isEmpty()) {
                return java.util.List.of();
            }
        }
        Sheet ws = ctx.getWsBom();
        if (ws == null) {
            return java.util.List.of();
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        int last = BottleneckExcelUtils.lastRowWithData(ws, ctx.getBomColModel() - 1) + 1;
        java.util.List<Integer> all = new java.util.ArrayList<>();
        for (int r = hdr + 1; r <= last; r++) {
            all.add(r);
        }
        return all;
    }

    public static double sumStock(BottleneckIntegrateContext ctx, int stkValueCol, String pn,
                                   String factory, String lineSide) {
        if (stkValueCol < 1 || pn == null || pn.isEmpty()) {
            return 0;
        }
        BottleneckSourceDataStore store = ctx.getSourceData();
        if (store != null && store.isGlobalLoaded()) {
            return sumStockFromStore(ctx, store, stkValueCol, pn, factory, lineSide);
        }
        String key = "stk|" + stkValueCol + "|" + pn + "|" + factory + "|" + lineSide;
        Double cached = ctx.cachedLookupNum(key);
        if (cached != null) {
            return cached;
        }
        Sheet ws = ctx.getWsStock();
        if (ws == null) {
            return 0;
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        int last = BottleneckExcelUtils.lastRowWithData(ws, ctx.getStkColPn() - 1) + 1;
        double sum = 0;
        for (int r = hdr + 1; r <= last; r++) {
            if (!pn.equals(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getStkColPn() - 1))) {
                continue;
            }
            if (factory != null && !factory.isEmpty() && ctx.getStkColFactory() > 0) {
                if (!factory.equals(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getStkColFactory() - 1))) {
                    continue;
                }
            }
            if (lineSide != null && !lineSide.isEmpty() && ctx.getStkColLineSide() > 0) {
                if (!lineSide.equalsIgnoreCase(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getStkColLineSide() - 1))) {
                    continue;
                }
            }
            sum += BottleneckExcelUtils.cellDouble(ws, r - 1, stkValueCol - 1);
        }
        ctx.putLookupNumCache(key, sum);
        return sum;
    }

    /**
     * 优先读预聚合 {@link BottleneckSourceDataStore#stock}（O(1)），
     * 仅非标准库存列才回退按行号读 POI。
     */
    private static double sumStockFromStore(BottleneckIntegrateContext ctx, BottleneckSourceDataStore store,
                                             int stkValueCol, String pn, String factory, String lineSide) {
        int rdStkCol = ctx.getStkColRdStk();
        int rdOpenCol = ctx.getStkColRdOpen();
        int rdOprCol = ctx.getStkColRdOpr();
        if (stkValueCol == rdStkCol || stkValueCol == rdOpenCol || stkValueCol == rdOprCol) {
            BottleneckSourceDataStore.StockSummaryEntry e = store.stock(factory, pn, lineSide);
            if (e == null && factory != null && !factory.isEmpty()) {
                e = store.stock("", pn, lineSide);
            }
            if (e == null) {
                return 0;
            }
            if (stkValueCol == rdStkCol) {
                return e.getRdStk();
            }
            if (stkValueCol == rdOpenCol) {
                return e.getRdOpen();
            }
            return e.getRdOpr();
        }
        Sheet ws = ctx.getWsStock();
        if (ws == null) {
            return 0;
        }
        double sum = 0;
        for (int r : store.stkRows(factory, pn, lineSide)) {
            sum += BottleneckExcelUtils.cellDouble(ws, r - 1, stkValueCol - 1);
        }
        if (sum != 0 || !store.stkRows(factory, pn, lineSide).isEmpty()) {
            return sum;
        }
        for (int r : store.stkRows("", pn, lineSide)) {
            sum += BottleneckExcelUtils.cellDouble(ws, r - 1, stkValueCol - 1);
        }
        return sum;
    }

    /** 对齐 FormulaLetStockRdMfg */
    public static double stockRdMfg(BottleneckIntegrateContext ctx, String pn, String model, String planProc, String factory) {
        double rd = sumStock(ctx, ctx.getStkColRdStk(), pn, factory, "RD");
        if (ctx.getStkColLineSide() < 1 || ctx.getWsBom() == null || ctx.getBomColDo() < 1) {
            return rd;
        }
        String vDo = lookupBomDoForStock(ctx, model, planProc, pn);
        if (!"是".equals(vDo.trim())) {
            return rd;
        }
        return rd + sumStock(ctx, ctx.getStkColRdStk(), pn, factory, "MFG");
    }

    /** 对齐 FormulaLetStockRdMfgAllFactories（RD 三厂合计） */
    public static double stockRdAllFactories(BottleneckIntegrateContext ctx, int stkValueCol,
                                              String pn, String model, String planProc) {
        return sumStock(ctx, stkValueCol, pn, BottleneckConstants.STK_FAC_1000, "RD")
                + sumStock(ctx, stkValueCol, pn, BottleneckConstants.STK_FAC_2000, "RD")
                + sumStock(ctx, stkValueCol, pn, BottleneckConstants.STK_FAC_5000, "RD")
                + mfgIfDo(ctx, pn, model, planProc, stkValueCol);
    }

    private static double mfgIfDo(BottleneckIntegrateContext ctx, String pn, String model, String planProc, int stkValueCol) {
        if (ctx.getStkColLineSide() < 1 || ctx.getBomColDo() < 1) {
            return 0;
        }
        if (!"是".equals(lookupBomDoForStock(ctx, model, planProc, pn).trim())) {
            return 0;
        }
        return sumStock(ctx, stkValueCol, pn, BottleneckConstants.STK_FAC_1000, "MFG")
                + sumStock(ctx, stkValueCol, pn, BottleneckConstants.STK_FAC_2000, "MFG")
                + sumStock(ctx, stkValueCol, pn, BottleneckConstants.STK_FAC_5000, "MFG");
    }

    /** 库存 Do→MFG：计划制程 PCBA 时按 BOM 制程端 504-* 查 DO */
    static String lookupBomDoForStock(BottleneckIntegrateContext ctx, String model, String planProc, String pn) {
        if (ctx.getBomColDo() < 1 || pn == null || pn.isEmpty()) {
            return "";
        }
        String plan = planProc == null ? "" : planProc.trim();
        if (BottleneckConstants.ITEM_PCBA.equalsIgnoreCase(plan)) {
            return lookupBomTextPcba(ctx, model, pn, ctx.getBomColDo());
        }
        return lookupBomText(ctx, model, plan, pn, ctx.getBomColDo());
    }

    private static String lookupBomTextPcba(BottleneckIntegrateContext ctx, String model, String pn, int returnCol) {
        String key = "bomPcba|" + model + "|" + pn + "|" + returnCol;
        String cached = ctx.cachedLookupText(key);
        if (cached != null) {
            return cached;
        }
        Sheet ws = ctx.getWsBom();
        if (ws == null || returnCol < 1) {
            return "";
        }
        for (int r : bomCandidateRows(ctx, pn)) {
            if (!BottleneckExcelUtils.modelMatches(
                    BottleneckExcelUtils.cellString(ws, r - 1, ctx.getBomColModel() - 1), model)) {
                continue;
            }
            if (!pn.equals(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getBomColPn() - 1))) {
                continue;
            }
            String bomProc = BottleneckExcelUtils.cellBomProc(
                    ws, r - 1, ctx.getBomColProc(), ctx.getBomColParent());
            if (bomProc == null || !bomProc.startsWith(BottleneckConstants.PCBA_PREFIX)) {
                continue;
            }
            String v = BottleneckExcelUtils.cellString(ws, r - 1, returnCol - 1);
            ctx.putLookupTextCache(key, v);
            return v;
        }
        ctx.putLookupTextCache(key, "");
        return "";
    }

    public static double stockAtOutputCol(BottleneckIntegrateContext ctx, BottleneckOutputColumnMap cols,
                                         int outCol, String pn, String model, String planProc, String factory) {
        if (outCol == cols.rdStk()) {
            return stockRdMfg(ctx, pn, model, planProc, BottleneckConstants.STK_FAC_1000);
        }
        if (outCol == cols.rdStkM2000()) {
            return stockRdMfg(ctx, pn, model, planProc, BottleneckConstants.STK_FAC_2000);
        }
        if (outCol == cols.rdStkM5000()) {
            return stockRdMfg(ctx, pn, model, planProc, BottleneckConstants.STK_FAC_5000);
        }
        if (outCol == cols.rdOpen()) {
            return stockRdAllFactories(ctx, ctx.getStkColRdOpen(), pn, model, planProc);
        }
        if (outCol == cols.rdOpr()) {
            return stockRdAllFactories(ctx, ctx.getStkColRdOpr(), pn, model, planProc);
        }
        return 0;
    }

    public static int planWeekColForOutputCol(BottleneckIntegrateContext ctx, int outCol) {
        BottleneckOutputColumnMap cols = ctx.getOutCols();
        if (cols == null || ctx.getWsPlan() == null) {
            return -1;
        }
        int weekIndex = outCol - cols.weekStart() + 1;
        if (weekIndex < 1) {
            return -1;
        }
        Sheet wsPlan = ctx.getWsPlan();
        int hdrRow = ctx.getSheetHeaderRow(wsPlan);
        int last = BottleneckExcelUtils.lastColWithData(wsPlan, hdrRow - 1) + 1;
        int count = 0;
        for (int c = ctx.getPlanColWeekStart(); c <= last; c++) {
            if (BottleneckPlanWeekHdr.textAt(wsPlan, hdrRow, c).isEmpty()) {
                continue;
            }
            count++;
            if (count == weekIndex) {
                return c;
            }
        }
        return -1;
    }

    public static double planWeekQty(BottleneckIntegrateContext ctx, int planRow, int outCol) {
        if (planRow < 1) {
            return 0;
        }
        int planCol = planWeekColForOutputCol(ctx, outCol);
        if (planCol < 1) {
            return 0;
        }
        return BottleneckExcelUtils.cellDouble(ctx.getWsPlan(), planRow - 1, planCol - 1);
    }

    public static double rdOtherWeekSum(BottleneckIntegrateContext ctx, String weekHdrOnOut,
                                         String pn, String modelExclude) {
        if (pn == null || pn.isEmpty() || weekHdrOnOut == null || weekHdrOnOut.isEmpty()) {
            return 0;
        }
        String key = "rdOth|" + weekHdrOnOut + "|" + pn + "|" + modelExclude;
        Double cached = ctx.cachedLookupNum(key);
        if (cached != null) {
            return cached;
        }
        Sheet ws = ctx.getWsRd();
        if (ws == null) {
            return 0;
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        int weekCol = findRdWeekColByHdr(ctx, ws, hdr, weekHdrOnOut);
        if (weekCol < 1) {
            return 0;
        }
        int last = BottleneckExcelUtils.lastRowWithData(ws, ctx.getRdColPn() - 1) + 1;
        double sum = 0;
        for (int r = hdr + 1; r <= last; r++) {
            if (!pn.equals(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getRdColPn() - 1))) {
                continue;
            }
            String m = BottleneckExcelUtils.cellString(ws, r - 1, ctx.getRdColModel() - 1);
            if (modelExclude != null && !modelExclude.isEmpty() && modelExclude.equals(m)) {
                continue;
            }
            sum += BottleneckExcelUtils.cellDouble(ws, r - 1, weekCol - 1);
        }
        ctx.putLookupNumCache(key, sum);
        return sum;
    }

    private static int findRdWeekColByHdr(BottleneckIntegrateContext ctx, Sheet ws, int hdrRow, String weekHdrOnOut) {
        String want = BottleneckExcelUtils.normHdr(BottleneckPlanWeekHdr.normalizeOutputWeekHdrText(weekHdrOnOut));
        int last = BottleneckExcelUtils.lastColWithData(ws, hdrRow - 1) + 1;
        int fuzzy = -1;
        for (int c = 1; c <= last; c++) {
            String h = BottleneckPlanWeekHdr.textAt(ws, hdrRow, c);
            if (h.isEmpty()) {
                continue;
            }
            String norm = BottleneckExcelUtils.normHdr(BottleneckPlanWeekHdr.normalizeOutputWeekHdrText(h));
            if (want.equalsIgnoreCase(norm)) {
                return c;
            }
            if (fuzzy < 0 && BottleneckPlanWeekHdr.weekHeadersMatch(want, norm)) {
                fuzzy = c;
            }
        }
        return fuzzy;
    }

    private static boolean rowMatchesBomModelPn(BottleneckIntegrateContext ctx, Sheet ws, int r,
                                                 String model, String pn) {
        if (!pn.equalsIgnoreCase(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getBomColPn() - 1).trim())) {
            return false;
        }
        String bomModel = BottleneckExcelUtils.cellString(ws, r - 1, ctx.getBomColModel() - 1);
        return qtyModelHit(ctx, bomModel, model);
    }

    private static boolean rowMatchesBom(BottleneckIntegrateContext ctx, Sheet ws, int r,
                                          String model, String proc, String pn) {
        String bomModel = BottleneckExcelUtils.cellString(ws, r - 1, ctx.getBomColModel() - 1);
        if (!qtyModelHit(ctx, bomModel, model)) {
            return false;
        }
        String p = BottleneckExcelUtils.cellBomProc(
                ws, r - 1, ctx.getBomColProc(), ctx.getBomColParent());
        if (proc != null && !proc.isEmpty() && !proc.equalsIgnoreCase(p)) {
            return false;
        }
        return pn.equals(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getBomColPn() - 1));
    }

    private static boolean rowMatchesBomByPlanProc(BottleneckIntegrateContext ctx, Sheet ws, int r,
                                                    String model, String planProc, String pn) {
        if (!pn.equalsIgnoreCase(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getBomColPn() - 1).trim())) {
            return false;
        }
        String bomModel = BottleneckExcelUtils.cellString(ws, r - 1, ctx.getBomColModel() - 1);
        if (!qtyModelHit(ctx, bomModel, model)) {
            return false;
        }
        if (BottleneckConstants.ITEM_PCBA.equalsIgnoreCase(planProc)) {
            String bomProc = BottleneckExcelUtils.cellBomProc(
                    ws, r - 1, ctx.getBomColProc(), ctx.getBomColParent()).trim();
            return bomProc.startsWith(BottleneckConstants.PCBA_PREFIX);
        }
        // 其他制程：制程端必须相同（BOSA 只加 BOSA）
        if (planProc == null || planProc.isEmpty() || ctx.getBomColProc() < 1) {
            return false;
        }
        String bomProc = BottleneckExcelUtils.normalizeText(
                BottleneckExcelUtils.cellBomProc(ws, r - 1, ctx.getBomColProc(), ctx.getBomColParent()));
        return planProc.equalsIgnoreCase(bomProc);
    }

    /**
     * 用量机种命中：有投产机种集时，以 {@link BottleneckExcelUtils#resolveBestPlanModelOwner} 归属为准
     *（精确优先、模糊取最长）；无数据集时回退精确或双向包含（兼容单测 / 504 短码）。
     */
    private static boolean qtyModelHit(BottleneckIntegrateContext ctx, String bomModel, String model) {
        if (BottleneckExcelUtils.modelEquals(bomModel, model)) {
            return true;
        }
        java.util.List<String> plans = ctx.getPlanModelDataset();
        if (plans != null && !plans.isEmpty()) {
            String owner = BottleneckExcelUtils.resolveBestPlanModelOwner(bomModel, plans);
            return owner != null && BottleneckExcelUtils.modelEquals(owner, model);
        }
        return BottleneckExcelUtils.modelMatches(bomModel, model);
    }

    /** 对齐 VBA {@code LookupSharedUsageValue}：专用 / 公用 */
    public static String lookupSharedUsageValue(BottleneckIntegrateContext ctx, String pn, String projectCode) {
        if (pn == null || pn.isEmpty() || ctx.getWsRd() == null || ctx.getRdColPn() < 1) {
            return "专用";
        }
        String firstPn = BottleneckExcelUtils.firstMaterialPnLine(pn);
        BottleneckSourceDataStore store = ctx.getSourceData();
        if (store != null && store.isGlobalLoaded() && !store.getRdProjectsByPn().isEmpty()) {
            for (String rdProj : store.rdProjects(firstPn)) {
                if (rdProj.isEmpty()) {
                    continue;
                }
                if (projectCode != null && !projectCode.isEmpty()
                        && !projectCode.equalsIgnoreCase(rdProj)) {
                    return "公用";
                }
            }
            return "专用";
        }
        int projCol = ctx.getRdColProj() > 0 ? ctx.getRdColProj() : ctx.getRdColModel();
        Sheet ws = ctx.getWsRd();
        int hdr = ctx.getSheetHeaderRow(ws);
        int last = BottleneckExcelUtils.lastRowWithData(ws, ctx.getRdColPn() - 1) + 1;
        for (int r = hdr + 1; r <= last; r++) {
            if (!firstPn.equalsIgnoreCase(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getRdColPn() - 1).trim())) {
                continue;
            }
            String rdProj = BottleneckExcelUtils.cellString(ws, r - 1, projCol - 1).trim();
            if (rdProj.isEmpty()) {
                continue;
            }
            if (projectCode != null && !projectCode.isEmpty()
                    && !projectCode.equalsIgnoreCase(rdProj)) {
                return "公用";
            }
        }
        return "专用";
    }

    public static String lookupMatText(BottleneckIntegrateContext ctx, String pn, String field) {
        if (pn == null || pn.isEmpty()) {
            return "";
        }
        String key = BottleneckExcelUtils.firstMaterialPnLine(pn);
        BottleneckSourceDataStore store = ctx.getSourceData();
        if (store != null && store.isGlobalLoaded()) {
            BottleneckSourceDataStore.MaterialMasterEntry e = store.materialMaster(key);
            if (e == null) {
                // 仅扫 key 集合做忽略大小写匹配，禁止回退扫 14 万行单元格
                for (String k : store.getMaterialMaster().keySet()) {
                    if (k.equalsIgnoreCase(key)) {
                        e = store.materialMaster(k);
                        break;
                    }
                }
            }
            if (e != null) {
                return matField(e, field);
            }
            return "";
        }
        Sheet ws = ctx.getWsMat();
        if (ws == null || ctx.getMatColPn() < 1) {
            return "";
        }
        int returnCol = matFieldCol(ctx, field);
        if (returnCol < 1) {
            return "";
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        int last = BottleneckExcelUtils.lastRowWithData(ws, ctx.getMatColPn() - 1) + 1;
        for (int r = hdr + 1; r <= last; r++) {
            if (!key.equalsIgnoreCase(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getMatColPn() - 1).trim())) {
                continue;
            }
            return BottleneckExcelUtils.cellString(ws, r - 1, returnCol - 1);
        }
        return "";
    }

    private static int matFieldCol(BottleneckIntegrateContext ctx, String field) {
        if ("ver".equals(field)) {
            return ctx.getMatColVer();
        }
        if ("desc".equals(field)) {
            return ctx.getMatColDesc();
        }
        if ("buy".equals(field)) {
            return ctx.getMatColBuy();
        }
        if ("lt".equals(field)) {
            return ctx.getMatColLt();
        }
        if ("category".equals(field)) {
            return ctx.getMatColCategory();
        }
        if ("supp".equals(field)) {
            return ctx.getMatColSupp();
        }
        if ("assemblyScrap".equals(field)) {
            return ctx.getMatColAssemblyScrap();
        }
        return 0;
    }

    private static String matField(BottleneckSourceDataStore.MaterialMasterEntry e, String field) {
        if ("ver".equals(field)) {
            return e.getVer() == null ? "" : e.getVer();
        }
        if ("desc".equals(field)) {
            return e.getDesc() == null ? "" : e.getDesc();
        }
        if ("supp".equals(field)) {
            return e.getSupp() == null ? "" : e.getSupp();
        }
        if ("buy".equals(field)) {
            return e.getBuy() == null ? "" : e.getBuy();
        }
        if ("lt".equals(field)) {
            return e.getLt() == null ? "" : e.getLt();
        }
        if ("category".equals(field)) {
            return e.getCategory() == null ? "" : e.getCategory();
        }
        if ("assemblyScrap".equals(field)) {
            return e.getAssemblyScrap() == null ? "" : e.getAssemblyScrap();
        }
        return "";
    }

    public static double matAssemblyScrapByPn(BottleneckIntegrateContext ctx, String pn) {
        if (pn == null || pn.isEmpty() || ctx.getMatColAssemblyScrap() < 1) {
            return 0;
        }
        return BottleneckExcelUtils.nzDbl(lookupMatText(ctx, pn, "assemblyScrap"));
    }

    public static double bomScrapAtRow(BottleneckIntegrateContext ctx, int bomRow) {
        if (bomRow < 1 || ctx.getWsBom() == null || ctx.getBomColScrap() < 1) {
            return 0;
        }
        return BottleneckExcelUtils.cellDouble(ctx.getWsBom(), bomRow - 1, ctx.getBomColScrap() - 1);
    }
}
