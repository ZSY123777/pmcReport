package com.pva.bottleneck;

/** 单次导出上下文：公式登记簿（ThreadLocal，避免改遍所有 Exporter 方法签名）。 */
public final class BnExportSession {

    private static final ThreadLocal<BnFormulaRegistry> REGISTRY = new ThreadLocal<>();
    private static final ThreadLocal<Integer> SUMMARY_LAST_ROW = new ThreadLocal<>();
    /** 到料计划导出末列（周期列），供 INDEX/MATCH 表头范围与源表一致。 */
    private static final ThreadLocal<Integer> ARRIVAL_LAST_PERIOD_COL = new ThreadLocal<>();
    private static final ThreadLocal<java.util.Set<String>> SPLIT_WEEK_LABELS = new ThreadLocal<>();
    /** 分机种输出 Sheet 名（flush 后仍可靠，不依赖 SXSSF getRow）。 */
    private static final ThreadLocal<java.util.Set<String>> MODEL_OUTPUT_SHEETS = new ThreadLocal<>();
    /** finish 阶段：0=poiWriteMs 1=zipInjectMs */
    private static final ThreadLocal<long[]> FINISH_MS = new ThreadLocal<>();
    /** fill 阶段：0=fillMs 1=rawPrefetchWait 2=rawSheets 3=integratePrefetchWait 4=integrateWrite 5=modelSheetsWrite */
    private static final ThreadLocal<long[]> FILL_MS = new ThreadLocal<>();
    private static volatile long lastPoiWriteMs;
    private static volatile long lastZipInjectMs;
    private static volatile long lastFillMs;
    private static volatile long lastRawPrefetchWaitMs;
    private static volatile long lastRawSheetsMs;
    private static volatile long lastIntegratePrefetchWaitMs;
    private static volatile long lastIntegrateWriteMs;
    private static volatile int lastFormulaCount;
    private static volatile long lastModelSheetsWriteMs;
    private BnExportSession() {
    }

    public static void open() {
        open(java.util.Set.of());
    }

    public static void open(java.util.Set<String> splitWeekLabels) {
        REGISTRY.set(new BnFormulaRegistry());
        SPLIT_WEEK_LABELS.set(splitWeekLabels == null ? java.util.Set.of() : splitWeekLabels);
        MODEL_OUTPUT_SHEETS.set(new java.util.LinkedHashSet<String>());
        FINISH_MS.set(new long[2]);
        FILL_MS.set(new long[6]);
    }

    static void finishPoiWriteMs(long ms) {
        long[] a = FINISH_MS.get();
        if (a != null) {
            a[0] = ms;
        }
    }

    static void finishZipInjectMs(long ms) {
        long[] a = FINISH_MS.get();
        if (a != null) {
            a[1] = ms;
        }
    }

    public static long finishPoiWriteMs() {
        long[] a = FINISH_MS.get();
        return a == null ? lastPoiWriteMs : a[0];
    }

    public static long finishZipInjectMs() {
        long[] a = FINISH_MS.get();
        return a == null ? lastZipInjectMs : a[1];
    }

    static void publishFinishTimings() {
        long[] a = FINISH_MS.get();
        if (a != null) {
            lastPoiWriteMs = a[0];
            lastZipInjectMs = a[1];
        }
        long[] f = FILL_MS.get();
        if (f != null) {
            lastFillMs = f[0];
            lastRawPrefetchWaitMs = f[1];
            lastRawSheetsMs = f[2];
            lastIntegratePrefetchWaitMs = f[3];
            lastIntegrateWriteMs = f[4];
            lastModelSheetsWriteMs = f[5];
        }
        BnFormulaRegistry reg = REGISTRY.get();
        if (reg != null) {
            lastFormulaCount = reg.totalCount();
        }
        // 每次导出打一行阶段耗时，卡住时直接看日志知道慢在哪一段
        org.slf4j.LoggerFactory.getLogger(BnExportSession.class).info(
                "bn export timings: total={}ms fill={}ms rawPrefetchWait={}ms rawSheets={}ms "
                        + "integratePrefetchWait={}ms integrateWrite={}ms modelSheets={}ms "
                        + "poiWrite={}ms zipInject={}ms formulas={}",
                lastFillMs + lastPoiWriteMs + lastZipInjectMs,
                lastFillMs, lastRawPrefetchWaitMs, lastRawSheetsMs,
                lastIntegratePrefetchWaitMs, lastIntegrateWriteMs, lastModelSheetsWriteMs,
                lastPoiWriteMs, lastZipInjectMs, lastFormulaCount);
    }

