package com.pva.excel;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/**
 * 库存 / OPO MC 维护：黄列下拉选项与兜底默认值。
 * <p>页面下拉（fieldOptions.js）与导出 Excel 的数据验证（PvaInventoryXlsmExporter）都从这里取，
 * 保证「页面上能选」的列在导出的 Excel 里也能选，不用手打。</p>
 */
public final class PvaInventoryEditableOptions {

    public static final String DEFAULT_ADVICE = "继续使用";
    public static final String DEFAULT_MATERIAL_BELONG = "BOM内";
    public static final String DEFAULT_SHARED_TYPE = "专用";

    /** 防呆：处理建议=继续使用 时，消耗规则不允许「无法消耗」（自相矛盾）。 */
    public static final String ADVICE_KEEP_USING = "继续使用";
    public static final String RULE_CANNOT_CONSUME = "无法消耗";

    public static final String ADVICE_RULE_CONFLICT_MSG =
            "处理建议为「继续使用」时，消耗规则不能选「无法消耗」";

    /** 提交时：库内已是矛盾组合且本次未在可见范围内全部改正。 */
    public static final String ADVICE_RULE_LEGACY_SCOPE_MSG =
            "库内仍有「继续使用 + 无法消耗」的历史行，须在本次提交中一并改正后才能提交";

    public static final String[] ADVICE_OPTIONS = {
            "继续使用", "待报废", "待核实", "二供验证", "待处理", "ECN报废", "已转/已用"
    };
    public static final String[] MATERIAL_BELONG_OPTIONS = {
            "BOM内", "组件", "成品", "BOM外", "EVB"
    };
    public static final String[] SHARED_TYPE_OPTIONS = {
            "专用", "公用", "二供", "辅耗材"
    };
    public static final String[] CONSUME_RULE_OPTIONS = {
            "正常消耗", "缓慢消耗", "无法消耗"
    };
    /** OPO「是否取消」：与 budget/src/pages/pvaOpoEdit/constants/fieldOptions.js 一致。 */
    public static final String[] CANCEL_FLAG_OPTIONS = {
            "无法取消", "否", "Hold", "取消尾单"
    };

    private static final Set<String> ADVICE_SET = setOf(ADVICE_OPTIONS);
    private static final Set<String> BELONG_SET = setOf(MATERIAL_BELONG_OPTIONS);
    private static final Set<String> SHARED_SET = setOf(SHARED_TYPE_OPTIONS);

    private PvaInventoryEditableOptions() {
    }

    /**
     * 导出 Excel 需要写数据验证（下拉）的列：字段名 → 选项。
     * 顺序即下拉顺序；新增页面下拉列时只改这里 + fieldOptions.js。
     */
    public static Map<String, String[]> selectFieldOptions() {
        Map<String, String[]> options = new LinkedHashMap<String, String[]>();
        options.put("MaterialBelong", MATERIAL_BELONG_OPTIONS);
        options.put("Advice", ADVICE_OPTIONS);
        options.put("SharedType", SHARED_TYPE_OPTIONS);
        options.put("ConsumeRule", CONSUME_RULE_OPTIONS);
        options.put("CancelFlag", CANCEL_FLAG_OPTIONS);
        return Collections.unmodifiableMap(options);
    }

    /** 下拉在 Excel 里的中文列名，仅用于错误/输入提示文案。 */
    public static String selectFieldLabel(String field) {
        if ("MaterialBelong".equals(field)) {
            return "物料归属";
        }
        if ("Advice".equals(field)) {
            return "处理建议";
        }
        if ("SharedType".equals(field)) {
            return "公用/专用";
        }
        if ("ConsumeRule".equals(field)) {
            return "消耗规则";
        }
        if ("CancelFlag".equals(field)) {
            return "是否取消";
        }
        return field;
    }

    public static boolean isAllowedAdvice(String value) {
        return value == null || value.trim().isEmpty() || ADVICE_SET.contains(value.trim());
    }

    /**
     * 处理建议=继续使用 且 消耗规则=无法消耗 → 自相矛盾，禁止。
     *
     * @param advice      最终处理建议（合并库内值后的结果）
     * @param consumeRule 最终消耗规则
     * @return true 表示冲突
     */
    public static boolean isAdviceRuleConflict(String advice, String consumeRule) {
        String a = advice == null ? "" : advice.trim();
        String r = consumeRule == null ? "" : consumeRule.trim();
        return ADVICE_KEEP_USING.equals(a) && RULE_CANNOT_CONSUME.equals(r);
    }

    public static boolean isAllowedMaterialBelong(String value) {
        return value == null || value.trim().isEmpty() || BELONG_SET.contains(value.trim());
    }

    public static boolean isAllowedSharedType(String value) {
        return value == null || value.trim().isEmpty() || SHARED_SET.contains(value.trim());
    }

    private static Set<String> setOf(String[] values) {
        return Collections.unmodifiableSet(new LinkedHashSet<String>(Arrays.asList(values)));
    }
}
