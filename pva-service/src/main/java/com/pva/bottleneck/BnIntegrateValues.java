package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * 瓶颈汇?机种表固定列：导出时?DB 取值（不写公式）?
 */
public final class BnIntegrateValues {

    private final Map<String, MatRow> matByPn = new HashMap<>();
    private final Map<String, BomRow> bomByKey = new HashMap<>();
    private final Map<String, BigDecimal> stockQty = new HashMap<>();
    /** 料号+工厂：线边=RD 的库存数量合计（不含 RD-成都 等）。 */
    private final Map<String, BigDecimal> factoryStockQty = new HashMap<>();
    /** 料号+工厂：禁用库存数量合计?*/
    private final Map<String, BigDecimal> blockedQty = new HashMap<>();
    private final Map<String, BigDecimal> invByPnKind = new HashMap<>();
    private final Map<String, Integer> altGroupSize = new HashMap<>();
    /** 料号(大写) ?同大替代组全部料号（原始大小写，已排序）?*/
    private final Map<String, List<String>> altGroupMembersByPn = new HashMap<>();
    private final Map<String, String> pnToAltGroup = new HashMap<>();
    /** 需求汇总 Priority 取同料号最小值，用于汇总竖排顺序（与 BOM 优先级互补）。 */
    private final Map<String, Integer> demandMinPriorityByPn = new HashMap<>();

    private BnIntegrateValues() {
    }

    public static BnIntegrateValues load(JdbcTemplate jdbc, String user) {
        return load(jdbc, user, null);
    }

    /** 瓶颈全量导出：与 {@link BnStyledRawPrefetch} 并行，避免整合段重复查 9 张源表。 */
    public static BnIntegrateValues load(JdbcTemplate jdbc, String user, BnStyledRawPrefetch raw) {
        if (raw != null) {
            BnIntegrateValues v = new BnIntegrateValues();
            v.loadMatFromRows(raw.materialRows);
            v.loadBomFromRows(raw.bomRows);
            v.loadStockFromRows(raw.inventoryRows, raw.inventoryBlockRows);
            v.loadAltGroupsFromRows(raw.altGroupRows);
            return v;
        }
        BnIntegrateValues v = new BnIntegrateValues();
        v.loadMat(jdbc, user);
        v.loadBom(jdbc, user);
        v.loadStock(jdbc, user);
        v.loadAltGroups(jdbc, user);
        v.loadDemandMinPriority(jdbc);
        return v;
    }

    public boolean hasAltGroupSiblings(String pn) {
        return altGroupMembers(pn).size() > 1;
    }

    /** 同大替代组全部料号；无组时仅返回自身?*/
    public List<String> altGroupMembers(String pn) {
        if (pn == null || pn.isEmpty()) {
            return List.of();
        }
        List<String> members = altGroupMembersByPn.get(pnKey(pn));
        if (members == null || members.isEmpty()) {
            return List.of(pn.trim());
        }
        return members;
    }

    /**
     * 瓶颈汇总竖排顺序：BOM 主料（Priority=1 / {@link #bomMainMaterialNo}）在最上，再按 BOM 优先级、料号。
     */
    public List<String> altGroupMembersForSummary(String pn) {
        List<String> members = new ArrayList<>(altGroupMembers(pn));
        if (members.size() <= 1) {
            return members;
        }
        members.sort((a, b) -> {
            int pa = summarySortPriority(a);
            int pb = summarySortPriority(b);
            if (pa != pb) {
                return Integer.compare(pa, pb);
            }
            boolean aBuy = hasMatBuy(a);
            boolean bBuy = hasMatBuy(b);
            if (aBuy != bBuy) {
                return aBuy ? -1 : 1;
            }
            return a.compareToIgnoreCase(b);
        });
        return members;
    }

    private boolean hasMatBuy(String pn) {
        String buy = matBuy(pn);
        return buy != null && !buy.isEmpty();
    }

    private int summarySortPriority(String pn) {
        int bom = minBomPriority(pn);
        int demand = demandMinPriorityByPn.getOrDefault(pnKey(pn), Integer.MAX_VALUE);
        return Math.min(bom, demand);
    }

    private void loadDemandMinPriority(JdbcTemplate jdbc) {
        try {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT BomMaterialNo, Priority FROM dbo.BN_DemandSummary WHERE BomMaterialNo IS NOT NULL");
            for (Map<String, Object> row : rows) {
                String pn = str(row.get("BomMaterialNo"));
                if (pn.isEmpty()) {
                    continue;
                }
                int p = parsePriority(row.get("Priority"));
                demandMinPriorityByPn.merge(pnKey(pn), p, Math::min);
            }
        } catch (RuntimeException ignored) {
            // 未上传需求汇总时忽略
        }
    }

    private int minBomPriority(String pn) {
        int best = Integer.MAX_VALUE;
        String key = pnKey(pn);
        for (BomRow row : bomByKey.values()) {
            if (key.equals(pnKey(row.pn))) {
                best = Math.min(best, row.priority);
            }
        }
        return best;
    }

    /** BOM 料号列：同大替代组料号换行竖排?*/
    public String stackedAltGroupPn(String pn) {
        List<String> members = altGroupMembers(pn);
        if (members.isEmpty()) {
            return "";
        }
        if (members.size() == 1) {
            return members.get(0);
        }
        return String.join("\n", members);
    }

    /**
     * 到料计划用料号：?BOM 组号?{@code Priority=1} 为主料；否则退回组内首料?
     * 范围默认同 {@link #altGroupMembers}（大替代组表）。
     */
    public String bomMainMaterialNo(String model, String planProc, String pn) {
        return bomMainMaterialNoInBomScope(model, planProc, pn, altGroupMembers(pn));
    }

    /**
     * 分机种 Sheet L/T、风险：主料只在当前 BOM 替代并集内解析，避免大替代组里未上 BOM/主数据的料号。
     */
    public String bomMainMaterialNoInBomScope(String model, String planProc, String pn, List<String> bomScope) {
        List<String> scope = effectiveBomScope(bomScope, pn);
        String groupNo = resolveBomGroupNo(model, planProc, pn);
        if (groupNo.isEmpty()) {
            return fallbackMainPnInScope(scope, pn);
        }
        String mainPn = findMainPnByGroupNo(model, planProc, groupNo, scope);
        return mainPn.isEmpty() ? fallbackMainPnInScope(scope, pn) : mainPn;
    }

