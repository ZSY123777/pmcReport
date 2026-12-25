package com.pva.mrp;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 制程参数宽表：一行 = 项目组 × 制程，周次横向展开（与计划输入一致）。 */
final class MrpRoutingSheetGridBuilder {

    private MrpRoutingSheetGridBuilder() {
    }

    /** 周次列：从库里的 time_label 去重按日期排序。 */
    static List<Map<String, Object>> loadWeeks(JdbcTemplate jdbc, String batch) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT time_label, MIN(bucket_start) AS bucket_start FROM dbo.mrp_routing"
                        + " WHERE upload_batch = ? AND time_label IS NOT NULL"
                        + " GROUP BY time_label ORDER BY MIN(bucket_start)",
                batch);
        List<Map<String, Object>> weeks = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> w = new LinkedHashMap<>();
            String label = r.get("time_label") == null ? "" : String.valueOf(r.get("time_label")).trim();
            w.put("key", label);
            w.put("label", label);
            Object bs = r.get("bucket_start");
            w.put("bucket_start", bs == null ? null : String.valueOf(bs));
            weeks.add(w);
        }
        return weeks;
    }

    /** 当前最新批次号。 */
    static String latestBatch(JdbcTemplate jdbc) {
        try {
            List<String> list = jdbc.query(
                    "SELECT TOP 1 upload_batch FROM dbo.mrp_routing"
                            + " WHERE upload_batch IS NOT NULL ORDER BY updated_at DESC",
                    (rs, rowNum) -> rs.getString(1));
            return list.isEmpty() ? null : list.get(0);
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 展开行：按 机种 + 项目名称 + 项目代码 + 组内行序 分组，固定列取该组首行，周格填 yield_rate。
     */
    static List<Map<String, Object>> buildRows(JdbcTemplate jdbc, String batch, String projectCode,
            List<Map<String, Object>> weeks) {
        MrpRoutingSchema.ensureProcessPlant(jdbc);
        List<Object> params = new ArrayList<>();
        StringBuilder where = new StringBuilder(" WHERE upload_batch = ?");
        params.add(batch);
        if (StringUtils.hasText(projectCode)) {
            where.append(" AND project_code LIKE ?");
            params.add("%" + projectCode.trim() + "%");
        }
        List<Map<String, Object>> cells = jdbc.queryForList(
                "SELECT project_code, row_ord, machine_model, project_name, pc, prev_process,"
                        + " main_process, process_end_part, process_plant, cycle_weeks, time_label, yield_rate"
                        + " FROM dbo.mrp_routing" + where
                        + " ORDER BY project_code, machine_model, project_name, row_ord, bucket_start",
                params.toArray());

        Map<String, Map<String, Object>> byGroup = new LinkedHashMap<>();
        Map<String, Map<String, String>> cellMap = new LinkedHashMap<>();
        for (Map<String, Object> c : cells) {
            String code = c.get("project_code") == null ? "" : String.valueOf(c.get("project_code"));
            String model = c.get("machine_model") == null ? "" : String.valueOf(c.get("machine_model"));
            String pname = c.get("project_name") == null ? "" : String.valueOf(c.get("project_name"));
            Object ordObj = c.get("row_ord");
            int ord = ordObj instanceof Number ? ((Number) ordObj).intValue() : 0;
            // 一组 = 机种 + 项目名称 + 项目代码；组内按 row_ord 分制程行
            String gk = model + "\u0001" + pname + "\u0001" + code + "\u0001" + ord;
            byGroup.computeIfAbsent(gk, k -> {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("project_code", code);
                row.put("row_ord", Integer.valueOf(ord));
                row.put("machine_model", c.get("machine_model"));
                row.put("project_name", c.get("project_name"));
                row.put("pc", c.get("pc"));
                row.put("prev_process", c.get("prev_process"));
                row.put("main_process", c.get("main_process"));
                row.put("process_end_part", c.get("process_end_part"));
                row.put("process_plant", c.get("process_plant"));
                row.put("cycle_weeks", MrpRoutingCycleWeeks.normalize(c.get("cycle_weeks")));
                row.put("cells", new LinkedHashMap<String, String>());
                return row;
            });
            String label = c.get("time_label") == null ? "" : String.valueOf(c.get("time_label")).trim();
            if (label.isEmpty()) {
                continue;
            }
            Map<String, String> rowCells = cellMap.computeIfAbsent(gk, k -> new LinkedHashMap<>());
            Object rate = c.get("yield_rate");
            if (rate != null) {
                rowCells.put(label, formatPercent(rate));
            }
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map.Entry<String, Map<String, Object>> e : byGroup.entrySet()) {
            Map<String, Object> row = e.getValue();
            row.put("cells", cellMap.getOrDefault(e.getKey(), new LinkedHashMap<>()));
            out.add(row);
        }
        return out;
    }

    private static String formatPercent(Object v) {
        try {
            double d = Double.parseDouble(String.valueOf(v));
            double pct = d * 100d;
            if (pct >= 99.95d && pct <= 100.05d) {
                return "100%";
            }
            long rounded = Math.round(pct);
            return rounded + "%";
        } catch (Exception e) {
            return String.valueOf(v);
        }
    }
}
