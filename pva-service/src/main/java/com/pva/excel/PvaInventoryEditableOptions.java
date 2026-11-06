package com.pva.excel;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;

/** 库存 MC 维护：处理建议 / 物料归属 / 公用专用 下拉与兜底默认值。 */
public final class PvaInventoryEditableOptions {

    public static final String DEFAULT_ADVICE = "继续使用";
    public static final String DEFAULT_MATERIAL_BELONG = "BOM内";
    public static final String DEFAULT_SHARED_TYPE = "专用";

    public static final String[] ADVICE_OPTIONS = {
            "继续使用", "待报废", "待核实", "二供验证", "待处理", "ECN报废", "已转/已用"
    };
    public static final String[] MATERIAL_BELONG_OPTIONS = {
            "BOM内", "组件", "成品", "BOM外", "EVB"
    };
    public static final String[] SHARED_TYPE_OPTIONS = {
            "专用", "公用", "二供", "辅耗材"
    };

    private static final Set<String> ADVICE_SET = setOf(ADVICE_OPTIONS);
    private static final Set<String> BELONG_SET = setOf(MATERIAL_BELONG_OPTIONS);
    private static final Set<String> SHARED_SET = setOf(SHARED_TYPE_OPTIONS);

    private PvaInventoryEditableOptions() {
    }

    public static boolean isAllowedAdvice(String value) {
        return value == null || value.trim().isEmpty() || ADVICE_SET.contains(value.trim());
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
