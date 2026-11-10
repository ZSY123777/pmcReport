package com.pva.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 研发价值分布 · 项目表：与查询页「分类汇总」同一套 Java 口径（含 enrich / rowProjectKey），
 * 覆盖 SQL 锁板写的金额行，避免与页面不一致。
 */
@Component
final class QuarterlyReportValueDistSync {

    private static final String PAGE = "研发价值分布";
    private static final int QUERY_LIMIT = 2_000_000;

    private final JdbcTemplate jdbcTemplate;
    private final PvaReportService pvaReportService;

    QuarterlyReportValueDistSync(JdbcTemplate jdbcTemplate, PvaReportService pvaReportService) {
        this.jdbcTemplate = jdbcTemplate;
        this.pvaReportService = pvaReportService;
    }

    void syncFromClassification(String versionNo) {
        String ver = versionNo == null ? "" : versionNo.trim();
        if (ver.length() != 6) {
            throw new IllegalArgumentException("versionNo 须为 YYYYMM");
        }
        PvaReportService.ReportData data = pvaReportService.queryForSystemSync("classificationSummary", ver);
        List<Map<String, Object>> lines = data == null ? null : data.rows;
        if (lines == null || lines.isEmpty()) {
            return;
        }

        Map<String, Amounts> named = new LinkedHashMap<>();
        Amounts other = new Amounts();
        Amounts coherent = new Amounts();
        Amounts grand = new Amounts();

        for (Map<String, Object> row : lines) {
            String proj = text(row.get("项目清单"));
            if (proj.isEmpty()) {
                continue;
            }
            if (proj.contains("汇总")) {
                continue;
            }
            if (isSectionTitle(proj)) {
                if ("合计".equals(proj) && level(row) == 1) {
                    grand = amountsFromRow(row);
                }
                continue;
            }
            int lv = level(row);
            String pg = text(row.get("产品组"));
            if (bucketCoherent(pg, proj)) {
                if (lv != 2) {
                    continue;
                }
            } else if (lv < 3) {
                continue;
            }
            if ("未匹配".equals(proj)) {
                continue;
            }
            Amounts a = amountsFromRow(row);
            if (bucketCoherent(pg, proj)) {
                coherent.add(a);
            } else if (bucketOther(pg, proj)) {
                other.add(a);
            } else {
                named.computeIfAbsent(proj, k -> new Amounts()).add(a);
            }
        }

        List<Map.Entry<String, Amounts>> ranked = new ArrayList<>(named.entrySet());
        ranked.sort(Comparator.comparingLong((Map.Entry<String, Amounts> e) -> e.getValue().total()).reversed());

        List<RowToInsert> inserts = new ArrayList<>();
        if (grand.inv > 0 || grand.opo > 0 || grand.wip > 0) {
            inserts.add(row(1020, "合计-库存", grand.inv, null));
            inserts.add(row(1021, "合计-OPO", grand.opo, null));
            inserts.add(row(1022, "合计-WIP", grand.wip, null));
        }

        int rn = 0;
        for (Map.Entry<String, Amounts> e : ranked) {
            if (++rn > 8) {
                other.add(e.getValue());
                continue;
            }
            String p = e.getKey();
            Amounts a = e.getValue();
            inserts.add(row(1100 + rn, "金额-库存", a.inv, p));
            inserts.add(row(1110 + rn, "金额-OPO", a.opo, p));
            inserts.add(row(1120 + rn, "金额-WIP", a.wip, p));
        }

        inserts.add(row(1180, "金额-库存", other.inv, "其他"));
        inserts.add(row(1181, "金额-OPO", other.opo, "其他"));
        inserts.add(row(1182, "金额-WIP", other.wip, "其他"));
        inserts.add(row(1190, "金额-库存", coherent.inv, "相干"));
        inserts.add(row(1191, "金额-OPO", coherent.opo, "相干"));
        inserts.add(row(1192, "金额-WIP", coherent.wip, "相干"));

        jdbcTemplate.update(
                "DELETE FROM dbo.PVA_QuarterlyReportSummary WHERE VersionNo = ? AND PageTitle = ? "
                        + "AND Title IN (N'金额-库存', N'金额-OPO', N'金额-WIP', "
                        + "N'合计-库存', N'合计-OPO', N'合计-WIP')",
                ver, PAGE);

        String sql =
                "INSERT INTO dbo.PVA_QuarterlyReportSummary "
                        + "(VersionNo, PageTitle, Title, ValueText, ValueAmt, Reason, ProjectName, ProductGroup, SortNo, UploadTime) "
                        + "VALUES (?, ?, ?, ?, ?, NULL, ?, NULL, ?, GETDATE())";
        for (RowToInsert r : inserts) {
            jdbcTemplate.update(
                    sql, ver, PAGE, r.title, Long.toString(r.wan), r.wan, r.projectName, r.sortNo);
        }
    }

    private static RowToInsert row(int sortNo, String title, long wan, String projectName) {
        return new RowToInsert(sortNo, title, wan, projectName);
    }

    private static boolean isSectionTitle(String proj) {
        return "非相干".equals(proj) || "相干".equals(proj) || "合计".equals(proj);
    }

    private static boolean bucketCoherent(String productGroup, String projectName) {
        return "相干".equals(productGroup) || "相干".equals(projectName);
    }

    private static boolean bucketOther(String productGroup, String projectName) {
        if (projectName.startsWith("成研")) {
            return true;
        }
        if ("研发公用项目".equals(projectName) || "I-TS预研".equals(projectName)) {
            return true;
        }
        if (productGroup.contains("其他") || productGroup.startsWith("成研") || "预研&其他".equals(productGroup)) {
            return true;
        }
        return false;
    }

    private static int level(Map<String, Object> row) {
        Object lv = row.get("_level");
        if (lv instanceof Number) {
            return ((Number) lv).intValue();
        }
        return 0;
    }

    private static Amounts amountsFromRow(Map<String, Object> row) {
        return new Amounts(wan(row, "库存总价值"), wan(row, "OPO价值"), wan(row, "WIP价值"));
    }

    private static long wan(Map<String, Object> row, String col) {
        return toWan(num(row.get(col)));
    }

    private static long toWan(BigDecimal yuan) {
        if (yuan == null || yuan.compareTo(BigDecimal.ZERO) == 0) {
            return 0L;
        }
        return yuan.divide(new BigDecimal("10000"), 0, RoundingMode.HALF_UP).longValue();
    }

    private static BigDecimal num(Object v) {
        if (v == null) {
            return BigDecimal.ZERO;
        }
        if (v instanceof BigDecimal) {
            return (BigDecimal) v;
        }
        if (v instanceof Number) {
            return BigDecimal.valueOf(((Number) v).doubleValue());
        }
        String s = String.valueOf(v).trim().replace(",", "");
        if (s.isEmpty() || "-".equals(s)) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    private static String text(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    private static final class Amounts {
        long inv;
        long opo;
        long wip;

        Amounts() {}

        Amounts(long inv, long opo, long wip) {
            this.inv = inv;
            this.opo = opo;
            this.wip = wip;
        }

        void add(Amounts o) {
            inv += o.inv;
            opo += o.opo;
            wip += o.wip;
        }

        long total() {
            return inv + opo + wip;
        }
    }

    private static final class RowToInsert {
        final int sortNo;
        final String title;
        final long wan;
        final String projectName;

        RowToInsert(int sortNo, String title, long wan, String projectName) {
            this.sortNo = sortNo;
            this.title = title;
            this.wan = wan;
            this.projectName = projectName;
        }
    }
}