    private static List<String> effectiveBomScope(List<String> bomScope, String pn) {
        if (bomScope != null && !bomScope.isEmpty()) {
            return bomScope;
        }
        String self = pn == null ? "" : pn.trim();
        return self.isEmpty() ? List.of() : List.of(self);
    }

    private String fallbackMainPnInScope(List<String> scope, String pn) {
        if (scope == null || scope.isEmpty()) {
            return pn == null ? "" : pn.trim();
        }
        Map<String, Integer> priorityByPn = new LinkedHashMap<>();
        for (String member : scope) {
            if (member == null || member.isEmpty()) {
                continue;
            }
            int best = minBomPriority(member);
            priorityByPn.put(member, best == Integer.MAX_VALUE ? 999 : best);
        }
        if (priorityByPn.isEmpty()) {
            return scope.get(0);
        }
        return sortMembersByPriority(priorityByPn, pn == null ? "" : pn.trim()).get(0);
    }

    /** 瓶颈汇总：不限机种/制程，在同组?+ 大替代组范围内找 Priority=1?*/
    public String bomMainMaterialNo(String pn) {
        return bomMainMaterialNo("", "", pn);
    }

    private String fallbackMainPn(String pn) {
        List<String> members = altGroupMembers(pn);
        return members.isEmpty() ? (pn == null ? "" : pn.trim()) : members.get(0);
    }

    private String findMainPnByGroupNo(String model, String planProc, String groupNo, List<String> scope) {
        for (BomRow row : bomByKey.values()) {
            if (!groupNo.equals(row.groupNo) || row.priority != 1) {
                continue;
            }
            if (!scope.contains(row.pn)) {
                continue;
            }
            if (!model.isEmpty() && (row.model == null || !row.model.contains(model))) {
                continue;
            }
            if (!planProc.isEmpty() && !procMatchesPlan(row.proc, planProc)) {
                continue;
            }
            return row.pn;
        }
        for (BomRow row : bomByKey.values()) {
            if (!groupNo.equals(row.groupNo) || row.priority != 1 || !scope.contains(row.pn)) {
                continue;
            }
            return row.pn;
        }
        return "";
    }

    private String resolveBomGroupNo(String model, String planProc, String pn) {
        BomRow row = lookupBomRow(model, planProc, pn);
        return row == null ? "" : row.groupNo;
    }

    private BomRow lookupBomRow(String model, String planProc, String pn) {
        if (!model.isEmpty() && !planProc.isEmpty()) {
            BomRow byProc = bomByKey.get(bomKey(model, planProc, pn));
            if (byProc != null && !byProc.groupNo.isEmpty()) {
                return byProc;
            }
        }
        if (!model.isEmpty()) {
            for (BomRow row : bomByKey.values()) {
                if (pn.equals(row.pn) && row.model != null && row.model.contains(model) && !row.groupNo.isEmpty()) {
                    return row;
                }
            }
        }
        for (BomRow row : bomByKey.values()) {
            if (pn.equals(row.pn) && !row.groupNo.isEmpty()) {
                return row;
            }
        }
        return lookupBomRowAny(model, planProc, pn);
    }

    private BomRow lookupBomRowAny(String model, String planProc, String pn) {
        if (!model.isEmpty() && !planProc.isEmpty()) {
            BomRow byProc = bomByKey.get(bomKey(model, planProc, pn));
            if (byProc != null) {
                return byProc;
            }
        }
        if (!model.isEmpty()) {
            for (BomRow row : bomByKey.values()) {
                if (pn.equals(row.pn) && row.model != null && row.model.contains(model)) {
                    return row;
                }
            }
        }
        for (BomRow row : bomByKey.values()) {
            if (pn.equals(row.pn)) {
                return row;
            }
        }
        return null;
    }

    private static boolean procMatchesPlan(String bomProc, String planProc) {
        if (bomProc == null || planProc == null) {
            return false;
        }
        String resolved = BnOutLayout.resolvePlanProc(bomProc);
        return bomProc.equals(planProc) || resolved.equals(planProc);
    }

    /** 导出去重键：同大替代组只占一?一行骨架?*/
    public String altGroupExportKey(String pn) {
        if (pn == null || pn.isEmpty()) {
            return "";
        }
        String group = pnToAltGroup.get(pnKey(pn));
        if (group == null || group.isEmpty()) {
            return "PN:" + pnKey(pn);
        }
        return "AG:" + group;
    }

    /**
     * 分机种去重键（仅机种 Sheet；汇总仍走 {@link #altGroupExportKey}）。
     * 优先 BOM GroupNo；否则按「同 AlternateGroup + 精确制程端/PCBA 料号连通」成组，
     * 避免同 ALT 短码（如 A1）挂在不同 504-* 下被合成一块。
     */
    public String modelSheetAltKey(String model, String planProc, String pn) {
        String groupNo = resolveBomGroupNo(model == null ? "" : model, planProc == null ? "" : planProc,
                pn == null ? "" : pn.trim());
        if (!groupNo.isEmpty()) {
            return "G:" + pnKey(model) + "\t" + BnOutLayout.resolvePlanProc(planProc) + "\t" + groupNo;
        }
        List<String> members = bomSameAlternateGroupMembers(model, planProc, pn);
        if (members.size() <= 1) {
            return "PN:" + pnKey(pn);
        }
        String alt = bomAlternateGroup(model, planProc, pn);
        return "ALT:" + pnKey(model) + "\t" + BnOutLayout.resolvePlanProc(planProc) + "\t" + alt
                + "\t" + String.join(",", members);
    }

    /**
     * 仅分机种 Sheet：GroupNo 或 AlternateGroup + 精确制程端 + Top PN + Parent PN 成组。
     * 瓶颈汇总仍用 {@link #altGroupMembersForSummary} / 大替代组表，不走本方法。
     */
    public List<String> bomSameAlternateGroupMembers(String model, String planProc, String pn) {
        String self = pn == null ? "" : pn.trim();
        if (self.isEmpty()) {
            return List.of();
        }
        String groupNo = resolveBomGroupNo(model == null ? "" : model, planProc == null ? "" : planProc, self);
        if (!groupNo.isEmpty()) {
            return membersByGroupNo(model, planProc, groupNo, self);
        }
        String alt = bomAlternateGroup(model, planProc, self);
        if (alt.isEmpty()) {
            return List.of(self);
        }
        return membersBySubstituteKey(model, planProc, self, alt);
    }

