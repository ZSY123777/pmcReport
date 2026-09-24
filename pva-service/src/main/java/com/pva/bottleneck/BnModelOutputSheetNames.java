package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 分机种输出 Sheet 名：与 {@link BnIntegrateExporter} 一致，来自投产计划 SheetTitle（≤31 字）。 */
public final class BnModelOutputSheetNames {

    private BnModelOutputSheetNames() {
    }

    /** 当前用户允许读写备注的机种 Sheet 名（不含 9 张原始表、瓶颈汇总）。 */
    public static Set<String> allowedFromProdPlan(JdbcTemplate jdbc, String uploadUser) {
        List<String> models = loadModelsInExportOrder(jdbc, uploadUser);
        Map<String, String> titleByModel = loadSheetTitleByModel(jdbc, uploadUser);
        Set<String> used = new LinkedHashSet<>();
        Set<String> allowed = new LinkedHashSet<>();
        for (String model : models) {
            String title = titleByModel.get(model);
            String base = title == null || title.isEmpty()
                    ? BnExcelRef.sheetNameForModel(model)
                    : BnExcelRef.sheetNameForModel(title);
            allowed.add(BnSheetExtraStore.normalizeSheetName(uniqueAmong(used, base)));
        }
        return allowed;
    }

    /** 在已占用名集合上分配唯一 Sheet 名（Excel 最长 31，冲突加 _2/_3…）。 */
    public static String uniqueAmong(Set<String> used, String base) {
        String name = base == null ? "" : base;
        int suffix = 2;
        while (used.contains(name)) {
            String tail = "_" + suffix++;
            int max = 31 - tail.length();
            String prefix = base.length() > max ? base.substring(0, max) : base;
            name = prefix + tail;
        }
        used.add(name);
        return name;
    }

    private static List<String> loadModelsInExportOrder(JdbcTemplate jdbc, String user) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc,
                "SELECT DISTINCT ModelName FROM dbo.BN_ProdPlan "
                        + "WHERE UploadUser=? AND ModelName IS NOT NULL AND LTRIM(RTRIM(ModelName))<>'' "
                        + "ORDER BY ModelName", user);
        List<String> models = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            models.add(String.valueOf(row.get("ModelName")).trim());
        }
        return models;
    }

    private static Map<String, String> loadSheetTitleByModel(JdbcTemplate jdbc, String user) {
        Map<String, String> map = new LinkedHashMap<>();
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc,
                "SELECT ModelName, MAX(SheetTitle) AS SheetTitle FROM dbo.BN_ProdPlan "
                        + "WHERE UploadUser=? AND SheetTitle IS NOT NULL AND LTRIM(RTRIM(SheetTitle))<>'' "
                        + "GROUP BY ModelName", user);
        for (Map<String, Object> row : rows) {
            map.put(String.valueOf(row.get("ModelName")).trim(), String.valueOf(row.get("SheetTitle")).trim());
        }
        return map;
    }
}
