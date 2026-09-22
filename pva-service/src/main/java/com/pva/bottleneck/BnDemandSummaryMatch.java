package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 投产计划机种与需求汇总机种对齐检查?*/
public final class BnDemandSummaryMatch {

    private BnDemandSummaryMatch() {
    }

    /**
     * 返回投产计划中有、但需求汇总中找不到的机种（保持投产计划顺序、去重）?
     */
    public static List<String> unmatchedProdPlanModels(JdbcTemplate jdbc, String uploadUser) {
        List<String> planModels = loadProdPlanModels(jdbc, uploadUser);
        if (planModels.isEmpty()) {
            return List.of();
        }
        Set<String> demandModels = loadDemandSummaryModels(jdbc);
        List<String> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (String model : planModels) {
            if (model.isEmpty() || !seen.add(model)) {
                continue;
            }
            if (!demandModels.contains(model)) {
                out.add(model);
            }
        }
        return out;
    }

    private static List<String> loadProdPlanModels(JdbcTemplate jdbc, String uploadUser) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc, 
                "SELECT DISTINCT ModelName FROM dbo.BN_ProdPlan "
                        + "WHERE UploadUser=? AND ModelName IS NOT NULL AND LTRIM(RTRIM(ModelName))<>'' "
                        + "ORDER BY ModelName",
                uploadUser);
        List<String> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            out.add(String.valueOf(row.get("ModelName")).trim());
        }
        return out;
    }

    private static Set<String> loadDemandSummaryModels(JdbcTemplate jdbc) {
        if (!tableExists(jdbc, "BN_DemandSummary")) {
            return Set.of();
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT DISTINCT ModelName FROM dbo.BN_DemandSummary "
                        + "WHERE ModelName IS NOT NULL AND LTRIM(RTRIM(ModelName))<>''");
        Set<String> out = new LinkedHashSet<>();
        for (Map<String, Object> row : rows) {
            out.add(String.valueOf(row.get("ModelName")).trim());
        }
        return out;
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
}