    /**
     * 同 Sheet 多机种合并：各机种替代组取并集（A: C/D + B: C/E → C/D/E），主料优先。
     */
    public List<String> bomMergedAlternateGroupMembers(List<String> models, String planProc, String pn) {
        String self = pn == null ? "" : pn.trim();
        if (self.isEmpty()) {
            return List.of();
        }
        if (models == null || models.isEmpty()) {
            return List.of(self);
        }
        if (models.size() == 1) {
            return bomSameAlternateGroupMembers(models.get(0), planProc, self);
        }
        LinkedHashSet<String> all = new LinkedHashSet<>();
        all.add(self);
        boolean changed = true;
        while (changed) {
            changed = false;
            List<String> snapshot = new ArrayList<>(all);
            for (String member : snapshot) {
                for (String model : models) {
                    if (model == null || model.isEmpty()) {
                        continue;
                    }
                    for (String m : bomSameAlternateGroupMembers(model, planProc, member)) {
                        if (m != null && !m.isEmpty() && all.add(m.trim())) {
                            changed = true;
                        }
                    }
                }
            }
        }
        Map<String, Integer> priorityByPn = new LinkedHashMap<>();
        for (String member : all) {
            int best = Integer.MAX_VALUE;
            for (String model : models) {
                if (model == null || model.isEmpty()) {
                    continue;
                }
                BomRow row = anchorBomRow(model, planProc, member);
                if (row != null) {
                    best = Math.min(best, row.priority);
                }
            }
            priorityByPn.put(member, best == Integer.MAX_VALUE ? 999 : best);
        }
        return sortMembersByPriority(priorityByPn, self);
    }

    /**
     * 合并 Sheet 料号块去重键：按并集后的替代组成员，不含机种名（跨机种共用料合并）。
     */
    public String sheetMergedAltKey(List<String> models, String planProc, String pn) {
        List<String> members = bomMergedAlternateGroupMembers(models, planProc, pn);
        if (members.size() <= 1) {
            return "PN:" + pnKey(pn);
        }
        return "ALT:" + BnOutLayout.resolvePlanProc(planProc) + "\t" + String.join(",", members);
    }

    private List<String> membersByGroupNo(String model, String planProc, String groupNo, String self) {
        Map<String, Integer> priorityByPn = new LinkedHashMap<>();
        for (BomRow row : bomByKey.values()) {
            if (row.pn == null || row.pn.isEmpty() || !groupNo.equals(row.groupNo)) {
                continue;
            }
            if (!modelMatches(row.model, model) || !bomRowMatchesPlanProc(row.proc, planProc)) {
                continue;
            }
            priorityByPn.merge(row.pn, row.priority, Math::min);
        }
        return sortMembersByPriority(priorityByPn, self);
    }

    /**
     * 无组号时：同机种、同计划制程、同精确制程端、同 AlternateGroup、同 Top PN、同 Parent PN 为替代组；
     * Priority=1 为主料（见 {@link #sortMembersByPriority}）。
     */
    private List<String> membersBySubstituteKey(String model, String planProc, String self, String alt) {
        BomRow anchor = anchorBomRow(model, planProc, self);
        if (anchor == null) {
            return List.of(self);
        }
        String exactProc = anchor.proc == null ? "" : anchor.proc.trim();
        String top = anchor.topPn == null ? "" : anchor.topPn.trim();
        String parent = anchor.parentPn == null ? "" : anchor.parentPn.trim();
        Map<String, Integer> priorityByPn = new LinkedHashMap<>();
        for (BomRow row : bomByKey.values()) {
            if (row.pn == null || row.pn.isEmpty() || !alt.equals(row.alternateGroup)) {
                continue;
            }
            if (!modelMatches(row.model, model) || !bomRowMatchesPlanProc(row.proc, planProc)) {
                continue;
            }
            String rowProc = row.proc == null ? "" : row.proc.trim();
            if (!samePlanProcess(exactProc, rowProc)) {
                continue;
            }
            String rowTop = row.topPn == null ? "" : row.topPn.trim();
            String rowParent = row.parentPn == null ? "" : row.parentPn.trim();
            if (!top.equals(rowTop) || !parent.equals(rowParent)) {
                continue;
            }
            priorityByPn.merge(row.pn, row.priority, Math::min);
        }
        if (!priorityByPn.containsKey(self)) {
            return List.of(self);
        }
        return sortMembersByPriority(priorityByPn, self);
    }

    /**
     * 同制程判定（替代料成组用）。
     * <ul>
     *   <li>两边都写 {@code PCBA} → 同制程</li>
     *   <li>两边写同一个 {@code 504-XXXX}（料号完全相同）→ 同制程</li>
     *   <li>其余一律要求完全相同，不做任何跨值放宽</li>
     * </ul>
     * 这样「全写 PCBA」和「全写同一个 504-XXXX」都能成组，
     * 又不会把 {@code 504-2881} 与 {@code 504-2900} 或 {@code PCBA} 混到一起。
     */
    private static boolean samePlanProcess(String a, String b) {
        String pa = a == null ? "" : a.trim();
        String pb = b == null ? "" : b.trim();
        return pa.equalsIgnoreCase(pb);
    }

    private BomRow anchorBomRow(String model, String planProc, String pn) {
        BomRow best = null;
        for (BomRow row : bomByKey.values()) {
            if (!pn.equals(row.pn)) {
                continue;
            }
            if (!modelMatches(row.model, model) || !bomRowMatchesPlanProc(row.proc, planProc)) {
                continue;
            }
            if (best == null || row.priority < best.priority) {
                best = row;
            }
        }
        if (best != null) {
            return best;
        }
        return lookupBomRowAny(model, planProc, pn);
    }

    private static List<String> sortMembersByPriority(Map<String, Integer> priorityByPn, String self) {
        if (priorityByPn.isEmpty()) {
            return List.of(self);
        }
        List<String> members = new ArrayList<>(priorityByPn.keySet());
        members.sort((a, b) -> {
            int byPri = Integer.compare(priorityByPn.get(a), priorityByPn.get(b));
            if (byPri != 0) {
                return byPri;
            }
            return a.compareTo(b);
        });
        return members;
    }

