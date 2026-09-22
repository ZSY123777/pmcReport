package com.pva.bottleneck;

/** 单次导出上下文：公式登记簿（ThreadLocal，避免改遍所有 Exporter 方法签名）。 */
public final class BnExportSession {

    private static final ThreadLocal<BnFormulaRegistry> REGISTRY = new ThreadLocal<>();
    private static final ThreadLocal<Integer> SUMMARY_LAST_ROW = new ThreadLocal<>();
    private static final ThreadLocal<java.util.Set<String>> SPLIT_WEEK_LABELS = new ThreadLocal<>();

    private BnExportSession() {
    }

    public static void open() {
        open(java.util.Set.of());
    }

    public static void open(java.util.Set<String> splitWeekLabels) {
        REGISTRY.set(new BnFormulaRegistry());
        SPLIT_WEEK_LABELS.set(splitWeekLabels == null ? java.util.Set.of() : splitWeekLabels);
    }

    public static BnFormulaRegistry registry() {
        return REGISTRY.get();
    }

    public static void close() {
        REGISTRY.remove();
        SUMMARY_LAST_ROW.remove();
        SPLIT_WEEK_LABELS.remove();
    }

    public static boolean isSplitWeekLabel(String label) {
        java.util.Set<String> labels = SPLIT_WEEK_LABELS.get();
        if (labels == null || labels.isEmpty() || label == null) {
            return false;
        }
        String key = BnPeriodUtil.rangeMatchKey(label);
        return labels.contains(label) || labels.contains(key)
                || labels.contains(BnPeriodUtil.canonicalPeriodLabel(label));
    }

    public static void summaryLastRow(int row) {
        SUMMARY_LAST_ROW.set(row);
    }

    public static Integer summaryLastRow() {
        return SUMMARY_LAST_ROW.get();
    }
}
