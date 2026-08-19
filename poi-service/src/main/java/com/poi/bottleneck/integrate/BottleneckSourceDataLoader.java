package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;

/**
 * 一次性读取源 Sheet 到 {@link BottleneckSourceDataStore}（主要为数值版查找加速）。
 * 公式版库存/物料公式直连源表，不写 `_CacheStk` 等库存摘要中间表。
 */
@Component
public class BottleneckSourceDataLoader {

    public BottleneckSourceDataStore loadGlobal(BottleneckIntegrateContext ctx) {
        BottleneckSourceDataStore store = ctx.getSourceData();
        if (store == null) {
            store = new BottleneckSourceDataStore();
            ctx.setSourceData(store);
        }
        if (store.isGlobalLoaded()) {
            return store;
        }
        loadMaterialMasterAndRows(ctx, store);
        loadStockSummary(ctx, store);
        // 线边列多为 VLOOKUP(外部「用户端模板」)；落盘剥缓存/删模板后公式失效，
        // SUMIFS(...,"RD"/"MFG") 全空。预读后把已解析的线边写回为纯文本，供公式直连。
        int lsN = materializeStockLineSideValues(ctx, store);
        loadBomRowsByPn(ctx, store);
        loadArrivalPlanGlobal(ctx, store);
        loadRdDemandGlobal(ctx, store);
        store.setGlobalLoaded(true);
        if (ctx.getOpLog() != null) {
            ctx.getOpLog().step("源表预读", "全局索引 " + store.summaryLine()
                    + (lsN > 0 ? " 线边固化=" + lsN : ""));
        }
        return store;
    }

    /** 按机种预读到料/其他需求/到料周列映射（写块前调用） */
    public void loadForModel(BottleneckIntegrateContext ctx, String modelKey, Sheet wsOut, int weekCnt) {
        BottleneckSourceDataStore store = ctx.getSourceData();
        if (store == null) {
            loadGlobal(ctx);
            store = ctx.getSourceData();
        }
        store.clearModelScope();
        store.setLoadedModelKey(modelKey);
        projectArrivalForOutput(store, wsOut, weekCnt);
        projectRdOtherForModel(store, modelKey, wsOut, weekCnt);
        if (ctx.getOpLog() != null) {
            ctx.getOpLog().step("源表预读", "机种「" + modelKey + "」" + store.summaryLine());
        }
    }

