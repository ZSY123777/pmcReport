package com.pva.proddemand;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 良率查找：项目名称 + 项目代码 + 制程 + 日期（不看线别/厂区）。
 */
final class PpYieldMatch {

    private PpYieldMatch() {
    }

    /** 查找前缀：优先 L（名称|代码|制程），再退回仅项目名。 */
    static List<String> rowPrefixes(Map<String, Object> row) {
        List<String> out = new ArrayList<>();
        if (row == null) {
            return out;
        }
        out.add(processPrefix(row));
        String projectName = str(row.get("ProjectName"));
        String joinB = str(row.get("JoinColB"));
        if (!projectName.isEmpty()) {
            out.add("B:" + projectName + "|");
        }
        if (!joinB.isEmpty() && !joinB.equals(projectName)) {
            out.add("B:" + joinB + "|");
        }
        return out;
    }

    static String processPrefix(Map<String, Object> row) {
        if (row == null) {
            return "L:||";
        }
        return "L:" + str(row.get("ProjectName")) + "|" + str(row.get("ProjectCode")) + "|"
                + str(row.get("ProcessStage")) + "|";
    }

    static String rateKey(Map<String, Object> yieldRow, LocalDate day) {
        if (day == null) {
            return "";
        }
        return processPrefix(yieldRow) + day;
    }

    static BigDecimal lookup(Map<String, BigDecimal> yields, Map<String, Object> po, LocalDate day) {
        if (yields == null || po == null || day == null) {
            return null;
        }
        for (String prefix : rowPrefixes(po)) {
            BigDecimal hit = lookupPrefix(yields, prefix, day);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    private static BigDecimal lookupPrefix(Map<String, BigDecimal> yields, String prefix, LocalDate day) {
        BigDecimal exact = yields.get(prefix + day);
        if (exact != null) {
            return scaleYield(exact);
        }
        LocalDate bestDay = null;
        BigDecimal best = null;
        for (Map.Entry<String, BigDecimal> e : yields.entrySet()) {
            if (!e.getKey().startsWith(prefix)) {
                continue;
            }
            LocalDate d = parseDay(e.getKey().substring(prefix.length()));
            if (d != null && !d.isAfter(day) && (bestDay == null || d.isAfter(bestDay))) {
                bestDay = d;
                best = e.getValue();
            }
        }
        return best == null ? null : scaleYield(best);
    }

    static BigDecimal scaleYield(BigDecimal n) {
        if (n == null) {
            return null;
        }
        if (n.abs().compareTo(BigDecimal.ONE) > 0 && n.abs().compareTo(BigDecimal.valueOf(100)) <= 0) {
            return n.divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);
        }
        return n;
    }

    private static LocalDate parseDay(String raw) {
        try {
            return LocalDate.parse(raw);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
