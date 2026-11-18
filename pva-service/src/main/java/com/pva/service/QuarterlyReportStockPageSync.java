package com.pva.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 研发价值-原材料 / 成品&半成品：与 SAP 库存值明细（enrich + 消耗规则，不按 MC 过滤）同口径分页汇总。
 * 锁板后整页覆盖存过明细。
 */
@Component
final class QuarterlyReportStockPageSync {

    private static final Logger log = LoggerFactory.getLogger(QuarterlyReportStockPageSync.class);

    private final JdbcTemplate jdbcTemplate;
    private final PvaReportService pvaReportService;

    QuarterlyReportStockPageSync(JdbcTemplate jdbcTemplate, PvaReportService pvaReportService) {
        this.jdbcTemplate = jdbcTemplate;
        this.pvaReportService = pvaReportService;
    }

    void syncRaw(String versionNo) {
        syncPage(versionNo, "研发价值-原材料", "原材料", 3000, 7, 6, true);
    }

    void syncFg(String versionNo) {
        syncPage(versionNo, "研发价值-成品&半成品", null, 4000, 4, 6, false);
    }

    private void syncPage(
            String versionNo,
            String page,
            String kindFilter,
            int sortBase,
            int cannotTop,
            int slowTop,
            boolean rawLayout) {
        String ver = versionNo.trim();

        PageSnapshot snap = buildInventoryPageSnapshot(ver, rawLayout);
        if (snap.totalYuan.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalStateException(
                    "季度报告库存同步无库存数据 version=" + ver + " page=" + page + "（库存明细 enrich 后本页物料分类合计为 0）");
        }
        List<ClassProj> projects = snap.projects;
        BigDecimal totalYuan = snap.totalYuan;
        Map<String, BigDecimal> byRule = snap.byRule;

        Map<String, String> keptReasons = loadDetailReasons(ver, page);
        BigDecimal lt1Yuan = loadInventoryLt1Yuan(ver, kindFilter);

        long totalWan = QuarterlyReportSyncUtil.toWan(totalYuan);
        int lt1Pct =
                totalWan > 0 ? (int) Math.round(QuarterlyReportSyncUtil.toWan(lt1Yuan) * 100.0 / totalWan) : 0;

        List<RowToInsert> inserts = new ArrayList<>();
        if (rawLayout) {
            inserts.add(row(sortBase, "汇总", totalWan, null, null, "TOTAL", null));
            inserts.add(row(sortBase + 1, "汇总", 0, lt1Pct + "%", null, "<1年占比", null));
        } else {
            inserts.add(row(sortBase, "汇总", totalWan, null, null, "总库存金额", null));
            inserts.add(row(sortBase + 1, "汇总", 0, lt1Pct + "%", null, "库龄<1年占比", null));
        }

        int ruleSort = 0;
        for (String rule : List.of("无法消耗", "缓慢消耗", "正常消耗")) {
            long wan = QuarterlyReportSyncUtil.toWan(byRule.getOrDefault(rule, BigDecimal.ZERO));
            String pct = totalWan > 0 ? Math.round(wan * 100.0 / totalWan) + "%" : "0%";
            inserts.add(row(sortBase + 2 + ruleSort, "汇总", wan, pct, null, rule, null));
            ruleSort++;
        }

        appendClassRuleDetails(
                inserts,
                projects,
                "无法消耗",
                sortBase + 10,
                cannotTop,
                keptReasons,
                rawLayout,
                true,
                p -> p.cannot,
                p -> p.cannotSemi,
                p -> p.cannotFin);
        appendClassRuleDetails(
                inserts,
                projects,
                "缓慢消耗",
                sortBase + 30,
                slowTop,
                keptReasons,
                rawLayout,
                true,
                p -> p.slow,
                p -> p.slowSemi,
                p -> p.slowFin);

        jdbcTemplate.update(
                "DELETE FROM dbo.PVA_QuarterlyReportSummary WHERE VersionNo = ? AND PageTitle = ?",
                ver,
                page);
        insertRows(ver, page, inserts);
        log.info("季度报告库存同步完成 version={} page={} projects={} rows={}", ver, page, projects.size(), inserts.size());
    }

