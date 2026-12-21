package com.pva.mrp;

import com.pva.mrp.mps.MpsPlanCellValueNorm;
import com.pva.mrp.mps.MpsProjectSheetMeta;
import com.pva.mrp.mps.MpsProjectSuiteMetricOrder;
import com.pva.mrp.mps.MpsWeekLabelParse;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 机种产销宽表：固定列 + 模板行序 + mrp_mps_plan_period 日期列。 */
final class MrpPlanSheetGridBuilder {

    private MrpPlanSheetGridBuilder() {
    }

    static List<Map<String, Object>> loadPeriodWeeks(JdbcTemplate jdbc, int fileId) {
        List<Map<String, Object>> periods = jdbc.queryForList(
                "SELECT col_ord, time_label, bucket_start, bucket_end, month_key "
                        + "FROM dbo.mrp_mps_plan_period WHERE file_id = ? ORDER BY col_ord",
                fileId);
        List<Map<String, Object>> weeks = new ArrayList<>();
        for (Map<String, Object> p : periods) {
            LocalDate bucket = toLocalDate(p.get("bucket_start"));
            String timeLabel = str(p.get("time_label"));
            String weekKey = MpsWeekLabelParse.weekColumnKey(timeLabel, bucket);
            Map<String, Object> w = new LinkedHashMap<>();
            w.put("key", weekKey);
            w.put("label", StringUtils.hasText(timeLabel) ? timeLabel : (bucket != null ? bucket.toString() : weekKey));
            w.put("range", bucket != null ? MpsWeekLabelParse.bucketRangeText(bucket) : "");
            w.put("bucket_start", bucket != null ? bucket.toString() : null);
            w.put("col_ord", p.get("col_ord"));
            if (bucket != null) {
                int mk = bucket.getYear() * 12 + bucket.getMonthValue();
                w.put("month_key", bucket.getYear() + "-" + bucket.getMonthValue());
                w.put("month_band", Integer.valueOf(mk % 2));
            }
            weeks.add(w);
        }
        return weeks;
    }