    private String bomAlternateGroup(String model, String planProc, String pn) {
        if (pn == null || pn.isEmpty()) {
            return "";
        }
        String found = "";
        for (BomRow row : bomByKey.values()) {
            if (!pn.equals(row.pn) || row.alternateGroup == null || row.alternateGroup.isEmpty()) {
                continue;
            }
            if (model != null && !model.isEmpty() && !modelMatches(row.model, model)) {
                continue;
            }
            if (planProc != null && !planProc.isEmpty() && !bomRowMatchesPlanProc(row.proc, planProc)) {
                continue;
            }
            return row.alternateGroup;
        }
        return found;
    }

    public BigDecimal bomQty(String model, String planProc, String pn) {
        if (model == null || planProc == null || pn == null || pn.isEmpty()) {
            return BigDecimal.ZERO;
        }
        BigDecimal sum = BigDecimal.ZERO;
        boolean any = false;
        for (BomRow row : bomByKey.values()) {
            if (!pn.equals(row.pn) || !modelMatches(row.model, model)) {
                continue;
            }
            if (!bomRowMatchesPlanProc(row.proc, planProc)) {
                continue;
            }
            sum = sum.add(nz(row.qty));
            any = true;
        }
        if (any) {
            return sum;
        }
        BomRow fallback = bomRow(model, planProc, pn);
        return fallback == null || fallback.qty == null ? BigDecimal.ZERO : fallback.qty;
    }

    private static boolean modelMatches(String bomModel, String exportModel) {
        if (bomModel == null || exportModel == null) {
            return false;
        }
        String b = bomModel.trim();
        String e = exportModel.trim();
        if (b.isEmpty() || e.isEmpty()) {
            return false;
        }
        return b.equals(e) || b.contains(e) || e.contains(b);
    }

    /**
     * BOM 制程端是否属于计划的制程。
     * <p>PCBA 段：只有同样是 PCBA 类的才算命中（{@code PCBA} 与 {@code 504-xxx} 都是 PCBA 类，
     * 但具体分组仍由 {@link #membersBySubstituteKey} 里的 PROC 精确比较决定，
     * 不会把 {@code 504-2881} 和 {@code 504-2900} 合成一组）。</p>
     */
    private static boolean bomRowMatchesPlanProc(String bomProc, String planProc) {
        if (planProc == null || planProc.isEmpty()) {
            return true;
        }
        if (BnOutLayout.isPcbaProcess(planProc)) {
            return BnOutLayout.isPcbaProcess(bomProc);
        }
        return procMatchesPlan(bomProc, planProc);
    }

    /** BOM 清单 Suppier 列（按机种+制程+料号）。 */
    public String bomSupplier(String model, String planProc, String pn) {
        BomRow row = bomRow(model, planProc, pn);
        if (row != null && row.supplier != null && !row.supplier.isEmpty()) {
            return row.supplier;
        }
        return bomSupplierForPn(pn);
    }

    public String bomDescription(String model, String planProc, String pn) {
        BomRow row = bomRow(model, planProc, pn);
        return row == null ? "" : row.description;
    }

    public String bomPartType(String model, String planProc, String pn) {
        BomRow row = bomRow(model, planProc, pn);
        return row == null ? "" : row.partType;
    }

    public String bomVersionRev(String model, String planProc, String pn) {
        BomRow row = bomRow(model, planProc, pn);
        return row == null ? "" : row.versionRev;
    }

    /** 瓶颈汇总：料号对应 BOM 清单 Suppier（任一条非空即取）?*/
    public String bomSupplierForPn(String pn) {
        if (pn == null || pn.isEmpty()) {
            return "";
        }
        for (BomRow r : bomByKey.values()) {
            if (pn.equals(r.pn) && r.supplier != null && !r.supplier.isEmpty()) {
                return r.supplier;
            }
        }
        return "";
    }

    public String matBuy(String pn) {
        MatRow m = matByPn.get(pnKey(pn));
        return m == null ? "" : m.buy;
    }

    public String matManufacturer(String pn) {
        MatRow m = matByPn.get(pnKey(pn));
        return m == null ? "" : m.manufacturer;
    }

    public Integer matLtDays(String pn) {
        MatRow m = matByPn.get(pnKey(pn));
        if (m == null) {
            return null;
        }
        int d = m.deliveryDays == null ? 0 : m.deliveryDays;
        int r = m.receiptDays == null ? 0 : m.receiptDays;
        int sum = d + r;
        return sum == 0 ? null : sum;
    }

    public String scrapDisplay(String pn) {
        MatRow m = matByPn.get(pnKey(pn));
        if (m == null || m.scrap == null || m.scrap.isEmpty()) {
            return "";
        }
        return formatScrap(m.scrap);
    }

    /** 超领：BOM 报废率；写入数值格?.05），?非法返回 null（公式按 0）?*/
    public BigDecimal bomScrapNumeric(String model, String planProc, String pn) {
        BomRow row = bomRow(model, planProc, pn);
        if (row == null || row.scrap == null || row.scrap.isEmpty()) {
            return null;
        }
        return parseScrapNumeric(row.scrap);
    }

    /** 物料主数据装配报废率 ?数值因子（0.05）?*/
    public BigDecimal matScrapNumeric(String pn) {
        MatRow m = matByPn.get(pnKey(pn));
        if (m == null || m.scrap == null || m.scrap.isEmpty()) {
            return null;
        }
        return parseScrapNumeric(m.scrap);
    }

    /** BOM 报废??物料主数据，?Java ?(1+超领) 计算?*/
    public BigDecimal resolveScrapNumeric(String model, String planProc, String pn) {
        BigDecimal scrap = bomScrapNumeric(model, planProc, pn);
        if (scrap != null) {
            return scrap;
        }
        return matScrapNumeric(pn);
    }

    /** 瓶颈汇总 I 列「量产+RD库存」：库存表同料号各行 {@link #ingestInventoryRow} 累加。 */
    public BigDecimal summaryStockQty(String pn) {
        return nz(invByPnKind.get(invKey(pn, "STK")));
    }

    /** 大替代组：组内各料号 I 列相加（块首合并格 / 订单缺口供应）。 */
    public BigDecimal summaryStockQtyCombined(String pn) {
        return sumAltMembers(pn, this::summaryStockQty);
    }

    /** 瓶颈汇总 J 列「量产+RD审核中 PRPO」。 */
    public BigDecimal summaryPrPo(String pn) {
        return nz(invByPnKind.get(invKey(pn, "PR_PO")));
    }

    public BigDecimal summaryPrPoCombined(String pn) {
        return sumAltMembers(pn, this::summaryPrPo);
    }

