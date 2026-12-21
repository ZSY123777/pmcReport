package com.pva.mrp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 库列 PascalCase（ProjectCode）与接口字段 snake_case（project_code）互转。 */
final class MrpColumnNames {

    private MrpColumnNames() {
    }

    static List<Map<String, Object>> snakeRows(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return rows;
        }
        List<Map<String, Object>> out = new ArrayList<>(rows.size());
        for (Map<String, Object> row : rows) {
            out.add(snakeRow(row));
        }
        return out;
    }

    static Map<String, Object> snakeRow(Map<String, Object> row) {
        if (row == null || row.isEmpty()) {
            return row;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : row.entrySet()) {
            out.put(toSnake(e.getKey()), e.getValue());
        }
        return out;
    }

    static String toSnake(String name) {
        if (name == null || name.isEmpty() || name.indexOf('_') >= 0) {
            return name;
        }
        StringBuilder sb = new StringBuilder(name.length() + 4);
        for (int i = 0; i < name.length(); i++) {
            char c = name.charAt(i);
            if (Character.isUpperCase(c) && i > 0) {
                sb.append('_');
            }
            sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }
}