    /** 物料：单次扫描同时建行索引 + 首条主数据字段 */
    private static void loadMaterialMasterAndRows(BottleneckIntegrateContext ctx, BottleneckSourceDataStore store) {
        Sheet ws = ctx.getWsMat();
        if (ws == null || ctx.getMatColPn() < 1) {
            return;
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        int last = BottleneckExcelUtils.lastRowWithData(ws, ctx.getMatColPn() - 1) + 1;
        for (int r = hdr + 1; r <= last; r++) {
            String pn = BottleneckExcelUtils.cellString(ws, r - 1, ctx.getMatColPn() - 1).trim();
            if (pn.isEmpty()) {
                continue;
            }
            store.getMatRowsByPn().computeIfAbsent(pn, k -> new ArrayList<>()).add(r);
            if (store.getMaterialMaster().containsKey(pn)) {
                continue;
            }
            BottleneckSourceDataStore.MaterialMasterEntry e = new BottleneckSourceDataStore.MaterialMasterEntry();
            if (ctx.getMatColVer() > 0) {
                e.setVer(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getMatColVer() - 1));
            }
            if (ctx.getMatColDesc() > 0) {
                e.setDesc(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getMatColDesc() - 1));
            }
            if (ctx.getMatColSupp() > 0) {
                e.setSupp(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getMatColSupp() - 1));
            }
            if (ctx.getMatColBuy() > 0) {
                e.setBuy(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getMatColBuy() - 1));
            }
            if (ctx.getMatColLt() > 0) {
                e.setLt(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getMatColLt() - 1));
            }
            if (ctx.getMatColCategory() > 0) {
                e.setCategory(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getMatColCategory() - 1));
            }
            if (ctx.getMatColMoq() > 0) {
                e.setMoq(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getMatColMoq() - 1));
            }
            if (ctx.getMatColAssemblyScrap() > 0) {
                e.setAssemblyScrap(BottleneckExcelUtils.cellString(ws, r - 1, ctx.getMatColAssemblyScrap() - 1));
            }
            store.getMaterialMaster().put(pn, e);
        }
    }

    private static void loadStockSummary(BottleneckIntegrateContext ctx, BottleneckSourceDataStore store) {
        Sheet ws = ctx.getWsStock();
        if (ws == null || ctx.getStkColPn() < 1) {
            return;
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        int last = BottleneckExcelUtils.lastRowWithData(ws, ctx.getStkColPn() - 1) + 1;
        int rdStkCol = ctx.getStkColRdStk();
        int rdOpenCol = ctx.getStkColRdOpen();
        int rdOprCol = ctx.getStkColRdOpr();
        for (int r = hdr + 1; r <= last; r++) {
            String pn = BottleneckExcelUtils.cellString(ws, r - 1, ctx.getStkColPn() - 1).trim();
            if (pn.isEmpty()) {
                continue;
            }
            String factory = ctx.getStkColFactory() > 0
                    ? BottleneckExcelUtils.cellString(ws, r - 1, ctx.getStkColFactory() - 1).trim() : "";
            String lineSide = ctx.getStkColLineSide() > 0
                    ? BottleneckExcelUtils.cellString(ws, r - 1, ctx.getStkColLineSide() - 1).trim()
                    .toUpperCase(Locale.ROOT) : "";
            String key = BottleneckSourceDataStore.stockKey(factory, pn, lineSide);
            store.getStkRowsByKey().computeIfAbsent(key, k -> new ArrayList<>()).add(r);
            BottleneckSourceDataStore.StockSummaryEntry ent = store.getStockByKey()
                    .computeIfAbsent(key, k -> new BottleneckSourceDataStore.StockSummaryEntry());
            ent.add(
                    rdStkCol > 0 ? BottleneckExcelUtils.cellDouble(ws, r - 1, rdStkCol - 1) : 0,
                    rdOpenCol > 0 ? BottleneckExcelUtils.cellDouble(ws, r - 1, rdOpenCol - 1) : 0,
                    rdOprCol > 0 ? BottleneckExcelUtils.cellDouble(ws, r - 1, rdOprCol - 1) : 0);
        }
    }

    /**
     * 把库存「线边」列从 VLOOKUP 公式改为预读得到的 RD/MFG 文本。
     * 源表线边常引用外部/将删除的「用户端模板」，直连 SUMIFS 无法匹配。
     *
     * @return 固化的单元格数
     */
    static int materializeStockLineSideValues(BottleneckIntegrateContext ctx, BottleneckSourceDataStore store) {
        Sheet ws = ctx.getWsStock();
        int lsCol = ctx.getStkColLineSide();
        if (ws == null || lsCol < 1 || store == null) {
            return 0;
        }
        int n = 0;
        for (Map.Entry<String, java.util.List<Integer>> e : store.getStkRowsByKey().entrySet()) {
            String[] parts = e.getKey().split("\n", -1);
            String lineSide = parts.length > 2 ? parts[2].trim() : "";
            if (lineSide.isEmpty()) {
                continue;
            }
            for (Integer row1 : e.getValue()) {
                if (row1 == null || row1 < 1) {
                    continue;
                }
                BottleneckExcelUtils.setCellString(ws, row1 - 1, lsCol - 1, lineSide);
                n++;
            }
        }
        return n;
    }

    private static void loadBomRowsByPn(BottleneckIntegrateContext ctx, BottleneckSourceDataStore store) {
        Sheet ws = ctx.getWsBom();
        if (ws == null || ctx.getBomColPn() < 1) {
            return;
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        int last = BottleneckExcelUtils.lastRowWithData(ws, ctx.getBomColPn() - 1) + 1;
        for (int r = hdr + 1; r <= last; r++) {
            String pn = BottleneckExcelUtils.cellString(ws, r - 1, ctx.getBomColPn() - 1).trim();
            if (pn.isEmpty()) {
                continue;
            }
            store.getBomRowsByPn().computeIfAbsent(pn, k -> new ArrayList<>()).add(r);
        }
    }

    private static void loadArrivalPlanGlobal(BottleneckIntegrateContext ctx, BottleneckSourceDataStore store) {
        Sheet ws = ctx.getWsArrive();
        if (ws == null || ctx.getArrColPn() < 1) {
            return;
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        int last = BottleneckExcelUtils.lastRowWithData(ws, ctx.getArrColPn() - 1) + 1;
        int lastCol = BottleneckExcelUtils.lastColWithData(ws, hdr - 1) + 1;
        for (int r = hdr + 1; r <= last; r++) {
            String pn = BottleneckExcelUtils.cellString(ws, r - 1, ctx.getArrColPn() - 1).trim();
            if (pn.isEmpty()) {
                continue;
            }
            Map<String, Double> weekMap = store.getArrivalByPnHdr().computeIfAbsent(pn, k -> new HashMap<>());
            for (int c = 1; c <= lastCol; c++) {
                String h = normalizedWeekHdr(ws, hdr, c);
                if (h.isEmpty()) {
                    continue;
                }
                double v = BottleneckExcelUtils.cellDouble(ws, r - 1, c - 1);
                if (v != 0) {
                    weekMap.merge(h, v, Double::sum);
                }
            }
        }
    }

    private static void loadRdDemandGlobal(BottleneckIntegrateContext ctx, BottleneckSourceDataStore store) {
        Sheet ws = ctx.getWsRd();
        if (ws == null || ctx.getRdColPn() < 1 || ctx.getRdColModel() < 1) {
            return;
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        int last = BottleneckExcelUtils.lastRowWithData(ws, ctx.getRdColPn() - 1) + 1;
        int lastCol = BottleneckExcelUtils.lastColWithData(ws, hdr - 1) + 1;
        int projCol = ctx.getRdColProj() > 0 ? ctx.getRdColProj() : ctx.getRdColModel();
        for (int r = hdr + 1; r <= last; r++) {
            String pn = BottleneckExcelUtils.cellString(ws, r - 1, ctx.getRdColPn() - 1).trim();
            if (pn.isEmpty()) {
                continue;
            }
            String rowModel = BottleneckExcelUtils.normalizeText(
                    BottleneckExcelUtils.cellString(ws, r - 1, ctx.getRdColModel() - 1).trim());
            if (projCol > 0) {
                String proj = BottleneckExcelUtils.cellString(ws, r - 1, projCol - 1).trim();
                if (!proj.isEmpty()) {
                    store.getRdProjectsByPn().computeIfAbsent(pn, k -> new HashSet<>()).add(proj);
                }
            }
            Map<String, Double> totalWeekMap = store.getRdTotalByPnHdr().computeIfAbsent(pn, k -> new HashMap<>());
            Map<String, Map<String, Double>> modelPn = store.getRdByModelPnHdr()
                    .computeIfAbsent(rowModel, k -> new HashMap<>());
            Map<String, Double> modelWeekMap = modelPn.computeIfAbsent(pn, k -> new HashMap<>());
            for (int c = 1; c <= lastCol; c++) {
                String h = normalizedWeekHdr(ws, hdr, c);
                if (h.isEmpty()) {
                    continue;
                }
                double v = BottleneckExcelUtils.cellDouble(ws, r - 1, c - 1);
                if (v != 0) {
                    totalWeekMap.merge(h, v, Double::sum);
                    modelWeekMap.merge(h, v, Double::sum);
                }
            }
        }
    }

    private static void projectArrivalForOutput(BottleneckSourceDataStore store, Sheet wsOut, int weekCnt) {
        if (wsOut == null || weekCnt < 1) {
            return;
        }
        for (Map.Entry<String, Map<String, Double>> e : store.getArrivalByPnHdr().entrySet()) {
            Map<Integer, Double> outWeeks = new HashMap<>();
            for (int w = 0; w < weekCnt; w++) {
                int outCol = BottleneckConstants.COL_WEEK_START + w;
                String hdr = BottleneckExcelUtils.normHdr(BottleneckPlanWeekHdr.normalizeOutputWeekHdrText(
                        BottleneckExcelUtils.cellString(wsOut, BottleneckConstants.ROW_HDR - 1, outCol - 1)));
                if (hdr.isEmpty()) {
                    continue;
                }
                double v = lookupByWeekHdr(e.getValue(), hdr);
                if (v != 0) {
                    outWeeks.put(outCol, v);
                }
            }
            if (!outWeeks.isEmpty()) {
                store.getArrivalByPn().put(e.getKey(), outWeeks);
            }
        }
    }

    private static void projectRdOtherForModel(BottleneckSourceDataStore store, String modelKey, Sheet wsOut, int weekCnt) {
        if (wsOut == null || weekCnt < 1) {
            return;
        }
        String modelNorm = BottleneckExcelUtils.normalizeText(modelKey);
        Map<String, Map<String, Double>> modelSelf = store.getRdByModelPnHdr().getOrDefault(modelNorm, Map.of());
        for (Map.Entry<String, Map<String, Double>> e : store.getRdTotalByPnHdr().entrySet()) {
            String pn = e.getKey();
            Map<String, Double> total = e.getValue();
            Map<String, Double> self = modelSelf.getOrDefault(pn, Map.of());
            Map<Integer, Double> outWeeks = new HashMap<>();
            for (int w = 0; w < weekCnt; w++) {
                int outCol = BottleneckConstants.COL_WEEK_START + w;
                String hdr = BottleneckExcelUtils.normHdr(BottleneckPlanWeekHdr.normalizeOutputWeekHdrText(
                        BottleneckExcelUtils.cellString(wsOut, BottleneckConstants.ROW_HDR - 1, outCol - 1)));
                if (hdr.isEmpty()) {
                    continue;
                }
                double v = lookupByWeekHdr(total, hdr) - lookupByWeekHdr(self, hdr);
                if (v != 0) {
                    outWeeks.put(outCol, v);
                }
            }
            if (!outWeeks.isEmpty()) {
                store.getRdOtherByPn().put(pn, outWeeks);
            }
        }
    }

    private static String normalizedWeekHdr(Sheet ws, int hdrRow, int col) {
        return BottleneckExcelUtils.normHdr(BottleneckPlanWeekHdr.normalizeOutputWeekHdrText(
                BottleneckPlanWeekHdr.textAt(ws, hdrRow, col)));
    }

    /** 精确命中优先，否则按周表头模糊匹配取值 */
    private static double lookupByWeekHdr(Map<String, Double> weekMap, String wantHdr) {
        if (weekMap == null || weekMap.isEmpty() || wantHdr == null || wantHdr.isEmpty()) {
            return 0d;
        }
        Double exact = weekMap.get(wantHdr);
        if (exact != null) {
            return exact;
        }
        for (Map.Entry<String, Double> e : weekMap.entrySet()) {
            if (BottleneckPlanWeekHdr.weekHeadersMatch(wantHdr, e.getKey())) {
                return e.getValue() == null ? 0d : e.getValue();
            }
        }
        return 0d;
    }
}
