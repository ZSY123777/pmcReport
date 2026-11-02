package com.pva.excel;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 库存物料分类：按 PVA_RdInventory.MaterialField（Excel「物料字段」）。
 * 成品 500/501/503/506/562/563；半成品 260/262/263/264。
 * 物料字段 203/280/564 或料号对应前缀：依 SAP「物料分类描述」判定，不一律半成品。
 * Q 开头物料组号对应的也是 MaterialField=500/562，不能用组号前缀。
 */
public final class PvaStockKind {

    public static final String RAW = "原材料";
    public static final String SEMI = "半成品";
    public static final String FINISHED = "成品";

    private static final Set<String> FINISHED_CODES = new HashSet<String>(
            Arrays.asList("500", "501", "503", "506", "562", "563"));
    private static final Set<String> SEMI_CODES = new HashSet<String>(
            Arrays.asList("260", "262", "263", "264"));

    private PvaStockKind() {
    }

    /** OPO 等没有物料字段的行：用料号（或物料组）前三位区分成品/半成品/原材料。 */
    public static String ofPartNo(String materialNo) {
        String fromCode = fromCode(groupPrefix(materialNo));
        if (fromCode != null) {
            return fromCode;
        }
        return RAW;
    }

    public static String ofOpoRow(Map<String, Object> row) {
        String fromPart = ofPartNo(first(row, "MaterialNo", "物料号"));
        if (!RAW.equals(fromPart)) {
            return fromPart;
        }
        String fromGroup = fromCode(groupPrefix(first(row, "MaterialGroup", "物料组")));
        if (fromGroup != null) {
            return fromGroup;
        }
        return RAW;
    }

    /** OPO 维护/通知用物料分类（与查询页「物料分类」列一致，含 PIC 项目特例）。 */
    public static String opoNotifyCategory(String projectName, Map<String, Object> row) {
        String pn = projectName == null ? "" : projectName.trim();
        if ("400G OFC-EMLITFLN/Sipho".equals(pn)) {
            return "PIC";
        }
        if (row != null) {
            Object labeled = row.get("物料分类");
            if (labeled != null && !String.valueOf(labeled).trim().isEmpty()) {
                return String.valueOf(labeled).trim();
            }
        }
        return ofOpoRow(row);
    }

    /** 项目变更飞书：是否通知 MC（库存原材料；OPO 原材料+PIC）。 */
    public static boolean notifyMcForProjectChange(String stockKind, boolean opoContext) {
        String k = stockKind == null ? "" : stockKind.trim();
        if ("半成品".equals(k) || "成品".equals(k)) {
            return false;
        }
        if (opoContext) {
            return "原材料".equals(k) || "PIC".equals(k) || k.isEmpty();
        }
        return true;
    }

    /** 项目变更飞书：是否通知 PC（成品/半成品）。 */
    public static boolean notifyPcForProjectChange(String stockKind, boolean opoContext) {
        String k = stockKind == null ? "" : stockKind.trim();
        return "半成品".equals(k) || "成品".equals(k);
    }

    public static String of(Map<String, Object> row) {
        if (row == null) {
            return RAW;
        }
        if (inDescriptionScope(row)) {
            return ofDescriptionScope(row);
        }
        String fromCode = fromCode(first(row, "MaterialField", "物料字段", "类"));
        if (fromCode != null) {
            return fromCode;
        }
        return RAW;
    }

    private static final Set<String> DESCRIPTION_FIELD_CODES = new HashSet<String>(
            Arrays.asList("203", "280", "564"));

    /** 203/280/564 物料字段或料号前缀：优先物料分类描述，否则原材料。 */
    static String ofDescriptionScope(Map<String, Object> row) {
        for (String text : descriptionCandidates(row)) {
            String kind = fromDescriptionText(text);
            if (kind != null) {
                return kind;
            }
        }
        return RAW;
    }

    /** @deprecated 测试兼容别名 */
    static String of280ByDescription(Map<String, Object> row) {
        return ofDescriptionScope(row);
    }

    static boolean inDescriptionScope(Map<String, Object> row) {
        if (row == null) {
            return false;
        }
        String field = groupPrefix(first(row, "MaterialField", "物料字段", "类"));
        if (DESCRIPTION_FIELD_CODES.contains(field)) {
            return true;
        }
        String part = first(row, "MaterialNo", "物料号");
        return partPrefixInScope(part);
    }

    /** @deprecated 测试兼容别名 */
    static boolean in280Scope(Map<String, Object> row) {
        return inDescriptionScope(row);
    }

    static boolean partPrefixInScope(String part) {
        if (part == null || part.length() < 4) {
            return false;
        }
        for (String code : DESCRIPTION_FIELD_CODES) {
            String prefix = code + "-";
            if (part.regionMatches(true, 0, prefix, 0, prefix.length())) {
                return true;
            }
        }
        return false;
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
        String fromDesc = fromDescriptionText(category);
        if (fromDesc != null) {
            return fromDesc;
        }
        return RAW;
    }

    /** 自描述文本识别；无法识别时返回 null（调用方决定默认）。 */
    static String fromDescriptionText(String category) {
        if (category == null) {
            return null;
        }
        String text = category.trim();
        if (text.isEmpty()) {
            return null;
        }
        if (text.contains("半成品")) {
            return SEMI;
        }
        if (text.contains("成品") && !text.contains("半")) {
            return FINISHED;
        }
        if (text.contains("原材料") || text.contains("原料")) {
            return RAW;
        }
        return null;
    }

    static String[] descriptionCandidates(Map<String, Object> row) {
        return new String[]{
                first(row, "MaterialCategoryDesc", "物料分类描述"),
                first(row, "MaterialCategory", "物料分类"),
                first(row, "MaterialCategory2", "物料分类2")
        };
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
