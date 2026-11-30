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
    /** 不区分版本的合计：Excel SUMIFS 只按 机种+料号 匹配，不筛版本，风险口径必须与之一致。 */
    private final Map<String, BigDecimal> qtyAllVerByKey = new HashMap<>();
    /** PeriodGroup + 规范化 PeriodLabel → RD总需求 Sheet 列号（与 BN_DemandSummary_Column.PeriodColNo 一致）。 */
    private final Map<String, Integer> rdExportColByGroupPeriod = new HashMap<>();
    private final Map<String, List<String>> modelsByBomPn = new LinkedHashMap<>();
    private final Map<String, String> versionByModelPn = new HashMap<>();
    private final Map<String, BigDecimal> qtyBomByModelPn = new HashMap<>();
    private final Map<String, BigDecimal> demandUsageByModelPn = new HashMap<>();

    private BnDemandSummaryValues() {
    }

    public static BnDemandSummaryValues load(JdbcTemplate jdbc) {
        return load(jdbc, null);
    }

    /**
     * @param uploadUser 非空时只加载「BOM 已有料号 × 投产计划已有机种」的需求汇总行，
     *                   把线上 143 万行降到 40 万级；单测传 null 走全量。
     */
    public static BnDemandSummaryValues load(JdbcTemplate jdbc, String uploadUser) {
        BnDemandSummaryValues v = new BnDemandSummaryValues();
        v.loadModelIndex(jdbc);
        v.loadPeriodColumnIndex(jdbc);
        v.loadRows(jdbc, uploadUser);
        return v;
    }

    /**
     * RD总需求（需求汇总导出版）上对应分配类型+期间的列号；无元数据时返回 0。
     */
    public int rdExportColFor(String periodGroup, String exportHeaderLabel) {
        if (periodGroup == null || periodGroup.isEmpty() || exportHeaderLabel == null || exportHeaderLabel.isEmpty()) {
            return 0;
        }
        String exportCanon = BnPeriodUtil.exportRangeLabel(
                BnPeriodUtil.normalizeStoredLabel(exportHeaderLabel));
        for (String key : new String[] {
                exportCanon,
                periodKey(exportHeaderLabel),
                BnPeriodUtil.repairCorruptedWeekRangeLabel(exportCanon)
        }) {
            Integer col = rdExportColByGroupPeriod.get(periodGroup + "\t" + key);
            if (col != null && col > 0) {
                return col;
            }
        }
        for (Map.Entry<String, Integer> e : rdExportColByGroupPeriod.entrySet()) {
            if (!e.getKey().startsWith(periodGroup + "\t")) {
                continue;
            }
            String dbLabel = e.getKey().substring(periodGroup.length() + 1);
            if (BnPeriodUtil.rangeLabelsMatch(dbLabel, exportCanon)) {
                return e.getValue();
            }
        }
        return 0;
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

    /** RD 需求汇总「需求用量」列（优先于 BOM 用量）。 */
    public BigDecimal demandUsageFor(String model, String bomPn) {
        BigDecimal u = demandUsageByModelPn.get(modelPnKey(model, bomPn));
        if (u != null) {
            return u;
        }
        return qtyBomFor(model, bomPn);
    }

    public boolean hasData() {
        return !qtyByKey.isEmpty();
    }

    /**
     * 分机种「其他机种」行：需求汇总「瓶颈分配-物料」列，除当前 Sheet 机种外、同料号（含大替代组各成员）周量之和。
     * 数值已是需求汇总单元格原值，不再乘 BOM 用量。
     */
    public BigDecimal otherModelsAllocAfter(String excludeModel, java.util.List<String> materialNos,
                                            String periodLabel) {
        return otherModelsQty(GROUP_BN_ALLOC, excludeModel, materialNos, periodLabel);
    }

    /** 除当前机种外，同料号（可多个替代料）在指定分配类型下的周量合计。 */
    public BigDecimal otherModelsQty(String periodGroup, String excludeModel, java.util.List<String> materialNos,
                                     String periodLabel) {
        java.util.Set<String> excludes = new java.util.LinkedHashSet<>();
        if (excludeModel != null && !excludeModel.isEmpty()) {
            excludes.add(str(excludeModel));
        }
        return otherModelsQty(periodGroup, excludes, materialNos, periodLabel);
    }

    /** 除 Sheet 内全部机种外，同料号周量合计（合并分机种表用）。 */
    public BigDecimal otherModelsQty(String periodGroup, java.util.Collection<String> excludeModels,
                                     java.util.List<String> materialNos, String periodLabel) {
        if (!hasData() || periodGroup == null || periodGroup.isEmpty()
                || materialNos == null || materialNos.isEmpty()) {
            return BigDecimal.ZERO;
        }
        java.util.Set<String> excludes = new java.util.LinkedHashSet<>();
        if (excludeModels != null) {
            for (String m : excludeModels) {
                if (m != null && !m.isEmpty()) {
                    excludes.add(str(m));
                }
            }
        }
        java.util.LinkedHashSet<String> models = new java.util.LinkedHashSet<>();
        for (String pn : materialNos) {
            if (pn == null || pn.isEmpty()) {
                continue;
            }
            models.addAll(modelsForBomPn(pn));
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (String model : models) {
            if (excludes.contains(model)) {
                continue;
            }
            for (String pn : materialNos) {
                if (pn == null || pn.isEmpty() || !modelsForBomPn(pn).contains(model)) {
                    continue;
                }
                String ver = versionFor(model, pn);
                sum = sum.add(qty(periodGroup, model, pn, ver, periodLabel));
            }
        }
        return sum;
    }

    /**
     * 期间列数值为料号需求量（与 RD 总需求一致，上传时已含用量）；汇总总需求另乘 (1+报废率)，不乘 BOM。
     *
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

    /**
     * 不区分版本的周量：与导出周列 SUMIFS（机种+料号）完全一致，风险判定必须用这个。
     */
    public BigDecimal qtyAllVersions(String periodGroup, String model, String bomPn, String periodLabel) {
        if (periodGroup == null || periodGroup.isEmpty() || bomPn == null || bomPn.isEmpty()) {
            return BigDecimal.ZERO;
        }
        BigDecimal val = qtyAllVerByKey.get(lookupKeyNoVer(periodGroup, model, bomPn, periodLabel));
        return val == null ? BigDecimal.ZERO : val;
    }

    private void loadModelIndex(JdbcTemplate jdbc) {
        if (!tableExists(jdbc, "BN_DemandSummary")) {
            return;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT DISTINCT RowNo, ModelName, BomMaterialNo, VersionRev, QtyBom, DemandUsage "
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
            BigDecimal demandUsage = dec(row.get("DemandUsage"));
            if (demandUsage != null) {
                demandUsageByModelPn.put(key, demandUsage);
            }
            modelsByBomPn.computeIfAbsent(pn, k -> new ArrayList<>()).add(model);
        }
    }

    private void loadPeriodColumnIndex(JdbcTemplate jdbc) {
        if (!tableExists(jdbc, "BN_DemandSummary_Column")) {
            return;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT PeriodColNo, PeriodGroup, PeriodLabel, ColKind FROM dbo.BN_DemandSummary_Column "
                        + "WHERE ColKind<>'FIXED' ORDER BY PeriodColNo");
        for (DemandSummaryExportLayout.ExportCol ec : DemandSummaryExportLayout.build(rows)) {
            if (ec.isGap() || ec.group.isEmpty() || ec.label.isEmpty()) {
                continue;
            }
            if ("MC".equals(ec.kind) || "SKIP".equals(ec.kind)) {
                continue;
            }
            indexRdExportCol(ec.group, ec.label, ec.exportCol);
        }
    }

    private void indexRdExportCol(String periodGroup, String dbLabel, int colNo) {
        String canon = BnPeriodUtil.canonicalPeriodLabel(dbLabel);
        putRdColAlias(periodGroup, canon, colNo);
        putRdColAlias(periodGroup, BnPeriodUtil.exportRangeLabel(dbLabel), colNo);
        putRdColAlias(periodGroup, BnPeriodUtil.repairCorruptedWeekRangeLabel(canon), colNo);
        putRdColAlias(periodGroup, periodKey(dbLabel), colNo);
    }

    private void putRdColAlias(String periodGroup, String labelKey, int colNo) {
        if (labelKey == null || labelKey.isEmpty()) {
            return;
        }
        rdExportColByGroupPeriod.put(periodGroup + "\t" + labelKey, colNo);
    }

    private void loadRows(JdbcTemplate jdbc, String uploadUser) {
        if (!tableExists(jdbc, "BN_DemandSummary")) {
            return;
        }
        // BN_DemandSummary 线上 143 万行，整表拉回 Java 要 150+ 秒。
        // 导出 RD总需求 sheet 的行范围是：料号 ∈ 投产计划机种的 BOM，机种不限（见 DemandSummaryExporter.loadRdPayload）。
        // Java 侧必须完全一致 —— 若再加 ModelName IN 投产机种，其他机种的需求会被丢掉，
        // 导致汇总/机种缺口偏正（看起来不缺料）、风险判空、瓶颈汇总漏收录。
        boolean scope = uploadUser != null && !uploadUser.isEmpty();
        String sql = "SELECT ModelName, BomMaterialNo, VersionRev, PeriodGroup, PeriodLabel, QtyValue "
                + "FROM dbo.BN_DemandSummary "
                + "WHERE PeriodGroup IN (?, ?) AND QtyValue IS NOT NULL "
                + "AND BomMaterialNo IS NOT NULL AND LTRIM(RTRIM(BomMaterialNo))<>''";
        List<Map<String, Object>> rows;
        if (scope) {
            rows = jdbc.queryForList(sql
                            + " AND BomMaterialNo IN (SELECT MaterialNo FROM dbo.BN_BomList"
                            + " WHERE UploadUser=? AND ModelName IN"
                            + " (SELECT ModelName FROM dbo.BN_ProdPlan WHERE UploadUser=?))",
                    GROUP_OPTICAL_DP, GROUP_BN_ALLOC, uploadUser, uploadUser);
        } else {
            rows = jdbc.queryForList(sql, GROUP_OPTICAL_DP, GROUP_BN_ALLOC);
        }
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
            qtyByKey.merge(lookupKey(group, model, pn, ver, label), qty, BigDecimal::add);
            qtyAllVerByKey.merge(lookupKeyNoVer(group, model, pn, label), qty, BigDecimal::add);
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
