package com.pva.proddemand;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Excel 合并格导入/导出/网页：PC、项目等只在首行有值时向下补齐。 */
final class PpDetailMetaCarry {

    /** 仅项目级合并格向下补；厂区/线别/制程每组三行各自独立，禁止跨组继承。 */
    static final String[] PROJECT_CARRY_KEYS = {"PC", "ProductFamily", "PM", "ProjectName", "ProjectCode",
            "PriorityLevel"};

    private PpDetailMetaCarry() {
    }

    static void fillList(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        Map<String, Object> carry = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            if (row == null) {
                continue;
            }
            applyRow(row, carry);
        }
    }

    static void applyRow(Map<String, Object> row, Map<String, Object> carry) {
        if (row == null || carry == null) {
            return;
        }
        for (String k : PROJECT_CARRY_KEYS) {
            String v = str(row.get(k));
            if (!v.isEmpty()) {
                carry.put(k, row.get(k));
            } else if (carry.containsKey(k)) {
                row.put(k, carry.get(k));
            }
        }
    }

    /** 导入逐行：有值更新 carry，空则回退 carry。 */
    static String fillField(Map<String, Object> carry, String key, String raw) {
        String t = raw == null ? "" : raw.trim();
        if (!t.isEmpty()) {
            carry.put(key, t);
            return t;
        }
        Object c = carry.get(key);
        return c == null ? "" : String.valueOf(c).trim();
    }

    static Map<String, Object> newCarryState() {
        return new LinkedHashMap<>();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
