package com.pva.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 研发价值-OPO：与查询页 OPO 明细（enrich + 价值-本月 + 品类/物料组描述）及分类汇总项目排名一致。
 */
@Component
final class QuarterlyReportOpoPageSync {

    private static final String PAGE = "研发价值-OPO";
    private static final int QUERY_LIMIT = 2_000_000;

    private final JdbcTemplate jdbcTemplate;
    private final PvaReportService pvaReportService;

    QuarterlyReportOpoPageSync(JdbcTemplate jdbcTemplate, PvaReportService pvaReportService) {
        this.jdbcTemplate = jdbcTemplate;
        this.pvaReportService = pvaReportService;
    }

    void sync(String versionNo) {
        String ver = versionNo.trim();
        List<Map<String, Object>> opoRows =
                pvaReportService.queryForSystemSync("opo", ver).rows;
        if (opoRows == null || opoRows.isEmpty()) {
            return;
        }

        Map<String, BigDecimal> byDist = new LinkedHashMap<>();
        Map<String, String> distStrat = new LinkedHashMap<>();
        BigDecimal totalYuan = BigDecimal.ZERO;

        for (Map<String, Object> row : opoRows) {
            BigDecimal amt = QuarterlyReportSyncUtil.num(row.get("价值-本月"));
            if (amt.compareTo(BigDecimal.ZERO) == 0) {
                continue;
            }
            String cat = QuarterlyReportSyncUtil.text(row.get("品类"));
            String desc = QuarterlyReportSyncUtil.text(
                    firstNonEmpty(row.get("物料组描述"), row.get("MaterialGroupDesc")));
            DistPair p = mapDist(cat, desc);
            byDist.merge(p.distCat, amt, BigDecimal::add);
            distStrat.putIfAbsent(p.distCat, p.strat);
            totalYuan = totalYuan.add(amt);
        }

        long totalWan = QuarterlyReportSyncUtil.toWan(totalYuan);
        String priorVer = QuarterlyReportSyncUtil.priorQuarterEndVersion(ver);
        long priorWan = priorOpoTotalWan(priorVer);
        int chgPct = priorWan > 0
                ? (int) Math.round((totalWan - priorWan) * 100.0 / priorWan)
                : 0;
        String vsPg = chgPct >= 0 ? "上涨" : "下跌";
        String vsPctText = Math.abs(chgPct) + "%";
        String priorQ = QuarterlyReportSyncUtil.priorQuarterLabel(ver);

        BigDecimal stratYuan = BigDecimal.ZERO;
        BigDecimal nonStratYuan = BigDecimal.ZERO;
        for (Map.Entry<String, BigDecimal> e : byDist.entrySet()) {
            if ("策略".equals(distStrat.get(e.getKey()))) {
                stratYuan = stratYuan.add(e.getValue());
            } else {
                nonStratYuan = nonStratYuan.add(e.getValue());
            }
        }

        List<Map<String, Object>> noteRows =
                jdbcTemplate.queryForList(
                        "SELECT TOP 1 Reason FROM dbo.PVA_QuarterlyReportSummary "
                                + "WHERE VersionNo = ? AND PageTitle = ? AND Title = N'备注' AND Reason IS NOT NULL",
                        ver,
                        PAGE);
        String noteReason = noteRows.isEmpty() ? null : QuarterlyReportSyncUtil.text(noteRows.get(0).get("Reason"));

        List<RowToInsert> inserts = new ArrayList<>();

        Map<String, Long> pieSum = new LinkedHashMap<>();
        for (Map.Entry<String, BigDecimal> e : byDist.entrySet()) {
            String pie = pieBucket(e.getKey());
            pieSum.merge(pie, QuarterlyReportSyncUtil.toWan(e.getValue()), Long::sum);
        }
        List<Map.Entry<String, Long>> pieRanked = new ArrayList<>(pieSum.entrySet());
        pieRanked.sort(Comparator.comparing(Map.Entry<String, Long>::getValue).reversed());
        int pieRn = 0;
        for (Map.Entry<String, Long> e : pieRanked) {
            inserts.add(
                    row(2000 + (++pieRn), "占比", e.getValue(), pctText(e.getValue(), totalWan), null, e.getKey(), null));
        }

        inserts.add(row(2010, "总金额", totalWan, vsPctText, priorQ, null, vsPg));
        inserts.add(row(2011, "总金额", QuarterlyReportSyncUtil.toWan(stratYuan), null, null, "策略金额", null));
        inserts.add(row(2012, "总金额", QuarterlyReportSyncUtil.toWan(nonStratYuan), null, null, "非策略金额", null));

        Map<String, List<Map.Entry<String, BigDecimal>>> byStratGroup =
                byDist.entrySet().stream().collect(Collectors.groupingBy(e -> distStrat.get(e.getKey())));
        for (String strat : List.of("策略", "非策略")) {
            List<Map.Entry<String, BigDecimal>> part = byStratGroup.getOrDefault(strat, List.of());
            part = new ArrayList<>(part);
            part.sort(Comparator.comparing(Map.Entry<String, BigDecimal>::getValue).reversed());
            int rn = 0;
            for (Map.Entry<String, BigDecimal> e : part) {
                rn++;
                long wan = QuarterlyReportSyncUtil.toWan(e.getValue());
                String pct = rn == 1 ? pctText(wan, totalWan) : null;
                inserts.add(row(2020 + inserts.size(), "主要分布", wan, pct, null, strat, e.getKey()));
            }
        }
        // renumber 主要分布 sort 2020+
        int distSort = 2020;
        for (RowToInsert r : inserts) {
            if ("主要分布".equals(r.title)) {
                r.sortNo = distSort++;
            }
        }

        List<ProjectAmt> top = classificationOpoRanking(ver);
        int rn = 0;
        BigDecimal otherYuan = BigDecimal.ZERO;
        BigDecimal coherentYuan = BigDecimal.ZERO;
        for (ProjectAmt p : top) {
            if (p.coherent) {
                coherentYuan = coherentYuan.add(p.yuan);
                continue;
            }
            if (++rn <= 8) {
                inserts.add(row(2040 + rn, "OPOTOP10", QuarterlyReportSyncUtil.toWan(p.yuan), null, null, p.name, null));
            } else {
                otherYuan = otherYuan.add(p.yuan);
            }
        }
        if (otherYuan.compareTo(BigDecimal.ZERO) > 0) {
            inserts.add(row(2049, "OPOTOP10", QuarterlyReportSyncUtil.toWan(otherYuan), null, null, "其他", null));
        }
        if (coherentYuan.compareTo(BigDecimal.ZERO) > 0) {
            inserts.add(row(2050, "OPOTOP10", QuarterlyReportSyncUtil.toWan(coherentYuan), null, null, "相干", null));
        }
        if (noteReason != null && !noteReason.isBlank()) {
            inserts.add(row(2099, "备注", 0, null, noteReason, null, null));
        }

        jdbcTemplate.update(
                "DELETE FROM dbo.PVA_QuarterlyReportSummary WHERE VersionNo = ? AND PageTitle = ? "
                        + "AND Title IN (N'占比', N'总金额', N'主要分布', N'OPOTOP10')",
                ver,
                PAGE);
        insertRows(ver, inserts);
    }

