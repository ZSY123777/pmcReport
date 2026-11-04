package com.pva.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 与前端 pvaEditColumnFilter.js 一致：导出按列筛选 / 关键字筛行，避免 rowKey 在 HTTP 中损坏。
 */
public final class PvaInventoryEditExportFilter {

    static final String FILTER_EMPTY = "\u0000EMPTY";

    private PvaInventoryEditExportFilter() {
    }

    public static List<Map<String, Object>> applyColumnFilters(List<Map<String, Object>> rows,
                                                                Map<String, List<String>> columnFilters) {
        if (rows == null || rows.isEmpty() || columnFilters == null || columnFilters.isEmpty()) {
            return rows == null ? new ArrayList<Map<String, Object>>() : rows;
        }
        List<Map.Entry<String, List<String>>> entries = new ArrayList<Map.Entry<String, List<String>>>();
        for (Map.Entry<String, List<String>> e : columnFilters.entrySet()) {
            if (e.getValue() != null) {
                entries.add(e);
            }
        }
        if (entries.isEmpty()) {
            return rows;
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            if (rowPassesColumnFilters(row, entries)) {
                out.add(row);
            }
        }
        return out;
    }

    private static boolean rowPassesColumnFilters(Map<String, Object> row,
                                                  List<Map.Entry<String, List<String>>> entries) {
        for (Map.Entry<String, List<String>> entry : entries) {
            List<String> selected = entry.getValue();
            if (selected == null) {
                continue;
            }
            if (selected.isEmpty()) {
                return false;
            }
            String key = cellFilterKey(row, entry.getKey());
            if (!selected.contains(key)) {
                return false;
            }
        }
        return true;
    }

    public static List<Map<String, Object>> applyKeyword(List<Map<String, Object>> rows, String keyword) {
        if (rows == null || rows.isEmpty()) {
            return rows == null ? new ArrayList<Map<String, Object>>() : rows;
        }
        String q = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            return rows;
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            if (keywordHaystack(row).contains(q)) {
                out.add(row);
            }
        }
        return out;
    }

    private static String keywordHaystack(Map<String, Object> row) {
        StringBuilder sb = new StringBuilder();
        appendHay(sb, row, "MaterialNo", "物料号");
        appendHay(sb, row, "MaterialDesc", "物料描述");
        appendHay(sb, row, "StorageLocation", "仓库", "库位");
        appendHay(sb, row, "ProjectName", "项目");
        appendHay(sb, row, "ProjectNo", "项目号");
        appendHay(sb, row, "Mc", "MC");
        appendHay(sb, row, "LastSubmitUser", "提交人");
        appendHay(sb, row, "Pm", "PM");
        appendHay(sb, row, "Pc", "PC");
        return sb.toString().toLowerCase(Locale.ROOT);
    }

    private static void appendHay(StringBuilder sb, Map<String, Object> row, String... keys) {
        for (String k : keys) {
            Object v = row.get(k);
            if (v != null && !String.valueOf(v).trim().isEmpty()) {
                sb.append(String.valueOf(v).trim()).append(' ');
                return;
            }
        }
    }

    static String cellFilterKey(Map<String, Object> row, String field) {
        if (row == null || field == null || field.isEmpty()) {
            return FILTER_EMPTY;
        }
        String v = firstRaw(row, field, fieldAlias(field));
        if (v.isEmpty()) {
            return FILTER_EMPTY;
        }
        return v;
    }

    /** 与前端 pvaCellFilterKey 一致：非空转 String，不 trim 取值。 */
    private static String firstRaw(Map<String, Object> row, String... keys) {
        for (String k : keys) {
            if (k == null) {
                continue;
            }
            Object v = row.get(k);
            if (v != null && !String.valueOf(v).isEmpty()) {
                return String.valueOf(v);
            }
        }
        return "";
    }

    /**
     * 按页面当前行（工厂+物料号+仓库）精确导出，与列表展示一致。
     */
    public static List<Map<String, Object>> applyDisplayRows(List<Map<String, Object>> queryRows,
                                                             List<Map<String, Object>> displayRows) {
        if (queryRows == null || queryRows.isEmpty()) {
            return queryRows == null ? new ArrayList<Map<String, Object>>() : queryRows;
        }
        if (displayRows == null || displayRows.isEmpty()) {
            return new ArrayList<Map<String, Object>>();
        }
        java.util.Set<String> allow = new java.util.LinkedHashSet<String>();
        for (Map<String, Object> d : displayRows) {
            allow.add(visibleRowKey(
                    pick(d, "plant", "Plant"),
                    pick(d, "materialNo", "MaterialNo"),
                    pick(d, "storageLocation", "StorageLocation")));
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : queryRows) {
            String key = visibleRowKey(
                    firstRaw(row, "Plant", "工厂"),
                    firstRaw(row, "MaterialNo", "物料号"),
                    firstRaw(row, "StorageLocation", "仓库", "库位"));
            if (allow.contains(key)) {
                out.add(row);
            }
        }
        return out;
    }

    private static String pick(Map<String, Object> m, String... keys) {
        for (String k : keys) {
            if (m == null || k == null) {
                continue;
            }
            Object v = m.get(k);
            if (v != null) {
                return String.valueOf(v);
            }
        }
        return "";
    }

    static String visibleRowKey(String plant, String materialNo, String storageLocation) {
        return norm(plant) + "\u0001" + norm(materialNo) + "\u0001" + norm(storageLocation);
    }

    private static String norm(String v) {
        return v == null ? "" : v.trim();
    }

    private static String fieldAlias(String field) {
        if ("MaterialNo".equals(field)) {
            return "物料号";
        }
        if ("Plant".equals(field)) {
            return "工厂";
        }
        if ("StorageLocation".equals(field)) {
            return "仓库";
        }
        if ("ProjectName".equals(field)) {
            return "项目";
        }
        if ("ProjectNo".equals(field)) {
            return "项目号";
        }
        return field;
    }

    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> parseDisplayRows(Object raw) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        if (!(raw instanceof List)) {
            return out;
        }
        for (Object item : (List<Object>) raw) {
            if (item instanceof Map) {
                out.add((Map<String, Object>) item);
            }
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, List<String>> parseColumnFilters(Object raw) {
        Map<String, List<String>> out = new LinkedHashMap<String, List<String>>();
        if (!(raw instanceof Map)) {
            return out;
        }
        for (Map.Entry<?, ?> e : ((Map<?, ?>) raw).entrySet()) {
            if (e.getKey() == null || !(e.getValue() instanceof List)) {
                continue;
            }
            String field = String.valueOf(e.getKey()).trim();
            if (field.isEmpty()) {
                continue;
            }
            List<String> vals = new ArrayList<String>();
            for (Object item : (List<Object>) e.getValue()) {
                if (item != null) {
                    vals.add(String.valueOf(item));
                }
            }
            out.put(field, vals);
        }
        return out;
    }
}
