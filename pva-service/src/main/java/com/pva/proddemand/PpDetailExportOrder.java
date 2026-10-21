package com.pva.proddemand;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 投产明细导出：按 PC 聚合排序。 */
public final class PpDetailExportOrder {

    private PpDetailExportOrder() {
    }

    public static List<Integer> sortRowNosByPcThenRowNo(Map<Integer, Map<String, Object>> meta) {
        List<Integer> keys = new ArrayList<>(meta.keySet());
        keys.sort((a, b) -> {
            String pcA = pcKey(meta.get(a));
            String pcB = pcKey(meta.get(b));
            int c = pcA.compareTo(pcB);
            if (c != 0) {
                return c;
            }
            return Integer.compare(a, b);
        });
        return keys;
    }

    public static String pcKey(Map<String, Object> row) {
        if (row == null) {
            return "";
        }
        Object pc = row.get("PC");
        String s = pc == null ? "" : String.valueOf(pc).trim();
        if (s.isEmpty()) {
            return "\uFFFF";
        }
        return PpPlanScope.normalizeName(s);
    }
}
