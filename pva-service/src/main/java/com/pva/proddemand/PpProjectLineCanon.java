package com.pva.proddemand;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 同一项目号+项目代码+制程：优先 MFG 的良率/制程周期/Join 列，无 MFG 再用 LAB。
 * 厂区不参与去重（后续会删列）。
 */
final class PpProjectLineCanon {

    private PpProjectLineCanon() {
    }

    static String projectProcessKey(Map<String, Object> row) {
        if (row == null) {
            return "";
        }
        return str(row.get("ProjectName")) + "|" + str(row.get("ProjectCode")) + "|"
                + str(row.get("ProcessStage"));
    }

    static Map<String, Map<String, Object>> index(Collection<Map<String, Object>> rows) {
        Map<String, Map<String, Object>> best = new LinkedHashMap<>();
        if (rows == null) {
            return best;
        }
        for (Map<String, Object> row : rows) {
            if (row == null) {
                continue;
            }
            String key = projectProcessKey(row);
            if (key.equals("||")) {
                continue;
            }
            Map<String, Object> prev = best.get(key);
            if (prev == null || betterThan(row, prev)) {
                best.put(key, row);
            }
        }
        return best;
    }

    /** 导出用：本行有值保留；空时才用 MFG/LAB canonical 的制程周期与 Join 列。 */
    static Map<String, Object> exportMeta(Map<String, Object> row, Map<String, Map<String, Object>> canon) {
        if (row == null) {
            return Map.of();
        }
        Map<String, Object> out = new LinkedHashMap<>(row);
        if (canon == null) {
            return out;
        }
        Map<String, Object> src = canon.get(projectProcessKey(row));
        if (src == null) {
            return out;
        }
        copyIfEmpty(out, src, "PC");
        copyIfEmpty(out, src, "ProductFamily");
        copyIfEmpty(out, src, "PM");
        copyIfEmpty(out, src, "ProjectName");
        copyIfEmpty(out, src, "ProjectCode");
        copyIfEmpty(out, src, "PriorityLevel");
        // 厂区/线别/制程每组三行独立，禁止按项目+制程 canonical 互相覆盖（避免 5000 Module 变成 1000）
        if (PpDetailProcessSub.isPlanOutputItem(out.get("Item"))) {
            copyIfEmpty(out, src, "ProcessSub");
        } else {
            out.put("ProcessSub", "");
        }
        copyIfEmpty(out, src, "JoinColA");
        copyIfEmpty(out, src, "JoinColB");
        copyIfEmpty(out, src, "JoinColC");
        copyIfEmpty(out, src, "JoinColD");
        return out;
    }

    /** 良率周列：同项目+制程下按 MFG→LAB 取第一个非空 YieldValue。 */
    static BigDecimal firstYieldValue(String projectKey, int periodCol,
                                      Map<Integer, Map<String, Object>> metaByRow,
                                      Map<Integer, Map<Integer, BigDecimal>> yieldByRowCol) {
        if (projectKey == null || projectKey.isEmpty() || metaByRow == null) {
            return null;
        }
        List<Integer> rowNos = new ArrayList<>();
        for (Map.Entry<Integer, Map<String, Object>> e : metaByRow.entrySet()) {
            if (projectKey.equals(projectProcessKey(e.getValue()))) {
                rowNos.add(e.getKey());
            }
        }
        rowNos.sort(Comparator.comparingInt(r -> lineRank(metaByRow.get(r).get("LineType"))));
        for (int rowNo : rowNos) {
            if (yieldByRowCol == null) {
                continue;
            }
            Map<Integer, BigDecimal> cols = yieldByRowCol.get(rowNo);
            if (cols == null) {
                continue;
            }
            BigDecimal v = cols.get(periodCol);
            if (v != null) {
                return v;
            }
        }
        return null;
    }

    static Set<Integer> yieldPeriodCols(String projectKey, Map<Integer, Map<String, Object>> metaByRow,
                                        Map<Integer, Map<Integer, BigDecimal>> yieldByRowCol) {
        Set<Integer> cols = new TreeSet<>();
        if (metaByRow == null) {
            return cols;
        }
        for (Map.Entry<Integer, Map<String, Object>> e : metaByRow.entrySet()) {
            if (!projectKey.equals(projectProcessKey(e.getValue()))) {
                continue;
            }
            Map<Integer, BigDecimal> row = yieldByRowCol == null ? null : yieldByRowCol.get(e.getKey());
            if (row != null) {
                cols.addAll(row.keySet());
            }
        }
        return cols;
    }

    static List<Map<String, Object>> dedupeYieldRows(Collection<Map<String, Object>> rows) {
        Map<String, Map<String, Object>> canon = index(rows);
        List<Map<String, Object>> list = new ArrayList<>(canon.values());
        list.sort(Comparator.comparing(PpProjectLineCanon::projectProcessKey));
        return list;
    }

    static int lineRank(Object lineType) {
        String t = str(lineType).toUpperCase(Locale.ROOT);
        if (t.contains("MFG")) {
            return 0;
        }
        if (t.contains("LAB")) {
            return 1;
        }
        return 2;
    }

    private static boolean betterThan(Map<String, Object> row, Map<String, Object> prev) {
        int r = lineRank(row.get("LineType"));
        int p = lineRank(prev.get("LineType"));
        if (r != p) {
            return r < p;
        }
        return rowNo(row) < rowNo(prev);
    }

    private static int rowNo(Map<String, Object> row) {
        Object n = row.get("RowNo");
        if (n instanceof Number) {
            return ((Number) n).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(n));
        } catch (NumberFormatException ex) {
            return Integer.MAX_VALUE;
        }
    }

    private static void copyIfEmpty(Map<String, Object> out, Map<String, Object> src, String key) {
        if (isBlank(out.get(key)) && !isBlank(src.get(key))) {
            out.put(key, src.get(key));
        }
    }

    static boolean isBlank(Object value) {
        if (value == null) {
            return true;
        }
        return str(value).isEmpty();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
