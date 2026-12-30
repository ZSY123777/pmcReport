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

    /**
     * 与 Sheet 上 {@link BnOrdGapRiskFormulaLogic#riskLevel} 公式逐条等价的判定：
     * 用第 1 行累计天数（第 i 列 = 第 i 列结束日 − 首列开始日 + 1）对 L/T 分档，
     * 供导出时把与组头公式一致的风险值写到块内每一行（筛选要整组留下）。
     */
    static String evaluateLikeSheetFormula(List<String> periodLabels, Map<String, BigDecimal> gapByPeriod,
                                           int ltDays, LocalDate today) {
        if (periodLabels == null || periodLabels.isEmpty() || gapByPeriod == null || ltDays <= 0) {
            return "";
        }
        long cumulativeDays = 0;
        boolean high = false;
        boolean med = false;
        boolean low = false;
        for (String label : periodLabels) {
            BnPeriodRange range = BnPeriodRange.ofLabel(BnPeriodUtil.exportRangeLabel(
                    BnPeriodUtil.normalizeStoredLabel(label)), today);
            if (range == null) {
                continue;
            }
            cumulativeDays += java.time.temporal.ChronoUnit.DAYS.between(range.start, range.end) + 1;
            BigDecimal gap = gapByPeriod.get(label);
            if (gap == null || gap.compareTo(BigDecimal.ZERO) >= 0) {
                continue;
            }
            long d = cumulativeDays;
            if (d <= ltDays - BnOrdGapRiskCalendar.DAYS_HIGH_BEFORE_LT) {
                high = true;
            }
            if (d > ltDays - BnOrdGapRiskCalendar.DAYS_HIGH_BEFORE_LT
                    && d <= ltDays - BnOrdGapRiskCalendar.DAYS_LOW_OUTER) {
                med = true;
            }
            if (d > ltDays - BnOrdGapRiskCalendar.DAYS_LOW_OUTER
                    && d < ltDays - BnOrdGapRiskCalendar.DAYS_LOW_BEFORE_LT) {
                low = true;
            }
        }
        if (high) {
            return BnOrdGapRiskLabels.HIGH;
        }
        if (med) {
            return BnOrdGapRiskLabels.MEDIUM;
        }
        return low ? BnOrdGapRiskLabels.LOW : "";
    }
}
