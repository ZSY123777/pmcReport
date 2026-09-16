package com.pva.excel;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 库存物料分类：按 PVA_RdInventory.MaterialField（Excel「物料字段」）。
 * 成品 500/501/503/506/562/563；半成品 260/262/263/264/280；其余原材料。
 * Q 开头物料组号对应的也是 MaterialField=500/562，不能用组号前缀。
 */
public final class PvaStockKind {

    public static final String RAW = "原材料";
    public static final String SEMI = "半成品";
    public static final String FINISHED = "成品";

    private static final Set<String> FINISHED_CODES = new HashSet<String>(
            Arrays.asList("500", "501", "503", "506", "562", "563"));
    private static final Set<String> SEMI_CODES = new HashSet<String>(
            Arrays.asList("260", "262", "263", "264", "280"));

    private PvaStockKind() {
    }

    public static String of(Map<String, Object> row) {
        if (row == null) {
            return RAW;
        }
        String fromCode = fromCode(first(row, "MaterialField", "物料字段", "类"));
        if (fromCode != null) {
            return fromCode;
        }
        return RAW;
    }

    public static String fromCode(String raw) {
        String code = groupPrefix(raw);
        if (FINISHED_CODES.contains(code)) {
            return FINISHED;
        }
        if (SEMI_CODES.contains(code)) {
            return SEMI;
        }
        return null;
    }

    public static String ofCategory(String category) {
        String fromCode = fromCode(category);
        if (fromCode != null) {
            return fromCode;
        }
        if (category != null && category.contains("半成品")) {
            return SEMI;
        }
        if (category != null && category.contains("成品") && !category.contains("半")) {
            return FINISHED;
        }
        return RAW;
    }

    static String groupPrefix(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.trim();
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= '0' && c <= '9') {
                digits.append(c);
                if (digits.length() == 3) {
                    return digits.toString();
                }
            } else if (digits.length() > 0) {
                break;
            }
        }
        return digits.toString();
    }

    private static String first(Map<String, Object> row, String... keys) {
        for (String key : keys) {
            Object value = row.get(key);
            if (value != null) {
                String text = String.valueOf(value).trim();
                if (!text.isEmpty()) {
                    return text;
                }
            }
        }
        return "";
    }
}
