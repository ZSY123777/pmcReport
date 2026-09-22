package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** 投产计划 / 到料计划 / RD 需求周量（导出期算缺口用）?*/
public final class BnPeriodQtyValues {

    private final Map<String, BigDecimal> planByKey = new HashMap<>();
    private final Map<String, BigDecimal> arrivalByKey = new HashMap<>();
    private final Map<String, List<RdQtyRow>> rdRowsByPnPeriod = new HashMap<>();

    private BnPeriodQtyValues() {
    }

    public static BnPeriodQtyValues load(JdbcTemplate jdbc, String user) {
        BnPeriodQtyValues v = new BnPeriodQtyValues();
        v.loadPlan(jdbc, user);
        v.loadArrival(jdbc, user);
        v.loadRdOther(jdbc, user);
        return v;
    }

    public BigDecimal planWeek(String model, String process, String periodLabel) {
        return nz(planByKey.get(planKey(model, process, periodLabel)));
    }

    public BigDecimal arrival(String materialNo, String periodLabel) {
        return nz(arrivalByKey.get(arrivalKey(materialNo, periodLabel)));
    }

    public BigDecimal rdOther(String materialNo, String excludeModel, String periodLabel) {
        List<RdQtyRow> rows = rdRowsByPnPeriod.get(pnPeriodKey(materialNo, periodLabel));
        if (rows == null || rows.isEmpty()) {
            return BigDecimal.ZERO;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (RdQtyRow row : rows) {
            if (!str(excludeModel).equals(row.model)) {
                sum = sum.add(row.qty);
            }
        }
        return sum;
    }

    private void loadPlan(JdbcTemplate jdbc, String user) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc, 
                "SELECT ModelName, ProcessStage, PeriodLabel, QtyValue FROM dbo.BN_ProdPlan "
                        + "WHERE UploadUser=? AND PeriodLabel IS NOT NULL", user);
        for (Map<String, Object> row : rows) {
            String model = str(row.get("ModelName"));
            String proc = str(row.get("ProcessStage"));
            String label = BnPeriodUtil.canonicalPeriodLabel(str(row.get("PeriodLabel")));
            BigDecimal qty = dec(row.get("QtyValue"));
            if (label.isEmpty()) {
                continue;
            }
            planByKey.put(planKey(model, proc, label), qty);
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
            arrivalByKey.merge(arrivalKey(pn, label), dec(row.get("QtyValue")), BigDecimal::add);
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
            rdRowsByPnPeriod.computeIfAbsent(pnPeriodKey(pn, label), k -> new ArrayList<>())
                    .add(new RdQtyRow(model, dec(row.get("QtyValue"))));
        }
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

    private static BigDecimal nz(BigDecimal val) {
        return val == null ? BigDecimal.ZERO : val;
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

    private static final class RdQtyRow {
        final String model;
        final BigDecimal qty;

        RdQtyRow(String model, BigDecimal qty) {
            this.model = model;
            this.qty = qty;
        }
    }
}
