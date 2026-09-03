package com.pva;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 登录用户即 MC。李敏 / 刘贺西 / 孙静 / 赵永晓 / admin 看全部，其他人只看本人。
 * restrictMc() 为 null 表示不限制；空串表示未登录，结果应为空。
 */
public final class PvaMcScope {

    private static final Set<String> VIEW_ALL = new HashSet<String>(Arrays.asList(
            "李敏", "刘贺西", "孙静", "赵永晓", "admin"));

    private PvaMcScope() {
    }

    public static String restrictMc(String viewer) {
        String name = viewer == null ? "" : viewer.trim();
        if (name.isEmpty()) {
            return "";
        }
        if (isViewAll(name)) {
            return null;
        }
        return name;
    }

    public static boolean isViewAll(String viewer) {
        String name = viewer == null ? "" : viewer.trim();
        if (name.isEmpty()) {
            return false;
        }
        if (VIEW_ALL.contains(name)) {
            return true;
        }
        return VIEW_ALL.contains(name.toLowerCase(Locale.ROOT));
    }

    public static boolean matches(Object rowMc, String restrictMc) {
        if (restrictMc == null) {
            return true;
        }
        if (restrictMc.isEmpty()) {
            return false;
        }
        String value = rowMc == null ? "" : String.valueOf(rowMc).trim();
        if (value.isEmpty() || "NA".equalsIgnoreCase(value)) {
            return false;
        }
        if (restrictMc.equalsIgnoreCase(value)) {
            return true;
        }
        String[] parts = value.split("[/／,，;；\\s]+");
        for (String part : parts) {
            if (restrictMc.equalsIgnoreCase(part.trim())) {
                return true;
            }
        }
        return false;
    }

    public static String rowMc(Map<String, Object> row) {
        if (row == null) {
            return "";
        }
        Object value = row.get("MC");
        if (value == null || String.valueOf(value).trim().isEmpty()) {
            value = row.get("Mc");
        }
        return value == null ? "" : String.valueOf(value).trim();
    }

    public static boolean rowAllowed(Map<String, Object> row, String restrictMc, Set<String> projectKeys) {
        if (restrictMc == null) {
            return true;
        }
        if (restrictMc.isEmpty()) {
            return false;
        }
        if (matches(rowMc(row), restrictMc)) {
            return true;
        }
        if (projectKeys == null || projectKeys.isEmpty()) {
            return false;
        }
        return containsProjectKey(row, projectKeys);
    }

    private static boolean containsProjectKey(Map<String, Object> row, Set<String> projectKeys) {
        String[] keys = {
                "项目号", "ProjectNo", "项目", "项目清单", "ProjectName", "ProjectLookup",
                "项目2-合并", "ProjectNameMerged", "项目代码", "ProjectCode"
        };
        for (String key : keys) {
            Object value = row.get(key);
            if (value == null) {
                continue;
            }
            String text = String.valueOf(value).trim();
            if (!text.isEmpty() && projectKeys.contains(text.toUpperCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }
}
