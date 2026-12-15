package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** 投产计划 / 到料计划 / RD 需求周量（导出期算缺口用） */
public final class BnPeriodQtyValues {

    private final Map<String, BigDecimal> planByKey = new HashMap<>();
    /** 与组头 {@link BnFormulaBuilder#planWeekRef} 一致：按投产计划 RowNo，不按机种+制程累加。 */
    private final Map<String, BigDecimal> planByRowPeriod = new HashMap<>();
    private final Map<String, BigDecimal> arrivalByKey = new HashMap<>();
    private final Map<String, List<RdQtyRow>> rdRowsByPnPeriod = new HashMap<>();

    private BnPeriodQtyValues() {
    }

    public static BnPeriodQtyValues load(JdbcTemplate jdbc, String user) {
        BnPeriodQtyValues v = new BnPeriodQtyValues();
        if (jdbc.getDataSource() == null) {
            v.loadPlan(jdbc, user);
            v.loadArrival(jdbc, user);
            v.loadRdOther(jdbc, user);
            return v;
        }
        CompletableFuture<Void> plan = BnExportPrefetch.runAsync(() -> v.loadPlan(jdbc, user));
        CompletableFuture<Void> arrival = BnExportPrefetch.runAsync(() -> v.loadArrival(jdbc, user));
        CompletableFuture<Void> rd = BnExportPrefetch.runAsync(() -> v.loadRdOther(jdbc, user));
        CompletableFuture.allOf(plan, arrival, rd).join();
        return v;
    }

    public BigDecimal planWeek(String model, String process, String periodLabel) {
        BigDecimal v = lookupPlan(model, process, periodLabel);
        if (v != null) {
            return v;
        }
        String resolved = BnOutLayout.resolvePlanProc(process);
        if (!resolved.equals(process)) {
            v = lookupPlan(model, resolved, periodLabel);
            if (v != null) {
                return v;
            }
        }
        return BigDecimal.ZERO;
    }

    /** 组头引用的单行投产计划周量；无 RowNo 数据时返回 null。 */
    public BigDecimal planWeekAtRow(int planExcelRow, String periodLabel) {
        if (planExcelRow <= 0) {
            return null;
        }
        for (String periodKey : periodKeys(periodLabel)) {
            BigDecimal v = planByRowPeriod.get(rowPeriodKey(planExcelRow, periodKey));
            if (v != null) {
                return v;
            }
        }
        return null;
    }

    public BigDecimal arrival(String materialNo, String periodLabel) {
        for (String periodKey : periodKeys(periodLabel)) {
            BigDecimal v = arrivalByKey.get(arrivalKey(materialNo, periodKey));
            if (v != null) {
                return v;
            }
        }
        return BigDecimal.ZERO;
    }

    public BigDecimal rdOther(String materialNo, String excludeModel, String periodLabel) {
        return rdOther(materialNo, excludeModel == null || excludeModel.isEmpty()
                ? java.util.Set.of()
                : java.util.Set.of(str(excludeModel)), periodLabel);
    }

    /** 除 Sheet 内全部机种外的 RD 周需求（合并分机种表）。 */
    public BigDecimal rdOther(String materialNo, java.util.Collection<String> excludeModels, String periodLabel) {
        java.util.Set<String> excludes = new java.util.HashSet<>();
        if (excludeModels != null) {
            for (String m : excludeModels) {
                if (m != null && !m.isEmpty()) {
                    excludes.add(str(m));
                }
            }
        }
        for (String periodKey : periodKeys(periodLabel)) {
            List<RdQtyRow> rows = rdRowsByPnPeriod.get(pnPeriodKey(materialNo, periodKey));
            if (rows == null || rows.isEmpty()) {
                continue;
            }
            BigDecimal sum = BigDecimal.ZERO;
            for (RdQtyRow row : rows) {
                if (!excludes.contains(row.model)) {
                    sum = sum.add(row.qty);
                }
            }
            return sum;
        }
        return BigDecimal.ZERO;
    }

    private BigDecimal lookupPlan(String model, String process, String periodLabel) {
        for (String periodKey : periodKeys(periodLabel)) {
            BigDecimal v = planByKey.get(planKey(model, process, periodKey));
            if (v != null) {
                return v;
            }
        }
        return null;
    }