    private static RowToInsert row(
            int sortNo,
            String title,
            long wan,
            String valueText,
            String reason,
            String projectName,
            String productGroup) {
        return new RowToInsert(sortNo, title, wan, valueText, reason, projectName, productGroup);
    }

    private void insertRows(String ver, List<RowToInsert> inserts) {
        String sql =
                "INSERT INTO dbo.PVA_QuarterlyReportSummary "
                        + "(VersionNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup, SortNo, UploadTime) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, GETDATE())";
        for (RowToInsert r : inserts) {
            String vt = r.valueText != null ? r.valueText : (r.wan != 0 ? Long.toString(r.wan) : null);
            jdbcTemplate.update(
                    sql, ver, PAGE, r.title, vt, r.wan == 0 && vt == null ? null : r.wan,
                    r.reason, r.projectName, r.productGroup, r.sortNo);
        }
    }

    private long priorOpoTotalWan(String priorVer) {
        if (priorVer == null || priorVer.length() != 6) {
            return 0L;
        }
        PvaReportService.ReportData data =
                pvaReportService.queryForSystemSync("classificationSummary", priorVer);
        if (data == null || data.rows == null) {
            return 0L;
        }
        for (Map<String, Object> row : data.rows) {
            if ("合计".equals(QuarterlyReportSyncUtil.text(row.get("项目清单"))) && level(row) == 1) {
                return QuarterlyReportSyncUtil.toWan(QuarterlyReportSyncUtil.num(row.get("OPO价值")));
            }
        }
        return 0L;
    }

