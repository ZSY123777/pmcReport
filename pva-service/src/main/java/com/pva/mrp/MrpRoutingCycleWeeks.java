package com.pva.mrp;

import java.math.BigDecimal;

/** 制程周期（cycle_weeks）入库与展示口径。 */
public final class MrpRoutingCycleWeeks {

    private MrpRoutingCycleWeeks() {
    }

    /**
     * |v|≤7 → ±1；|v|&gt;7 → ±round(|v|/7)。例如 12→2、7→1、-12→-2。
     */
    public static BigDecimal normalize(BigDecimal n) {
        if (n == null) {
            return null;
        }
        double v = n.doubleValue();
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return null;
        }
        if (v == 0d) {
            return BigDecimal.ZERO;
        }
        int sign = v > 0 ? 1 : -1;
        double abs = Math.abs(v);
        int weeks;
        if (abs <= 7d) {
            weeks = 1;
        } else {
            weeks = (int) Math.round(abs / 7d);
            if (weeks < 1) {
                weeks = 1;
            }
        }
        return BigDecimal.valueOf((long) sign * weeks);
    }

    public static BigDecimal normalize(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof BigDecimal) {
            return normalize((BigDecimal) raw);
        }
        if (raw instanceof Number) {
            return normalize(BigDecimal.valueOf(((Number) raw).doubleValue()));
        }
        String s = String.valueOf(raw).trim().replace(",", "");
        if (s.isEmpty()) {
            return null;
        }
        try {
            return normalize(new BigDecimal(s));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}