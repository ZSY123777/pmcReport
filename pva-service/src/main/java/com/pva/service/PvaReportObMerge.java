package com.pva.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 分析报表专用：项目号尾缀 -OB 并入主项目号（如 500491-1-OB → 500491-1），金额/数量求和。
 * 维护页原始数据不经过此类。
 */
final class PvaReportObMerge {

    private static final Set<String> PROJECT_LABEL_KEYS = new HashSet<String>(Arrays.asList(
            "项目号", "ProjectNo", "项目代码", "ProjectCode", "项目", "项目名称", "ProjectName",
            "项目清单", "项目2-合并", "项目描述（维护）", "MaintProjectNo", "MaintProjectName",
            "项目组", "产品组", "项目组"
    ));

    private static final Set<String> SUMMARY_SKIP_KEYS = new HashSet<String>(Arrays.asList(
            "项目2-合并", "项目清单", "产品组", "转产状态", "项目号", "MC", "PM", "PDM",
            "_level", "_id", "_parent", "预算使用率", "_cdRollup"
    ));

    private PvaReportObMerge() {
    }

    static List<Map<String, Object>> mergeWorkbookDetailRows(List<Map<String, Object>> details) {
        if (details == null || details.isEmpty()) {
            return details;
        }
        Map<String, List<Map<String, Object>>> byBase = new LinkedHashMap<String, List<Map<String, Object>>>();
        for (Map<String, Object> row : details) {
            String key = workbookMergeKey(row);
            List<Map<String, Object>> bucket = byBase.get(key);
            if (bucket == null) {
                bucket = new ArrayList<Map<String, Object>>();
                byBase.put(key, bucket);
            }
            bucket.add(row);
        }
        List<Map<String, Object>> merged = new ArrayList<Map<String, Object>>();
        for (List<Map<String, Object>> lines : byBase.values()) {
            if (lines.size() == 1) {
                merged.add(normalizeWorkbookProjectLabels(lines.get(0)));
                continue;
            }
            Map<String, Object> preferred = pickPreferredSummaryRow(lines);
            Map<String, Object> combined = new LinkedHashMap<String, Object>(preferred);
            sumWorkbookNumeric(combined, lines);
            boolean cdRollup = false;
            for (Map<String, Object> line : lines) {
                if (Boolean.TRUE.equals(line.get("_cdRollup"))) {
                    cdRollup = true;
                    break;
                }
            }
            if (cdRollup) {
                combined.put("_cdRollup", Boolean.TRUE);
            } else {
                combined.remove("_cdRollup");
            }
            normalizeWorkbookProjectLabels(combined);
            applyWorkbookRates(combined);
            PvaWorkbookLogic.refreshClassConsumeTotals(combined);
            merged.add(combined);
        }
        return merged;
    }

    static void mergeQueryRows(String reportKey, List<Map<String, Object>> rows,
                               Map<String, Map<String, String>> projectInfos) {
        mergeQueryRows(reportKey, rows, projectInfos, true);
    }

    /**
     * @param collapseLines false 时只改写项目号/名（研发物耗等多行透视源表不能 fold，否则月度物耗会丢）
     */
    static void mergeQueryRows(String reportKey, List<Map<String, Object>> rows,
                               Map<String, Map<String, String>> projectInfos,
                               boolean collapseLines) {
        if (rows == null || rows.isEmpty() || "projectList".equals(reportKey)) {
            return;
        }
        for (Map<String, Object> row : rows) {
            applyBaseProjectLabels(row, projectInfos);
        }
        if (!collapseLines || !isLineLevelReport(reportKey) || isMultiRowConsumeSource(reportKey)) {
            return;
        }
        collapseDuplicateRows(rows, reportKey);
    }

    private static boolean isMultiRowConsumeSource(String reportKey) {
        return "rdConsume".equals(reportKey) || "workOrders".equals(reportKey);
    }

    private static boolean isLineLevelReport(String reportKey) {
        return "inventory".equals(reportKey) || "opo".equals(reportKey) || "wip".equals(reportKey)
                || "doWip".equals(reportKey) || "doWipProject".equals(reportKey)
                || "rdConsume".equals(reportKey) || "projectBudget".equals(reportKey)
                || "workOrders".equals(reportKey) || "pr".equals(reportKey)
                || "consumeAnalysis".equals(reportKey);
    }

