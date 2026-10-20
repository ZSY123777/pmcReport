package com.poi.outth;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 外发泰国操作日志：字段级前后对比，生成可读摘要。
 */
public final class OutThOpChangeDiff {
    private OutThOpChangeDiff() {}

    /** 台账/明细业务字段（prop → 中文名），顺序即展示顺序 */
    public static final String[][] FIELD_LABELS = {
            {"urgencyLevel", "紧急程度"},
            {"actualSuzhouDate", "出苏州日期"},
            {"arriveThailandDate", "到泰国厂区日期"},
            {"waybillNo", "运单号"},
            {"oaNo", "OA号"},
            {"mcSyncNotice", "结案同步MC"},
            {"customsInfo", "报关资料"},
            {"project", "项目"},
            {"projectNo", "项目号"},
            {"productGroup", "产品组"},
            {"poSample", "PO&样品"},
            {"model", "料号"},
            {"version", "版本"},
            {"description", "描述"},
            {"boxCount", "箱数"},
            {"quantityPc", "数量（PC）"},
            {"receiver", "接收人"},
            {"pmc", "PMC"},
            {"outsourceStaff", "外发人员"},
            {"remark", "物料备注"},
            {"typeName", "类型"},
            {"quarter", "季度"},
            {"warehouseLocation", "仓位"},
            {"factoryCode", "厂区"}
    };

    /** 单据头可改字段 */
    public static final String[][] HEADER_LABELS = {
            {"arriveThailandDate", "到泰国厂区日期"},
            {"remark", "表单备注"},
            {"monthKey", "月份"}
    };

    public static String labelOf(String prop) {
        String key = OutThUnifiedFields.s(prop);
        for (String[] pair : FIELD_LABELS) {
            if (pair[0].equals(key)) return pair[1];
        }
        for (String[] pair : HEADER_LABELS) {
            if (pair[0].equals(key)) return pair[1];
        }
        return key.isEmpty() ? "字段" : key;
    }

    public static String display(Object raw) {
        String t = OutThUnifiedFields.s(raw);
        return t.isEmpty() ? "（空）" : t;
    }

    /**
     * 对比 before/after，返回「字段：旧 → 新」列表；quantity 与 quantityPc 合并。
     */
    public static List<String> diffBusiness(Map<String, Object> before, Map<String, Object> after) {
        return diffByLabels(before, after, FIELD_LABELS);
    }

    public static List<String> diffHeader(Map<String, Object> before, Map<String, Object> after) {
        return diffByLabels(before, after, HEADER_LABELS);
    }

    public static List<String> diffByLabels(Map<String, Object> before, Map<String, Object> after, String[][] labels) {
        List<String> out = new ArrayList<>();
        if (labels == null) return out;
        Map<String, Object> b = before == null ? Map.of() : before;
        Map<String, Object> a = after == null ? Map.of() : after;
        for (String[] pair : labels) {
            String prop = pair[0];
            String label = pair[1];
            String bv = valueOf(b, prop);
            String av = valueOf(a, prop);
            if (bv.equals(av)) continue;
            out.add(label + "：「" + display(bv) + "」→「" + display(av) + "」");
        }
        return out;
    }

    /** 结构化变更，便于前端分列展示 */
    public static List<Map<String, Object>> diffBusinessItems(Map<String, Object> before, Map<String, Object> after) {
        return diffItems(before, after, FIELD_LABELS);
    }

    public static List<Map<String, Object>> diffHeaderItems(Map<String, Object> before, Map<String, Object> after) {
        return diffItems(before, after, HEADER_LABELS);
    }

    public static List<Map<String, Object>> diffItems(Map<String, Object> before, Map<String, Object> after, String[][] labels) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (labels == null) return out;
        Map<String, Object> b = before == null ? Map.of() : before;
        Map<String, Object> a = after == null ? Map.of() : after;
        for (String[] pair : labels) {
            String prop = pair[0];
            String bv = valueOf(b, prop);
            String av = valueOf(a, prop);
            if (bv.equals(av)) continue;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("prop", prop);
            item.put("label", pair[1]);
            item.put("before", bv);
            item.put("after", av);
            out.add(item);
        }
        return out;
    }

    public static String joinChanges(List<String> bits) {
        if (bits == null || bits.isEmpty()) return "";
        return String.join("；", bits);
    }

    public static String buildDetail(String summary, List<String> changeBits) {
        String head = OutThUnifiedFields.s(summary);
        String body = joinChanges(changeBits);
        if (head.isEmpty()) return body;
        if (body.isEmpty()) return head;
        return head + "；" + body;
    }

    /** 明细归属：料号 + 可选行号（同料号多行时区分） */
    public static String lineScope(String model, Integer lineNo) {
        String m = OutThUnifiedFields.s(model);
        String base = m.isEmpty() ? "未知料号" : ("料号 " + m);
        if (lineNo != null && lineNo > 0) {
            return base + " · 第" + lineNo + "行";
        }
        return base;
    }

    public static String headerScope() {
        return "单头";
    }

    /** 每个字段变更前加【归属】，便于按料号解析/分组 */
    public static List<String> prefixScope(String scope, List<String> bits) {
        String sc = OutThUnifiedFields.s(scope);
        if (bits == null || bits.isEmpty()) return List.of();
        if (sc.isEmpty()) return new ArrayList<>(bits);
        List<String> out = new ArrayList<>(bits.size());
        for (String bit : bits) {
            String t = OutThUnifiedFields.s(bit);
            if (t.isEmpty()) continue;
            if (t.startsWith("【")) {
                out.add(t);
            } else {
                out.add("【" + sc + "】" + t);
            }
        }
        return out;
    }

    public static List<Map<String, Object>> withScope(List<Map<String, Object>> items, String scope, String model) {
        if (items == null || items.isEmpty()) return List.of();
        String sc = OutThUnifiedFields.s(scope);
        String md = OutThUnifiedFields.s(model);
        List<Map<String, Object>> out = new ArrayList<>(items.size());
        for (Map<String, Object> item : items) {
            if (item == null) continue;
            Map<String, Object> copy = new LinkedHashMap<>(item);
            if (!sc.isEmpty()) copy.put("scope", sc);
            if (!md.isEmpty()) copy.put("model", md);
            out.add(copy);
        }
        return out;
    }

    /** 创建摘要：列出关键字段当前值（非空） */
    public static String summarizeSnapshot(Map<String, Object> row, int maxFields) {
        if (row == null || row.isEmpty()) return "";
        List<String> bits = new ArrayList<>();
        int limit = maxFields <= 0 ? 8 : maxFields;
        for (String[] pair : FIELD_LABELS) {
            if (bits.size() >= limit) break;
            String v = valueOf(row, pair[0]);
            if (v.isEmpty()) continue;
            bits.add(pair[1] + "=" + v);
        }
        return joinChanges(bits);
    }

    private static String valueOf(Map<String, Object> row, String prop) {
        if (row == null || prop == null) return "";
        String v = OutThUnifiedFields.s(row.get(prop));
        if (v.isEmpty() && "quantityPc".equals(prop)) {
            v = OutThUnifiedFields.s(row.get("quantity"));
        }
        if (v.isEmpty() && "warehouseLocation".equals(prop)) {
            v = OutThUnifiedFields.s(row.get("sapLocation"));
        }
        return v;
    }
}
