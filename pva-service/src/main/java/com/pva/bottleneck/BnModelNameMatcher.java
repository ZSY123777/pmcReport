package com.pva.bottleneck;

/**
 * 投产计划、BOM、需求汇总的机种名匹配。
 *
 * <p>同一机种在不同表里可能省略中间配置段，例如：
 * {@code 12.8T XPO 8VM8 FRO,Sipho,Ara A1,RX FS 666} 与
 * {@code 12.8T XPO 8VM8 FRO,Sipho,RX FS 666}。
 * 原先只用 {@code contains} 会漏掉这种中间缺段的写法。</p>
 */
final class BnModelNameMatcher {

    private BnModelNameMatcher() {
    }

    static boolean matches(String left, String right) {
        if (left == null || right == null) {
            return false;
        }
        String a = left.trim();
        String b = right.trim();
        if (a.isEmpty() || b.isEmpty()) {
            return false;
        }
        if (a.equals(b) || a.contains(b) || b.contains(a)) {
            return true;
        }
        String na = normalizeOptionalSegments(a);
        String nb = normalizeOptionalSegments(b);
        if (na.isEmpty() || nb.isEmpty()) {
            return false;
        }
        return na.equals(nb) || na.contains(nb) || nb.contains(na);
    }

    /** 去掉逗号分隔的 {@code Ara xxx} 配置段，再比较剩余部分。 */
    private static String normalizeOptionalSegments(String model) {
        String[] parts = model.split(",", -1);
        StringBuilder out = new StringBuilder();
        for (String part : parts) {
            String p = part.trim();
            if (p.regionMatches(true, 0, "Ara ", 0, 4)) {
                continue;
            }
            if (out.length() > 0) {
                out.append(',');
            }
            out.append(p);
        }
        return out.toString();
    }
}
