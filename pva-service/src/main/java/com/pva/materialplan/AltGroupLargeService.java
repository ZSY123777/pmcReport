package com.pva.materialplan;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 大替代组 · 实时计算（不落单独的表）。
 *
 * <p><b>互替组（大替代组）</b>：把 BOM 里的「替代组」当无向图的边，
 * 用并查集求连通分量 —— A↔B、B↔C 则 A、B、C 同属一个大替代组。</p>
 *
 * <p><b>大替代组优先级</b>：同一个大替代组内按「堆龄」排序，
 * 库存放得越久优先级越高（先出老料）：</p>
 * <pre>
 *   &gt;365 天库存（Qty361To540Days + QtyOver541Days）从多到少  → 1、2、3…
 *   相等/都为 0 时，再依次比 181~360 天、91~180 天 …
 * </pre>
 *
 * <p><b>备货建议</b>：组内优先级最高的那个（老料）建议不要再买，
 * 其余料号按需求缺口建议下单。</p>
 */
@Service
public class AltGroupLargeService {

    /** 库存账龄列（{@code PVA_RdInventory}），按「越老越优先」顺序。 */
    private static final String[][] AGING_COLS = {
            {"Qty361To540Days", "QtyOver541Days"},   // > 365 天（老料，优先级 1）
            {"Qty181To360Days"},                     // 181~360 天
            {"Qty91To180Days"},                      // 91~180 天
            {"Qty61To90Days"},                       // 61~90 天
            {"Qty31To60Days"},                       // 31~60 天
            {"Qty0To30Days"}                         // 新料
    };

    private static final String[] AGING_LABELS = {
            ">365天", "181~360天", "91~180天", "61~90天", "31~60天", "0~30天"
    };

    private final JdbcTemplate jdbc;

    public AltGroupLargeService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 页面列定义（前端 Univer 表头）。 */
    public static final String[][] COLUMNS = {
            {"altGroupLarge", "大替代组"},
            {"bomMaterialNo", "BOM料号"},
            {"altGroup", "替代组"},
            {"altGroupLargePriority", "大替代组优先级"},
            {"modelName", "机种"},
            {"projectCode", "项目代码"},
            {"inventoryQty", "库存"},
            {"qtyOver365", ">365天库存"},
            {"qty181To360", "181~360天"},
            {"demandQty", "需求用量"},
            {"purchaseAdvice", "采购建议"}
    };

    // ------------------------------------------------------------------ 读取