    private List<ProjectAmt> classificationOpoRanking(String ver) {
        PvaReportService.ReportData data =
                pvaReportService.queryForSystemSync("classificationSummary", ver);
        List<ProjectAmt> list = new ArrayList<>();
        if (data == null || data.rows == null) {
            return list;
        }
        for (Map<String, Object> row : data.rows) {
            String proj = QuarterlyReportSyncUtil.text(row.get("项目清单"));
            if (proj.isEmpty() || proj.contains("汇总") || isSectionTitle(proj)) {
                continue;
            }
            String pg = QuarterlyReportSyncUtil.text(row.get("产品组"));
            int lv = level(row);
            if (QuarterlyReportSyncUtil.isCoherentProject(proj, pg)) {
                if (lv != 2) {
                    continue;
                }
            } else if (lv < 3) {
                continue;
            }
            if ("未匹配".equals(proj)) {
                continue;
            }
            BigDecimal opo = QuarterlyReportSyncUtil.num(row.get("OPO价值"));
            if (opo.compareTo(BigDecimal.ZERO) == 0) {
                continue;
            }
            list.add(new ProjectAmt(proj, opo, QuarterlyReportSyncUtil.isCoherentProject(proj, pg)));
        }
        list.sort(Comparator.comparing((ProjectAmt p) -> p.yuan).reversed());
        return list;
    }

    private static boolean isSectionTitle(String proj) {
        return "非相干".equals(proj) || "相干".equals(proj) || "合计".equals(proj);
    }

    private static int level(Map<String, Object> row) {
        Object lv = row.get("_level");
        if (lv instanceof Number) {
            return ((Number) lv).intValue();
        }
        return 0;
    }

    private static String pieBucket(String distCat) {
        if (distCat.contains("光无源")) {
            return "光无源";
        }
        if (distCat.contains("机构")) {
            return "机构";
        }
        if ("DSP套片".equals(distCat)) {
            return "DSP套片";
        }
        if ("CHIP set".equals(distCat)) {
            return "CHIP set";
        }
        return "电子";
    }

    private static String pctText(long wan, long totalWan) {
        if (totalWan <= 0) {
            return "0%";
        }
        int pct = (int) Math.round(wan * 100.0 / totalWan);
        return pct + "%";
    }

    private static String firstNonEmpty(Object a, Object b) {
        String x = QuarterlyReportSyncUtil.text(a);
        return x.isEmpty() ? QuarterlyReportSyncUtil.text(b) : x;
    }

    static DistPair mapDist(String cat, String desc) {
        String c = cat == null ? "" : cat.trim();
        String d = desc == null ? "" : desc.trim();
        String upperD = d.toUpperCase(Locale.ROOT);

        if ("CHIP set".equalsIgnoreCase(c) || "PIC".equalsIgnoreCase(c) || upperD.contains("PIC")) {
            return new DistPair("CHIP set", "策略");
        }
        if (upperD.contains("DSP") || c.contains("DSP")) {
            return new DistPair("DSP套片", "策略");
        }
        if (c.contains("电子") || d.contains("电子")) {
            return new DistPair("电子", "策略");
        }
        if (d.contains("REC-FA") || d.contains("MT-FA") || d.contains("MT FA")) {
            return new DistPair("光无源-MT FA", "非策略");
        }
        if (d.contains("光无源组件（外协加工）") || "光无源组件".equals(d)) {
            return new DistPair("光无源-OB", "非策略");
        }
        if (c.contains("光无源") || d.contains("光无源")) {
            return new DistPair("光无源-其他", "非策略");
        }
        if (d.contains("锻造产品外壳")
                || d.contains("锌/铝合金产品外壳")
                || upperD.contains("HOUSING")
                || d.contains("HOUSING组装件")) {
            return new DistPair("机构-Housing", "非策略");
        }
        if ("机构".equals(c) || c.contains("机构") || "辅耗材".equals(c)) {
            return new DistPair("机构-其他", "非策略");
        }
        return new DistPair("电子", "策略");
    }

    static final class DistPair {
        final String distCat;
        final String strat;

        DistPair(String distCat, String strat) {
            this.distCat = distCat;
            this.strat = strat;
        }
    }

    private static final class ProjectAmt {
        final String name;
        final BigDecimal yuan;
        final boolean coherent;

        ProjectAmt(String name, BigDecimal yuan, boolean coherent) {
            this.name = name;
            this.yuan = yuan;
            this.coherent = coherent;
        }
    }

    private static final class RowToInsert {
        int sortNo;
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
