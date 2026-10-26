package com.pva.proddemand;

import java.util.Locale;
import java.util.Map;

/** 投产明细行对齐键：与 PC 回导、网页提交一致（8 固定字段 + Item）。 */
public final class PpDetailLineKey {

    private PpDetailLineKey() {
    }

    public static String of(Map<String, Object> row) {
        if (row == null) {
            return "";
        }
        return of(str(row.get("PC")), str(row.get("ProductFamily")), str(row.get("PM")),
                str(row.get("ProjectName")), str(row.get("ProjectCode")), str(row.get("BatchQty")),
                str(row.get("LineType")), str(row.get("ProcessStage")), str(row.get("Item")));
    }

    public static String of(String pc, String family, String pm, String project, String code,
                            String factory, String line, String stage, String item) {
        return norm(pc) + "\u0001" + norm(family) + "\u0001" + norm(pm) + "\u0001" + norm(project) + "\u0001"
                + norm(code) + "\u0001" + norm(factory) + "\u0001" + norm(line) + "\u0001" + norm(stage)
                + "\u0001" + norm(item);
    }

    private static String norm(String s) {
        if (s == null) {
            return "";
        }
        return s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