    private static void collapseDuplicateRows(List<Map<String, Object>> rows, String reportKey) {
        Map<String, Map<String, Object>> grouped = new LinkedHashMap<String, Map<String, Object>>();
        List<Map<String, Object>> order = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            String key = lineMergeKey(row, reportKey);
            Map<String, Object> existing = grouped.get(key);
            if (existing == null) {
                grouped.put(key, row);
                order.add(row);
            } else {
                sumInto(existing, row);
            }
        }
        rows.clear();
        rows.addAll(order);
    }

    private static String lineMergeKey(Map<String, Object> row, String reportKey) {
        if ("inventory".equals(reportKey)) {
            return inventoryLineKey(row);
        }
        if ("opo".equals(reportKey)) {
            return opoLineKey(row);
        }
        if ("wip".equals(reportKey)) {
            return wipLineKey(row);
        }
        if ("workOrders".equals(reportKey)) {
            return workOrderLineKey(row);
        }
        StringBuilder sb = new StringBuilder(reportKey).append('\u0001');
        List<String> keys = new ArrayList<String>(row.keySet());
        keys.sort(String::compareTo);
        for (String key : keys) {
            if (isObMergeExcludedKey(key)) {
                continue;
            }
            Object value = row.get(key);
            if (value == null || isNumericMergeValue(value)) {
                continue;
            }
            sb.append(key).append('=').append(String.valueOf(value).trim()).append('\u0001');
        }
        return sb.toString();
    }

    private static boolean isObMergeExcludedKey(String key) {
        return key == null || key.startsWith("_") || PROJECT_LABEL_KEYS.contains(key);
    }

    private static String workOrderLineKey(Map<String, Object> row) {
        return "wo\u0001"
                + baseProjectNo(row) + '\u0001'
                + text(row.get("MoveType")) + '\u0001'
                + text(row.get("PostingDate")) + '\u0001'
                + text(row.get("MaterialNo")) + '\u0001'
                + text(row.get("Currency"));
    }

    private static String inventoryLineKey(Map<String, Object> row) {
        String plant = firstNonEmpty(row, "Plant", "工厂");
        String wh = firstNonEmpty(row, "Warehouse", "库位", "StorageLocation");
        return "inv\u0001"
                + text(row.get("MaterialNo")) + '\u0001'
                + plant + '\u0001'
                + wh + '\u0001'
                + text(row.get("Batch")) + '\u0001'
                + text(row.get("SpecialStock")) + '\u0001'
                + text(row.get("ValuationType")) + '\u0001'
                + text(row.get("StockCategory")) + '\u0001'
                + baseProjectNo(row);
    }

    private static String opoLineKey(Map<String, Object> row) {
        // 与 PVA_Opo / unique 口径一致用 ItemNo（行项目号），勿用不存在的 PurchaseOrderItem
        String item = firstNonEmpty(row, "ItemNo", "行项目号", "PurchaseOrderItem");
        return "opo\u0001"
                + text(row.get("MaterialNo")) + '\u0001'
                + text(row.get("PurchaseOrder")) + '\u0001'
                + item + '\u0001'
                + text(row.get("CompanyCode")) + '\u0001'
                + baseProjectNo(row);
    }

    private static String wipLineKey(Map<String, Object> row) {
        return "wip\u0001"
                + text(row.get("WoNo")) + '\u0001'
                + text(row.get("MaterialNo")) + '\u0001'
                + text(row.get("Plant")) + '\u0001'
                + text(row.get("WoType")) + '\u0001'
                + baseProjectNo(row);
    }

    private static String baseProjectNo(Map<String, Object> row) {
        return PvaProjectText.stripObProjectNoSuffix(firstNonEmpty(row,
                "项目号", "ProjectNo", "项目代码", "ProjectCode", "MaintProjectNo"));
    }

    private static void applyBaseProjectLabels(Map<String, Object> row,
                                               Map<String, Map<String, String>> projectInfos) {
        String rawNo = firstNonEmpty(row,
                "项目号", "ProjectNo", "项目代码", "ProjectCode", "MaintProjectNo");
        String baseNo = PvaProjectText.stripObProjectNoSuffix(rawNo);
        if (baseNo.isEmpty()) {
            return;
        }
        Map<String, String> info = lookupProject(projectInfos, baseNo, rawNo);
        String displayNo = firstNonEmpty(info == null ? null : info.get("projectNo"), baseNo);
        String displayName = info == null ? "" : firstNonEmpty(info.get("projectName"), info.get("merged"));
        if (row.containsKey("项目号")) {
            row.put("项目号", displayNo);
        }
        if (row.containsKey("ProjectNo")) {
            row.put("ProjectNo", displayNo);
        }
        if (row.containsKey("项目代码")) {
            row.put("项目代码", displayNo);
        }
        if (row.containsKey("ProjectCode")) {
            row.put("ProjectCode", displayNo);
        }
        if (row.containsKey("MaintProjectNo")) {
            row.put("MaintProjectNo", displayNo);
        }
        if (!displayName.isEmpty()) {
            if (row.containsKey("项目")) {
                row.put("项目", displayName);
            }
            if (row.containsKey("项目名称")) {
                row.put("项目名称", displayName);
            }
            if (row.containsKey("ProjectName")) {
                row.put("ProjectName", displayName);
            }
            if (row.containsKey("MaintProjectName")) {
                row.put("MaintProjectName", displayName);
            }
            if (info != null) {
                if (row.containsKey("产品组") && !text(row.get("产品组")).isEmpty()) {
                    row.put("产品组", na(info.get("productGroup4")));
                }
                if (row.containsKey("PDM")) {
                    row.put("PDM", na(info.get("pdm")));
                }
                if (row.containsKey("PM")) {
                    row.put("PM", na(info.get("pm")));
                }
                if (row.containsKey("MC") || row.containsKey("Mc")) {
                    row.put("MC", na(info.get("mc")));
                    row.put("Mc", na(info.get("mc")));
                }
            }
        }
    }

    private static Map<String, String> lookupProject(Map<String, Map<String, String>> projectInfos,
                                                     String baseNo, String rawNo) {
        if (projectInfos == null) {
            return null;
        }
        Map<String, String> found = projectInfos.get(baseNo);
        if (found != null) {
            return found;
        }
        found = projectInfos.get(rawNo);
        if (found != null) {
            return found;
        }
        for (Map.Entry<String, Map<String, String>> entry : projectInfos.entrySet()) {
            if (entry.getKey() != null && baseNo.equalsIgnoreCase(entry.getKey().trim())) {
                return entry.getValue();
            }
        }
        return null;
    }

    private static String workbookMergeKey(Map<String, Object> row) {
        String no = PvaProjectText.stripObProjectNoSuffix(text(row.get("项目号")));
        if (!no.isEmpty()) {
            return "no:" + no.toUpperCase(Locale.ROOT);
        }
        String name = text(row.get("项目清单"));
        return "name:" + name;
    }

    private static Map<String, Object> pickPreferredSummaryRow(List<Map<String, Object>> lines) {
        for (Map<String, Object> line : lines) {
            String no = text(line.get("项目号"));
            if (!no.isEmpty() && !PvaProjectText.hasObProjectNoSuffix(no)) {
                return line;
            }
        }
        return lines.get(0);
    }

    private static Map<String, Object> normalizeWorkbookProjectLabels(Map<String, Object> row) {
        String baseNo = PvaProjectText.stripObProjectNoSuffix(text(row.get("项目号")));
        if (!baseNo.isEmpty()) {
            row.put("项目号", baseNo);
            if (PvaProjectText.hasObProjectNoSuffix(text(row.get("项目清单")))) {
                // keep list name from preferred row
            }
        }
        return row;
    }

    private static void sumWorkbookNumeric(Map<String, Object> target, List<Map<String, Object>> lines) {
        Set<String> keys = new LinkedHashSet<String>();
        for (Map<String, Object> line : lines) {
            for (String key : line.keySet()) {
                if (key != null && !key.startsWith("_") && !SUMMARY_SKIP_KEYS.contains(key)) {
                    keys.add(key);
                }
            }
        }
        for (String key : keys) {
            BigDecimal total = BigDecimal.ZERO;
            boolean any = false;
            for (Map<String, Object> line : lines) {
                BigDecimal part = toBigDecimal(line.get(key));
                if (part != null) {
                    total = total.add(part);
                    any = true;
                }
            }
            if (any) {
                target.put(key, total);
            }
        }
    }

    private static void applyWorkbookRates(Map<String, Object> row) {
        BigDecimal budget = toBigDecimal(row.get("物耗预算 Y26"));
        if (budget == null) {
            budget = toBigDecimal(row.get("2026预算"));
        }
        BigDecimal consume = toBigDecimal(row.get("物耗-合计 1月~6月"));
        if (consume == null) {
            consume = toBigDecimal(row.get("物耗财务-合计"));
        }
        if (budget != null && consume != null && budget.compareTo(BigDecimal.ZERO) > 0) {
            row.put("预算使用率", consume.divide(budget, 6, BigDecimal.ROUND_HALF_UP));
        }
    }

    private static void sumInto(Map<String, Object> target, Map<String, Object> extra) {
        for (Map.Entry<String, Object> entry : extra.entrySet()) {
            String key = entry.getKey();
            if (key == null || key.startsWith("_") || PROJECT_LABEL_KEYS.contains(key)) {
                continue;
            }
            Object value = entry.getValue();
            if (!isNumericMergeValue(value)) {
                continue;
            }
            BigDecimal a = toBigDecimal(target.get(key));
            BigDecimal b = toBigDecimal(value);
            if (b == null) {
                continue;
            }
            if (a == null) {
                target.put(key, b);
            } else {
                target.put(key, a.add(b));
            }
        }
    }

    private static boolean isNumericMergeValue(Object value) {
        if (value instanceof Number) {
            return true;
        }
        if (value == null) {
            return false;
        }
        String s = String.valueOf(value).trim().replace(",", "");
        if (s.isEmpty()) {
            return false;
        }
        try {
            new BigDecimal(s);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static BigDecimal toBigDecimal(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal) {
            return (BigDecimal) value;
        }
        if (value instanceof Number) {
            return BigDecimal.valueOf(((Number) value).doubleValue());
        }
        String s = String.valueOf(value).trim().replace(",", "");
        if (s.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(s);
        } catch (Exception e) {
            return null;
        }
    }

    private static String firstNonEmpty(Map<String, Object> row, String... keys) {
        if (row == null) {
            return "";
        }
        for (String key : keys) {
            String value = text(row.get(key));
            if (!value.isEmpty()) {
                return value;
            }
        }
        return "";
    }

    private static String firstNonEmpty(String a, String b) {
        if (a != null && !a.trim().isEmpty()) {
            return a.trim();
        }
        return b == null ? "" : b.trim();
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static String na(String value) {
        return value == null || value.trim().isEmpty() ? "NA" : value.trim();
    }
}
