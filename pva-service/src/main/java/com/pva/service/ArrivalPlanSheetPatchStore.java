package com.pva.service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 到料计划页面服务端缓存：每个登录人最后一次拉到表格时的「数据快照」。
 * 导入 Excel 时用它与上传文件对比，找出新增到料行 / 改动的时间列数量，只提交到料计划行。
 */
public final class ArrivalPlanSheetPatchStore {

    private static final Map<String, Snapshot> BY_USER = new ConcurrentHashMap<>();

    private ArrivalPlanSheetPatchStore() {
    }

    /** 快照：表头 + 当前可见行（列序与后端 headers 一致；每行数组补齐到表头长度），rowNos 与 rows 一一对应 */
    public static final class Snapshot {
        public String[] headers = new String[0];
        public List<List<Object>> rows = new java.util.ArrayList<>();
        public List<Integer> rowNos = new java.util.ArrayList<>();
    }

    public static Snapshot take(String viewer, List<String> headers, List<List<Object>> rows, List<Integer> rowNos) {
        Snapshot s = new Snapshot();
        s.headers = headers == null ? new String[0] : headers.toArray(new String[0]);
        s.rows = rows == null ? new java.util.ArrayList<>() : rows;
        s.rowNos = rowNos == null ? new java.util.ArrayList<>() : rowNos;
        return s;
    }

    public static void put(String viewer, Snapshot snap) {
        BY_USER.put(norm(viewer), snap == null ? new Snapshot() : snap);
    }

    public static Snapshot get(String viewer) {
        return BY_USER.get(norm(viewer));
    }

    public static void invalidate(String viewer) {
        BY_USER.remove(norm(viewer));
    }

    /** 页面保存成功后合入快照（仅已有行；新插行等下次刷新后进入快照） */
    public static void mergeEdits(String viewer, List<Map<String, Object>> edits) {
        if (edits == null || edits.isEmpty()) {
            return;
        }
        Snapshot snap = BY_USER.get(norm(viewer));
        if (snap == null || snap.rows.isEmpty()) {
            return;
        }
        int ncols = Math.max(1, snap.headers.length);
        for (Map<String, Object> e : edits) {
            Object rv = e.get("rowNo");
            if (rv == null) {
                continue;
            }
            int rowNo;
            try {
                rowNo = rv instanceof Number ? ((Number) rv).intValue()
                        : Integer.parseInt(String.valueOf(rv));
            } catch (Exception ignored) {
                continue;
            }
            String colKey = norm(String.valueOf(e.get("colKey"))).toUpperCase(java.util.Locale.ROOT);
            int ci = colLetterToIndex(colKey);
            if (ci < 0 || ci >= snap.headers.length) {
                continue;
            }
            String val = e.get("value") == null ? "" : String.valueOf(e.get("value"));
            for (int i = 0; i < snap.rows.size(); i++) {
                int rn = i < snap.rowNos.size() && snap.rowNos.get(i) != null ? snap.rowNos.get(i) : -1;
                if (rn != rowNo) {
                    continue;
                }
                List<Object> line = snap.rows.get(i);
                while (line.size() < ncols) {
                    line.add(null);
                }
                line.set(ci, val);
            }
        }
    }

    private static int colLetterToIndex(String letters) {
        String id = norm(letters);
        if (id.matches("^\\d+$")) {
            return Integer.parseInt(id) - 1;
        }
        int n = 0;
        for (int i = 0; i < id.length(); i++) {
            n = n * 26 + (Character.toUpperCase(id.charAt(i)) - 'A' + 1);
        }
        return Math.max(0, n - 1);
    }

    private static String norm(String s) {
        return s == null ? "" : s.trim();
    }
}