    private void loadPlan(JdbcTemplate jdbc, String user) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc,
                "SELECT RowNo, ModelName, ProcessStage, PeriodLabel, QtyValue FROM dbo.BN_ProdPlan "
                        + "WHERE UploadUser=? AND PeriodLabel IS NOT NULL", user);
        for (Map<String, Object> row : rows) {
            String model = str(row.get("ModelName"));
            String proc = str(row.get("ProcessStage"));
            String label = BnPeriodUtil.canonicalPeriodLabel(str(row.get("PeriodLabel")));
            BigDecimal qty = dec(row.get("QtyValue"));
            if (label.isEmpty()) {
                continue;
            }
            putPlanAliases(model, proc, label, qty);
            int rowNo = intVal(row.get("RowNo"));
            if (rowNo > 0) {
                int excelRow = BnSourceCols.PLAN_DATA_START + rowNo - 1;
                putPlanRowAliases(excelRow, label, qty);
            }
        }
    }

    private void loadArrival(JdbcTemplate jdbc, String user) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc,
                "SELECT MaterialNo, PeriodLabel, QtyValue FROM dbo.BN_ArrivalPlan "
                        + "WHERE UploadUser=? AND PeriodLabel IS NOT NULL", user);
        for (Map<String, Object> row : rows) {
            String pn = str(row.get("MaterialNo"));
            String label = BnPeriodUtil.canonicalPeriodLabel(str(row.get("PeriodLabel")));
            if (pn.isEmpty() || label.isEmpty()) {
                continue;
            }
            putArrivalAliases(pn, label, dec(row.get("QtyValue")));
        }
    }

    /**
     * 飞书共享到料（{@link BnArrivalFromBitable}）替换上传到料后，缺口/风险计算改用同一份。
     * 与表内「到料计划」Sheet 必须同源，否则「进了瓶颈汇总但备注公式算不出风险」。
     *
     * @param arrivalRows     RowNo + MaterialNo 行映射
     * @param arrivalQty      「RowNo\t周期标签」→ 数量
     */
    void overrideArrival(List<Map<String, Object>> arrivalRows, Map<String, BigDecimal> arrivalQty) {
        if (arrivalRows == null || arrivalQty == null) {
            return;
        }
        Map<Integer, String> pnByRowNo = new HashMap<>();
        for (Map<String, Object> row : arrivalRows) {
            String pn = str(row.get("MaterialNo"));
            if (!pn.isEmpty()) {
                pnByRowNo.put(intVal(row.get("RowNo")), pn);
            }
        }
        arrivalByKey.clear();
        for (Map.Entry<String, BigDecimal> e : arrivalQty.entrySet()) {
            String key = e.getKey();
            int tab = key.indexOf('\t');
            if (tab <= 0) {
                continue;
            }
            String pn = pnByRowNo.get(intVal(key.substring(0, tab)));
            if (pn == null || pn.isEmpty()) {
                continue;
            }
            putArrivalAliases(pn, key.substring(tab + 1), e.getValue());
        }
    }

    private void loadRdOther(JdbcTemplate jdbc, String user) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc,
                "SELECT ModelName, BomMaterialNo, PeriodLabel, QtyValue FROM dbo.BN_RdDemand "
                        + "WHERE UploadUser=? AND PeriodLabel IS NOT NULL", user);
        for (Map<String, Object> row : rows) {
            String model = str(row.get("ModelName"));
            String pn = str(row.get("BomMaterialNo"));
            String label = BnPeriodUtil.canonicalPeriodLabel(str(row.get("PeriodLabel")));
            if (pn.isEmpty() || label.isEmpty()) {
                continue;
            }
            for (String periodKey : periodKeys(label)) {
                rdRowsByPnPeriod.computeIfAbsent(pnPeriodKey(pn, periodKey), k -> new ArrayList<>())
                        .add(new RdQtyRow(model, dec(row.get("QtyValue"))));
            }
        }
    }

    private void putPlanAliases(String model, String proc, String label, BigDecimal qty) {
        for (String periodKey : periodKeys(label)) {
            planByKey.merge(planKey(model, proc, periodKey), qty, BigDecimal::add);
        }
    }

    private void putPlanRowAliases(int rowNo, String label, BigDecimal qty) {
        for (String periodKey : periodKeys(label)) {
            planByRowPeriod.put(rowPeriodKey(rowNo, periodKey), qty);
        }
    }

    private static String rowPeriodKey(int rowNo, String periodLabel) {
        return rowNo + "\t" + periodLabel;
    }

    private void putArrivalAliases(String pn, String label, BigDecimal qty) {
        for (String periodKey : periodKeys(label)) {
            arrivalByKey.merge(arrivalKey(pn, periodKey), qty, BigDecimal::add);
        }
    }

    static List<String> periodKeys(String periodLabel) {
        String canon = BnPeriodUtil.canonicalPeriodLabel(str(periodLabel));
        String match = BnPeriodUtil.rangeMatchKey(periodLabel);
        List<String> keys = new ArrayList<>(2);
        if (!canon.isEmpty()) {
            keys.add(canon);
        }
        if (!match.isEmpty() && !match.equals(canon)) {
            keys.add(match);
        }
        return keys;
    }

    private static String pnPeriodKey(String materialNo, String periodLabel) {
        return str(materialNo) + "\t" + periodLabel;
    }

    private static String planKey(String model, String process, String periodLabel) {
        return str(model) + "\t" + str(process) + "\t" + periodLabel;
    }

    private static String arrivalKey(String materialNo, String periodLabel) {
        return str(materialNo) + "\t" + periodLabel;
    }

    private static BigDecimal dec(Object o) {
        if (o == null) {
            return BigDecimal.ZERO;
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
            return BigDecimal.ZERO;
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static int intVal(Object o) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(o).trim());
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    private static final class RdQtyRow {
        final String model;
        final BigDecimal qty;

        RdQtyRow(String model, BigDecimal qty) {
            this.model = model;
            this.qty = qty;
        }
    }
}
