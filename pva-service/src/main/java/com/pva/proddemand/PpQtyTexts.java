package com.pva.proddemand;

import java.math.BigDecimal;

/** 投产数量解析：空、横线、Excel 错误不当成手填值。 */
final class PpQtyTexts {

    private PpQtyTexts() {
    }

    static boolean formulaFlag(Object raw) {
        if (raw instanceof Boolean) {
            return (Boolean) raw;
        }
        if (raw == null) {
            return false;
        }
        String s = String.valueOf(raw).trim();
        return "true".equalsIgnoreCase(s) || "1".equals(s);
    }

    /** 空、"-"、Excel 错误返回 null。其它非数字仍抛出，避免把脏文本写成 0。 */
    static BigDecimal parseQty(Object raw) {
        if (raw == null) {
            return null;
        }
        String s = String.valueOf(raw).trim();
        if (s.isEmpty() || isBlankToken(s)) {
            return null;
        }
        try {
            return new BigDecimal(s.replace(",", ""));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("数量格式无效：" + raw);
        }
    }

    static boolean isBlankToken(String s) {
        if (s == null) {
            return true;
        }
        String t = s.trim();
        if (t.isEmpty() || "-".equals(t) || "—".equals(t) || "－".equals(t)) {
            return true;
        }
        String u = t.toUpperCase();
        return u.startsWith("#N/A") || u.startsWith("#VALUE") || u.startsWith("#REF")
                || u.startsWith("#DIV") || u.startsWith("#NAME") || u.startsWith("#NULL");
    }
}
