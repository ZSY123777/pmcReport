package com.pva.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 分类汇总行 → 研发价值分布 / OPO TOP 桶：与查询页分类汇总 + BuildProc #ValDistAgg 一致。
 * TOP8 名项目 +「其他」桶（公用/成研/未匹配等）+「相干」桶；不把第 9 名及以后并入「其他」。
 */
final class QuarterlyReportClassificationBuckets {

    private QuarterlyReportClassificationBuckets() {}

    static OpoTopBuckets aggregateOpoForTop10(List<Map<String, Object>> lines) {
        Map<String, BigDecimal> named = new LinkedHashMap<>();
        BigDecimal otherYuan = BigDecimal.ZERO;
        BigDecimal coherentYuan = BigDecimal.ZERO;
        if (lines == null) {
            return new OpoTopBuckets(named, otherYuan, coherentYuan);
        }
        for (Map<String, Object> row : lines) {
            String proj = QuarterlyReportSyncUtil.text(row.get("项目清单"));
            if (proj.isEmpty() || proj.contains("汇总")) {
                continue;
            }
            if (isSectionTitle(proj)) {
                continue;
            }
            int lv = outlineLevel(row);
            String pg = QuarterlyReportSyncUtil.text(row.get("产品组"));
            if (bucketCoherent(pg, proj)) {
                if (lv != 2) {
                    continue;
                }
            } else if (lv < 3) {
                continue;
            }
            BigDecimal opo = QuarterlyReportSyncUtil.num(row.get("OPO价值"));
            if (opo.compareTo(BigDecimal.ZERO) == 0) {
                continue;
            }
            if (bucketCoherent(pg, proj)) {
                coherentYuan = coherentYuan.add(opo);
            } else if (bucketOther(pg, proj)) {
                otherYuan = otherYuan.add(opo);
            } else {
                named.merge(proj, opo, BigDecimal::add);
            }
        }
        return new OpoTopBuckets(named, otherYuan, coherentYuan);
    }

    static List<Map.Entry<String, BigDecimal>> topNamedByOpo(OpoTopBuckets buckets, int limit) {
        List<Map.Entry<String, BigDecimal>> ranked = new ArrayList<>(buckets.named.entrySet());
        ranked.sort(Comparator.comparing((Map.Entry<String, BigDecimal> e) -> e.getValue()).reversed());
        if (ranked.size() <= limit) {
            return ranked;
        }
        return ranked.subList(0, limit);
    }

    static boolean isSectionTitle(String proj) {
        return "非相干".equals(proj) || "相干".equals(proj) || "合计".equals(proj);
    }

    /** 与 ValueDist / BuildProc #ValDistAgg 一致。 */
    static boolean bucketCoherent(String productGroup, String projectName) {
        return "相干".equals(productGroup) || "相干".equals(projectName);
    }

  /** 与 BuildProc：未匹配/成研/公用/清单组「其他」等归入「其他」，不参与 TOP 名项排序。 */
    static boolean bucketOther(String productGroup, String projectName) {
        if (projectName.isEmpty()) {
            return true;
        }
        if ("未匹配".equals(projectName) || "NA".equalsIgnoreCase(projectName) || "N/A".equalsIgnoreCase(projectName)) {
            return true;
        }
        if (projectName.startsWith("成研")) {
            return true;
        }
        if ("研发公用项目".equals(projectName) || "I-TS预研".equals(projectName)) {
            return true;
        }
        String pg = QuarterlyReportSyncUtil.text(productGroup);
        if (pg.contains("其他") || pg.startsWith("成研") || "预研&其他".equals(pg) || "其他".equals(pg)) {
            return true;
        }
        return false;
    }

    static int outlineLevel(Map<String, Object> row) {
        Object lv = row.get("_level");
        if (lv instanceof Number) {
            return ((Number) lv).intValue();
        }
        return 0;
    }

    static final class OpoTopBuckets {
        final Map<String, BigDecimal> named;
        final BigDecimal otherYuan;
        final BigDecimal coherentYuan;

        OpoTopBuckets(Map<String, BigDecimal> named, BigDecimal otherYuan, BigDecimal coherentYuan) {
            this.named = named;
            this.otherYuan = otherYuan;
            this.coherentYuan = coherentYuan;
        }
    }
}
