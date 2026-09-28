package com.pva.bottleneck;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 分机种/汇总风险：与 {@link BnRiskFormulaLogic} 一致（订单缺口行负值 × 辅助行类型）。
 * 1. 任意「一个月内」拆周列负缺口 → 紧急停线
 * 2. 任意其余拆周列负缺口 → 高风险预警
 * 3. 月份列负缺口且 TODAY()+L/T 落在该月 → 潜在风险监控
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
        LocalDate ltHorizon = lt > 0 ? today.plusDays(lt) : today;

        for (int i = 0; i < periodLabels.size(); i++) {
            if (!isNegative(gapByPeriod.get(periodLabels.get(i)))) {
                continue;
            }
            String hdr = exportHdr(periodLabels.get(i));
            if (BnRiskPeriodFlags.classify(hdr, today, emergencyEnd) == BnRiskPeriodFlags.KIND_EMERGENCY_WEEK) {
                return "紧急停线风险";
            }
        }
        for (int i = 0; i < periodLabels.size(); i++) {
            if (!isNegative(gapByPeriod.get(periodLabels.get(i)))) {
                continue;
            }
            String hdr = exportHdr(periodLabels.get(i));
            if (BnRiskPeriodFlags.classify(hdr, today, emergencyEnd) == BnRiskPeriodFlags.KIND_HIGH_WEEK) {
                return "高风险预警";
            }
        }
        if (lt > 0) {
            for (int i = 0; i < periodLabels.size(); i++) {
                if (!isNegative(gapByPeriod.get(periodLabels.get(i)))) {
                    continue;
                }
                String hdr = exportHdr(periodLabels.get(i));
                if (BnRiskPeriodFlags.classify(hdr, today, emergencyEnd) == BnRiskPeriodFlags.KIND_MONTH
                        && monthContainsLtHorizon(hdr, ltHorizon, today)) {
                    return "潜在风险监控";
                }
            }
        }
        return "";
    }

    private static boolean isNegative(BigDecimal gap) {
        return gap != null && gap.compareTo(BigDecimal.ZERO) < 0;
    }

    private static boolean monthContainsLtHorizon(String hdr, LocalDate ltHorizon, LocalDate today) {
        LocalDate month = BnPeriodUtil.parseStoredMonthLabel(hdr);
        if (month == null) {
            month = BnPeriodUtil.parseStoredMonthLabel(BnPeriodUtil.normalizeStoredLabel(hdr));
        }
        if (month == null) {
            return false;
        }
        LocalDate monthStart = month.withDayOfMonth(1);
        LocalDate monthEnd = month.withDayOfMonth(month.lengthOfMonth());
        return !monthStart.isAfter(ltHorizon) && !monthEnd.isBefore(ltHorizon);
    }

    private static String exportHdr(String label) {
        return BnPeriodUtil.exportRangeLabel(BnPeriodUtil.normalizeStoredLabel(label));
    }
}