    /**
     * 与查询页库存明细 Excel 筛选同口径：
     * 原材料页 / 成品&半成品页按物料分类过滤；无法/缓慢/正常只计明确规则（空不默认正常）；
     * 总金额与三规则 KPI 含相干（与明细筛「消耗规则」求和一致；相干仍可在明细里单独一行展示）。
     */
    private PageSnapshot buildInventoryPageSnapshot(String ver, boolean rawLayout) {
        PageSnapshot snap = new PageSnapshot();
        List<Map<String, Object>> inv = pvaReportService.queryForSystemSync("inventory", ver).rows;
        if (inv == null || inv.isEmpty()) {
            return snap;
        }
        Map<String, ClassProj> byName = new LinkedHashMap<>();
        for (Map<String, Object> row : inv) {
            String kind = text(row.get("物料分类"));
            if (rawLayout) {
                if (!"原材料".equals(kind)) {
                    continue;
                }
            } else if (!"半成品".equals(kind) && !"成品".equals(kind)) {
                continue;
            }
            BigDecimal amt = num(row.get("价值-本月"));
            if (amt.compareTo(BigDecimal.ZERO) == 0) {
                continue;
            }
            String project = inventoryProjectName(row);
            String pg = text(row.get("项目组"));
            boolean coherent = QuarterlyReportClassificationBuckets.bucketCoherent(pg, project);
            String rule = resolveConsumeRule(row);
            snap.totalYuan = snap.totalYuan.add(amt);
            if (!rule.isEmpty()) {
                snap.byRule.merge(rule, amt, BigDecimal::add);
            }

            ClassProj p = byName.get(project);
            if (p == null) {
                p = new ClassProj();
                p.name = project;
                p.pg = pg;
                p.coherent = coherent;
                p.bucketOther = QuarterlyReportClassificationBuckets.bucketOther(pg, project);
                byName.put(project, p);
            } else {
                if (coherent) {
                    p.coherent = true;
                }
                if (QuarterlyReportClassificationBuckets.bucketOther(pg, project)) {
                    p.bucketOther = true;
                }
            }
            addRuleKind(p, rule, kind, amt);
        }
        snap.projects = new ArrayList<>(byName.values());
        return snap;
    }

    /** 按消耗规则 × 物料分类累加（成品页 TOP 半成品/成品列必须用规则口径，不能用项目总库存）。 */
    private static void addRuleKind(ClassProj p, String rule, String kind, BigDecimal amt) {
        if ("无法消耗".equals(rule)) {
            p.cannot = p.cannot.add(amt);
            if ("半成品".equals(kind)) {
                p.cannotSemi = p.cannotSemi.add(amt);
            } else if ("成品".equals(kind)) {
                p.cannotFin = p.cannotFin.add(amt);
            }
        } else if ("缓慢消耗".equals(rule)) {
            p.slow = p.slow.add(amt);
            if ("半成品".equals(kind)) {
                p.slowSemi = p.slowSemi.add(amt);
            } else if ("成品".equals(kind)) {
                p.slowFin = p.slowFin.add(amt);
            }
        } else if ("正常消耗".equals(rule)) {
            p.normal = p.normal.add(amt);
            if ("半成品".equals(kind)) {
                p.normalSemi = p.normalSemi.add(amt);
            } else if ("成品".equals(kind)) {
                p.normalFin = p.normalFin.add(amt);
            }
        }
    }

    private static String inventoryProjectName(Map<String, Object> row) {
        String project = text(row.get("项目"));
        if (project.isEmpty()) {
            project = text(row.get("ProjectName"));
        }
        if (project.isEmpty()) {
            project = "未匹配";
        }
        return project;
    }

    private static String resolveConsumeRule(Map<String, Object> row) {
        String rule = normalizeConsumeRule(text(row.get("消耗规则")));
        if (rule.isEmpty()) {
            rule = normalizeConsumeRule(text(row.get("ConsumeRule")));
        }
        return rule;
    }

