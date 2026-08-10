package com.poi.bottleneck.integrate;

import lombok.Data;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 数值版集成：在写输出表之前，把各源 Sheet 读入内存（对齐 VBA {@code LoadGlobalSourceRowIndexes} /
 * {@code LoadStockSummary} / {@code LoadRdOtherModelDemand} 等）。
 * <p>
 * 公式版库存/物料公式直连源表；本仓库主要用于数值版查找加速，并供公式版写 {@code _L1Meta} 表头时共用预读。
 */
@Data
public class BottleneckSourceDataStore {

    /** 料号主数据行索引 pn → 源表行号(1-based) 列表 */
    private final Map<String, List<Integer>> matRowsByPn = new HashMap<>();
    /** 库存行索引 factory|pn|lineSide → 源表行号列表（对齐 mStkRowByKey） */
    private final Map<String, List<Integer>> stkRowsByKey = new HashMap<>();
    /** 库存汇总（对齐 LoadStockSummary） */
    private final Map<String, StockSummaryEntry> stockByKey = new HashMap<>();
    /** 料号主数据缓存 pn → [ver, desc, buy, lt, category] */
    private final Map<String, MaterialMasterEntry> materialMaster = new HashMap<>();
    /** BOM：料号 → 源表行号列表（先按 PN 缩小，再过滤机种/制程） */
    private final Map<String, List<Integer>> bomRowsByPn = new HashMap<>();
    /** RD：料号 → 出现过的项目代码集合（公用/专用判断） */
    private final Map<String, Set<String>> rdProjectsByPn = new HashMap<>();
    /** 到料计划 pn → (输出周列 → 数量) */
    private final Map<String, Map<Integer, Double>> arrivalByPn = new HashMap<>();
    /** 其他需求 pn → (输出周列 → 数量)，按机种加载 */
    private final Map<String, Map<Integer, Double>> rdOtherByPn = new HashMap<>();
    /** 到料计划全量缓存 pn → (周头key → 数量) */
    private final Map<String, Map<String, Double>> arrivalByPnHdr = new HashMap<>();
    /** RD全量缓存（总需求）pn → (周头key → 数量) */
    private final Map<String, Map<String, Double>> rdTotalByPnHdr = new HashMap<>();
    /** RD全量缓存（按机种）model → pn → (周头key → 数量) */
    private final Map<String, Map<String, Map<String, Double>>> rdByModelPnHdr = new HashMap<>();

    private boolean globalLoaded;
    private String loadedModelKey;

    @Data
    public static class StockSummaryEntry {
        private double rdStk;
        private double rdOpen;
        private double rdOpr;

        void add(double stk, double open, double opr) {
            rdStk += stk;
            rdOpen += open;
            rdOpr += opr;
        }
    }

    @Data
    public static class MaterialMasterEntry {
        private String ver;
        private String desc;
        private String supp;
        private String buy;
        private String lt;
        private String category;
        private String moq;
        private String assemblyScrap;
    }

    public static String stockKey(String factory, String pn, String lineSide) {
        return normKeyPart(factory) + "\n" + normKeyPart(pn) + "\n"
                + normKeyPart(lineSide).toUpperCase(Locale.ROOT);
    }

    private static String normKeyPart(String s) {
        if (s == null) {
            return "";
        }
        return s.trim();
    }

    public void clearModelScope() {
        rdOtherByPn.clear();
        arrivalByPn.clear();
        loadedModelKey = null;
    }

    public List<Integer> matRows(String pn) {
        List<Integer> rows = matRowsByPn.get(pn == null ? "" : pn.trim());
        return rows == null ? List.of() : rows;
    }

    public StockSummaryEntry stock(String factory, String pn, String lineSide) {
        return stockByKey.get(stockKey(factory, pn, lineSide));
    }

    public List<Integer> stkRows(String factory, String pn, String lineSide) {
        List<Integer> rows = stkRowsByKey.get(stockKey(factory, pn, lineSide));
        return rows == null ? List.of() : rows;
    }

    public MaterialMasterEntry materialMaster(String pn) {
        return materialMaster.get(pn == null ? "" : pn.trim());
    }

    public List<Integer> bomRows(String pn) {
        List<Integer> rows = bomRowsByPn.get(pn == null ? "" : pn.trim());
        return rows == null ? List.of() : rows;
    }

    public Set<String> rdProjects(String pn) {
        Set<String> s = rdProjectsByPn.get(pn == null ? "" : pn.trim());
        return s == null ? Set.of() : s;
    }

    public Map<Integer, Double> arrivalWeekQty(String pn) {
        Map<Integer, Double> m = arrivalByPn.get(pn == null ? "" : pn.trim());
        return m == null ? Map.of() : m;
    }

    public Map<Integer, Double> rdOtherWeekQty(String pn) {
        Map<Integer, Double> m = rdOtherByPn.get(pn == null ? "" : pn.trim());
        return m == null ? Map.of() : m;
    }

    public String summaryLine() {
        return "matPn=" + matRowsByPn.size()
                + " stkKey=" + stkRowsByKey.size()
                + " stockSummary=" + stockByKey.size()
                + " bomPn=" + bomRowsByPn.size()
                + " rdProjPn=" + rdProjectsByPn.size()
                + " rdOtherPn=" + rdOtherByPn.size()
                + " arrivePn=" + arrivalByPn.size()
                + " rdTotalPn=" + rdTotalByPnHdr.size()
                + " rdModel=" + rdByModelPnHdr.size();
    }
}
