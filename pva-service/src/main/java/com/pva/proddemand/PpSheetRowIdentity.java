package com.pva.proddemand;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 网页/回导提交：固定列（主键）+ 周期列（可改）。 */
public final class PpSheetRowIdentity {

    public static final String KIND_YIELD = "yield";
    public static final String KIND_DETAIL = "detail";

    private PpSheetRowIdentity() {
    }

    public static List<String> fixedKeys(String sheetKind) {
        List<String> keys = new ArrayList<>();
        keys.add("PC");
        keys.add("ProductFamily");
        keys.add("PM");
        keys.add("ProjectName");
        keys.add("ProjectCode");
        keys.add("BatchQty");
        keys.add("LineType");
        keys.add("ProcessStage");
        keys.add("ProcessSub");
        if (KIND_DETAIL.equals(sheetKind)) {
            keys.add("PriorityLevel");
        }
        keys.add("Item");
        return keys;
    }

    public static Map<String, String> snapshot(Map<String, Object> row, String sheetKind) {
        Map<String, String> out = new LinkedHashMap<>();
        for (String k : fixedKeys(sheetKind)) {
            out.put(k, norm(str(row == null ? null : row.get(k))));
        }
        return out;
    }

    public static String canonicalKey(Map<String, String> parts, String sheetKind) {
        StringBuilder sb = new StringBuilder();
        for (String k : fixedKeys(sheetKind)) {
            if (sb.length() > 0) {
                sb.append('\u0001');
            }
            sb.append(norm(parts.getOrDefault(k, "")));
        }
        return sb.toString();
    }

    public static String keyOfRow(Map<String, Object> row, String sheetKind) {
        return canonicalKey(snapshot(row, sheetKind), sheetKind);
    }

    public static boolean rowMatches(Map<String, Object> dbRow, Map<String, String> keyParts, String sheetKind) {
        return canonicalKey(snapshot(dbRow, sheetKind), sheetKind).equals(canonicalKey(keyParts, sheetKind));
    }

    public static int periodColNoFromKey(String periodKey) {
        if (periodKey == null || periodKey.isEmpty()) {
            return -1;
        }
        String k = periodKey.trim();
        if (k.startsWith("p") || k.startsWith("P")) {
            try {
                return Integer.parseInt(k.substring(1));
            } catch (NumberFormatException ignored) {
                return -1;
            }
        }
        try {
            return Integer.parseInt(k);
        } catch (NumberFormatException e) {
            return -1;
        }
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