    static List<Map<String, Object>> buildExpandedRows(JdbcTemplate jdbc, int fileId, String projectCode,
            String metricFilter, List<Map<String, Object>> weeks) {
        List<Object> params = new ArrayList<>();
        StringBuilder where = new StringBuilder(
                " WHERE SourceKind = ? AND FileId = ? AND SuiteSeq IS NOT NULL AND MetricSlot IS NOT NULL");
        params.add(MrpProductionPlanIngestService.SOURCE_KIND_MPS);
        params.add(fileId);
        if (StringUtils.hasText(projectCode)) {
            where.append(" AND ProjectCode LIKE ?");
            params.add("%" + projectCode.trim() + "%");
        }
        if (StringUtils.hasText(metricFilter)) {
            where.append(" AND Metric LIKE ?");
            params.add("%" + metricFilter.trim() + "%");
        }
        List<Map<String, Object>> cells = jdbc.queryForList(
                "SELECT SuiteSeq, MetricSlot, SuiteAnchorExcelRow, PeriodColOrd, TimeLabel,"
                        + " BucketStart, ValueRaw, PlanQty, Metric, ProjectCode,"
                        + " Dept, Rate, Pc, RdZhPc, SmMm, Platform, MajorModel, ModelDpMrp,"
                        + " Customer, Config, LastMonthOpenWo, WipModuleOutput, ModuleStock,"
                        + " VimStock, OpenSalesPo, TotalYield, TotalCycle, Multiplier, PicVersion,"
                        + " UploadBatch, ExcelRow,"
                        + " SalesForecastQty, BottleneckQty, OpticsYield, ModuleYield,"
                        + " OpticsCycle, ModuleCycle,"
                        + " OpticsPlant1000, OpticsPlant2000, OpticsPlant5000, OpticsPlant6000,"
                        + " OpticsPlantHuaiAn, OpticsPlantVietnam,"
                        + " ModulePlant1000, ModulePlant2000, ModulePlant5000, ModulePlant6000,"
                        + " ModulePlantHuaiAn, ModulePlantVietnam"
                        + " FROM dbo.mrp_production_plan"
                        + where
                        + " ORDER BY SuiteSeq, ExcelRow, PeriodColOrd",
                params.toArray());
        cells = MrpColumnNames.snakeRows(cells);

        Map<Integer, Map<String, Object>> fixedBySuite = new LinkedHashMap<>();
        for (Map<String, Object> c : cells) {
            if (c.get("period_col_ord") == null) {
                int sq = toInt(c.get("suite_seq"));
                fixedBySuite.putIfAbsent(sq, planSheetRowHeader(c));
            }
        }

        // 分组键 = 套号 + Excel 行号：同一类别行只出现一次，行序与 Excel 完全一致。
        Map<String, Map<String, Object>> headerByRow = new LinkedHashMap<>();
        Map<String, Map<String, String>> cellMap = new LinkedHashMap<>();

        for (Map<String, Object> c : cells) {
            String hk = suiteKey(c) + "|" + toInt(c.get("excel_row"));
            headerByRow.putIfAbsent(hk, planSheetRowHeader(c));
            mergeSuiteFixedHeader(headerByRow.get(hk), fixedBySuite.get(toInt(c.get("suite_seq"))));
            if (headerByRow.get(hk).get("metric") == null
                    || str(headerByRow.get(hk).get("metric")).isEmpty()) {
                headerByRow.get(hk).put("metric", c.get("metric"));
            }

            Integer colOrd = toIntObj(c.get("period_col_ord"));
            String weekKey = weekKeyForCell(c, weeks, colOrd);
            if (weekKey.isEmpty()) {
                continue;
            }
            Map<String, String> cellsForRow = cellMap.computeIfAbsent(hk, k -> new LinkedHashMap<>());
            cellsForRow.put(weekKey, planCellDisplay(c));
        }

        List<Map<String, Object>> expanded = new ArrayList<>();
        for (Map.Entry<String, Map<String, Object>> e : headerByRow.entrySet()) {
            Map<String, Object> wide = e.getValue();
            mergeSuiteFixedHeader(wide, fixedBySuite.get(toInt(wide.get("suite_seq"))));
            wide.put("cells", cellMap.getOrDefault(e.getKey(), new LinkedHashMap<>()));
            wide.put("suite_anchor_row", wide.get("suite_anchor_excel_row"));
            wide.put("suiteAnchorRow", wide.get("suite_anchor_excel_row"));
            expanded.add(wide);
        }
        return fillTemplateRows(expanded, cells, weeks);
    }

    /**
     * 每组按固定模板行序补齐：销售预测 → 瓶颈物料 → 良率 → 周期 → Optics/Module 各厂别投产比例。
     * Excel 里没有该行就补空行（cells 为空），保证每组行数与行序完全一致。
     */
    private static List<Map<String, Object>> fillTemplateRows(List<Map<String, Object>> rows,
            List<Map<String, Object>> cells, List<Map<String, Object>> weeks) {
        if (rows.isEmpty()) {
            return rows;
        }
        List<String> plantIds = MpsProjectSuiteMetricOrder.templatePlantIds();
        List<String> templates = MpsProjectSuiteMetricOrder.suiteMetricTemplates(plantIds);

        Map<Integer, Map<String, Object>> fixedBySuite = new LinkedHashMap<>();
        Map<Integer, String> salesBySuite = new LinkedHashMap<>();
        Map<Integer, Map<String, Map<String, Object>>> bySuiteMetric = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            int sq = toInt(r.get("suite_seq"));
            fixedBySuite.putIfAbsent(sq, r);
            String metric = str(r.get("metric"));
            if (MpsProjectSheetMeta.isSalesForecastBizCategory(metric)) {
                salesBySuite.putIfAbsent(sq, metric);
            }
            bySuiteMetric.computeIfAbsent(sq, k -> new LinkedHashMap<>()).put(normMetric(metric), r);
        }

