package com.pva.bottleneck;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 分机种/汇总风险：只看投产缺口（分配后总缺口），且只看 L/T 覆盖到的列（列开始日不晚于今天+L/T）。
 * 1. 这类列里，与 [今天, 今天+30天] 相交的周为负 → 紧急停线
 * 2. 否则其余周为负 → 高风险预警
 * 3. 否则月份列为负 → 潜在风险监控（同一 L/T、同一处开始为负，结果相同）
 */
public final class BnRiskEvaluator {

    private BnRiskEvaluator() {
    }

    public static String evaluate(List<String> periodLabels, Map<String, BigDecimal> gapByPeriod, Integer ltDays) {
        return evaluate(periodLabels, gapByPeriod, ltDays, LocalDate.now());
    }

    public static String evaluate(List<String> periodLabels, Map<String, BigDecimal> gapByPeriod, int ltDays) {
        return evaluate(periodLabels, gapByPeriod, Integer.valueOf(ltDays), LocalDate.now());
    }

    static String evaluate(List<String> periodLabels, Map<String, BigDecimal> gapByPeriod, Integer ltDays,
                           LocalDate today) {
        if (periodLabels == null || periodLabels.isEmpty() || gapByPeriod == null || gapByPeriod.isEmpty()) {
            return "";
        }
        int lt = ltDays == null ? 0 : Math.max(0, ltDays);
        LocalDate emergencyEnd = today.plusDays(30);
        LocalDate ltHorizon = today.plusDays(lt);

        for (int i = 0; i < periodLabels.size(); i++) {
            if (!countsForRisk(periodLabels.get(i), gapByPeriod, today, ltHorizon)) {
                continue;
            }
            String hdr = exportHdr(periodLabels.get(i));
            if (BnRiskPeriodFlags.classify(hdr, today, emergencyEnd) == BnRiskPeriodFlags.KIND_EMERGENCY_WEEK) {
                return "紧急停线风险";
            }
        }
        for (int i = 0; i < periodLabels.size(); i++) {
            if (!countsForRisk(periodLabels.get(i), gapByPeriod, today, ltHorizon)) {
                continue;
            }
            String hdr = exportHdr(periodLabels.get(i));
            if (BnRiskPeriodFlags.classify(hdr, today, emergencyEnd) == BnRiskPeriodFlags.KIND_HIGH_WEEK) {
                return "高风险预警";
            }
        }
        for (int i = 0; i < periodLabels.size(); i++) {
            if (!countsForRisk(periodLabels.get(i), gapByPeriod, today, ltHorizon)) {
                continue;
            }
            String hdr = exportHdr(periodLabels.get(i));
            if (BnRiskPeriodFlags.classify(hdr, today, emergencyEnd) == BnRiskPeriodFlags.KIND_MONTH) {
                return "潜在风险监控";
            }
        }
        return "";
    }

    /** 投产缺口为负，且该列没有整段落在今天+L/T 之后。 */
    private static boolean countsForRisk(String label, Map<String, BigDecimal> gapByPeriod,
                                         LocalDate today, LocalDate ltHorizon) {
        if (!isNegative(gapByPeriod.get(label))) {
            return false;
        }
        return columnReachesLt(exportHdr(label), today, ltHorizon);
    }

    private static boolean columnReachesLt(String hdr, LocalDate today, LocalDate ltHorizon) {
        BnPeriodRange range = BnPeriodRange.ofLabel(hdr, today);
        if (range != null) {
            return !range.start.isAfter(ltHorizon);
        }
        LocalDate month = BnPeriodUtil.parseStoredMonthLabel(hdr);
        if (month == null) {
            month = BnPeriodUtil.parseStoredMonthLabel(BnPeriodUtil.normalizeStoredLabel(hdr));
        }
        if (month == null) {
            return false;
        }
        return !month.withDayOfMonth(1).isAfter(ltHorizon);
    }

    private static boolean isNegative(BigDecimal gap) {
        return gap != null && gap.compareTo(BigDecimal.ZERO) < 0;
    }

    private static String exportHdr(String label) {
        return BnPeriodUtil.exportRangeLabel(BnPeriodUtil.normalizeStoredLabel(label));
    }
}