    /** 页面数据：实时算，不读表。 */
    public Map<String, Object> load() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("columns", columns());
        out.put("rows", computeRows());
        out.put("source", "realtime");
        return out;
    }

    private static List<Map<String, Object>> columns() {
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (String[] def : COLUMNS) {
            Map<String, Object> col = new LinkedHashMap<String, Object>();
            col.put("key", def[0]);
            col.put("label", def[1]);
            list.add(col);
        }
        return list;
    }

    // ------------------------------------------------------- 核心：并查集求互替组

    /**
     * 实时计算所有行：大替代组 = 替代组的连通分量；优先级 = 组内按堆龄排序。
     *
     * @return 每行一个 map，键与 {@link #COLUMNS} 一致
     */
    public List<Map<String, Object>> computeRows() {
        List<Map<String, Object>> bomRows = loadBomRows();
        if (bomRows.isEmpty()) {
            return new ArrayList<Map<String, Object>>();
        }
        Map<String, Aging> agingByPn = loadAging();

        // 1) 并查集：替代组成边，求连通分量
        UnionFind uf = new UnionFind();
        for (Map<String, Object> row : bomRows) {
            String pn = str(row.get("BomMaterialNo"));
            if (pn.isEmpty()) {
                continue;
            }
            uf.add(pn);
        }
        Map<String, Set<String>> membersByAltGroup = new LinkedHashMap<String, Set<String>>();
        for (Map<String, Object> row : bomRows) {
            String pn = str(row.get("BomMaterialNo"));
            String alt = str(row.get("AltGroup"));
            if (pn.isEmpty() || alt.isEmpty()) {
                continue;
            }
            if (membersByAltGroup.containsKey(alt)) {
                // 同一替代组内的料号两两相连
                for (String other : membersByAltGroup.get(alt)) {
                    uf.union(pn, other);
                }
            }
            membersByAltGroup.computeIfAbsent(alt, k -> new LinkedHashSet<String>()).add(pn);
        }

        // 2) 连通分量 → 大替代组编号（q1、q2…，按首次出现顺序）
        Map<String, List<String>> groupMembers = new LinkedHashMap<String, List<String>>();
        Map<String, String> pnToGroup = new HashMap<String, String>();
        int qCounter = 1;
        for (Map<String, Object> row : bomRows) {
            String pn = str(row.get("BomMaterialNo"));
            if (pn.isEmpty()) {
                continue;
            }
            String root = uf.find(pn);
            String group = pnToGroup.get(root);
            if (group == null) {
                group = "q" + qCounter++;
                pnToGroup.put(root, group);
            }
            pnToGroup.put(pn, group);
            groupMembers.computeIfAbsent(group, k -> new ArrayList<String>());
            if (!groupMembers.get(group).contains(pn)) {
                groupMembers.get(group).add(pn);
            }
        }

        // 3) 组内按堆龄排序，得出优先级 1、2、3…
        Map<String, Integer> priorityByPn = new HashMap<String, Integer>();
        for (Map.Entry<String, List<String>> e : groupMembers.entrySet()) {
            List<String> members = new ArrayList<String>(e.getValue());
            final Map<String, Aging> ag = agingByPn;
            members.sort((a, b) -> compareAging(ag.get(a), ag.get(b)));
            for (int i = 0; i < members.size(); i++) {
                priorityByPn.put(members.get(i), Integer.valueOf(i + 1));
            }
        }
        return buildRows(bomRows, pnToGroup, priorityByPn, agingByPn);
    }

    /** 按堆龄比较：越老越优先（>365 多的排前面，其次 181~360…）。 */
    private static int compareAging(Aging a, Aging b) {
        for (int level = 0; level < AGING_COLS.length; level++) {
            BigDecimal va = a == null ? BigDecimal.ZERO : a.qtyOf(level);
            BigDecimal vb = b == null ? BigDecimal.ZERO : b.qtyOf(level);
            int cmp = vb.compareTo(va);   // 降序：库存多的排前
            if (cmp != 0) {
                return cmp;
            }
        }
        return 0;
    }

    // ------------------------------------------------------------------ 数据加载

    /** BOM维护行（含替代组）。 */
    private List<Map<String, Object>> loadBomRows() {
        if (!tableExists("BN_BomMaintain")) {
            return new ArrayList<Map<String, Object>>();
        }
        return jdbc.queryForList(
                "SELECT BomMaterialNo, AltGroup, ModelName, ProjectCode, QtyBom "
                        + "FROM dbo.BN_BomMaintain ORDER BY " + com.pva.mrp.MrpBomService.BOM_MAINTAIN_ORDER_BY);
    }

    /** 按料号汇总库存账龄（PVA_RdInventory，取最新版本）。 */
    private Map<String, Aging> loadAging() {
        Map<String, Aging> out = new HashMap<String, Aging>();
        if (!tableExists("PVA_RdInventory")) {
            return out;
        }
        String cols = "MaterialNo, Qty361To540Days, QtyOver541Days, Qty181To360Days, "
                + "Qty91To180Days, Qty61To90Days, Qty31To60Days, Qty0To30Days, StockQty";
        List<Map<String, Object>> rows;
        try {
            // 只取最新版本，避免多月叠加
            rows = jdbc.queryForList("SELECT " + cols + " FROM dbo.PVA_RdInventory "
                    + "WHERE VersionNo = (SELECT MAX(VersionNo) FROM dbo.PVA_RdInventory)");
        } catch (Exception ex) {
            try {
                rows = jdbc.queryForList("SELECT " + cols + " FROM dbo.PVA_RdInventory");
            } catch (Exception ignore) {
                return out;
            }
        }
        for (Map<String, Object> row : rows) {
            String pn = str(row.get("MaterialNo")).toUpperCase(Locale.ROOT);
            if (pn.isEmpty()) {
                continue;
            }
            Aging a = out.computeIfAbsent(pn, k -> new Aging());
            a.add(0, dec(row.get("Qty361To540Days")), dec(row.get("QtyOver541Days")));
            a.add(1, dec(row.get("Qty181To360Days")));
            a.add(2, dec(row.get("Qty91To180Days")));
            a.add(3, dec(row.get("Qty61To90Days")));
            a.add(4, dec(row.get("Qty31To60Days")));
            a.add(5, dec(row.get("Qty0To30Days")));
            a.stockQty = a.stockQty.add(dec(row.get("StockQty")));
        }
        return out;
    }

    /** 组装输出行（一个料号一行）。 */
    private List<Map<String, Object>> buildRows(List<Map<String, Object>> bomRows,
                                                Map<String, String> pnToGroup,
                                                Map<String, Integer> priorityByPn,
                                                Map<String, Aging> agingByPn) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        Set<String> emitted = new LinkedHashSet<String>();
        for (Map<String, Object> row : bomRows) {
            String pn = str(row.get("BomMaterialNo"));
            if (pn.isEmpty() || !emitted.add(pn)) {
                continue;
            }
            String group = pnToGroup.get(pn);
            Integer priority = priorityByPn.get(pn);
            Aging aging = agingByPn.get(pn.toUpperCase(Locale.ROOT));
            Map<String, Object> line = new LinkedHashMap<String, Object>();
            line.put("altGroupLarge", group);
            line.put("bomMaterialNo", pn);
            line.put("altGroup", str(row.get("AltGroup")));
            line.put("altGroupLargePriority", priority);
            line.put("modelName", str(row.get("ModelName")));
            line.put("projectCode", str(row.get("ProjectCode")));
            line.put("inventoryQty", aging == null ? null : aging.stockQty);
            line.put("qtyOver365", aging == null ? null : aging.qtyOf(0));
            line.put("qty181To360", aging == null ? null : aging.qtyOf(1));
            line.put("demandQty", str(row.get("QtyBom")));
            line.put("purchaseAdvice", purchaseAdvice(priority, aging));
            out.add(line);
        }
        return out;
    }

    /** 采购建议：组内优先级 1（老料）且 >365 有库存 → 先消耗不下单。 */
    private static String purchaseAdvice(Integer priority, Aging aging) {
        if (priority != null && priority.intValue() == 1) {
            BigDecimal old = aging == null ? BigDecimal.ZERO : aging.qtyOf(0);
            if (old.compareTo(BigDecimal.ZERO) > 0) {
                return "先消耗旧库存，不下单";
            }
        }
        if (aging == null || aging.stockQty.compareTo(BigDecimal.ZERO) <= 0) {
            return "建议下单";
        }
        return "";
    }

    private static BigDecimal dec(Object o) {
        if (o instanceof BigDecimal) {
            return (BigDecimal) o;
        }
        if (o instanceof Number) {
            return BigDecimal.valueOf(((Number) o).doubleValue());
        }
        String s = str(o).replace(",", "");
        if (s.isEmpty()) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException ex) {
            return BigDecimal.ZERO;
        }
    }

    private boolean tableExists(String table) {
        try {
            Integer n = jdbc.queryForObject(
                    "SELECT COUNT(1) FROM sys.tables WHERE schema_id=SCHEMA_ID(N'dbo') AND name=?",
                    Integer.class, table);
            return n != null && n.intValue() > 0;
        } catch (Exception ex) {
            return false;
        }
    }

    static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    // ------------------------------------------------------------------ 内部类型

    /** 单个料号的库存账龄分档。 */
    static final class Aging {
        /** 下标与 {@link #AGING_COLS} 对应：0=>365 天、1=181~360、2=91~180 … */
        final BigDecimal[] buckets = new BigDecimal[AGING_COLS.length];
        BigDecimal stockQty = BigDecimal.ZERO;

        Aging() {
            for (int i = 0; i < buckets.length; i++) {
                buckets[i] = BigDecimal.ZERO;
            }
        }

        void add(int level, BigDecimal... values) {
            if (level < 0 || level >= buckets.length) {
                return;
            }
            for (BigDecimal v : values) {
                if (v != null) {
                    buckets[level] = buckets[level].add(v);
                }
            }
        }

        BigDecimal qtyOf(int level) {
            return level >= 0 && level < buckets.length ? buckets[level] : BigDecimal.ZERO;
        }
    }

    /** 并查集：求「替代组」连通分量（A↔B、B↔C ⇒ A/B/C 同组）。 */
    static final class UnionFind {
        private final Map<String, String> parent = new HashMap<String, String>();

        void add(String x) {
            parent.putIfAbsent(x, x);
        }

        String find(String x) {
            String p = parent.get(x);
            if (p == null) {
                parent.put(x, x);
                return x;
            }
            if (!p.equals(x)) {
                String root = find(p);
                parent.put(x, root);
                return root;
            }
            return x;
        }

        void union(String a, String b) {
            String ra = find(a);
            String rb = find(b);
            if (!ra.equals(rb)) {
                parent.put(rb, ra);
            }
        }
    }
}
