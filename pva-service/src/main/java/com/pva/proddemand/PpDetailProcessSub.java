package com.pva.proddemand;

import java.util.List;
import java.util.Map;

/** 制程周期只在 Plan Output 行读写；Plan Input / Real Input 格留空（与上传模版一致）。 */
final class PpDetailProcessSub {

    private PpDetailProcessSub() {
    }

    static boolean isPlanOutputItem(Object item) {
        return "PO".equals(PpModuleInputFormulas.itemKind(item));
    }

    static String readImport(Object item, String rawFromCell) {
        if (!isPlanOutputItem(item)) {
            return "";
        }
        return rawFromCell == null ? "" : rawFromCell.trim();
    }

    static String forDisplay(Map<String, Object> row) {
        if (row == null || !isPlanOutputItem(row.get("Item"))) {
            return "";
        }
        Object v = row.get("ProcessSub");
        return v == null ? "" : String.valueOf(v).trim();
    }

    static void clearOnNonPlanOutputRows(List<Map<String, Object>> rows) {
        if (rows == null) {
            return;
        }
        for (Map<String, Object> row : rows) {
            if (row == null || isPlanOutputItem(row.get("Item"))) {
                continue;
            }
            row.put("ProcessSub", "");
        }
    }
}
