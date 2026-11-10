package com.pva.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

final class QuarterlyReportSyncUtil {

    private QuarterlyReportSyncUtil() {}

    static long toWan(BigDecimal yuan) {
        if (yuan == null || yuan.compareTo(BigDecimal.ZERO) == 0) {
            return 0L;
        }
        return yuan.divide(new BigDecimal("10000"), 0, RoundingMode.HALF_UP).longValue();
    }

    static BigDecimal num(Object v) {
        if (v == null) {
            return BigDecimal.ZERO;
        }
        if (v instanceof BigDecimal) {
            return (BigDecimal) v;
        }
        if (v instanceof Number) {
            return BigDecimal.valueOf(((Number) v).doubleValue());
        }
        String s = String.valueOf(v).trim().replace(",", "");
        if (s.isEmpty() || "-".equals(s)) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(s);
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    static String text(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    static boolean isCoherentProject(String projectName, String productGroup) {
        if ("相干".equals(projectName)) {
            return true;
        }
        String pg = text(productGroup);
        return "相干".equals(pg) || pg.contains("相干");
    }

    /** 与 BuildProc 一致：环比对比上一自然季度末月 YYYYMM。 */
    static String priorQuarterEndVersion(String versionNo) {
        int year = Integer.parseInt(versionNo.substring(0, 4), 10);
        int mon = Integer.parseInt(versionNo.substring(4, 6), 10);
        int q = (mon - 1) / 3;
        if (q == 0) {
            year--;
            mon = 12;
        } else {
            mon = q * 3;
        }
        return String.format("%04d%02d", year, mon);
    }

    /** Reason 列：上一季度标签（环比展示用）。 */
    static String priorQuarterLabel(String versionNo) {
        int mon = Integer.parseInt(versionNo.substring(4, 6), 10);
        if (mon <= 3) {
            return "Q4";
        }
        return "Q" + ((mon - 1) / 3);
    }
}
