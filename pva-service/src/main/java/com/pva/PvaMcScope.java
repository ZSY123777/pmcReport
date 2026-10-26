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

    public static String rowPc(Map<String, Object> row) {
        if (row == null) {
            return "";
        }
        Object value = row.get("PC");
        if (value == null || String.valueOf(value).trim().isEmpty()) {
            value = row.get("Pc");
        }
        return value == null ? "" : String.valueOf(value).trim();
    }

    /** 提交人与行上 MC（项目所属 MC）不一致，表示他人把项目改到了本 MC 范围。 */
    public static boolean isForeignSubmit(String lastSubmitUser, String rowMc) {
        String submit = lastSubmitUser == null ? "" : lastSubmitUser.trim();
        if (submit.isEmpty()) {
            return false;
        }
        String mc = rowMc == null ? "" : rowMc.trim();
        if (mc.isEmpty() || "NA".equalsIgnoreCase(mc)) {
            return false;
        }
        return !matches(submit, mc);
    }

    /**
     * 库内已有项目时：仅项目清单上的 MC 持有者可改。
     * 库内仍无项目时：由 {@link #rowAllowed} 按可见范围判断可否认领。
     */
    public static boolean viewerHoldsProjectMc(String restrictMc, String projectNo, String projectName,
                                               String projectMc) {
        return viewerHoldsProjectMcOrPc(restrictMc, projectNo, projectName, projectMc, "");
    }

    /** 项目清单上的 MC 或 PC 与登录名一致即可改该项目库存。 */
    public static boolean viewerHoldsProjectMcOrPc(String restrictMc, String projectNo, String projectName,
                                                   String projectMc, String projectPc) {
        if (restrictMc == null) {
            return true;
        }
        if (restrictMc.isEmpty()) {
            return false;
        }
        if (isBlankProject(projectNo) && isBlankProject(projectName)) {
            return true;
        }
        if (matches(projectMc, restrictMc) || matches(projectPc, restrictMc)) {
            return true;
        }
        return false;
    }

    private static boolean isBlankProject(String value) {
        if (value == null) {
            return true;
        }
        String text = value.trim();
        return text.isEmpty() || "NA".equalsIgnoreCase(text);
    }

    public static boolean rowAllowed(Map<String, Object> row, String restrictMc, Set<String> projectKeys) {
        if (restrictMc == null) {
            return true;
        }
        if (restrictMc.isEmpty()) {
            return false;
        }
        String mc = rowMc(row);
        if (!mc.isEmpty() && !"NA".equalsIgnoreCase(mc) && matches(mc, restrictMc)) {
            return true;
        }
        String pc = rowPc(row);
        if (!pc.isEmpty() && !"NA".equalsIgnoreCase(pc) && matches(pc, restrictMc)) {
            return true;
        }
        if (projectKeys == null || projectKeys.isEmpty()) {
            return false;
        }
        return containsProjectKey(row, projectKeys);
    }

    /**
     * 原材料只给该项目 MC；成品、半成品只给该项目 PC。
     * 同一人既是 MC 又是 PC 时两类都可见。看全部账号不要走这里。
     */
    public static boolean allowsStockRole(String viewer, String rowMc, String rowPc, String kind) {
        if (viewer == null) {
            return true;
        }
        String name = viewer.trim();
        if (name.isEmpty()) {
            return false;
        }
        if (isPcStockKind(kind)) {
            return matches(rowPc, name);
        }
        return matches(rowMc, name);
    }

    public static boolean isPcStockKind(String kind) {
        if (kind == null) {
            return false;
        }
        String text = kind.trim();
        return "成品".equals(text) || "半成品".equals(text);
    }

    /** 登录名与行上 MC 或 PC 一致即可维护该行（看全部账号不在此判断）。 */
    public static boolean viewerOwnsRow(String viewer, Map<String, Object> row) {
        String name = viewer == null ? "" : viewer.trim();
        if (name.isEmpty() || row == null) {
            return false;
        }
        return matches(rowMc(row), name) || matches(rowPc(row), name);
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
