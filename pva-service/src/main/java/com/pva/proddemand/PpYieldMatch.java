package com.pva.proddemand;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 良率查找与 Excel「良率」表 B 列 MATCH 一致：优先 JoinColB，否则 项目名称+项目代码+厂区。
 */
final class PpYieldMatch {

    private PpYieldMatch() {
    }

    static List<String> rowPrefixes(Map<String, Object> row) {
        List<String> out = new ArrayList<>();
        if (row == null) {
            return out;
        }
        String projectName = str(row.get("ProjectName"));
        String joinB = str(row.get("JoinColB"));
        if (!projectName.isEmpty()) {
            out.add("B:" + projectName + "|");
        }
        if (!joinB.isEmpty() && !joinB.equals(projectName)) {
            out.add("B:" + joinB + "|");
        }
        addFactoryPrefixes(out, row);
        String lineScope = PpProjectLineCanon.projectProcessKey(row);
        if (!lineScope.replace("|", "").isEmpty()) {
            out.add("L:" + lineScope + "|");
        }
        out.add("L:" + str(row.get("ProjectName")) + "|" + str(row.get("ProjectCode")) + "|"
                + str(row.get("ProcessStage")) + "|");
        return out;
    }

    static String rateKey(Map<String, Object> yieldRow, LocalDate day) {
        if (day == null) {
            return "";
        }
        String joinB = str(yieldRow.get("JoinColB"));
        if (!joinB.isEmpty()) {
            return "B:" + joinB + "|" + day;
        }
        String factory = PpFactoryField.excelText(yieldRow.get("BatchQty"));
        if (!factory.isEmpty()) {
            return factoryRateKey(yieldRow, factory, day);
        }
        String lineScope = PpProjectLineCanon.projectProcessKey(yieldRow);
        if (!lineScope.replace("|", "").isEmpty()) {
            return "L:" + lineScope + "|" + day;
        }
        return "L:" + str(yieldRow.get("ProjectName")) + "|" + str(yieldRow.get("ProjectCode")) + "|"
                + str(yieldRow.get("ProcessStage")) + "|" + day;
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

    private static void addFactoryPrefixes(List<String> out, Map<String, Object> row) {
        String name = str(row.get("ProjectName"));
        String code = str(row.get("ProjectCode"));
        java.util.LinkedHashSet<String> factories = new java.util.LinkedHashSet<>();
        String primary = PpFactoryField.excelText(row.get("BatchQty"));
        if (!primary.isEmpty()) {
            factories.add(primary);
        }
        for (String alt : PpFactoryField.baselineFactoryAliases(primary)) {
            factories.add(alt);
        }
        for (String factory : factories) {
            out.add("F:" + name + "|" + code + "|" + factory + "|");
        }
    }

    private static String factoryRateKey(Map<String, Object> row, String factory, LocalDate day) {
        return "F:" + str(row.get("ProjectName")) + "|" + str(row.get("ProjectCode")) + "|" + factory + "|" + day;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
