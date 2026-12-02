package com.pva.bottleneck;

import java.util.Locale;

/** 列键（A / AB / BA）与列号（1-based）互转。 */
public final class BnSheetCols {

    private BnSheetCols() {
    }

    public static String colLetter(int col1) {
        if (col1 <= 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        int n = col1;
        while (n > 0) {
            int rem = (n - 1) % 26;
            sb.insert(0, (char) ('A' + rem));
            n = (n - 1) / 26;
        }
        return sb.toString();
    }

    public static int colIndex(String key) {
        String s = key == null ? "" : key.trim().toUpperCase(Locale.ROOT);
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 'A' || c > 'Z') {
                return 0;
            }
            n = n * 26 + (c - 'A' + 1);
        }
        return n;
    }
}