package com.pva.mrp;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class MrpQueryService {

    private static final List<String> CALC_VERSIONS = Collections.unmodifiableList(Arrays.asList(
            "\u5149\u5b66\u6295\u4ea7-DP",
            "\u74f6\u9888\u5206\u914d-\u7269\u6599",
            "6+6 \u7ec4\u5408\u6267\u884c\u7248"));

    private static final Map<String, String> VIEW_TABLE = new LinkedHashMap<String, String>();

    static {
        VIEW_TABLE.put("result", "mrp_result");
        VIEW_TABLE.put("demand", "mrp_demand");
        VIEW_TABLE.put("supply", "mrp_supply");
        VIEW_TABLE.put("netting", "mrp_netting");
        VIEW_TABLE.put("exception", "mrp_exception");
        VIEW_TABLE.put("purchase", "mrp_purchase_suggestion");
        VIEW_TABLE.put("production", "mrp_production_suggestion");
    }

    private final JdbcTemplate jdbc;
    private final MrpEngineRunner runner;

    public MrpQueryService(JdbcTemplate jdbc, MrpEngineRunner runner) {
        this.jdbc = jdbc;
        this.runner = runner;
    }

    public Map<String, Object> meta() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("calcVersions", CALC_VERSIONS);
        out.put("defaultCalcVersion", "6+6 \u7ec4\u5408\u6267\u884c\u7248");
        out.put("views", new ArrayList<String>(VIEW_TABLE.keySet()));
        out.put("engineRoot", runner.resolveEngineRoot().toString());
        out.put("inputStats", inputStats());
        return out;
    }

    public Map<String, Object> inputStats() {
        Map<String, Object> stats = new LinkedHashMap<String, Object>();
        stats.put("mrp_item", countTable("mrp_item"));
        stats.put("mrp_bom", countTable("mrp_bom"));
        stats.put("mrp_production_plan", countTable("mrp_production_plan"));
        stats.put("mrp_stock_opo", countTable("mrp_stock_opo"));
        stats.put("mrp_routing", countTable("mrp_routing"));
        return stats;
    }

    private long countTable(String table) {
        try {
            Long n = jdbc.queryForObject("SELECT COUNT(1) FROM dbo." + table, Long.class);
            return n != null ? n.longValue() : 0L;
        } catch (Exception e) {
            return -1L;
        }
    }

    public Map<String, Object> listRuns(int page, int pageSize) {
        int p = Math.max(1, page);
        int size = Math.min(100, Math.max(1, pageSize));
        int offset = (p - 1) * size;
        Long total = jdbc.queryForObject("SELECT COUNT(1) FROM dbo.mrp_run", Long.class);
        if (total == null) {
            total = Long.valueOf(0L);
        }
        String sql = "SELECT run_no, calc_version, status, operator, scope_start, scope_end,"
                + " snapshot_date, run_date, started_at, finished_at, message"
                + " FROM dbo.mrp_run ORDER BY run_date DESC, started_at DESC"
                + " OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
        List<Map<String, Object>> rows = jdbc.queryForList(sql, new Object[]{offset, size});
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("total", total);
        out.put("page", Integer.valueOf(p));
        out.put("pageSize", Integer.valueOf(size));
        out.put("rows", rows);
        if (!rows.isEmpty()) {
            out.put("latestRunNo", rows.get(0).get("run_no"));
        }
        return out;
    }

    public Map<String, Object> query(String view, String runNo, String materialNo, String projectCode,
            boolean gapOnly, int page, int pageSize) {
        String table = VIEW_TABLE.get(view);
        if (table == null) {
            throw new IllegalArgumentException("\u672a\u77e5\u67e5\u8be2\u89c6\u56fe\uff1a" + view);
        }
        if (!StringUtils.hasText(runNo)) {
            throw new IllegalArgumentException("\u8bf7\u9009\u62e9\u8fd0\u7b97\u6279\u6b21 runNo");
        }
        String runId = jdbc.queryForObject(
                "SELECT CAST(id AS NVARCHAR(36)) FROM dbo.mrp_run WHERE run_no = ?",
                String.class,
                runNo.trim());
        if (runId == null) {
            throw new IllegalArgumentException("\u6279\u6b21\u4e0d\u5b58\u5728\uff1a" + runNo);
        }
        int p = Math.max(1, page);
        int size = Math.min(200, Math.max(1, pageSize));
        int offset = (p - 1) * size;
        List<Object> params = new ArrayList<Object>();
        StringBuilder where = new StringBuilder(" WHERE run_id = CAST(? AS UNIQUEIDENTIFIER)");
        params.add(runId);
        if (StringUtils.hasText(materialNo)) {
            where.append(" AND material_no LIKE ?");
            params.add("%" + materialNo.trim() + "%");
        }
        if (("result".equals(view) || "demand".equals(view)) && StringUtils.hasText(projectCode)) {
            where.append(" AND project_code LIKE ?");
            params.add("%" + projectCode.trim() + "%");
        }
        if ("result".equals(view) && gapOnly) {
            where.append(" AND gap_qty > 0");
        }
        Long total = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo." + table + where,
                Long.class,
                params.toArray());
        if (total == null) {
            total = Long.valueOf(0L);
        }
        String dataSql = "SELECT * FROM dbo." + table + where + orderByFor(view)
                + " OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
        List<Object> dataParams = new ArrayList<Object>(params);
        dataParams.add(Integer.valueOf(offset));
        dataParams.add(Integer.valueOf(size));
        List<Map<String, Object>> rows = jdbc.queryForList(dataSql, dataParams.toArray());
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("view", view);
        out.put("runNo", runNo.trim());
        out.put("runId", runId);
        out.put("total", total);
        out.put("page", Integer.valueOf(p));
        out.put("pageSize", Integer.valueOf(size));
        out.put("rows", rows);
        if ("result".equals(view)) {
            out.put("gapMaterialCount", Long.valueOf(gapMaterialCount(runId)));
        }
        return out;
    }

    private long gapMaterialCount(String runId) {
        Long n = jdbc.queryForObject(
                "SELECT COUNT(DISTINCT material_no) FROM dbo.mrp_result"
                        + " WHERE run_id = CAST(? AS UNIQUEIDENTIFIER) AND gap_qty > 0",
                Long.class,
                runId);
        return n != null ? n.longValue() : 0L;
    }

    private static String orderByFor(String view) {
        if ("result".equals(view)) {
            return " ORDER BY gap_qty DESC, material_no, week_start";
        }
        if ("demand".equals(view)) {
            return " ORDER BY level, material_no, week_start";
        }
        if ("supply".equals(view)) {
            return " ORDER BY material_no, week_start";
        }
        if ("netting".equals(view)) {
            return " ORDER BY material_no, week_start";
        }
        if ("exception".equals(view)) {
            return " ORDER BY severity DESC, exception_code, material_no";
        }
        if ("purchase".equals(view)) {
            return " ORDER BY suggest_week, material_no";
        }
        if ("production".equals(view)) {
            return " ORDER BY start_week, material_no";
        }
        return " ORDER BY 1";
    }
}