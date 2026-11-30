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
    /**
     * 料号 → BOM 行列表（倒排索引）。
     * <p>原先 {@code bomQty} / {@code bomRow} / 供应商查询都是全表扫 {@code bomByKey.values()}，
     * 上万行 × 上万次调用直接把导出拖到几分钟。按料号建索引后是 O(同料号行数)。</p>
     */
    private final Map<String, List<BomRow>> bomRowsByPn = new HashMap<>();
    /** 组号 → BOM 行（{@link #membersByGroupNo} 用；否则每块都要全表扫）。 */
    private final Map<String, List<BomRow>> bomRowsByGroupNo = new HashMap<>();
    /** 替代组 → BOM 行（{@link #membersBySubstituteKey} 用）。 */
    private final Map<String, List<BomRow>> bomRowsByAltGroup = new HashMap<>();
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
            // raw 分支同样需要需求汇总 Priority（仅影响汇总竖排顺序），否则主料不置顶
            v.loadDemandMinPriority(jdbc);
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
            // 必须用 GROUP BY 让 SQL Server 走覆盖索引（BomMaterialNo 上有非聚集索引）。
            // 原写法 SELECT BomMaterialNo, Priority 需要回表扫 BN_DemandSummary 全表
            // （线上实测 143 万行 → 40.8 秒），改为服务端聚合后仅 0.33 秒，结果等价。
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT BomMaterialNo, MIN(Priority) AS Priority FROM dbo.BN_DemandSummary"
                            + " WHERE BomMaterialNo IS NOT NULL AND Priority IS NOT NULL"
                            + " GROUP BY BomMaterialNo");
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
        for (BomRow row : bomRowsOf(pn)) {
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
        List<BomRow> rows = bomRowsOfGroupNo(groupNo);
        for (BomRow row : rows) {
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
        for (BomRow row : rows) {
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

    /**
     * 按机种+制程+料号找一行 BOM（忽略替代组，取优先级最优）。
     * 替代组已进索引键，同一颗料可能有多行，这里只取一条做元数据/组号查询。
     */
    private BomRow findBomRow(String model, String planProc, String pn) {
        BomRow best = null;
        for (BomRow row : bomRowsOf(str(pn))) {
            if (!str(pn).equals(row.pn)) {
                continue;
            }
            if (!model.isEmpty() && !modelMatches(row.model, model)) {
                continue;
            }
            if (!planProc.isEmpty() && !bomRowMatchesPlanProc(row.proc, planProc)) {
                continue;
            }
            if (best == null || row.priority < best.priority) {
                best = row;
            }
        }
        return best;
    }

    private BomRow lookupBomRow(String model, String planProc, String pn) {
        if (!model.isEmpty() && !planProc.isEmpty()) {
            BomRow byProc = findBomRow(model, planProc, pn);
            if (byProc != null && !byProc.groupNo.isEmpty()) {
                return byProc;
            }
        }
        if (!model.isEmpty()) {
            for (BomRow row : bomRowsOf(pn)) {
                if (pn.equals(row.pn) && row.model != null && row.model.contains(model) && !row.groupNo.isEmpty()) {
                    return row;
                }
            }
        }
        for (BomRow row : bomRowsOf(pn)) {
            if (pn.equals(row.pn) && !row.groupNo.isEmpty()) {
                return row;
            }
        }
        return lookupBomRowAny(model, planProc, pn);
    }

    private BomRow lookupBomRowAny(String model, String planProc, String pn) {
        if (!model.isEmpty() && !planProc.isEmpty()) {
            BomRow byProc = findBomRow(model, planProc, pn);
            if (byProc != null) {
                return byProc;
            }
        }
        if (!model.isEmpty()) {
            for (BomRow row : bomRowsOf(pn)) {
                if (pn.equals(row.pn) && row.model != null && row.model.contains(model)) {
                    return row;
                }
            }
        }
        for (BomRow row : bomRowsOf(pn)) {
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
        return bomSameAlternateGroupMembers(model, planProc, pn, "");
    }

    /**
     * 带替代组的成员清单：{@code altGroup} 非空时只用该组，不再按料号猜组。
     *
     * <p>{@link #bomAlternateGroup} 对同一颗料会返回「第一个找到的组」，
     * {@code 100-0086} 同时挂 A1/A3 时会随机命中一组，导致 A1 块把 A3 组成员拉进来。</p>
     */
    public List<String> bomSameAlternateGroupMembers(String model, String planProc, String pn, String altGroup) {
        String self = pn == null ? "" : pn.trim();
        if (self.isEmpty()) {
            return List.of();
        }
        String m = model == null ? "" : model;
        String p = planProc == null ? "" : planProc;
        String groupNo = resolveBomGroupNo(m, p, self);
        if (!groupNo.isEmpty()) {
            return membersByGroupNo(m, p, groupNo, self);
        }
        String wantAlt = altGroup == null ? "" : altGroup.trim();
        if (!wantAlt.isEmpty()) {
            // 不退回 List.of(self)：若该料号在此组已被判定为「别组主料」，
            // 返回空集合让调用方跳过这一块（否则 100-0086 会在 A3 和 A1 各出一块）
            return membersBySubstituteKey(m, p, self, wantAlt);
        }
        String alt = bomAlternateGroup(m, p, self);
        if (alt.isEmpty()) {
            return List.of(self);
        }
        List<String> members = membersBySubstituteKey(m, p, self, alt);
        return members.isEmpty() ? List.of(self) : members;
    }

    /**
     * 同 Sheet 多机种合并：各机种替代组取并集（A: C/D + B: C/E → C/D/E），主料优先。
     */
    public List<String> bomMergedAlternateGroupMembers(List<String> models, String planProc, String pn) {
        return bomMergedAlternateGroupMembers(models, planProc, pn, "");
    }

    /** 带替代组的多机种成员并集（{@code altGroup} 非空时各机种只取该组）。 */
    public List<String> bomMergedAlternateGroupMembers(List<String> models, String planProc, String pn,
                                                       String altGroup) {
        String self = pn == null ? "" : pn.trim();
        if (self.isEmpty()) {
            return List.of();
        }
        if (models == null || models.isEmpty()) {
            return List.of(self);
        }
        if (models.size() == 1) {
            return bomSameAlternateGroupMembers(models.get(0), planProc, self, altGroup);
        }
        String alt = altGroup == null ? "" : altGroup.trim();
        // 起始成员也要过剔除规则：self 若在别的组是主料，本组不应再把它拉进来
        // （否则 A3 组仍会出现 100-0086，和 A1 组重复 → 同一组被拆成多个块）
        if (!alt.isEmpty() && isAltMainInOtherGroupInAnyModel(models, planProc, self, alt)) {
            return List.of();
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
                    for (String m : bomSameAlternateGroupMembers(model, planProc, member, altGroup)) {
                        if (m == null || m.isEmpty()) {
                            continue;
                        }
                        String cand = m.trim();
                        // 闭包扩张也一律剔除「别组主料」，保证成员的集合对所有 self 一致
                        if (!alt.isEmpty() && isAltMainInOtherGroupInAnyModel(models, planProc, cand, alt)) {
                            continue;
                        }
                        if (all.add(cand)) {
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
                // strict：只认该替代组内的行，别把其它组的 Priority 算进来
                BomRow row = anchorBomRow(model, planProc, member, altGroup, true);
                if (row != null) {
                    best = Math.min(best, row.priority);
                }
            }
            priorityByPn.put(member, best == Integer.MAX_VALUE ? 999 : best);
        }
        if (!priorityByPn.containsKey(self)) {
            // self 被剔除而组里还有别的料：这一组由别的主料代表，self 不单独成块
            return List.of();
        }
        return sortMembersByPriority(priorityByPn, self);
    }

    /** 任一机种下该料号在别的替代组是主料 → true。 */
    private boolean isAltMainInOtherGroupInAnyModel(List<String> models, String planProc,
                                                    String pn, String currentAlt) {
        for (String model : models) {
            if (model == null || model.isEmpty()) {
                continue;
            }
            if (isAltMainInOtherGroup(model, planProc, pn, currentAlt)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 合并 Sheet 料号块去重键：按并集后的替代组成员，不含机种名（跨机种共用料合并）。
     */
    public String sheetMergedAltKey(List<String> models, String planProc, String pn) {
        return sheetMergedAltKey(models, planProc, pn, "");
    }

    /** 带替代组的块去重键：不同组的同一颗料必须是两个独立块。 */
    public String sheetMergedAltKey(List<String> models, String planProc, String pn, String altGroup) {
        List<String> members = bomMergedAlternateGroupMembers(models, planProc, pn, altGroup);
        if (members.size() <= 1) {
            return "PN:" + pnKey(pn);
        }
        return "ALT:" + BnOutLayout.resolvePlanProc(planProc) + "\t" + String.join(",", members);
    }

    /** 该料号在指定替代组下的主料（Priority=1）；集合为空时返回空串表示「本组不出块」。 */
    public String altGroupMainPn(List<String> models, String planProc, String pn, String altGroup) {
        List<String> members = bomMergedAlternateGroupMembers(models, planProc, pn, altGroup);
        if (members.isEmpty()) {
            return "";
        }
        return members.get(0);
    }

    private List<String> membersByGroupNo(String model, String planProc, String groupNo, String self) {
        Map<String, Integer> priorityByPn = new LinkedHashMap<>();
        for (BomRow row : bomRowsOfGroupNo(groupNo)) {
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
    /**
     * 该料号是否应该从「当前替代组」里剔除 —— 见 {@link BnAltGroupRules}。
     *
     * <p>无替代组的料永远返回 {@code false}（默认独立成块，Priority 空也无所谓）。
     * 只有「有替代组、且该料在自己的主料组里是 Priority=1」时才剔除，
     * 避免同一颗料在自己的组和别人的组里各占一块。</p>
     */
    public boolean isAltMainInOtherGroup(String model, String planProc, String pn, String currentAlt) {
        if (pn == null || pn.isEmpty()) {
            return false;
        }
        String cur = currentAlt == null ? "" : currentAlt.trim();
        // 无替代组：默认独立块，不参与跨组剔除
        if (BnAltGroupRules.isStandalone(cur)) {
            return false;
        }
        for (BomRow row : bomRowsOf(pn)) {
            if (!pn.equals(row.pn) || !modelMatches(row.model, model)) {
                continue;
            }
            if (!bomRowMatchesPlanProc(row.proc, planProc)) {
                continue;
            }
            String alt = row.alternateGroup == null ? "" : row.alternateGroup.trim();
            if (alt.isEmpty() || alt.equals(cur)) {
                continue;
            }
            if (BnAltGroupRules.isGroupMain(alt, row.priority)) {
                return true;
            }
        }
        return false;
    }

    private List<String> membersBySubstituteKey(String model, String planProc, String self, String alt) {
        // 无替代组：默认独立成块，直接返回自身（不参与主料比较）
        if (BnAltGroupRules.isStandalone(alt)) {
            return List.of(self);
        }
        BomRow anchor = anchorBomRow(model, planProc, self, alt);
        if (anchor == null) {
            return List.of(self);
        }
        String exactProc = anchor.proc == null ? "" : anchor.proc.trim();
        String top = anchor.topPn == null ? "" : anchor.topPn.trim();
        String parent = anchor.parentPn == null ? "" : anchor.parentPn.trim();
        Map<String, Integer> priorityByPn = new LinkedHashMap<>();
        for (BomRow row : bomRowsOfAltGroup(alt)) {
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
            // 该料号在别的替代组是主料 → 它有自己独立的需求，不再作为本组替代料出现，
            // 否则同一颗料会占两个块、库存算两遍（100-0086 既在 A1 是主料又在 A3 当替代料）。
            // 注意：这里对 self 也一律剔除，保证同组任一成员算出的成员集合完全一致，
            // 否则「100-0086 自己算」和「100-0757 算」会得到不同集合 → 同一组被拆成多个块。
            if (isAltMainInOtherGroup(model, planProc, row.pn, alt)) {
                continue;
            }
            priorityByPn.merge(row.pn, row.priority, Math::min);
        }
        if (priorityByPn.isEmpty()) {
            // 整组都被剔除（例如 100-0086 作为 A3 替代料，但它在 A1 是主料）
            return List.of();
        }
        if (!priorityByPn.containsKey(self)) {
            // self 被剔除而组里还有别的料：说明这一组由别的主料代表，self 不应单独成块
            return List.of();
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
        return anchorBomRow(model, planProc, pn, "", false);
    }

    private BomRow anchorBomRow(String model, String planProc, String pn, String altGroup) {
        return anchorBomRow(model, planProc, pn, altGroup, false);
    }

    /**
     * 找某料号在某替代组里的锚点行（决定组内 Priority，从而决定组成员顺序/主料）。
     *
     * <p><b>必须优先同替代组</b>：同一颗料可能同时挂在两个替代组下
     * （{@code 100-0086} 在 A1 组 Priority=1 用量 256、在 A3 组 Priority=4 用量 1184）。
     * 只按「机种+制程+料号」取优先级最优，会在算 A3 组时读到 A1 组的 Priority=1，
     * 让 {@code 100-0086} 顶掉 A3 组真正的主料 {@code 100-0757}（Priority=1）。</p>
     *
     * @param strict true 时「该料号在此替代组没有行」直接返回 {@code null}，
     *               不再退回其它组 —— 否则跨机种合并时会把别的组的优先级算进来。
     */
    private BomRow anchorBomRow(String model, String planProc, String pn, String altGroup, boolean strict) {
        String wantAlt = altGroup == null ? "" : altGroup.trim();
        BomRow best = null;
        if (!wantAlt.isEmpty()) {
            for (BomRow row : bomRowsOf(pn)) {
                if (!pn.equals(row.pn)) {
                    continue;
                }
                String rowAlt = row.alternateGroup == null ? "" : row.alternateGroup.trim();
                if (!wantAlt.equals(rowAlt)) {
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
            if (strict) {
                return null;
            }
        }
        for (BomRow row : bomRowsOf(pn)) {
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

    /**
     * 按 Priority 升序排成员：{@code Priority=1} 是主料，排最前。
     * 无 Priority（空）按 {@link BnAltGroupRules#NO_PRIORITY} 排最后。
     */
    private static List<String> sortMembersByPriority(Map<String, Integer> priorityByPn, String self) {
        if (priorityByPn.isEmpty()) {
            return List.of(self);
        }
        List<String> members = new ArrayList<>(priorityByPn.keySet());
        members.sort((a, b) -> {
            int byPri = Integer.compare(
                    BnAltGroupRules.sortWeight(priorityByPn.get(a)),
                    BnAltGroupRules.sortWeight(priorityByPn.get(b)));
            if (byPri != 0) {
                return byPri;
            }
            return a.compareTo(b);
        });
        return members;
    }

    /**
     * 同一机种下该料号「主料所在的替代组」。
     *
     * <p>跨多个替代组时，只在<b>该组内</b>再按 {@code Priority=1} 取值。
     * 例：666 的 {@code 100-0086} 在 A1(P1)=256、A3(P4)=1184，
     * 主料组是 A1，条件 {@code P="A1" AND Q=1} → 256。</p>
     *
     * <p>不跨组（只有一条或只属于一个组）时返回空串，用量列整列求和。</p>
     */
    public String mainAltGroupOf(String model, String planProc, String pn) {
        if (pn == null || pn.isEmpty()) {
            return "";
        }
        java.util.Set<String> groups = new java.util.LinkedHashSet<>();
        String bestAlt = "";
        int bestPri = Integer.MAX_VALUE;
        int hitRows = 0;
        for (BomRow row : bomRowsOf(pn)) {
            if (!pn.equals(row.pn)) {
                continue;
            }
            if (model != null && !model.isEmpty() && !modelMatches(row.model, model)) {
                continue;
            }
            if (planProc != null && !planProc.isEmpty() && !bomRowMatchesPlanProc(row.proc, planProc)) {
                continue;
            }
            hitRows++;
            String alt = row.alternateGroup == null ? "" : row.alternateGroup.trim();
            if (alt.isEmpty()) {
                continue;
            }
            groups.add(alt);
            if (row.priority < bestPri) {
                bestPri = row.priority;
                bestAlt = alt;
            }
        }
        // 只有一条、或只涉及一个组 → 不需要组过滤
        if (hitRows <= 1 || groups.size() <= 1) {
            return "";
        }
        return bestAlt;
    }

    private String bomAlternateGroup(String model, String planProc, String pn) {
        if (pn == null || pn.isEmpty()) {
            return "";
        }
        String found = "";
        for (BomRow row : bomRowsOf(pn)) {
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
        return bomQtyInAltGroup(model, planProc, pn, null);
    }

    /**
     * 按替代组取用量：{@code altGroup} 非空时只累加该替代组的 BOM 行。
     *
     * <p>同一颗料可能同时出现在两个替代组（{@code 100-0086} 在 A1 组 256、A3 组 1184）。
     * 不分替代组会把两组合成 1440，导致 {@code dropZeroDemandAltDuplicates} 认为
     * 每个块用量都非 0、两块全保留 —— 这正是「{@code 100-0086} 出现两次」的原因。</p>
     */
    public BigDecimal bomQtyInAltGroup(String model, String planProc, String pn, String altGroup) {
        if (model == null || planProc == null || pn == null || pn.isEmpty()) {
            return BigDecimal.ZERO;
        }
        String wantAlt = altGroup == null ? null : altGroup.trim();
        BigDecimal sum = BigDecimal.ZERO;
        boolean any = false;
        for (BomRow row : bomRowsOf(pn)) {
            if (!pn.equals(row.pn) || !modelMatches(row.model, model)) {
                continue;
            }
            if (!bomRowMatchesPlanProc(row.proc, planProc)) {
                continue;
            }
            if (wantAlt != null) {
                String rowAlt = row.alternateGroup == null ? "" : row.alternateGroup.trim();
                if (!wantAlt.equals(rowAlt)) {
                    continue;
                }
            }
            sum = sum.add(nz(row.qty));
            any = true;
        }
        if (any) {
            return sum;
        }
        if (wantAlt != null && !wantAlt.isEmpty()) {
            // 该组下没有匹配行：不退回其它组的用量，否则又会把两组合起来
            return BigDecimal.ZERO;
        }
        BomRow fallback = bomRow(model, planProc, pn);
        return fallback == null || fallback.qty == null ? BigDecimal.ZERO : fallback.qty;
    }

    /** 某料号在某机种+制程+替代组下的 Priority；无行返回 {@code Integer.MAX_VALUE}。 */
    public int bomPriorityInAltGroup(String model, String planProc, String pn, String altGroup) {
        BomRow row = anchorBomRow(model == null ? "" : model, planProc == null ? "" : planProc,
                pn == null ? "" : pn.trim(), altGroup == null ? "" : altGroup);
        return row == null ? Integer.MAX_VALUE : row.priority;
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
        for (BomRow r : bomRowsOf(pn)) {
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
        for (BomRow row : bomRowsOf(pn)) {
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
            for (BomRow row : bomRowsOf(pn)) {
                if (pn.equals(row.pn) && row.model != null && row.model.contains(model)
                        && row.proc != null && row.proc.startsWith(BnOutLayout.PCBA_PREFIX)) {
                    hits.add(row);
                }
            }
            return hits;
        }
        BomRow exact = findBomRow(model, planProc, pn);
        if (exact != null) {
            hits.add(exact);
            return hits;
        }
        exact = findBomRow(model, "", pn);
        if (exact != null) {
            hits.add(exact);
            return hits;
        }
        for (BomRow row : bomRowsOf(pn)) {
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

    private void loadBomFromRows(List<Map<String, Object>> rows) {
        if (rows == null) {
            return;
        }
        for (Map<String, Object> row : rows) {
            String model = str(row.get("ModelName"));
            String proc = str(row.get("ProcessOrPcba"));
            String pn = str(row.get("MaterialNo"));
            if (pn.isEmpty()) {
                continue;
            }
            String key = bomKey(model, proc, pn, str(row.get("AlternateGroup")));
            BomRow existing = bomByKey.get(key);
            BigDecimal qty = dec(row.get("Qty"));
            if (existing != null) {
                // 同机种+制程+料号+同替代组多 Parent/多行：用量累加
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
            indexBomRow(pn, b);
        }
    }

    /** 一次性维护三个倒排索引（料号 / 组号 / 替代组）。 */
    private void indexBomRow(String pn, BomRow row) {
        bomRowsByPn.computeIfAbsent(pnKey(pn), k -> new ArrayList<>(4)).add(row);
        String groupNo = row.groupNo == null ? "" : row.groupNo.trim();
        if (!groupNo.isEmpty()) {
            bomRowsByGroupNo.computeIfAbsent(groupNo, k -> new ArrayList<>(8)).add(row);
        }
        String alt = row.alternateGroup == null ? "" : row.alternateGroup.trim();
        if (!alt.isEmpty()) {
            bomRowsByAltGroup.computeIfAbsent(alt, k -> new ArrayList<>(8)).add(row);
        }
    }

    /** 某料号的全部 BOM 行；无则空列表（绝不返回 null）。 */
    private List<BomRow> bomRowsOf(String pn) {
        if (pn == null || pn.isEmpty()) {
            return List.of();
        }
        List<BomRow> rows = bomRowsByPn.get(pnKey(pn));
        return rows == null ? List.of() : rows;
    }

    private List<BomRow> bomRowsOfGroupNo(String groupNo) {
        if (groupNo == null || groupNo.isEmpty()) {
            return List.of();
        }
        List<BomRow> rows = bomRowsByGroupNo.get(groupNo.trim());
        return rows == null ? List.of() : rows;
    }

    private List<BomRow> bomRowsOfAltGroup(String alt) {
        if (alt == null || alt.isEmpty()) {
            return List.of();
        }
        List<BomRow> rows = bomRowsByAltGroup.get(alt.trim());
        return rows == null ? List.of() : rows;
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
        // 汇总 I 列公式是 SUMIF(库存) - SUMIF(禁用<>否)，这里同步扣减，否则 Java 库存偏大 → 风险判空
        applyBlockedToSummaryStock();
    }

    /** 汇总 I 列：禁用库存按料号从 STK 合计里扣掉（不受厂区分组影响，与公式一致）。 */
    private void applyBlockedToSummaryStock() {
        if (blockedQty.isEmpty()) {
            return;
        }
        Map<String, BigDecimal> blockedByPn = new HashMap<>();
        for (Map.Entry<String, BigDecimal> e : blockedQty.entrySet()) {
            String key = e.getKey();
            int tab = key.indexOf('\t');
            String pn = tab < 0 ? key : key.substring(0, tab);
            blockedByPn.merge(pn, nz(e.getValue()), BigDecimal::add);
        }
        for (Map.Entry<String, BigDecimal> e : blockedByPn.entrySet()) {
            String key = invKey(e.getKey(), "STK");
            BigDecimal cur = invByPnKind.get(key);
            if (cur != null) {
                invByPnKind.put(key, cur.subtract(e.getValue()));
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
        // 需求汇总/瓶颈汇总 I 列：量产+RD 库存全额计入（MFG 线边也算，不看是否 DO）。
        // 分机种 Sheet 的库存列另走 stockMfg* 系列，才按是否 DO 过滤。
        addInv(invKey(pn, "STK"), stk);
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

    /**
     * 按「机种+制程+料号」找一条 BOM 行（忽略替代组）。
     *
     * <p>同一颗料可能挂在多个替代组下（各一行），这里取<b>优先级最优</b>的那条，
     * 用于采购/供应商/描述等元数据查询 — 这些字段通常各组一致。</p>
     */
    private BomRow bomRow(String model, String planProc, String pn) {
        BomRow best = null;
        List<BomRow> candidates = bomRowsOf(pn);
        for (BomRow row : candidates) {
            if (!pn.equals(row.pn)) {
                continue;
            }
            if (model != null && !model.isEmpty()
                    && (row.model == null || !modelMatches(row.model, model))) {
                continue;
            }
            if (planProc != null && !planProc.isEmpty() && !bomRowMatchesPlanProc(row.proc, planProc)) {
                continue;
            }
            if (best == null || row.priority < best.priority) {
                best = row;
            }
        }
        if (best != null) {
            return best;
        }
        // 放宽：只按料号 + 制程类别
        if (BnOutLayout.isPcbaProcess(planProc)) {
            for (BomRow row : candidates) {
                if (pn.equals(row.pn) && row.proc != null && row.proc.startsWith(BnOutLayout.PCBA_PREFIX)) {
                    return row;
                }
            }
        }
        for (BomRow row : candidates) {
            if (pn.equals(row.pn)) {
                return row;
            }
        }
        return null;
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

    /**
     * BOM 索引键：机种+制程+料号+<b>替代组</b>。
     *
     * <p>同一颗料可能同时挂在两个替代组下（如 {@code 100-0086} 既在 A1 组用量 256、
     * 又在 A3 组用量 1184）。若不带替代组，两行会被合并成一行、其中一组用量丢失。</p>
     */
    private static String bomKey(String model, String proc, String pn, String altGroup) {
        return str(model) + "\t" + str(proc) + "\t" + str(pn) + "\t" + str(altGroup);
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