    public static int lastFormulaCount() {
        BnFormulaRegistry reg = REGISTRY.get();
        return reg != null ? reg.totalCount() : lastFormulaCount;
    }

    static void recordFillMs(long ms) {
        long[] f = FILL_MS.get();
        if (f != null) {
            f[0] = ms;
        }
    }

    static void recordRawPrefetchWaitMs(long ms) {
        long[] f = FILL_MS.get();
        if (f != null) {
            f[1] = ms;
        }
    }

    public static long rawPrefetchWaitMs() {
        long[] f = FILL_MS.get();
        return f == null ? lastRawPrefetchWaitMs : f[1];
    }

    public static long integratePrefetchWaitMs() {
        long[] f = FILL_MS.get();
        return f == null ? lastIntegratePrefetchWaitMs : f[3];
    }

    static void recordRawSheetsMs(long ms) {
        long[] f = FILL_MS.get();
        if (f != null) {
            f[2] = ms;
        }
    }

    static void recordIntegratePrefetchWaitMs(long ms) {
        long[] f = FILL_MS.get();
        if (f != null) {
            f[3] = ms;
        }
    }

    static void recordIntegrateWriteMs(long ms) {
        long[] f = FILL_MS.get();
        if (f != null) {
            f[4] = ms;
        }
    }

    public static long fillMs() {
        long[] f = FILL_MS.get();
        return f == null ? lastFillMs : f[0];
    }

    public static long rawSheetsMs() {
        long[] f = FILL_MS.get();
        return f == null ? lastRawSheetsMs : f[2];
    }

    public static long integrateWriteMs() {
        long[] f = FILL_MS.get();
        return f == null ? lastIntegrateWriteMs : f[4];
    }

    static void recordModelSheetsWriteMs(long ms) {
        long[] f = FILL_MS.get();
        if (f != null) {
            f[5] = ms;
        }
    }

    public static long modelSheetsWriteMs() {
        long[] f = FILL_MS.get();
        return f == null ? lastModelSheetsWriteMs : f[5];
    }

    public static void registerModelOutputSheet(String sheetName) {
        if (sheetName == null || sheetName.isEmpty()) {
            return;
        }
        java.util.Set<String> names = MODEL_OUTPUT_SHEETS.get();
        if (names != null) {
            names.add(sheetName);
        }
    }

    static java.util.Set<String> modelOutputSheetNames() {
        java.util.Set<String> names = MODEL_OUTPUT_SHEETS.get();
        return names == null ? java.util.Collections.<String>emptySet() : names;
    }

    public static BnFormulaRegistry registry() {
        return REGISTRY.get();
    }

    public static void setArrivalExportLastPeriodCol(int col1) {
        if (col1 > 0) {
            ARRIVAL_LAST_PERIOD_COL.set(col1);
        }
    }

    public static Integer arrivalExportLastPeriodCol() {
        return ARRIVAL_LAST_PERIOD_COL.get();
    }

    public static void close() {
        REGISTRY.remove();
        SUMMARY_LAST_ROW.remove();
        ARRIVAL_LAST_PERIOD_COL.remove();
        SPLIT_WEEK_LABELS.remove();
        MODEL_OUTPUT_SHEETS.remove();
        FINISH_MS.remove();
        FILL_MS.remove();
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
