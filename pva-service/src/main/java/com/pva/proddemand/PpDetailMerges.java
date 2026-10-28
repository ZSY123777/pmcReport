package com.pva.proddemand;

import java.util.List;
import java.util.Map;

/**
 * 投产明细合并。
 * PC、产品组、PM、项目名称、项目代码、厂区、线别、制程、优先级：
 * 同一项目、线别、制程下连续明细行（光学三行、双厂区 Module 四行等）竖向合并。
 * 制程周期不合并。
 */
final class PpDetailMerges {

    interface Sink {
        void merge(int col0, int rowStart1, int rowEnd1);
    }

    private PpDetailMerges() {
    }

    static void merge(PpSheetLayout layout, List<Map<String, Object>> metas, int dataStart, Sink sink) {
        if (layout == null || metas == null || metas.size() < 2 || sink == null) {
            return;
        }
        mergeField(metas, dataStart, layout.pcCol, "PC", false, sink);
        mergeField(metas, dataStart, layout.productFamilyCol, "ProductFamily", false, sink);
        mergeField(metas, dataStart, layout.pmCol, "PM", false, sink);
        mergeField(metas, dataStart, layout.projectNameCol, "ProjectName", false, sink);
        mergeField(metas, dataStart, layout.projectCodeCol, "ProjectCode", false, sink);
        mergeField(metas, dataStart, layout.batchQtyCol, "BatchQty", false, sink);
        mergeField(metas, dataStart, layout.lineTypeCol, "LineType", false, sink);
        mergeField(metas, dataStart, layout.processStageCol, "ProcessStage", false, sink);
        mergeField(metas, dataStart, layout.priorityCol, "PriorityLevel", true, sink);
    }

    static String projectLineKey(Map<String, Object> meta) {
        return str(meta, "PC") + '\u0001' + str(meta, "ProductFamily") + '\u0001' + str(meta, "PM") + '\u0001'
                + str(meta, "ProjectName") + '\u0001' + str(meta, "ProjectCode") + '\u0001'
                + str(meta, "LineType");
    }

    static String processKey(Map<String, Object> meta) {
        return projectLineKey(meta) + '\u0001' + str(meta, "ProcessStage");
    }

    /** 与前端 TRIO_KEYS 顺序一致：…项目代码、厂区、线别、制程。 */
    static String trioKey(Map<String, Object> meta) {
        return str(meta, "PC") + '\u0001' + str(meta, "ProductFamily") + '\u0001' + str(meta, "PM") + '\u0001'
                + str(meta, "ProjectName") + '\u0001' + str(meta, "ProjectCode") + '\u0001' + str(meta, "BatchQty")
                + '\u0001' + str(meta, "LineType") + '\u0001' + str(meta, "ProcessStage");
    }

    private static void mergeField(List<Map<String, Object>> metas, int dataStart, int col0, String field,
                                   boolean allowBlank, Sink sink) {
        if (col0 < 0) {
            return;
        }
        int i = 0;
        while (i < metas.size()) {
            String key = trioKey(metas.get(i));
            int j = i + 1;
            while (j < metas.size() && key.equals(trioKey(metas.get(j)))) {
                j++;
            }
            if (filledTrio(key) && j - i >= 2 && (allowBlank || any(metas, i, j, field))) {
                sink.merge(col0, dataStart + i, dataStart + j - 1);
            }
            i = j;
        }
    }

    private static boolean filledTrio(String key) {
        if (key == null || key.isEmpty()) {
            return false;
        }
        String[] parts = key.split("\u0001", -1);
        if (parts.length < 8) {
            return false;
        }
        String projectName = parts[3];
        String projectCode = parts[4];
        String batchQty = parts[5];
        String lineType = parts[6];
        String process = parts[7];
        return (!projectName.isEmpty() || !projectCode.isEmpty()) && !batchQty.isEmpty() && !lineType.isEmpty()
                && !process.isEmpty();
    }

    private static boolean any(List<Map<String, Object>> metas, int from, int to, String field) {
        for (int i = from; i < to; i++) {
            if (!str(metas.get(i), field).isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private static String str(Map<String, Object> meta, String key) {
        if (meta == null || meta.get(key) == null) {
            return "";
        }
        return String.valueOf(meta.get(key)).trim();
    }
}