        List<Map<String, Object>> out = new ArrayList<>();
        for (Integer sq : bySuiteMetric.keySet()) {
            Map<String, Map<String, Object>> found = bySuiteMetric.get(sq);
            Map<String, Object> base = fixedBySuite.get(sq);
            String sales = salesBySuite.getOrDefault(sq, "销售预测");

            Map<String, Object> salesRow = found.get(normMetric(sales));
            if (salesRow == null) {
                salesRow = blankRow(base, sales, 0);
            }
            out.add(salesRow);

            // 18 个类别全部从各自的独立列取周格值。
            Map<String, Map<String, String>> columnCells = columnCellsByWeek(cells, sq, weeks);
            for (int i = 0; i < templates.size(); i++) {
                String tpl = templates.get(i);
                Map<String, Object> hit = findTemplateRow(found, tpl);
                Map<String, Object> row = hit != null ? hit : blankRow(base, tpl, i + 1);
                String column = MpsPlanCellValueNorm.metricValueColumn(tpl);
                if (column != null) {
                    Map<String, String> values = columnCells.get(MrpColumnNames.toSnake(column));
                    if (values != null && !values.isEmpty()) {
                        row.put("cells", values);
                    }
                }
                out.add(row);
            }
        }
        return out;
    }

    /**
     * 套内每个类别独立列 → 「周 → 显示值」。值来自该套周次行（同一套各列值相同，取首个非空）。
     */
    private static Map<String, Map<String, String>> columnCellsByWeek(List<Map<String, Object>> rows,
            int suiteSeq, List<Map<String, Object>> weeks) {
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        List<String> weekKeys = new ArrayList<>();
        if (weeks != null) {
            for (Map<String, Object> w : weeks) {
                String key = str(w.get("key"));
                if (!key.isEmpty()) {
                    weekKeys.add(key);
                }
            }
        }
        String[] columns = {
                "sales_forecast_qty", "bottleneck_qty", "optics_yield", "module_yield",
                "optics_cycle", "module_cycle",
                "optics_plant1000", "optics_plant2000", "optics_plant5000", "optics_plant6000",
                "optics_plant_huai_an", "optics_plant_vietnam",
                "module_plant1000", "module_plant2000", "module_plant5000", "module_plant6000",
                "module_plant_huai_an", "module_plant_vietnam"
        };
        for (Map<String, Object> r : rows) {
            if (toInt(r.get("suite_seq")) != suiteSeq) {
                continue;
            }
            for (String col : columns) {
                if (out.containsKey(col)) {
                    continue;
                }
                Object v = r.get(col);
                if (v == null) {
                    continue;
                }
                String text = formatMetricValue(col, v);
                Map<String, String> target = new LinkedHashMap<>();
                for (String weekKey : weekKeys) {
                    target.put(weekKey, text);
                }
                out.put(col, target);
            }
        }
        return out;
    }

    /** 百分比列显示 100%，数量/周期显示数字。 */
    private static String formatMetricValue(String column, Object v) {
        boolean percent = column.endsWith("_yield") || column.contains("_plant");
        if (!percent) {
            try {
                double d = Double.parseDouble(String.valueOf(v));
                if (d == Math.floor(d)) {
                    return String.valueOf((long) d);
                }
                return String.valueOf(Math.round(d * 10000d) / 10000d);
            } catch (Exception e) {
                return String.valueOf(v);
            }
        }
        return formatShare(v);
    }

    /** 模板行（如「Optics 投产厂别 (1000)」）→ 库里的列名（snake_case）。 */
    static String plantColumnForTemplate(String template) {
        String column = MpsPlanCellValueNorm.plantShareColumn(template);
        return column == null ? null : MrpColumnNames.toSnake(column);
    }

    private static String formatShare(Object v) {
        try {
            double d = Double.parseDouble(String.valueOf(v));
            double pct = d * 100d;
            if (pct >= 99.95d && pct <= 100.05d) {
                return "100%";
            }
            String text = String.valueOf(Math.round(pct * 100d) / 100d);
            if (text.endsWith(".0")) {
                text = text.substring(0, text.length() - 2);
            }
            return text + "%";
        } catch (Exception e) {
            return String.valueOf(v);
        }
    }

    private static Map<String, Object> findTemplateRow(Map<String, Map<String, Object>> found, String tpl) {
        Map<String, Object> exact = found.get(normMetric(tpl));
        if (exact != null) {
            return exact;
        }
        for (Map.Entry<String, Map<String, Object>> e : found.entrySet()) {
            if (MpsProjectSuiteMetricOrder.matchesMetric(e.getKey(), tpl)) {
                return e.getValue();
            }
        }
        return null;
    }

    private static Map<String, Object> blankRow(Map<String, Object> base, String metric, int slot) {
        Map<String, Object> wide = base != null
                ? new LinkedHashMap<>(base)
                : new LinkedHashMap<String, Object>();
        wide.put("metric", metric);
        wide.put("metric_slot", Integer.valueOf(slot));
        wide.put("cells", new LinkedHashMap<String, String>());
        return wide;
    }

    private static String normMetric(String metric) {
        return metric == null ? "" : metric.trim();
    }

    private static String weekKeyForCell(Map<String, Object> c, List<Map<String, Object>> weeks,
            Integer colOrd) {
        if (colOrd != null && weeks != null) {
            for (Map<String, Object> w : weeks) {
                Object ord = w.get("col_ord");
                if (ord != null && colOrd.intValue() == ((Number) ord).intValue()) {
                    return str(w.get("key"));
                }
            }
        }
        String timeLabel = str(c.get("time_label"));
        LocalDate bucket = toLocalDate(c.get("bucket_start"));
        return MpsWeekLabelParse.weekColumnKey(timeLabel, bucket);
    }

    private static String suiteKey(Map<String, Object> c) {
        return String.valueOf(toInt(c.get("suite_seq")));
    }

    private static void mergeSuiteFixedHeader(Map<String, Object> wide, Map<String, Object> fixed) {
        if (wide == null || fixed == null) {
            return;
        }
        String[] props = {
                "dept", "rate", "pc", "rd_zh_pc", "sm_mm", "platform", "major_model", "model_dp_mrp",
                "customer", "config", "last_month_open_wo", "wip_module_output", "module_stock",
                "vim_stock", "open_sales_po", "total_yield", "total_cycle", "pic_version", "multiplier",
                "suite_anchor_excel_row", "project_code"
        };
        for (String p : props) {
            Object cur = wide.get(p);
            if (cur == null || str(cur).isEmpty()) {
                Object fv = fixed.get(p);
                if (fv != null) {
                    wide.put(p, fv);
                }
            }
        }
    }

    private static Map<String, Object> planSheetRowHeader(Map<String, Object> row) {
        Map<String, Object> wide = new LinkedHashMap<>();
        wide.put("excel_row", row.get("excel_row"));
        wide.put("suite_seq", row.get("suite_seq"));
        wide.put("metric_slot", row.get("metric_slot"));
        wide.put("suite_anchor_excel_row", row.get("suite_anchor_excel_row"));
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

    private static String planCellDisplay(Map<String, Object> row) {
        String raw = str(row.get("value_raw"));
        if (StringUtils.hasText(raw)) {
            return raw.trim();
        }
        Object qty = row.get("plan_qty");
        return qty == null ? "" : String.valueOf(qty);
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
        return null;
    }

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    private static int toInt(Object v) {
        Integer n = toIntObj(v);
        return n == null ? 0 : n.intValue();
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
}