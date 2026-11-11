package com.pva.bottleneck;

import java.time.LocalDate;

/**
 * 订单缺口风险：按日历日期相对 {@code TODAY()+L/T} 分档（与第 1 行累计天数无关）。
 * <p>
 * 例：今天 11/11、L/T=365 → 截止日明年 11/11；列区间结束日落在
 * (截止−28, 截止−14) 为负→低；(截止−56, 截止−28]→中；≤截止−56→高。
 * 最近 14 天内为负暂不标等级。
 */
final class BnOrdGapRiskCalendar {

    private BnOrdGapRiskCalendar() {
    }

    /** 低风险带：结束日 &gt; ltEnd−28 且 &lt; ltEnd−14。 */
    static final int DAYS_LOW_BEFORE_LT = 14;
    static final int DAYS_LOW_OUTER = 28;
    static final int DAYS_MED_BEFORE_LT = 28;
    static final int DAYS_HIGH_BEFORE_LT = 56;

    static LocalDate ltEnd(LocalDate today, int ltDays) {
        return today.plusDays(Math.max(0, ltDays));
    }

    /** 无年份表头：结束日若落在过去则周年进，直至不晚于 {@code ltEnd}。 */
    static LocalDate alignPeriodEnd(LocalDate periodEnd, LocalDate today, LocalDate ltEnd) {
        if (periodEnd == null) {
            return null;
        }
        LocalDate end = periodEnd;
        int guard = 0;
        while (end.isBefore(today) && guard++ < 3) {
            end = end.plusYears(1);
        }
        if (end.isAfter(ltEnd)) {
            return null;
        }
        return end;
    }

    /**
     * 用列对应周的结束日（或月末）判定档位；不在三档内返回 {@code null}。
     */
    static String riskForPeriodEnd(LocalDate periodEnd, LocalDate ltEnd) {
        if (periodEnd == null || ltEnd == null || periodEnd.isAfter(ltEnd)) {
            return null;
        }
        LocalDate lowInner = ltEnd.minusDays(DAYS_LOW_BEFORE_LT);
        LocalDate lowOuter = ltEnd.minusDays(DAYS_LOW_OUTER);
        LocalDate medOuter = ltEnd.minusDays(DAYS_HIGH_BEFORE_LT);

        if (periodEnd.isAfter(lowOuter) && periodEnd.isBefore(lowInner)) {
            return BnOrdGapRiskLabels.LOW;
        }
        if (periodEnd.isAfter(medOuter) && !periodEnd.isAfter(lowOuter)) {
            return BnOrdGapRiskLabels.MEDIUM;
        }
        if (!periodEnd.isAfter(medOuter)) {
            return BnOrdGapRiskLabels.HIGH;
        }
        return null;
    }
}
