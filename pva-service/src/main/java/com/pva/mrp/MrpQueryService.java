package com.pva.mrp;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.IsoFields;
import com.pva.mrp.mps.MpsProjectSheetMeta;
import com.pva.mrp.mps.MpsWeekLabelParse;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

@Service
public class MrpQueryService {

    private static final List<String> CALC_VERSIONS = Collections.unmodifiableList(Arrays.asList(
            "\u5149\u5b66\u6295\u4ea7-DP",
            "\u74f6\u9888\u5206\u914d-\u7269\u6599",
            "6+6 \u7ec4\u5408\u6267\u884c\u7248"));

    private static final Map<String, String> INPUT_VIEW_TABLE = new LinkedHashMap<String, String>();

    static {
        INPUT_VIEW_TABLE.put("plan", "mrp_production_plan");
        INPUT_VIEW_TABLE.put("stock_opo", "mrp_stock_opo");
        INPUT_VIEW_TABLE.put("routing", "mrp_routing");
        INPUT_VIEW_TABLE.put("item", "mrp_item");
        INPUT_VIEW_TABLE.put("bom", "mrp_bom");
    }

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
        out.put("inputViews", new ArrayList<String>(INPUT_VIEW_TABLE.keySet()));
        out.put("engineRoot", runner.resolveEngineRoot().toString());
        out.put("inputStats", inputStats());
        return out;
    }

    /** 制程参数宽表：一行 = 项目组 × 制程，周次横向展开。 */
    public Map<String, Object> routingSheetGrid(String projectCode, int page, int pageSize) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        String batch = MrpRoutingSheetGridBuilder.latestBatch(jdbc);
        out.put("layout", "sheet");
        out.put("batch", batch);
        if (batch == null) {
            out.put("weeks", Collections.emptyList());
            out.put("rows", Collections.emptyList());
            out.put("total", Integer.valueOf(0));
            out.put("page", Integer.valueOf(1));
            out.put("pageSize", Integer.valueOf(pageSize));
            return out;
        }
        List<Map<String, Object>> weeks = MrpRoutingSheetGridBuilder.loadWeeks(jdbc, batch);
        List<Map<String, Object>> all = MrpRoutingSheetGridBuilder.buildRows(jdbc, batch, projectCode, weeks);
        int p = Math.max(1, page);
        int size = Math.min(500, Math.max(1, pageSize));
        int total = all.size();
        int from = Math.min((p - 1) * size, total);
        int to = Math.min(from + size, total);
        out.put("weeks", weeks);
        out.put("rows", all.subList(from, to));
        out.put("total", Integer.valueOf(total));
        out.put("page", Integer.valueOf(p));
        out.put("pageSize", Integer.valueOf(size));
        return out;
    }

    /** 单个输入表行数（导入后只刷新本表统计）。 */    public Map<String, Object> inputCount(String view) {
        String table = INPUT_VIEW_TABLE.get(view);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("view", view);
        out.put("rows", table == null ? Long.valueOf(-1L) : Long.valueOf(countTable(table)));
        return out;
    }

    public Map<String, Object> inputStats() {        Map<String, Object> stats = new LinkedHashMap<String, Object>();
        stats.put("mrp_item", countTable("mrp_item"));
        stats.put("mrp_bom", countTable("mrp_bom"));
        stats.put("mrp_production_plan", countTable("mrp_production_plan"));
        stats.put("mrp_stock_opo", countTable("mrp_stock_opo"));
        stats.put("mrp_routing", countTable("mrp_routing"));
        return stats;
    }

    private long countTable(String table) {
        try {
            // 大表用系统分区统计，避免每次 COUNT 全表
            Long n = jdbc.queryForObject(
                    "SELECT SUM(p.rows) FROM sys.partitions p"
                            + " WHERE p.object_id = OBJECT_ID(N'dbo." + table + "') AND p.index_id IN (0,1)",
                    Long.class);
            if (n != null) {
                return n.longValue();
            }
        } catch (Exception ignored) {
            // 回退精确计数
        }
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

    /** 需求明细项目摘要：首页只返回项目，展开时再按项目取明细。 */
    public Map<String, Object> demandProjects(String runNo, String materialNo) {
        if (!StringUtils.hasText(runNo)) {
            throw new IllegalArgumentException("请选择运算批次 runNo");
        }
        String runId = jdbc.queryForObject(
                "SELECT CAST(id AS NVARCHAR(36)) FROM dbo.mrp_run WHERE run_no = ?",
                String.class,
                runNo.trim());
        if (runId == null) {
            throw new IllegalArgumentException("批次不存在：" + runNo);
        }
        StringBuilder sql = new StringBuilder(
                "SELECT d.project_code,"
                        + " SUM(CASE WHEN d.demand_type <> N'BOM需求' THEN 1 ELSE 0 END) AS row_count,"
                        + " SUM(CASE WHEN d.demand_type = N'BOM需求' THEN 1 ELSE 0 END) AS bom_row_count,"
                        + " COUNT(DISTINCT d.source_date) AS source_days,"
                        + " MAX(COALESCE(r.machine_model, p.ModelDpMrp)) AS machine_model,"
                        + " MAX(COALESCE(r.project_name, p.MajorModel)) AS project_name"
                        + " FROM dbo.mrp_demand d"
                        + " OUTER APPLY (SELECT TOP 1 machine_model, project_name"
                        + "   FROM dbo.mrp_routing"
                        + "   WHERE project_code = d.project_code"
                        + "   ORDER BY updated_at DESC) r"
                        + " OUTER APPLY (SELECT TOP 1 ModelDpMrp, MajorModel"
                        + "   FROM dbo.mrp_production_plan"
                        + "   WHERE ProjectCode = d.project_code"
                        + "   ORDER BY UploadTime DESC) p"
                        + " WHERE d.run_id = CAST(? AS UNIQUEIDENTIFIER)");
        List<Object> params = new ArrayList<Object>();
        params.add(runId);
        if (StringUtils.hasText(materialNo)) {
            sql.append(" AND d.material_no LIKE ?");
            params.add("%" + materialNo.trim() + "%");
        }
        sql.append(" GROUP BY d.project_code ORDER BY d.project_code");
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), params.toArray());
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("runNo", runNo.trim());
        out.put("runId", runId);
        out.put("rows", rows);
        out.put("total", Integer.valueOf(rows.size()));
        return out;
    }

    /** 需求明细树：只返回粗需求（成品 + 制程），BOM 细需求不在这条链路里。 */
    public Map<String, Object> demandRough(String runNo, String projectCode) {
        if (!StringUtils.hasText(runNo)) {
            throw new IllegalArgumentException("请选择运算批次 runNo");
        }
        if (!StringUtils.hasText(projectCode)) {
            throw new IllegalArgumentException("请指定项目代码 projectCode");
        }
        String runId = runIdOf(runNo);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM dbo.mrp_demand"
                        + " WHERE run_id = CAST(? AS UNIQUEIDENTIFIER)"
                        + "   AND project_code = ?"
                        + "   AND (demand_type IS NULL OR demand_type <> N'BOM需求')"
                        + " ORDER BY level, process_stage, material_no, requirement_date",
                runId, projectCode.trim());
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("runNo", runNo.trim());
        out.put("runId", runId);
        out.put("projectCode", projectCode.trim());
        out.put("rows", rows);
        out.put("total", Integer.valueOf(rows.size()));
        return out;
    }

    /**
     * BOM 细需求聚合：客户 × 制程阶段 × 料号，日期横向展开由前端做。
     * <p>单项目可能十几万行，这里只返回「用量最大的前 limit 个料号」的按日汇总，
     * 避免把明细整包发给浏览器。</p>
     */
    public Map<String, Object> demandBom(String runNo, String projectCode, String machineModel,
            String materialNo, String processStage, int limit) {
        if (!StringUtils.hasText(runNo)) {
            throw new IllegalArgumentException("请选择运算批次 runNo");
        }
        if (!StringUtils.hasText(projectCode)) {
            throw new IllegalArgumentException("请指定项目代码 projectCode");
        }
        String runId = runIdOf(runNo);
        int top = Math.max(1, Math.min(limit, 2000));

        StringBuilder topSql = new StringBuilder(
                "SELECT TOP " + top + " material_no,"
                        + " SUM(demand_qty) AS total_qty,"
                        + " CASE WHEN SUM(parent_qty) > 0"
                        + "   THEN SUM(demand_qty) / SUM(parent_qty)"
                        + "   ELSE NULL END AS bom_usage,"
                        + " MAX(process_stage) AS process_stage,"
                        + " MAX(machine_model) AS machine_model,"
                        + " MAX(parent_material_no) AS parent_material_no,"
                        + " COUNT(1) AS row_count"
                        + " FROM dbo.mrp_demand"
                        + " WHERE run_id = CAST(? AS UNIQUEIDENTIFIER)"
                        + "   AND project_code = ?"
                        + "   AND demand_type = N'BOM需求'");
        List<Object> params = new ArrayList<Object>();
        params.add(runId);
        params.add(projectCode.trim());
        if (StringUtils.hasText(machineModel)) {
            topSql.append(" AND machine_model = ?");
            params.add(machineModel.trim());
        }
        if (StringUtils.hasText(processStage)) {
            topSql.append(" AND process_stage = ?");
            params.add(processStage.trim());
        }
        if (StringUtils.hasText(materialNo)) {
            topSql.append(" AND material_no LIKE ?");
            params.add("%" + materialNo.trim() + "%");
        }
        // 同一料号跨客户/阶段只出一行，避免树里重复
        topSql.append(" GROUP BY material_no")
                .append(" ORDER BY SUM(demand_qty) DESC");

        List<Map<String, Object>> materials = jdbc.queryForList(topSql.toString(), params.toArray());

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("runNo", runNo.trim());
        out.put("runId", runId);
        out.put("projectCode", projectCode.trim());
        out.put("materials", materials);
        out.put("materialCount", Integer.valueOf(materials.size()));
        if (materials.isEmpty()) {
            out.put("days", new ArrayList<Object>());
            out.put("rows", new ArrayList<Object>());
            return out;
        }

        // 只为入选的料号取按日数量（IN 列表由上面 TOP 决定，规模可控）
        List<Object> dayParams = new ArrayList<Object>();
        dayParams.add(runId);
        dayParams.add(projectCode.trim());
        StringBuilder daySql = new StringBuilder(
                "SELECT material_no, requirement_date,"
                        + " SUM(demand_qty) AS demand_qty"
                        + " FROM dbo.mrp_demand"
                        + " WHERE run_id = CAST(? AS UNIQUEIDENTIFIER)"
                        + "   AND project_code = ?"
                        + "   AND demand_type = N'BOM需求'");
        // 按日数量必须与上面选料同一口径，否则会把 CB 等其它阶段、其它客户的量加进来
        if (StringUtils.hasText(machineModel)) {
            daySql.append(" AND machine_model = ?");
            dayParams.add(machineModel.trim());
        }
        if (StringUtils.hasText(processStage)) {
            daySql.append(" AND process_stage = ?");
            dayParams.add(processStage.trim());
        }
        if (StringUtils.hasText(materialNo)) {
            daySql.append(" AND material_no LIKE ?");
            dayParams.add("%" + materialNo.trim() + "%");
        }
        StringBuilder in = new StringBuilder();
        for (Map<String, Object> m : materials) {
            if (in.length() > 0) {
                in.append(",");
            }
            in.append("?");
            dayParams.add(String.valueOf(m.get("material_no")));
        }
        daySql.append(" AND material_no IN (").append(in).append(")")
                .append(" GROUP BY material_no, requirement_date")
                .append(" ORDER BY material_no, requirement_date");
        List<Map<String, Object>> rows = jdbc.queryForList(daySql.toString(), dayParams.toArray());
        out.put("rows", rows);
        return out;
    }

    private String runIdOf(String runNo) {
        String runId = jdbc.queryForObject(
                "SELECT CAST(id AS NVARCHAR(36)) FROM dbo.mrp_run WHERE run_no = ?",
                String.class,
                runNo.trim());
        if (runId == null) {
            throw new IllegalArgumentException("批次不存在：" + runNo);
        }
        return runId;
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
        // 需求明细按项目懒加载，单项目通常只有几百行；
        // 其它视图仍保持 200 行分页。
        int maxSize = "demand".equals(view) ? 5000 : 200;
        int size = Math.min(maxSize, Math.max(1, pageSize));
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

    /**
     * MRP 需求查询 · 计划矩阵（物料 × 周桶）。
     * 数据只来自 mrp_netting（逐周扣减结果）与 mrp_item / mrp_result 的属性，不重算业务规则。
     */
    public Map<String, Object> planningGrid(String runNo, String materialNo, String materialName,
            String projectCode, String madeType, String plant, String weekFrom, String weekTo,
            boolean gapOnly, int page, int pageSize) {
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

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("view", "grid");
        out.put("runNo", runNo.trim());

        List<LocalDate> allWeeks = new ArrayList<LocalDate>();
        List<Map<String, Object>> weekRows = jdbc.queryForList(
                "SELECT DISTINCT week_start FROM dbo.mrp_netting"
                        + " WHERE run_id = CAST(? AS UNIQUEIDENTIFIER) ORDER BY week_start",
                runId);
        for (Map<String, Object> r : weekRows) {
            LocalDate d = toLocalDate(r.get("week_start"));
            if (d != null) {
                allWeeks.add(d);
            }
        }
        if (allWeeks.isEmpty()) {
            out.put("weeks", new ArrayList<Object>());
            out.put("rows", new ArrayList<Object>());
            out.put("total", Integer.valueOf(0));
            out.put("page", Integer.valueOf(1));
            out.put("pageSize", Integer.valueOf(Math.max(1, pageSize)));
            out.put("materials", Integer.valueOf(0));
            out.put("shortageMaterials", Integer.valueOf(0));
            return out;
        }

        LocalDate from = parseDate(weekFrom);
        LocalDate to = parseDate(weekTo);
        List<LocalDate> weeks = new ArrayList<LocalDate>();
        for (LocalDate d : allWeeks) {
            if (from != null && d.isBefore(from)) {
                continue;
            }
            if (to != null && d.isAfter(to)) {
                continue;
            }
            weeks.add(d);
        }
        if (weeks.isEmpty()) {
            weeks.addAll(allWeeks);
        }
        List<Map<String, Object>> weekMeta = buildWeekMeta(weeks);
        out.put("weeks", weekMeta);
        out.put("weekOptions", buildWeekMeta(allWeeks));
        out.put("plants", plantOptions());
        out.put("runInfo", runInfo(runNo.trim()));

        List<Object> params = new ArrayList<Object>();
        StringBuilder metaSql = new StringBuilder();
        metaSql.append("SELECT n.material_no,")
                .append(" MAX(i.description) AS item_desc,")
                .append(" MAX(i.base_unit) AS unit,")
                .append(" MAX(i.delivery_days) AS delivery_days,")
                .append(" MAX(i.goods_receipt_days) AS gr_days,")
                .append(" MAX(i.material_group) AS material_group,")
                .append(" MAX(i.is_in_house_made) AS made,")
                .append(" MAX(r.lvl) AS lvl,")
                .append(" MAX(r.parent_no) AS parent_no,")
                .append(" MAX(r.project_code) AS project_code,")
                .append(" MAX(r.exception_code) AS exception_code,")
                .append(" MAX(r.action_type) AS action_type,")
                .append(" MAX(r.description) AS res_desc")
                .append(" FROM (SELECT DISTINCT material_no FROM dbo.mrp_netting")
                .append("       WHERE run_id = CAST(? AS UNIQUEIDENTIFIER)) n")
                .append(" LEFT JOIN dbo.mrp_item i ON i.material_no = n.material_no")
                .append(" LEFT JOIN (SELECT material_no, MAX(low_level_code) AS lvl,")
                .append("                   MAX(parent_material_no) AS parent_no,")
                .append("                   MAX(project_code) AS project_code,")
                .append("                   MAX(exception_code) AS exception_code,")
                .append("                   MAX(action_type) AS action_type,")
                .append("                   MAX(description) AS description")
                .append("            FROM dbo.mrp_result WHERE run_id = CAST(? AS UNIQUEIDENTIFIER)")
                .append("            GROUP BY material_no) r ON r.material_no = n.material_no")
                .append(" WHERE 1=1");
        params.add(runId);
        params.add(runId);
        if (StringUtils.hasText(materialNo)) {
            metaSql.append(" AND n.material_no LIKE ?");
            params.add("%" + materialNo.trim() + "%");
        }
        if (StringUtils.hasText(plant)) {
            metaSql.append(" AND n.material_no IN (SELECT material_no FROM dbo.mrp_stock_opo WHERE plant = ?)");
            params.add(plant.trim());
        }
        metaSql.append(" GROUP BY n.material_no");
        List<Map<String, Object>> metas = jdbc.queryForList(metaSql.toString(), params.toArray());

        String nameKw = StringUtils.hasText(materialName) ? materialName.trim().toLowerCase() : null;
        String projKw = StringUtils.hasText(projectCode) ? projectCode.trim().toLowerCase() : null;
        String made = StringUtils.hasText(madeType) ? madeType.trim() : null;
        List<Map<String, Object>> filtered = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> m : metas) {
            String desc = str(m.get("item_desc"));
            if (desc.isEmpty()) {
                desc = str(m.get("res_desc"));
            }
            m.put("description", desc);
            if (nameKw != null && !desc.toLowerCase().contains(nameKw)) {
                continue;
            }
            String proj = str(m.get("project_code"));
            if (projKw != null && !proj.toLowerCase().contains(projKw)) {
                continue;
            }
            if (made != null && !made.equals(str(m.get("made")))) {
                continue;
            }
            filtered.add(m);
        }
        filtered.sort((a, b) -> {
            int la = intOf(a.get("lvl"));
            int lb = intOf(b.get("lvl"));
            if (la != lb) {
                return la - lb;
            }
            return str(a.get("material_no")).compareTo(str(b.get("material_no")));
        });

        java.util.Set<String> shortageSet = shortageMaterialsInRun(runId, weeks);
        if (gapOnly) {
            List<Map<String, Object>> onlyGap = new ArrayList<Map<String, Object>>();
            for (Map<String, Object> m : filtered) {
                if (shortageSet.contains(str(m.get("material_no")))) {
                    onlyGap.add(m);
                }
            }
            filtered = onlyGap;
        }

        int p = Math.max(1, page);
        int size = Math.min(200, Math.max(1, pageSize));
        int total = filtered.size();
        int fromIdx = Math.min((p - 1) * size, total);
        int toIdx = Math.min(fromIdx + size, total);
        List<Map<String, Object>> pageMetas = filtered.subList(fromIdx, toIdx);

        Map<String, Map<String, Map<String, Object>>> cells =
                new LinkedHashMap<String, Map<String, Map<String, Object>>>();
        if (!pageMetas.isEmpty()) {
            List<Object> cellParams = new ArrayList<Object>();
            cellParams.add(runId);
            StringBuilder in = new StringBuilder();
            for (Map<String, Object> m : pageMetas) {
                if (in.length() > 0) {
                    in.append(',');
                }
                in.append('?');
                cellParams.add(str(m.get("material_no")));
            }
            String cellSql = "SELECT material_no, week_start,"
                    + " SUM(gross_req_qty) AS gross_qty,"
                    + " SUM(supply_qty) AS supply_qty,"
                    + " SUM(net_req_qty) AS net_qty,"
                    + " SUM(planned_order_qty) AS planned_qty,"
                    + " SUM(shortage_qty) AS gap_qty,"
                    + " MAX(opening_inventory) AS opening_qty"
                    + " FROM dbo.mrp_netting"
                    + " WHERE run_id = CAST(? AS UNIQUEIDENTIFIER)"
                    + " AND material_no IN (" + in + ")"
                    + " GROUP BY material_no, week_start";
            List<Map<String, Object>> cellRows = jdbc.queryForList(cellSql, cellParams.toArray());
            for (Map<String, Object> cr : cellRows) {
                String matNo = str(cr.get("material_no"));
                LocalDate wd = toLocalDate(cr.get("week_start"));
                if (wd == null) {
                    continue;
                }
                Map<String, Map<String, Object>> mat = cells.get(matNo);
                if (mat == null) {
                    mat = new LinkedHashMap<String, Map<String, Object>>();
                    cells.put(matNo, mat);
                }
                Map<String, Object> cell = new LinkedHashMap<String, Object>();
                cell.put("gross", num(cr.get("gross_qty")));
                cell.put("supply", num(cr.get("supply_qty")));
                cell.put("net", num(cr.get("net_qty")));
                cell.put("planned", num(cr.get("planned_qty")));
                cell.put("gap", num(cr.get("gap_qty")));
                cell.put("opening", num(cr.get("opening_qty")));
                mat.put(wd.toString(), cell);
            }
        }

        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        java.util.Set<String> demandSet = materialsWithDemand(runId, weeks);
        java.util.Set<String> exceptionSet = materialsWithException(runId);
        int shortageMaterials = 0;
        int demandMaterials = 0;
        int exceptionMaterials = 0;
        for (Map<String, Object> m : filtered) {
            String mn = str(m.get("material_no"));
            if (shortageSet.contains(mn)) {
                shortageMaterials++;
            }
            if (demandSet.contains(mn)) {
                demandMaterials++;
            }
            if (exceptionSet.contains(mn)) {
                exceptionMaterials++;
            }
        }
        for (Map<String, Object> m : pageMetas) {
            String matNo = str(m.get("material_no"));
            Map<String, Map<String, Object>> mat = cells.get(matNo);
            Map<String, Object> bucketMap = new LinkedHashMap<String, Object>();
            double totalGross = 0;
            double totalNet = 0;
            double totalGap = 0;
            double totalPlanned = 0;
            double onHand = 0;
            boolean hasShortage = false;
            for (Map<String, Object> w : weekMeta) {
                String key = str(w.get("key"));
                Map<String, Object> cell = mat != null ? mat.get(key) : null;
                Map<String, Object> v = cell != null ? cell : zeroCell();
                bucketMap.put(key, v);
                totalGross += toDouble(v.get("gross"));
                totalNet += toDouble(v.get("net"));
                totalGap += toDouble(v.get("gap"));
                totalPlanned += toDouble(v.get("planned"));
                if ("true".equals(String.valueOf(w.get("first")))) {
                    onHand = toDouble(v.get("opening"));
                }
                if (toDouble(v.get("gap")) > 0) {
                    hasShortage = true;
                }
            }
            if (shortageSet.contains(matNo)) {
                hasShortage = true;
            }
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("material_no", matNo);
            row.put("description", str(m.get("description")));
            row.put("unit", str(m.get("unit")));
            row.put("material_group", str(m.get("material_group")));
            row.put("made", str(m.get("made")));
            row.put("project_code", str(m.get("project_code")));
            row.put("parent_no", str(m.get("parent_no")));
            row.put("level", Integer.valueOf(intOf(m.get("lvl"))));
            row.put("delivery_days", Integer.valueOf(intOf(m.get("delivery_days"))));
            row.put("gr_days", Integer.valueOf(intOf(m.get("gr_days"))));
            row.put("lt_days", Integer.valueOf(
                    intOf(m.get("delivery_days")) + intOf(m.get("gr_days"))));
            row.put("on_hand", Double.valueOf(round2(onHand)));
            row.put("total_gross", Double.valueOf(round2(totalGross)));
            row.put("total_net", Double.valueOf(round2(totalNet)));
            row.put("total_planned", Double.valueOf(round2(totalPlanned)));
            row.put("total_gap", Double.valueOf(round2(totalGap)));
            row.put("status", statusOf(m.get("exception_code"), hasShortage));
            row.put("exception_code", str(m.get("exception_code")));
            row.put("action_type", str(m.get("action_type")));
            row.put("weeks", bucketMap);
            rows.add(row);
        }

        out.put("rows", rows);
        out.put("total", Integer.valueOf(total));
        out.put("page", Integer.valueOf(p));
        out.put("pageSize", Integer.valueOf(size));
        out.put("materials", Integer.valueOf(total));
        out.put("shortageMaterials", Integer.valueOf(shortageMaterials));
        out.put("demandMaterials", Integer.valueOf(demandMaterials));
        out.put("exceptionMaterials", Integer.valueOf(exceptionMaterials));
        return out;
    }
    private static Map<String, Object> zeroCell() {
        Map<String, Object> v = new LinkedHashMap<String, Object>();
        v.put("gross", Double.valueOf(0));
        v.put("supply", Double.valueOf(0));
        v.put("net", Double.valueOf(0));
        v.put("planned", Double.valueOf(0));
        v.put("gap", Double.valueOf(0));
        v.put("opening", Double.valueOf(0));
        v.put("empty", Boolean.TRUE);
        return v;
    }

    /** 批内任一选定周存在缺口的物料集合（用于状态/统计，不参与计算）。 */
    private java.util.Set<String> shortageMaterialsInRun(String runId, List<LocalDate> weeks) {
        java.util.Set<String> set = new LinkedHashSet<String>();
        if (weeks == null || weeks.isEmpty()) {
            return set;
        }
        List<Object> params = new ArrayList<Object>();
        params.add(runId);
        StringBuilder in = new StringBuilder();
        for (LocalDate d : weeks) {
            if (in.length() > 0) {
                in.append(',');
            }
            in.append("CAST(? AS DATE)");
            params.add(d.toString());
        }
        List<Map<String, Object>> rs = jdbc.queryForList(
                "SELECT DISTINCT material_no FROM dbo.mrp_netting"
                        + " WHERE run_id = CAST(? AS UNIQUEIDENTIFIER)"
                        + " AND shortage_qty > 0 AND week_start IN (" + in + ")",
                params.toArray());
        for (Map<String, Object> r : rs) {
            set.add(str(r.get("material_no")));
        }
        return set;
    }

    /** 选定周内毛需求 > 0 的物料集合（统计用，不参与计算）。 */
    private java.util.Set<String> materialsWithDemand(String runId, List<LocalDate> weeks) {
        java.util.Set<String> set = new LinkedHashSet<String>();
        if (weeks == null || weeks.isEmpty()) {
            return set;
        }
        List<Object> params = new ArrayList<Object>();
        params.add(runId);
        StringBuilder in = new StringBuilder();
        for (LocalDate d : weeks) {
            if (in.length() > 0) {
                in.append(',');
            }
            in.append("CAST(? AS DATE)");
            params.add(d.toString());
        }
        List<Map<String, Object>> rs = jdbc.queryForList(
                "SELECT material_no FROM dbo.mrp_netting"
                        + " WHERE run_id = CAST(? AS UNIQUEIDENTIFIER)"
                        + " AND week_start IN (" + in + ")"
                        + " GROUP BY material_no HAVING SUM(gross_req_qty) > 0",
                params.toArray());
        for (Map<String, Object> r : rs) {
            set.add(str(r.get("material_no")));
        }
        return set;
    }

    /** 工厂下拉（来自库存输入表的 plant 去重，只读）。 */
    private List<String> plantOptions() {
        List<String> list = new ArrayList<String>();
        try {
            List<Map<String, Object>> rs = jdbc.queryForList(
                    "SELECT DISTINCT plant FROM dbo.mrp_stock_opo"
                            + " WHERE plant IS NOT NULL AND plant <> '' ORDER BY plant");
            for (Map<String, Object> r : rs) {
                list.add(str(r.get("plant")));
            }
        } catch (Exception e) {
            /* 输入表未建或为空时返回空列表 */
        }
        return list;
    }

    /** 批次信息（页头展示：运算时间、版本、计划期）。 */
    private Map<String, Object> runInfo(String runNo) {
        Map<String, Object> info = new LinkedHashMap<String, Object>();
        try {
            List<Map<String, Object>> rs = jdbc.queryForList(
                    "SELECT run_no, calc_version, status, operator, scope_start, scope_end,"
                            + " snapshot_date, run_date, finished_at"
                            + " FROM dbo.mrp_run WHERE run_no = ?",
                    runNo);
            if (!rs.isEmpty()) {
                Map<String, Object> r = rs.get(0);
                info.put("run_no", str(r.get("run_no")));
                info.put("calc_version", str(r.get("calc_version")));
                info.put("status", str(r.get("status")));
                info.put("operator", str(r.get("operator")));
                info.put("scope_start", str(r.get("scope_start")));
                info.put("scope_end", str(r.get("scope_end")));
                info.put("finished_at", str(r.get("finished_at")));
            }
        } catch (Exception e) {
            /* 忽略；不影响主查询 */
        }
        return info;
    }

    /** 批内有例外记录的物料集合（统计用）。 */
    private java.util.Set<String> materialsWithException(String runId) {        java.util.Set<String> set = new LinkedHashSet<String>();
        try {
            List<Map<String, Object>> rs = jdbc.queryForList(
                    "SELECT DISTINCT material_no FROM dbo.mrp_exception"
                            + " WHERE run_id = CAST(? AS UNIQUEIDENTIFIER)",
                    runId);
            for (Map<String, Object> r : rs) {
                set.add(str(r.get("material_no")));
            }
        } catch (Exception e) {
            /* 例外表为空或未建时不阻塞主查询 */
        }
        return set;
    }
    private static String statusOf(Object exceptionCode, boolean shortage) {
        String exc = str(exceptionCode);
        if (!exc.isEmpty()) {
            return "\u5f02\u5e38";
        }
        return shortage ? "\u7f3a\u6599" : "\u6b63\u5e38";
    }

    private static List<Map<String, Object>> buildWeekMeta(List<LocalDate> weeks) {
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        LocalDate today = LocalDate.now();
        boolean first = true;
        for (LocalDate d : weeks) {
            Map<String, Object> w = new LinkedHashMap<String, Object>();
            w.put("key", d.toString());
            w.put("label", String.format("W%02d", d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)));
            w.put("range", d.format(DateTimeFormatter.ofPattern("MM.dd"))
                    + "-" + d.plusDays(6).format(DateTimeFormatter.ofPattern("MM.dd")));
            w.put("year", Integer.valueOf(d.getYear()));
            w.put("first", Boolean.valueOf(first));
            boolean current = !today.isBefore(d) && !today.isAfter(d.plusDays(6));
            w.put("current", Boolean.valueOf(current));
            list.add(w);
            first = false;
        }
        return list;
    }

    private static LocalDate parseDate(String s) {
        if (!StringUtils.hasText(s)) {
            return null;
        }
        try {
            return LocalDate.parse(s.trim().substring(0, Math.min(10, s.trim().length())));
        } catch (Exception e) {
            return null;
        }
    }

    private static LocalDate toLocalDate(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof LocalDate) {
            return (LocalDate) v;
        }
        if (v instanceof java.sql.Date) {
            return ((java.sql.Date) v).toLocalDate();
        }
        if (v instanceof java.util.Date) {
            return new java.sql.Date(((java.util.Date) v).getTime()).toLocalDate();
        }
        return parseDate(String.valueOf(v));
    }

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    private static int intOf(Object v) {
        if (v == null) {
            return 0;
        }
        try {
            return (int) Math.round(Double.parseDouble(String.valueOf(v)));
        } catch (Exception e) {
            return 0;
        }
    }

    private static double toDouble(Object v) {
        if (v == null) {
            return 0;
        }
        try {
            return Double.parseDouble(String.valueOf(v));
        } catch (Exception e) {
            return 0;
        }
    }

    private static double num(Object v) {
        return round2(toDouble(v));
    }

    private static double round2(double v) {
        return Math.round(v * 100d) / 100d;
    }

    /** 输入表只读查询（无运算批次）。 */
    public Map<String, Object> queryInput(String view, String materialNo, String projectCode,
            String metric, Integer fileId, String sourceKind, int page, int pageSize) {
        String table = INPUT_VIEW_TABLE.get(view);
        if (table == null) {
            throw new IllegalArgumentException("\u672a\u77e5\u8f93\u5165\u89c6\u56fe\uff1a" + view);
        }
        int p = Math.max(1, page);
        int size = Math.min(200, Math.max(1, pageSize));
        int offset = (p - 1) * size;
        List<Object> params = new ArrayList<Object>();
        StringBuilder where = new StringBuilder(" WHERE 1=1");
        if (StringUtils.hasText(materialNo) && hasColumn(view, "material")) {
            where.append(" AND material_no LIKE ?");
            params.add("%" + materialNo.trim() + "%");
        }
        if (StringUtils.hasText(projectCode) && hasColumn(view, "project")) {
            where.append("plan".equals(view) ? " AND ProjectCode LIKE ?" : " AND project_code LIKE ?");
            params.add("%" + projectCode.trim() + "%");
        }
        if ("plan".equals(view) && StringUtils.hasText(metric)) {
            where.append(" AND Metric LIKE ?");
            params.add("%" + metric.trim() + "%");
        }
        if ("plan".equals(view) && fileId != null && fileId.intValue() > 0) {
            where.append(" AND FileId = ?");
            params.add(fileId);
        }
        if ("plan".equals(view) && StringUtils.hasText(sourceKind)) {
            where.append(" AND SourceKind = ?");
            params.add(sourceKind.trim());
        }
        // 默认只看最新一批，避免多版本混在一起
        if ("plan".equals(view) && (fileId == null || fileId.intValue() <= 0)) {
            Integer latest = latestMpsFileId(MrpProductionPlanIngestService.SOURCE_KIND_MPS);
            if (latest != null) {
                where.append(" AND FileId = ?");
                params.add(latest);
            }
        }
        if ("stock_opo".equals(view) || "routing".equals(view)) {
            String latestBatch = latestBatchOf(table);
            if (latestBatch != null) {
                where.append(" AND upload_batch = ?");
                params.add(latestBatch);
            }
        }
        Long total = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo." + table + where,
                Long.class,
                params.toArray());
        if (total == null) {
            total = Long.valueOf(0L);
        }
        String dataSql = "SELECT * FROM dbo." + table + where + orderByForInput(view)
                + " OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
        List<Object> dataParams = new ArrayList<Object>(params);
        dataParams.add(Integer.valueOf(offset));
        dataParams.add(Integer.valueOf(size));
        List<Map<String, Object>> rows = jdbc.queryForList(dataSql, dataParams.toArray());
        if ("plan".equals(view)) {
            rows = MrpColumnNames.snakeRows(rows);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("view", view);
        out.put("total", total);
        out.put("page", Integer.valueOf(p));
        out.put("pageSize", Integer.valueOf(size));
        out.put("rows", rows);
        return out;
    }

    /**
     * 计划输入宽表：一行 = Sheet 一行（excel_row），周列横向展开（与导入模板一致）。
     */
    public Map<String, Object> planSheetGrid(Integer fileId, String projectCode, String metric,
            int page, int pageSize) {
        final String sourceKind = MrpProductionPlanIngestService.SOURCE_KIND_MPS;
        if (fileId == null || fileId.intValue() <= 0) {
            fileId = latestMpsFileId(sourceKind);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("layout", "sheet");
        out.put("sourceKind", sourceKind);
        if (fileId == null) {
            out.put("fileId", null);
            out.put("weeks", Collections.emptyList());
            out.put("rows", Collections.emptyList());
            out.put("total", Integer.valueOf(0));
            out.put("page", Integer.valueOf(1));
            out.put("pageSize", Integer.valueOf(pageSize));
            return out;
        }
        out.put("fileId", fileId);

        List<Object> params = new ArrayList<Object>();
        StringBuilder where = new StringBuilder(" WHERE SourceKind = ? AND FileId = ?");
        params.add(sourceKind);
        params.add(fileId);
        if (StringUtils.hasText(projectCode)) {
            where.append(" AND ProjectCode LIKE ?");
            params.add("%" + projectCode.trim() + "%");
        }
        if (StringUtils.hasText(metric)) {
            where.append(" AND Metric LIKE ?");
            params.add("%" + metric.trim() + "%");
        }

        MrpMpsPlanPeriodSchema.ensure(jdbc);
        List<Map<String, Object>> weeks = MrpPlanSheetGridBuilder.loadPeriodWeeks(jdbc, fileId.intValue());
        List<Map<String, Object>> allRows;
        if (!weeks.isEmpty()) {
            allRows = MrpPlanSheetGridBuilder.buildExpandedRows(
                    jdbc, fileId.intValue(), projectCode, metric, weeks);
        } else {
            PlanSheetLegacyGrid legacy = planSheetGridLegacyPivot(where, params);
            weeks = legacy.weeks;
            allRows = legacy.rows;
        }
        annotatePlanSheetSuites(allRows);
        List<List<Map<String, Object>>> suites = splitPlanSuites(allRows);

        int p = Math.max(1, page);
        int size = 2;
        int suiteTotal = suites.size();
        int fromSuite = Math.min((p - 1) * size, suiteTotal);
        int toSuite = Math.min(fromSuite + size, suiteTotal);
        List<Map<String, Object>> pageRows = new ArrayList<Map<String, Object>>();
        for (int s = fromSuite; s < toSuite; s++) {
            pageRows.addAll(suites.get(s));
        }

        out.put("weeks", weeks);
        out.put("rows", pageRows);
        out.put("total", Integer.valueOf(suiteTotal));
        out.put("pageUnit", "suite");
        out.put("page", Integer.valueOf(p));
        out.put("pageSize", Integer.valueOf(size));
        return out;
    }

    private static final class PlanSheetLegacyGrid {
        final List<Map<String, Object>> weeks;
        final List<Map<String, Object>> rows;

        PlanSheetLegacyGrid(List<Map<String, Object>> weeks, List<Map<String, Object>> rows) {
            this.weeks = weeks;
            this.rows = rows;
        }
    }

    private PlanSheetLegacyGrid planSheetGridLegacyPivot(StringBuilder where, List<Object> params) {
        List<Map<String, Object>> longRows = jdbc.queryForList(
                "SELECT ExcelRow, TimeLabel, BucketStart, ValueRaw, PlanQty, Metric, ProjectCode,"
                        + " Dept, Rate, Pc, RdZhPc, SmMm, Platform, MajorModel, ModelDpMrp,"
                        + " Customer, Config, LastMonthOpenWo, WipModuleOutput, ModuleStock,"
                        + " VimStock, OpenSalesPo, TotalYield, TotalCycle, Multiplier, PicVersion,"
                        + " SalesForecastPlant, UploadBatch"
                        + " FROM dbo.mrp_production_plan"
                        + where
                        + " ORDER BY ExcelRow, BucketStart, TimeLabel",
                params.toArray());
        longRows = MrpColumnNames.snakeRows(longRows);

        Map<String, Map<String, Object>> weekMetaByKey = new LinkedHashMap<String, Map<String, Object>>();
        Map<Integer, Map<String, Object>> pivot = new LinkedHashMap<Integer, Map<String, Object>>();

        for (Map<String, Object> row : longRows) {
            String timeLabel = str(row.get("time_label"));
            LocalDate bucket = toLocalDate(row.get("bucket_start"));
            String weekKey = MpsWeekLabelParse.weekColumnKey(timeLabel, bucket);
            if (!weekKey.isEmpty() && !weekMetaByKey.containsKey(weekKey)) {
                Map<String, Object> w = new LinkedHashMap<String, Object>();
                w.put("key", weekKey);
                w.put("label", StringUtils.hasText(timeLabel)
                        ? timeLabel.trim()
                        : (bucket != null ? bucket.toString() : weekKey));
                w.put("range", bucket != null ? MpsWeekLabelParse.bucketRangeText(bucket) : "");
                w.put("bucket_start", bucket != null ? bucket.toString() : null);
                if (bucket != null) {
                    int mk = bucket.getYear() * 12 + bucket.getMonthValue();
                    w.put("month_key", bucket.getYear() + "-" + bucket.getMonthValue());
                    w.put("month_band", Integer.valueOf(mk % 2));
                }
                w.put("_sort", bucket != null ? bucket.toEpochDay() : Long.MAX_VALUE);
                weekMetaByKey.put(weekKey, w);
            }

            Integer excelRow = toIntObj(row.get("excel_row"));
            if (excelRow == null) {
                continue;
            }
            Map<String, Object> wide = pivot.get(excelRow);
            if (wide == null) {
                wide = planSheetRowHeader(row);
                wide.put("cells", new LinkedHashMap<String, String>());
                pivot.put(excelRow, wide);
            }
            @SuppressWarnings("unchecked")
            Map<String, String> cells = (Map<String, String>) wide.get("cells");
            if (!weekKey.isEmpty()) {
                cells.put(weekKey, planCellDisplay(row));
            }
        }

        List<Map<String, Object>> weeks = new ArrayList<Map<String, Object>>(weekMetaByKey.values());
        weeks.sort(Comparator.comparingLong(w -> ((Number) w.get("_sort")).longValue()));
        for (Map<String, Object> w : weeks) {
            w.remove("_sort");
        }

        List<Map<String, Object>> allRows = new ArrayList<Map<String, Object>>(pivot.values());
        allRows.sort(Comparator.comparingInt(r -> toIntObj(r.get("excel_row")) != null
                ? toIntObj(r.get("excel_row")).intValue() : 0));
        return new PlanSheetLegacyGrid(weeks, allRows);
    }

    private static Map<String, Object> planSheetRowHeader(Map<String, Object> row) {
        Map<String, Object> wide = new LinkedHashMap<String, Object>();
        wide.put("excel_row", row.get("excel_row"));
        wide.put("project_code", row.get("project_code"));
        wide.put("dept", row.get("dept"));
        wide.put("rate", row.get("rate"));
        wide.put("pc", row.get("pc"));
        wide.put("rd_zh_pc", row.get("rd_zh_pc"));
        wide.put("sm_mm", row.get("sm_mm"));
        wide.put("platform", row.get("platform"));
        wide.put("major_model", row.get("major_model"));
        wide.put("model_dp_mrp", row.get("model_dp_mrp"));
        wide.put("customer", row.get("customer"));
        wide.put("config", row.get("config"));
        wide.put("last_month_open_wo", row.get("last_month_open_wo"));
        wide.put("wip_module_output", row.get("wip_module_output"));
        wide.put("module_stock", row.get("module_stock"));
        wide.put("vim_stock", row.get("vim_stock"));
        wide.put("open_sales_po", row.get("open_sales_po"));
        wide.put("total_yield", row.get("total_yield"));
        wide.put("total_cycle", row.get("total_cycle"));
        wide.put("pic_version", row.get("pic_version"));
        wide.put("multiplier", row.get("multiplier"));
        wide.put("metric", row.get("metric"));
        wide.put("upload_batch", row.get("upload_batch"));
        return wide;
    }

    /** 一页只放一整套，不把同一项目的指标行拆开。 */
    private static List<List<Map<String, Object>>> splitPlanSuites(List<Map<String, Object>> rows) {
        List<List<Map<String, Object>>> suites = new ArrayList<List<Map<String, Object>>>();
        if (rows == null || rows.isEmpty()) {
            return suites;
        }
        int i = 0;
        while (i < rows.size()) {
            int span = toInt(rows.get(i).get("suite_span"));
            if (span <= 0) {
                span = 1;
            }
            int end = Math.min(rows.size(), i + span);
            suites.add(new ArrayList<Map<String, Object>>(rows.subList(i, end)));
            i = end;
        }
        return suites;
    }

    /** 项目套：从「销售预测…」行起到下一套「销售预测」之前（与 Sheet 合并框一致）。 */
    private static void annotatePlanSheetSuites(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        if (rows.get(0).get("suite_seq") != null) {
            int i = 0;
            while (i < rows.size()) {
                int suiteSeq = toInt(rows.get(i).get("suite_seq"));
                int j = i + 1;
                while (j < rows.size() && toInt(rows.get(j).get("suite_seq")) == suiteSeq) {
                    j++;
                }
                int span = j - i;
                Integer anchor = toIntObj(rows.get(i).get("suite_anchor_excel_row"));
                if (anchor == null) {
                    anchor = toIntObj(rows.get(i).get("suite_anchor_row"));
                }
                for (int k = i; k < j; k++) {
                    Map<String, Object> row = rows.get(k);
                    row.put("suite_anchor_row", anchor);
                    row.put("suiteAnchorRow", anchor);
                    row.put("suite_head", Boolean.valueOf(k == i));
                    row.put("suite_span", Integer.valueOf(k == i ? span : 0));
                    row.put("suite_last", Boolean.valueOf(k == j - 1));
                }
                i = j;
            }
            return;
        }
        int i = 0;
        while (i < rows.size()) {
            int j = i + 1;
            while (j < rows.size()) {
                String metric = str(rows.get(j).get("metric"));
                if (MpsProjectSheetMeta.isSalesForecastBizCategory(metric)) {
                    break;
                }
                j++;
            }
            int span = j - i;
            Integer anchorExcel = null;
            for (int k = i; k < j; k++) {
                String metric = str(rows.get(k).get("metric"));
                if (MpsProjectSheetMeta.isSalesForecastBizCategory(metric)) {
                    anchorExcel = toIntObj(rows.get(k).get("excel_row"));
                    break;
                }
            }
            if (anchorExcel == null) {
                anchorExcel = toIntObj(rows.get(i).get("excel_row"));
            }
            for (int k = i; k < j; k++) {
                Map<String, Object> row = rows.get(k);
                row.put("suite_anchor_row", anchorExcel);
                row.put("suiteAnchorRow", anchorExcel);
                row.put("suite_head", Boolean.valueOf(k == i));
                row.put("suite_span", Integer.valueOf(k == i ? span : 0));
                row.put("suite_last", Boolean.valueOf(k == j - 1));
            }
            i = j;
        }
    }

    private static int toInt(Object v) {
        Integer n = toIntObj(v);
        return n == null ? 0 : n.intValue();
    }

    private static String planCellDisplay(Map<String, Object> row) {
        String raw = str(row.get("value_raw"));
        if (StringUtils.hasText(raw)) {
            return raw.trim();
        }
        Object qty = row.get("plan_qty");
        if (qty == null) {
            return "";
        }
        return String.valueOf(qty);
    }

    private static Integer toIntObj(Object v) {
        if (v == null) {
            return null;
        }
        if (v instanceof Number) {
            return Integer.valueOf(((Number) v).intValue());
        }
        try {
            return Integer.valueOf(Integer.parseInt(String.valueOf(v).trim()));
        } catch (Exception e) {
            return null;
        }
    }

    /** 无导入数据时返回 null，避免 queryForObject 抛 EmptyResultDataAccessException。 */
    private Integer latestMpsFileId(String sourceKind) {
        List<Integer> ids = jdbc.query(
                "SELECT TOP 1 FileId FROM dbo.mrp_production_plan WHERE SourceKind = ?"
                        + " AND FileId IS NOT NULL"
                        + " ORDER BY UploadTime DESC, FileId DESC",
                (rs, rowNum) -> Integer.valueOf(rs.getInt(1)),
                sourceKind);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private static boolean hasColumn(String view, String kind) {
        if ("material".equals(kind)) {
            return "stock_opo".equals(view) || "item".equals(view) || "bom".equals(view);
        }
        if ("project".equals(kind)) {
            return "plan".equals(view) || "routing".equals(view) || "bom".equals(view);
        }
        return false;
    }

    /** 表里最近一次导入的批次号（没有则 null）。 */
    private String latestBatchOf(String table) {
        try {
            List<String> list = jdbc.query(
                    "SELECT TOP 1 upload_batch FROM dbo." + table
                            + " WHERE upload_batch IS NOT NULL"
                            + " ORDER BY updated_at DESC",
                    (rs, rowNum) -> rs.getString(1));
            return list.isEmpty() ? null : list.get(0);
        } catch (Exception e) {
            return null;
        }
    }

    private static String orderByForInput(String view) {        if ("plan".equals(view)) {
            return " ORDER BY FileId DESC,"
                    + " ISNULL(SuiteSeq, 999999), ISNULL(MetricSlot, 9999),"
                    + " ISNULL(PeriodColOrd, -1), BucketStart, ExcelRow";
        }
        if ("stock_opo".equals(view)) {
            return " ORDER BY material_no, plant";
        }
        if ("routing".equals(view)) {
            return " ORDER BY project_code, main_process";
        }
        if ("item".equals(view)) {
            return " ORDER BY material_no";
        }
        if ("bom".equals(view)) {
            return " ORDER BY project_code, parent_pn, bom_pn";
        }
        return " ORDER BY 1";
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