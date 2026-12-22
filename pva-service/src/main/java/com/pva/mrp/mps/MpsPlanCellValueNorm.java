package com.pva.mrp.mps;

import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** 机种产销单元格入库规整（百分数、数量、Total良率固定列）。 */
public final class MpsPlanCellValueNorm {

    private static final java.util.regex.Pattern PLANT_METRIC = java.util.regex.Pattern.compile(
            "(?:Optics|Module)\\s*投产厂别\\s*[(（]([^)）]+)[)）]",
            java.util.regex.Pattern.CASE_INSENSITIVE);

    public static final class Stored {
        public final String valueRaw;
        public final BigDecimal planQty;

        Stored(String valueRaw, BigDecimal planQty) {
            this.valueRaw = valueRaw;
            this.planQty = planQty;
        }
    }

    private MpsPlanCellValueNorm() {
    }

    public static boolean isPercentMetric(String metric) {
        if (!StringUtils.hasText(metric)) {
            return false;
        }
        String t = metric.trim();
        if (t.contains("良率")) {
            return true;
        }
        return t.contains("投产厂别");
    }

    /** 投产厂别占比：解析成 0~1 小数（100% / 1 → 1.0，0.3 → 0.3）。 */
    public static BigDecimal plantShareFraction(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String s = raw.trim().replace(",", "");
        boolean hasPct = s.endsWith("%");
        if (hasPct) {
            s = s.substring(0, s.length() - 1).trim();
        }
        BigDecimal n = parseDecimal(s);
        if (n == null) {
            return null;
        }
        if (hasPct || n.doubleValue() > 1.0000001d) {
            return n.divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);
        }
        return n.setScale(6, RoundingMode.HALF_UP);
    }

    /** 套内 18 个类别 → 表里的独立列（顺序与 Excel 一致）。 */
    public static String metricValueColumn(String metric) {
        if (!StringUtils.hasText(metric)) {
            return null;
        }
        String n = metric.trim().toLowerCase(java.util.Locale.ROOT).replace(" ", "");
        if (n.startsWith("销售预测")) {
            return "SalesForecastQty";
        }
        if (n.contains("瓶颈物料")) {
            return "BottleneckQty";
        }
        if (n.contains("optics") && n.contains("良率")) {
            return "OpticsYield";
        }
        if (n.contains("module") && n.contains("良率")) {
            return "ModuleYield";
        }
        if (n.contains("optics") && n.contains("周期")) {
            return "OpticsCycle";
        }
        if (n.contains("module") && n.contains("周期")) {
            return "ModuleCycle";
        }
        return plantShareColumn(metric);
    }

    /** 指标格 → 独立列的值：良率/厂别按 0~1 小数，销售预测/瓶颈/周期按数字。 */
    public static BigDecimal metricColumnValue(String metric, String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        String column = metricValueColumn(metric);
        if (column == null) {
            return null;
        }
        if (column.endsWith("Yield") || column.contains("Plant")) {
            return plantShareFraction(raw);
        }
        String s = raw.trim().replace(",", "").replace("%", "");
        BigDecimal n = parseDecimal(s);
        return n == null ? null : n;
    }

    /** 投产厂别指标 → 表里的列名（与 mrp_rebuild_production_plan.sql 一致）。 */
    public static String plantShareColumn(String metric) {
        if (!StringUtils.hasText(metric)) {
            return null;
        }
        java.util.regex.Matcher m = PLANT_METRIC.matcher(metric.trim());
        if (!m.find()) {
            return null;
        }
        boolean optics = metric.toLowerCase(java.util.Locale.ROOT).contains("optics");
        String plant = m.group(1).trim();
        String suffix;
        switch (plant) {
            case "1000":
                suffix = "1000";
                break;
            case "2000":
                suffix = "2000";
                break;
            case "5000":
                suffix = "5000";
                break;
            case "6000":
                suffix = "6000";
                break;
            case "淮安":
                suffix = "HuaiAn";
                break;
            case "越南":
                suffix = "Vietnam";
                break;
            default:
                return null;
        }
        return (optics ? "OpticsPlant" : "ModulePlant") + suffix;
    }

    /** 周格入库：value_raw 给人看，plan_qty 给运算。 */
    public static Stored normalizeCell(String metric, String raw) {
        if (!StringUtils.hasText(raw)) {
            return new Stored(null, null);
        }
        String s = raw.trim().replace(",", "");
        if (isPercentMetric(metric)) {
            return normalizePercentCell(s);
        }
        return normalizeNumberCell(s);
    }

    /** Total良率 等固定列：统一成带 % 的展示串（去掉 Excel 长尾小数）。 */
    public static String normalizeFixedYield(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        Stored p = normalizePercentCell(raw.trim().replace(",", ""));
        return p.valueRaw;
    }

    private static Stored normalizePercentCell(String s) {
        boolean hasPct = s.endsWith("%");
        if (hasPct) {
            s = s.substring(0, s.length() - 1).trim();
        }
        BigDecimal n = parseDecimal(s);
        if (n == null) {
            return new Stored(clipRaw(rawWithPct(s)), null);
        }
        double v = n.doubleValue();
        if (hasPct || v > 1.01d) {
            // 0~100 刻度
            String display = formatPercentScale(v);
            BigDecimal frac = BigDecimal.valueOf(v).divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);
            return new Stored(display, frac);
        }
        // 0~1 小数
        double pct = v * 100d;
        String display = formatPercentScale(pct);
        return new Stored(display, BigDecimal.valueOf(v).setScale(6, RoundingMode.HALF_UP));
    }

    private static Stored normalizeNumberCell(String s) {
        BigDecimal n = parseDecimal(s);
        if (n == null) {
            return new Stored(clipRaw(s), null);
        }
        String display = n.stripTrailingZeros().toPlainString();
        return new Stored(display, n);
    }

    private static String formatPercentScale(double pct) {
        if (pct >= 99.95d && pct <= 100.05d) {
            return "100%";
        }
        int digits = pct >= 100d || (pct > 0d && pct < 1d) ? 0 : pct < 10d ? 2 : 1;
        BigDecimal rounded = BigDecimal.valueOf(pct).setScale(digits, RoundingMode.HALF_UP);
        String text = rounded.stripTrailingZeros().toPlainString();
        return text + "%";
    }

    private static String rawWithPct(String s) {
        if (s == null || s.isEmpty()) {
            return s;
        }
        return s.endsWith("%") ? s : s + "%";
    }

    private static BigDecimal parseDecimal(String s) {
        if (!StringUtils.hasText(s)) {
            return null;
        }
        try {
            return new BigDecimal(s.trim());
        } catch (Exception e) {
            return null;
        }
    }

    private static String clipRaw(String s) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        return t.length() <= 500 ? t : t.substring(0, 500);
    }
}