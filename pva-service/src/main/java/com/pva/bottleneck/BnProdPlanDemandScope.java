package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 投产计划机种 → BOM 料号；用于从需求汇总筛 RD 总需求行。 */
final class BnProdPlanDemandScope {

    private BnProdPlanDemandScope() {
    }

    static Set<String> planModelNames(JdbcTemplate jdbc, String uploadUser) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc,
                "SELECT DISTINCT ModelName FROM dbo.BN_ProdPlan WHERE UploadUser=? "
                        + "AND ModelName IS NOT NULL AND LTRIM(RTRIM(ModelName))<>''", uploadUser);
        Set<String> models = new LinkedHashSet<>();
        for (Map<String, Object> row : rows) {
            models.add(str(row.get("ModelName")));
        }
        return models;
    }

    /** 投产计划各机种 BOM 料号（去重）。 */
    static Set<String> bomMaterialNosForPlanModels(JdbcTemplate jdbc, String uploadUser, Set<String> planModels) {
        if (planModels == null || planModels.isEmpty()) {
            return Set.of();
        }
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc,
                "SELECT ModelName, MaterialNo FROM dbo.BN_BomList WHERE UploadUser=? "
                        + "AND MaterialNo IS NOT NULL AND LTRIM(RTRIM(MaterialNo))<>''", uploadUser);
        Set<String> bomPns = new HashSet<>();
        for (Map<String, Object> row : rows) {
            String model = str(row.get("ModelName"));
            if (!planModels.contains(model)) {
                continue;
            }
            String pn = str(row.get("MaterialNo"));
            if (!pn.isEmpty()) {
                bomPns.add(pnKey(pn));
            }
        }
        return bomPns;
    }

    static String pnKey(String pn) {
        if (pn == null) {
            return "";
        }
        String s = pn.trim().toUpperCase(Locale.ROOT);
        s = s.replace('－', '-');
        return s.replace(" ", "");
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
