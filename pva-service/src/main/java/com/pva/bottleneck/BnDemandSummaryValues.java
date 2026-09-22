package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 瓶颈汇总机种行周量：从单独上传的「需求汇总」按 机种+BOM料号+版本+分配类型+期间 取值。
 */
public final class BnDemandSummaryValues {

    public static final String GROUP_OPTICAL_DP = "光学投产-DP";
    public static final String GROUP_BN_ALLOC = "瓶颈分配-物料";

    private final Map<String, BigDecimal> qtyByKey = new HashMap<>();
    private final Map<String, BigDecimal> qtyByKeyNoVer = new HashMap<>();
    private final Map<String, List<String>> modelsByBomPn = new LinkedHashMap<>();
    private final Map<String, String> versionByModelPn = new HashMap<>();
    private final Map<String, BigDecimal> qtyBomByModelPn = new HashMap<>();

    private BnDemandSummaryValues() {
    }

    public static BnDemandSummaryValues load(JdbcTemplate jdbc) {
        BnDemandSummaryValues v = new BnDemandSummaryValues();
        v.loadModelIndex(jdbc);
        v.loadRows(jdbc);
        return v;
    }

    /** 需求汇总中该 BOM 料号关联的全部机种（按需求汇总行序，非仅投产计划机种）。 */
    public List<String> modelsForBomPn(String bomPn) {
        if (bomPn == null || bomPn.isEmpty()) {
            return List.of();
        }
        List<String> models = modelsByBomPn.get(bomPn);
        return models == null ? List.of() : List.copyOf(models);
    }

    public String versionFor(String model, String bomPn) {
        return versionByModelPn.getOrDefault(modelPnKey(model, bomPn), "");
    }

    public BigDecimal qtyBomFor(String model, String bomPn) {
        return qtyBomByModelPn.get(modelPnKey(model, bomPn));
    }

    public boolean hasData() {
        return !qtyByKey.isEmpty();
    }

    /**
     * @param periodGroup {@link #GROUP_OPTICAL_DP} 或 {@link #GROUP_BN_ALLOC}
     */
    public BigDecimal qty(String periodGroup, String model, String bomPn, String versionRev, String periodLabel) {
        if (periodGroup == null || periodGroup.isEmpty() || bomPn == null || bomPn.isEmpty()) {
            return BigDecimal.ZERO;
        }
        String key = lookupKey(periodGroup, model, bomPn, versionRev, periodLabel);
        BigDecimal val = qtyByKey.get(key);
        if (val != null) {
            return val;
        }
        if (versionRev != null && !versionRev.isEmpty()) {
            val = qtyByKeyNoVer.get(lookupKeyNoVer(periodGroup, model, bomPn, periodLabel));
            if (val != null) {
                return val;
            }
        }
        return BigDecimal.ZERO;
    }

    private void loadModelIndex(JdbcTemplate jdbc) {
        if (!tableExists(jdbc, "BN_DemandSummary")) {
            return;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT DISTINCT RowNo, ModelName, BomMaterialNo, VersionRev, QtyBom "
                        + "FROM dbo.BN_DemandSummary "
                        + "WHERE BomMaterialNo IS NOT NULL AND LTRIM(RTRIM(BomMaterialNo))<>'' "
                        + "AND ModelName IS NOT NULL AND LTRIM(RTRIM(ModelName))<>'' "
                        + "ORDER BY RowNo, ModelName");
        for (Map<String, Object> row : rows) {
            String model = str(row.get("ModelName"));
            String pn = str(row.get("BomMaterialNo"));
            if (model.isEmpty() || pn.isEmpty()) {
                continue;
            }
            String key = modelPnKey(model, pn);
            if (versionByModelPn.containsKey(key)) {
                continue;
            }
            versionByModelPn.put(key, str(row.get("VersionRev")));
            BigDecimal qtyBom = dec(row.get("QtyBom"));
            if (qtyBom != null) {
                qtyBomByModelPn.put(key, qtyBom);
            }
            modelsByBomPn.computeIfAbsent(pn, k -> new ArrayList<>()).add(model);
        }
    }

    private void loadRows(JdbcTemplate jdbc) {
        if (!tableExists(jdbc, "BN_DemandSummary")) {
            return;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT ModelName, BomMaterialNo, VersionRev, PeriodGroup, PeriodLabel, QtyValue "
                        + "FROM dbo.BN_DemandSummary "
                        + "WHERE PeriodGroup IN (?, ?) AND QtyValue IS NOT NULL "
                        + "AND BomMaterialNo IS NOT NULL AND LTRIM(RTRIM(BomMaterialNo))<>''",
                GROUP_OPTICAL_DP, GROUP_BN_ALLOC);
        for (Map<String, Object> row : rows) {
            String group = str(row.get("PeriodGroup"));
            String model = str(row.get("ModelName"));
            String pn = str(row.get("BomMaterialNo"));
            String ver = str(row.get("VersionRev"));
            String label = str(row.get("PeriodLabel"));
            BigDecimal qty = dec(row.get("QtyValue"));
            if (group.isEmpty() || pn.isEmpty() || label.isEmpty() || qty == null) {
                continue;
            }
            String key = lookupKey(group, model, pn, ver, label);
            qtyByKey.merge(key, qty, BigDecimal::add);
            String keyNoVer = lookupKeyNoVer(group, model, pn, label);
            if (qtyByKeyNoVer.containsKey(keyNoVer)) {
                qtyByKeyNoVer.put(keyNoVer, null);
            } else {
                qtyByKeyNoVer.put(keyNoVer, qty);
            }
        }
    }

    static String lookupKey(String periodGroup, String model, String bomPn, String versionRev, String periodLabel) {
        return str(periodGroup) + "\t" + str(model) + "\t" + str(bomPn) + "\t" + str(versionRev) + "\t"
                + periodKey(periodLabel);
    }

    static String lookupKeyNoVer(String periodGroup, String model, String bomPn, String periodLabel) {
        return str(periodGroup) + "\t" + str(model) + "\t" + str(bomPn) + "\t" + periodKey(periodLabel);
    }

    private static String modelPnKey(String model, String bomPn) {
        return str(model) + "\t" + str(bomPn);
    }

    static String periodKey(String label) {
        if (label == null || label.isEmpty()) {
            return "";
        }
        if (BnPeriodUtil.isMonthLabel(label)) {
            LocalDate month = BnPeriodUtil.parseStoredMonthLabel(label);
            if (month != null) {
                return BnPeriodUtil.formatChineseMonth(month);
            }
        }
        return BnPeriodUtil.rangeMatchKey(label);
    }

    private static boolean tableExists(JdbcTemplate jdbc, String table) {
        try {
            Integer n = jdbc.queryForObject(
                    "SELECT COUNT(1) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='dbo' AND TABLE_NAME=?",
                    Integer.class, table);
            return n != null && n > 0;
        } catch (Exception ex) {
            return false;
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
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
}
