package com.pva.proddemand;

import java.util.Map;

/**
 * 辅助列 A~D 的文本拼接（导出时写值，不在 Excel 里放公式）。
 * B / 良率 A = 项目名称&amp;项目代码&amp;厂区&amp;线别&amp;制程&amp;Item；厂区按本行原值匹配，不再换 1000。
 */
public final class PpJoinKeyText {

    private PpJoinKeyText() {
    }

    public static String[] values(Map<String, Object> meta, boolean detailSheet) {
        String projectName = str(meta.get("ProjectName"));
        String projectCode = str(meta.get("ProjectCode"));
        String batchQty = str(meta.get("BatchQty"));
        String lineType = str(meta.get("LineType"));
        String processStage = str(meta.get("ProcessStage"));
        String item = detailSheet ? "良率" : str(meta.get("Item"));
        String key = projectName + projectCode + batchQty + lineType + processStage + item;
        String joinC = projectName + processStage + str(meta.get("Item"));
        String joinD = batchQty + lineType + processStage + str(meta.get("Item"));
        return new String[] {key, key, joinC, joinD};
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