    private void appendClassRuleDetails(
            List<RowToInsert> inserts,
            List<ClassProj> projects,
            String ruleTitle,
            int sortStart,
            int topN,
            Map<String, String> keptReasons,
            boolean rawLayout,
            boolean includeCoherentRow,
            java.util.function.Function<ClassProj, BigDecimal> amountFn,
            java.util.function.Function<ClassProj, BigDecimal> semiFn,
            java.util.function.Function<ClassProj, BigDecimal> finFn) {
        List<ClassProj> ranked = new ArrayList<>();
        BigDecimal coherentYuan = BigDecimal.ZERO;
        BigDecimal coherentSemi = BigDecimal.ZERO;
        BigDecimal coherentFin = BigDecimal.ZERO;
        BigDecimal otherYuan = BigDecimal.ZERO;
        BigDecimal otherSemi = BigDecimal.ZERO;
        BigDecimal otherFin = BigDecimal.ZERO;

        for (ClassProj p : projects) {
            BigDecimal amt = amountFn.apply(p);
            if (amt.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            BigDecimal semi = semiFn.apply(p);
            BigDecimal fin = finFn.apply(p);
            if (p.coherent) {
                if (includeCoherentRow) {
                    coherentYuan = coherentYuan.add(amt);
                    coherentSemi = coherentSemi.add(semi);
                    coherentFin = coherentFin.add(fin);
                }
                continue;
            }
            // 与价值分布/OPO TOP 同一「其他」桶：成研/公用/未匹配等不占名项目 TOP
            if (p.bucketOther) {
                otherYuan = otherYuan.add(amt);
                otherSemi = otherSemi.add(semi);
                otherFin = otherFin.add(fin);
                continue;
            }
            ranked.add(p);
        }
        ranked.sort(Comparator.comparing(amountFn).reversed());

        int rn = 0;
        for (ClassProj p : ranked) {
            BigDecimal amt = amountFn.apply(p);
            if (++rn <= topN) {
                String reason = firstNonEmptyStr(keptReasons.get(detailKey(ruleTitle, p.name)), "");
                if (rawLayout) {
                    inserts.add(
                            row(sortStart + rn, ruleTitle, QuarterlyReportSyncUtil.toWan(amt), null, reason, p.name, null));
                } else {
                    inserts.add(row(
                            sortStart + rn,
                            ruleTitle,
                            QuarterlyReportSyncUtil.toWan(amt),
                            fgValueText(semiFn.apply(p), finFn.apply(p), amt),
                            reason,
                            p.name,
                            null));
                }
            } else {
                otherYuan = otherYuan.add(amt);
                otherSemi = otherSemi.add(semiFn.apply(p));
                otherFin = otherFin.add(finFn.apply(p));
            }
        }
        if (otherYuan.compareTo(BigDecimal.ZERO) > 0) {
            String reason = keptReasons.get(detailKey(ruleTitle, "其他"));
            String vt = rawLayout ? null : fgValueText(otherSemi, otherFin, otherYuan);
            inserts.add(row(sortStart + topN + 1, ruleTitle, QuarterlyReportSyncUtil.toWan(otherYuan), vt, reason, "其他", null));
        }
        if (includeCoherentRow && coherentYuan.compareTo(BigDecimal.ZERO) > 0) {
            // 无法/缓慢各自独立 SortNo，避免成品页两行都写死 4033 互相覆盖
            int coherentSort = sortStart + 35;
            String vt = rawLayout ? null : fgValueText(coherentSemi, coherentFin, coherentYuan);
            inserts.add(row(coherentSort, ruleTitle, QuarterlyReportSyncUtil.toWan(coherentYuan), vt, null, "相干", null));
        }
    }

    private static String fgValueText(BigDecimal semiYuan, BigDecimal finYuan, BigDecimal totYuan) {
        return "半成品:"
                + QuarterlyReportSyncUtil.toWan(semiYuan)
                + ";成品:"
                + QuarterlyReportSyncUtil.toWan(finYuan)
                + ";合计:"
                + QuarterlyReportSyncUtil.toWan(totYuan);
    }

    private static String normalizeConsumeRule(String rule) {
        if ("无法消耗".equals(rule) || "缓慢消耗".equals(rule) || "正常消耗".equals(rule)) {
            return rule;
        }
        return "";
    }

    private BigDecimal loadInventoryLt1Yuan(String ver, String kindFilter) {
        BigDecimal lt1 = BigDecimal.ZERO;
        List<Map<String, Object>> inv = pvaReportService.queryForSystemSync("inventory", ver).rows;
        if (inv == null) {
            return lt1;
        }
        for (Map<String, Object> row : inv) {
            String kind = QuarterlyReportSyncUtil.text(row.get("物料分类"));
            if (kindFilter != null) {
                if (!kindFilter.equals(kind)) {
                    continue;
                }
            } else if (!"半成品".equals(kind) && !"成品".equals(kind)) {
                continue;
            }
            if (QuarterlyReportSyncUtil.num(row.get("价值-本月")).compareTo(BigDecimal.ZERO) == 0) {
                continue;
            }
            lt1 = lt1.add(QuarterlyReportSyncUtil.num(row.get("<1年金额")));
        }
        return lt1;
    }

    private static boolean isSectionTitle(String proj) {
        return "非相干".equals(proj) || "相干".equals(proj) || "合计".equals(proj);
    }

    private Map<String, String> loadDetailReasons(String ver, String page) {
        List<Map<String, Object>> rows =
                jdbcTemplate.queryForList(
                        "SELECT Title, ProjectName, Reason FROM dbo.PVA_QuarterlyReportSummary "
                                + "WHERE VersionNo = ? AND PageTitle = ? AND ProjectName IS NOT NULL",
                        ver,
                        page);
        Map<String, String> out = new HashMap<>();
        for (Map<String, Object> r : rows) {
            String reason = QuarterlyReportSyncUtil.text(r.get("Reason"));
            if (reason.isEmpty()) {
                continue;
            }
            out.put(
                    detailKey(
                            QuarterlyReportSyncUtil.text(r.get("Title")),
                            QuarterlyReportSyncUtil.text(r.get("ProjectName"))),
                    reason);
        }
        return out;
    }

    private static String detailKey(String rule, String project) {
        return rule + "\u0001" + project;
    }

    private static RowToInsert row(
            int sortNo, String title, long wan, String valueText, String reason, String projectName, String pg) {
        return new RowToInsert(sortNo, title, wan, valueText, reason, projectName, pg);
    }

    private void insertRows(String ver, String page, List<RowToInsert> inserts) {
        String sql =
                "INSERT INTO dbo.PVA_QuarterlyReportSummary "
                        + "(VersionNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup, SortNo, UploadTime) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, GETDATE())";
        for (RowToInsert r : inserts) {
            String vt = r.valueText != null ? r.valueText : (r.wan != 0 ? Long.toString(r.wan) : null);
            jdbcTemplate.update(
                    sql, ver, page, r.title, vt, r.wan == 0 && vt == null ? null : r.wan,
                    r.reason, r.projectName, r.productGroup, r.sortNo);
        }
    }

    private static String firstNonEmptyStr(String a, String b) {
        if (a != null && !a.isEmpty()) {
            return a;
        }
        return b == null ? "" : b;
    }

    private static BigDecimal num(Object v) {
        return QuarterlyReportSyncUtil.num(v);
    }

    private static String text(Object v) {
        return QuarterlyReportSyncUtil.text(v);
    }

    private static final class PageSnapshot {
        BigDecimal totalYuan = BigDecimal.ZERO;
        final Map<String, BigDecimal> byRule = new LinkedHashMap<>();
        List<ClassProj> projects = List.of();
    }

    private static final class ClassProj {
        String name;
        String pg;
        boolean coherent;
        boolean bucketOther;
        BigDecimal cannot = BigDecimal.ZERO;
        BigDecimal cannotSemi = BigDecimal.ZERO;
        BigDecimal cannotFin = BigDecimal.ZERO;
        BigDecimal slow = BigDecimal.ZERO;
        BigDecimal slowSemi = BigDecimal.ZERO;
        BigDecimal slowFin = BigDecimal.ZERO;
        BigDecimal normal = BigDecimal.ZERO;
        BigDecimal normalSemi = BigDecimal.ZERO;
        BigDecimal normalFin = BigDecimal.ZERO;
    }

    private static final class RowToInsert {
        final int sortNo;
        final String title;
        final long wan;
        final String valueText;
        final String reason;
        final String projectName;
        final String productGroup;

        RowToInsert(
                int sortNo,
                String title,
                long wan,
                String valueText,
                String reason,
                String projectName,
                String productGroup) {
            this.sortNo = sortNo;
            this.title = title;
            this.wan = wan;
            this.valueText = valueText;
            this.reason = reason;
            this.projectName = projectName;
            this.productGroup = productGroup;
        }
    }
}
