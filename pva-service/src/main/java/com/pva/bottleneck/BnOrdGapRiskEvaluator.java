package com.pva.bottleneck;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 订单缺口风险：自左向右找第一个订单缺口为负、且区间结束日不晚于 {@code TODAY()+L/T} 的列，
 * 用该列结束日的日历档位出等级（与投产 {@link BnRiskEvaluator} 完全独立）。
 */
public final class BnOrdGapRiskEvaluator {

    private BnOrdGapRiskEvaluator() {
    }

    public static String evaluate(List<String> periodLabels, Map<String, BigDecimal> gapByPeriod, int ltDays) {
        return evaluate(periodLabels, gapByPeriod, ltDays, LocalDate.now());
    }

    static String evaluate(List<String> periodLabels, Map<String, BigDecimal> gapByPeriod, int ltDays,
                           LocalDate today) {
        if (periodLabels == null || periodLabels.isEmpty() || gapByPeriod == null || ltDays <= 0) {
            return "";
        }
        LocalDate ltEnd = BnOrdGapRiskCalendar.ltEnd(today, ltDays);
        for (String label : periodLabels) {
            BigDecimal gap = gapByPeriod.get(label);
            if (gap == null || gap.compareTo(BigDecimal.ZERO) >= 0) {
                continue;
            }
            BnPeriodRange range = BnPeriodRange.ofLabel(label, today);
            if (range == null) {
                continue;
            }
            LocalDate end = BnOrdGapRiskCalendar.alignPeriodEnd(range.end, today, ltEnd);
            if (end == null) {
                continue;
            }
            String risk = BnOrdGapRiskCalendar.riskForPeriodEnd(end, ltEnd);
            return risk == null ? "" : risk;
        }
        return "";
    }
}