    /** 瓶颈汇总 K 列「量产+RD执行中 PO」。 */
    public BigDecimal summaryPoExec(String pn) {
        return nz(invByPnKind.get(invKey(pn, "PO_EXEC")));
    }

    public BigDecimal summaryPoExecCombined(String pn) {
        return sumAltMembers(pn, this::summaryPoExec);
    }

    private BigDecimal sumAltMembers(String pn, java.util.function.Function<String, BigDecimal> perPn) {
        if (!hasAltGroupSiblings(pn)) {
            return perPn.apply(pn);
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (String member : altGroupMembers(pn)) {
            sum = sum.add(nz(perPn.apply(member)));
        }
        return sum;
    }

    public BigDecimal parentStockQty(String parentPn) {
        if (parentPn == null || parentPn.isEmpty()) {
            return null;
        }
        return nz(invByPnKind.get(invKey(parentPn, "STK")));
    }

    /** 分机种替代料各行：仅该料号 RD 线边库存，不合并大替代组。 */
    public BigDecimal stockRdStkLine(String pn, String factory) {
        return stockRdStkSingle(pn, factory);
    }

    /** MFG 线边数量，不再判 DO（调用方已按块内机种判过）。 */
    public BigDecimal stockMfgQty(String pn, String factory) {
        return stockMfgStkSingle(pn, BnOutLayout.normalizePlant(factory));
    }

    public BigDecimal stockMfgStkLine(String model, String planProc, String pn, String factory) {
        if (!isDoForStock(model, planProc, pn)) {
            return BigDecimal.ZERO;
        }
        return stockMfgStkSingle(pn, factory);
    }

    public BigDecimal stockRdOprLine(String model, String pn) {
        return stockRdOprAllSingle(model, pn);
    }

    public BigDecimal stockRdOprLine(String model, String pn, String planFactory) {
        return stockRdOprAllSingle(model, pn, planFactory);
    }

    public BigDecimal stockOpoLine(String model, String pn, String planFactory) {
        return stockOpoAllSingle(model, pn, planFactory);
    }

    public BigDecimal stockOpoLine(String model, String pn) {
        return stockOpoAllSingle(model, pn);
    }

    /** 分机种 RD未清-总：OPO 汇总，线边 RD，三厂合计（单行料号）。 */
    public BigDecimal stockOpoInventory(String pn) {
        if (pn == null || pn.isEmpty()) {
            return BigDecimal.ZERO;
        }
        return stockOpoAllSingle("", pn);
    }

    public BigDecimal stockOpoInventoryAltGroup(String pn) {
        return stockOpoAll("", pn);
    }

    /** RD库存列：对应工厂 RD 线边 − 禁用；大替代组合计组内各料。MFG 见 {@link #stockMfgStkPlants}。 */
    public BigDecimal stockRdStk(String model, String pn, String factory) {
        if (!hasAltGroupSiblings(pn)) {
            return stockRdStkSingle(pn, factory);
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (String member : altGroupMembers(pn)) {
            sum = sum.add(stockRdStkSingle(member, factory));
        }
        return sum;
    }

    /** 单个料号的 RD 列，不把大替代组其它料再加一遍。 */
    public BigDecimal stockRdStkPlantsLine(String pn, String planFactory, List<String> columnPlants) {
        BigDecimal sum = BigDecimal.ZERO;
        for (String fac : BnOutLayout.filterPlantsForPlan(planFactory, columnPlants)) {
            sum = sum.add(stockRdStkSingle(pn, fac));
        }
        return sum;
    }

    /** 分机种 RD 多厂列：按生产工厂过滤后求和。 */
    public BigDecimal stockRdStkPlants(String pn, String planFactory, List<String> columnPlants) {
        BigDecimal sum = BigDecimal.ZERO;
        for (String fac : BnOutLayout.filterPlantsForPlan(planFactory, columnPlants)) {
            if (!hasAltGroupSiblings(pn)) {
                sum = sum.add(stockRdStkSingle(pn, fac));
            } else {
                for (String member : altGroupMembers(pn)) {
                    sum = sum.add(stockRdStkSingle(member, fac));
                }
            }
        }
        return sum;
    }

    /**
     * 分机种 MFG 多厂列：展示用，始终 MFG 线边 − 同厂禁用（与 DO 无关）。
     */
    public BigDecimal stockMfgStkPlants(String model, String planProc, String pn, String planFactory,
                                       List<String> columnPlants) {
        return stockMfgStkPlants(model, planProc, pn, planFactory, columnPlants, null);
    }

    public BigDecimal stockMfgStkPlants(String model, String planProc, String pn, String planFactory,
                                       List<String> columnPlants, java.util.Collection<String> blockModels) {
        BigDecimal sum = BigDecimal.ZERO;
        for (String fac : columnPlants == null ? List.<String>of() : columnPlants) {
            String n = BnOutLayout.normalizePlant(fac);
            if (n.isEmpty()) {
                continue;
            }
            sum = sum.add(stockMfgStkPlantsSinglePn(pn, n));
        }
        return sum;
    }

    /** 缺口/汇总：MFG 仅生产工厂允许厂区（与 Excel {@code mfgStockForGap} 一致）。 */
    public BigDecimal stockMfgStkForGap(String model, String planProc, String pn, String planFactory,
                                      java.util.Collection<String> blockModels) {
        boolean doOk = blockModels != null && !blockModels.isEmpty()
                ? isDoForStockBlock(blockModels, planProc, pn)
                : isDoForStock(model, planProc, pn);
        if (!doOk) {
            return BigDecimal.ZERO;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (String fac : BnOutLayout.allowedStockPlants(planFactory)) {
            sum = sum.add(stockMfgStkPlantsSinglePn(pn, fac));
        }
        return sum;
    }

    private BigDecimal stockMfgStkPlantsSinglePn(String pn, String factory) {
        if (!hasAltGroupSiblings(pn)) {
            return stockMfgStkSingle(pn, factory);
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (String member : altGroupMembers(pn)) {
            sum = sum.add(stockMfgStkSingle(member, factory));
        }
        return sum;
    }

    /** 可用 RD 库存 = RD 线边 − 禁用（MFG 已拆到独立列）。 */
    private BigDecimal stockRdStkSingle(String pn, String factory) {
        BigDecimal gross = nz(factoryStockQty.get(factoryStockKey(pn, factory)));
        BigDecimal blocked = nz(blockedQty.get(blockedKey(pn, factory)));
        return gross.subtract(blocked);
    }

    private BigDecimal stockMfgStkSingle(String pn, String factory) {
        // 禁用扣减在 Excel 按 MFG 线边过滤；库表未存线边时此处只取 MFG 数量，避免与 RD 列重复扣。
        return nz(stockQty.get(stockKey(pn, factory, "MFG", "STK")));
    }

    public BigDecimal stockPrPoAll(String model, String pn) {
        if (!hasAltGroupSiblings(pn)) {
            return stockPrPoAllSingle(model, pn);
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (String member : altGroupMembers(pn)) {
            sum = sum.add(stockPrPoAllSingle(model, member));
        }
        return sum;
    }

    public BigDecimal stockRdOprAll(String model, String pn) {
        return stockRdOprAll(model, pn, null);
    }

    private BigDecimal stockPrPoAllSingle(String model, String pn) {
        return stockKindAcrossAllowedPlants(model, "", pn, null, "PR_PO");
    }

    /** RD未清-总：OPO 汇总，线边 RD（DO 时含 MFG）；无生产工厂时按宽厂区。 */
    private BigDecimal stockOpoAllSingle(String model, String pn) {
        return stockOpoAllSingle(model, pn, null);
    }

    private BigDecimal stockOpoAllSingle(String model, String pn, String planFactory) {
        return stockKindAcrossAllowedPlants(model, "", pn, planFactory, "OPO");
    }

    public BigDecimal stockOpoAll(String model, String pn) {
        return stockOpoAll(model, pn, null);
    }

    public BigDecimal stockOpoAll(String model, String pn, String planFactory) {
        if (!hasAltGroupSiblings(pn)) {
            return stockOpoAllSingle(model, pn, planFactory);
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (String member : altGroupMembers(pn)) {
            sum = sum.add(stockOpoAllSingle(model, member, planFactory));
        }
        return sum;
    }

    public BigDecimal stockOpoInventory(String pn, String planFactory) {
        if (pn == null || pn.isEmpty()) {
            return BigDecimal.ZERO;
        }
        return stockOpoAllSingle("", pn, planFactory);
    }

    private BigDecimal stockRdOprAllSingle(String model, String pn) {
        return stockRdOprAllSingle(model, pn, null);
    }

    private BigDecimal stockRdOprAllSingle(String model, String pn, String planFactory) {
        return stockKindAcrossAllowedPlants(model, "", pn, planFactory, "RD_OPR");
    }

    public BigDecimal stockRdOprAll(String model, String pn, String planFactory) {
        if (!hasAltGroupSiblings(pn)) {
            return stockRdOprAllSingle(model, pn, planFactory);
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (String member : altGroupMembers(pn)) {
            sum = sum.add(stockRdOprAllSingle(model, member, planFactory));
        }
        return sum;
    }

    private BigDecimal stockKindAcrossAllowedPlants(String model, String planProc, String pn,
                                                   String planFactory, String kind) {
        BigDecimal sum = BigDecimal.ZERO;
        for (String fac : BnOutLayout.allowedStockPlants(planFactory)) {
            sum = sum.add(stockRdMfgKind(model, planProc, pn, fac, kind));
        }
        return sum;
    }

    /** 线边精确为 RD；是否 DO=是 时再加同厂 MFG 同指标。 */
    private BigDecimal stockRdMfgKind(String model, String planProc, String pn, String factory, String kind) {
        BigDecimal rd = nz(stockQty.get(stockKey(pn, factory, "RD", kind)));
        if (!isDoForStock(model, planProc, pn)) {
            return rd;
        }
        return rd.add(nz(stockQty.get(stockKey(pn, factory, "MFG", kind))));
    }

    /** 分机种 Sheet：只认该机种 BOM 行上的 DO；不因其它机种/Parent 上同料号为 DO 而计入。 */
    private boolean isDoForStock(String model, String planProc, String pn) {
        if (model == null || model.isEmpty()) {
            return bomIsDoForPn(pn);
        }
        String want = model.trim();
        for (BomRow row : bomRowsForModelPn(model, planProc, pn)) {
            if (row.model != null && want.equals(row.model.trim()) && isDoYes(row.isDo)) {
                return true;
            }
        }
        return false;
    }

    private boolean bomIsDoForPn(String pn) {
        for (BomRow row : bomByKey.values()) {
            if (pn.equals(row.pn) && isDoYes(row.isDo)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 合并到同一 Sheet 的块：块内「项目」机种任一行 BOM 上该料号 DO=是 即计入 MFG；
     * 未合并（块内仅本 Sheet 机种）时与 {@link #isDoForStock} 等价，不看其它 Sheet 机种。
     */
    boolean isDoForStockBlock(java.util.Collection<String> models, String planProc, String pn) {
        if (models == null || models.isEmpty()) {
            return bomIsDoForPn(pn);
        }
        for (String model : models) {
            if (model == null || model.isEmpty()) {
                continue;
            }
            if (isDoForStock(model, planProc, pn)) {
                return true;
            }
        }
        return false;
    }

    /** 与分机种用量一致：同机种+料号（非 PCBA 不按制程精确过滤）。 */
    private java.util.List<BomRow> bomRowsForModelPn(String model, String planProc, String pn) {
        java.util.List<BomRow> hits = new java.util.ArrayList<>();
        if (BnOutLayout.isPcbaProcess(planProc)) {
            for (BomRow row : bomByKey.values()) {
                if (pn.equals(row.pn) && row.model != null && row.model.contains(model)
                        && row.proc != null && row.proc.startsWith(BnOutLayout.PCBA_PREFIX)) {
                    hits.add(row);
                }
            }
            return hits;
        }
        BomRow exact = bomByKey.get(bomKey(model, planProc, pn));
        if (exact != null) {
            hits.add(exact);
            return hits;
        }
        exact = bomByKey.get(bomKey(model, "", pn));
        if (exact != null) {
            hits.add(exact);
            return hits;
        }
        for (BomRow row : bomByKey.values()) {
            if (pn.equals(row.pn) && modelNameMatches(model, row.model)) {
                hits.add(row);
            }
        }
        return hits;
    }

    private static boolean modelNameMatches(String sheetModel, String bomModel) {
        if (sheetModel == null || bomModel == null || sheetModel.isEmpty() || bomModel.isEmpty()) {
            return false;
        }
        return bomModel.contains(sheetModel) || sheetModel.contains(bomModel);
    }

    private static boolean isDoYes(String raw) {
        if (raw == null) {
            return false;
        }
        String s = raw.trim();
        return "是".equals(s);
    }

    private static boolean isMfgLineSide(String lineSide) {
        return "MFG".equalsIgnoreCase(lineSide == null ? "" : lineSide.trim());
    }

    private void loadMat(JdbcTemplate jdbc, String user) {
        loadMatFromRows(BnUserDataScope.queryForList(jdbc,
                "SELECT MaterialNo, PurchaseGroupDesc, Manufacturer, DeliveryDays, ReceiptProcessDays, "
                        + "AssemblyScrapRate FROM dbo.BN_MaterialMaster WHERE UploadUser=?", user));
    }

    private void loadMatFromRows(List<Map<String, Object>> rows) {
        if (rows == null) {
            return;
        }
        for (Map<String, Object> row : rows) {
            String pn = str(row.get("MaterialNo"));
            if (pn.isEmpty()) {
                continue;
            }
            MatRow m = new MatRow();
            m.buy = str(row.get("PurchaseGroupDesc"));
            m.manufacturer = str(row.get("Manufacturer"));
            m.deliveryDays = intObj(row.get("DeliveryDays"));
            m.receiptDays = intObj(row.get("ReceiptProcessDays"));
            m.scrap = str(row.get("AssemblyScrapRate"));
            matByPn.put(pnKey(pn), m);
        }
    }

    private void loadBom(JdbcTemplate jdbc, String user) {
        loadBomFromRows(BnUserDataScope.queryForList(jdbc,
                "SELECT ModelName, ProcessOrPcba, MaterialNo, SUM(Qty) AS Qty, MAX(Supplier) AS Supplier, "
                        + "MAX(IsDo) AS IsDo, MAX(ScrapRate) AS ScrapRate, MAX(Priority) AS Priority, "
                        + "MAX(GroupNo) AS GroupNo, MAX(AlternateGroup) AS AlternateGroup, "
                        + "MAX(TopPn) AS TopPn, MAX(ParentPn) AS ParentPn, "
                        + "MAX(Description) AS Description, MAX(PartType) AS PartType, "
                        + "MAX(MaterialRev) AS MaterialRev FROM dbo.BN_BomList WHERE UploadUser=? "
                        + "GROUP BY ModelName, ProcessOrPcba, MaterialNo", user));
    }

    static BnIntegrateValues forTest() {
        return new BnIntegrateValues();
    }

    void loadBomFromRowsForTest(List<Map<String, Object>> rows) {
        loadBomFromRows(rows);
    }

    private void loadBomFromRows(List<Map<String, Object>> rows) {        if (rows == null) {
            return;
        }
        for (Map<String, Object> row : rows) {
            String model = str(row.get("ModelName"));
            String proc = str(row.get("ProcessOrPcba"));
            String pn = str(row.get("MaterialNo"));
            if (pn.isEmpty()) {
                continue;
            }
            String key = bomKey(model, proc, pn);
            BomRow existing = bomByKey.get(key);
            BigDecimal qty = dec(row.get("Qty"));
            if (existing != null) {
                // 同机种+制程+料号多 Parent/多行：用量累加（预取未 GROUP BY 时勿覆盖成最后一行）
                existing.qty = nz(existing.qty).add(nz(qty));
                continue;
            }
            BomRow b = new BomRow();
            b.model = model;
            b.proc = proc;
            b.pn = pn;
            b.qty = qty;
            b.supplier = str(row.get("Supplier"));
            b.isDo = str(row.get("IsDo"));
            b.scrap = str(row.get("ScrapRate"));
            b.priority = parsePriority(row.get("Priority"));
            b.groupNo = str(row.get("GroupNo"));
            b.alternateGroup = str(row.get("AlternateGroup"));
            b.topPn = str(row.get("TopPn"));
            b.parentPn = str(row.get("ParentPn"));
            b.description = str(row.get("Description"));
            b.partType = str(row.get("PartType"));
            b.versionRev = str(row.get("MaterialRev"));
            bomByKey.put(key, b);
        }
    }

    private void loadAltGroups(JdbcTemplate jdbc, String user) {
        loadAltGroupsFromRows(BnUserDataScope.queryForList(jdbc,
                "SELECT BomMaterialNo, AltGroup FROM dbo.BN_AltGroup WHERE UploadUser=? AND AltGroup IS NOT NULL",
                user));
    }

    private void loadAltGroupsFromRows(List<Map<String, Object>> rows) {
        if (rows == null) {
            return;
        }
        Map<String, List<String>> groupToPns = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String pn = str(row.get("BomMaterialNo"));
            String g = str(row.get("AltGroup"));
            if (pn.isEmpty() || g.isEmpty()) {
                continue;
            }
            groupToPns.computeIfAbsent(g, k -> new ArrayList<>()).add(pn);
            pnToAltGroup.put(pnKey(pn), g);
        }
        for (Map.Entry<String, List<String>> e : groupToPns.entrySet()) {
            List<String> members = e.getValue();
            Collections.sort(members);
            int size = members.size();
            for (String pn : members) {
                String key = pnKey(pn);
                altGroupMembersByPn.put(key, members);
                altGroupSize.put(key, size);
            }
        }
    }

    private static String pnKey(String pn) {
        if (pn == null) {
            return "";
        }
        String s = pn.trim().toUpperCase(Locale.ROOT);
        s = s.replace('－', '-');
        return s.replace(" ", "");
    }

    private void loadStock(JdbcTemplate jdbc, String user) {
        loadStockFromRows(
                BnUserDataScope.queryForList(jdbc,
                        "SELECT MaterialNo, Plant, LineSide, StockQty, PrPoInReview, RdOpr, PoInExecution, OpoTotal "
                                + "FROM dbo.BN_Inventory WHERE UploadUser=?", user),
                BnUserDataScope.queryForList(jdbc,
                        "SELECT MaterialNo, Plant, Qty, IsBlocked FROM dbo.BN_InventoryBlock WHERE UploadUser=?",
                        user));
    }

    private void loadStockFromRows(List<Map<String, Object>> inventoryRows,
                                   List<Map<String, Object>> blockRows) {
        if (inventoryRows != null) {
            for (Map<String, Object> row : inventoryRows) {
                ingestInventoryRow(row);
            }
        }
        if (blockRows != null) {
            for (Map<String, Object> row : blockRows) {
                ingestBlockedRow(row);
            }
        }
    }

    private void ingestInventoryRow(Map<String, Object> row) {
        String pn = str(row.get("MaterialNo"));
        String plant = str(row.get("Plant"));
        String ls = str(row.get("LineSide"));
        if (pn.isEmpty()) {
            return;
        }
        BigDecimal stk = dec(row.get("StockQty"));
        addStock(stockKey(pn, plant, ls, "STK"), stk);
        addStock(stockKey(pn, plant, ls, "PR_PO"), dec(row.get("PrPoInReview")));
        addStock(stockKey(pn, plant, ls, "RD_OPR"), dec(row.get("RdOpr")));
        addStock(stockKey(pn, plant, ls, "OPO"), dec(row.get("OpoTotal")));
        // 需求汇总/瓶颈汇总 I 列：全行合计；MFG 线边仅当 BOM 是否 DO=是 时计入
        if (stk != null && (!isMfgLineSide(ls) || bomIsDoForPn(pn))) {
            addInv(invKey(pn, "STK"), stk);
        }
        addInv(invKey(pn, "PR_PO"), dec(row.get("PrPoInReview")));
        addInv(invKey(pn, "PO_EXEC"), dec(row.get("PoInExecution")));
        if (stk != null && !plant.isEmpty() && isExactRdLineSide(ls)) {
            factoryStockQty.merge(factoryStockKey(pn, plant), stk, BigDecimal::add);
        }
    }

    private void ingestBlockedRow(Map<String, Object> row) {
        if (!countsAsBlockedInventory(row.get("IsBlocked"))) {
            return;
        }
        String pn = str(row.get("MaterialNo"));
        String plant = str(row.get("Plant"));
        if (pn.isEmpty() || plant.isEmpty()) {
            return;
        }
        BigDecimal qty = dec(row.get("Qty"));
        if (qty == null) {
            return;
        }
        blockedQty.merge(blockedKey(pn, plant), qty, BigDecimal::add);
    }

    private void addStock(String key, BigDecimal val) {
        if (val == null) {
            return;
        }
        stockQty.merge(key, val, BigDecimal::add);
    }

    private void addInv(String key, BigDecimal val) {
        if (val == null) {
            return;
        }
        invByPnKind.merge(key, val, BigDecimal::add);
    }

    private BomRow bomRow(String model, String planProc, String pn) {
        if (BnOutLayout.isPcbaProcess(planProc)) {
            for (BomRow row : bomByKey.values()) {
                if (pn.equals(row.pn) && row.model != null && row.model.contains(model)
                        && row.proc != null && row.proc.startsWith(BnOutLayout.PCBA_PREFIX)) {
                    return row;
                }
            }
        }
        BomRow row = bomByKey.get(bomKey(model, planProc, pn));
        if (row != null) {
            return row;
        }
        return bomByKey.get(bomKey(model, "", pn));
    }

    private static String formatScrap(String raw) {
        BigDecimal n = parseScrapNumeric(raw);
        if (n == null || n.compareTo(BigDecimal.ZERO) == 0) {
            return "";
        }
        return n.multiply(BigDecimal.valueOf(100)).stripTrailingZeros().toPlainString() + "%";
    }

    private static BigDecimal parseScrapNumeric(String raw) {
        String s = raw.trim();
        if (s.isEmpty()) {
            return null;
        }
        if (s.endsWith("%")) {
            s = s.substring(0, s.length() - 1).trim();
        }
        try {
            BigDecimal n = new BigDecimal(s);
            if (n.compareTo(BigDecimal.ZERO) == 0) {
                return null;
            }
            if (n.compareTo(BigDecimal.ONE) > 0) {
                return n.divide(BigDecimal.valueOf(100));
            }
            return n;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String invKey(String pn, String kind) {
        return pnKey(pn) + "\t" + kind;
    }

    private static String bomKey(String model, String proc, String pn) {
        return str(model) + "\t" + str(proc) + "\t" + str(pn);
    }

    private static String stockKey(String pn, String factory, String lineSide, String kind) {
        return pnKey(pn) + "\t" + (factory == null ? "" : factory.trim())
                + "\t" + (lineSide == null ? "" : lineSide.trim()) + "\t" + kind;
    }

    private static String factoryStockKey(String pn, String factory) {
        return pnKey(pn) + "\t" + (factory == null ? "" : factory.trim());
    }

    /** 线边列精确为 RD，排除 RD-成都 等。 */
    private static boolean isExactRdLineSide(String lineSide) {
        return "RD".equalsIgnoreCase(str(lineSide));
    }

    private static String blockedKey(String pn, String factory) {
        return pnKey(pn) + "\t" + (factory == null ? "" : factory.trim());
    }

    /** 库存禁用表：「是否禁用」为否/N/0 的不扣；其余（含「是」、空）均参与 RD 库存扣减。 */
    private static boolean countsAsBlockedInventory(Object raw) {
        if (raw == null) {
            return true;
        }
        String s = String.valueOf(raw).trim();
        if (s.isEmpty()) {
            return true;
        }
        return !("否".equals(s) || "N".equalsIgnoreCase(s) || "NO".equalsIgnoreCase(s) || "0".equals(s));
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static Integer intObj(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(o).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static BigDecimal dec(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof BigDecimal) {
            return (BigDecimal) o;
        }
        if (o instanceof Number) {
            return BigDecimal.valueOf(((Number) o).doubleValue());
        }
        try {
            return new BigDecimal(String.valueOf(o).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private static int parsePriority(Object raw) {
        if (raw == null) {
            return Integer.MAX_VALUE;
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty()) {
            return Integer.MAX_VALUE;
        }
        int dot = text.indexOf('.');
        if (dot > 0) {
            text = text.substring(0, dot);
        }
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException ex) {
            return Integer.MAX_VALUE;
        }
    }

    private static final class MatRow {
        String buy;
        String manufacturer;
        Integer deliveryDays;
        Integer receiptDays;
        String scrap;
    }

    private static final class BomRow {
        String model;
        String proc;
        String pn;
        BigDecimal qty;
        String supplier;
        String isDo;
        String scrap;
        String description = "";
        String partType = "";
        String versionRev = "";
        int priority = Integer.MAX_VALUE;
        String groupNo = "";
        String alternateGroup = "";
        String topPn = "";
        String parentPn = "";
    }
}
