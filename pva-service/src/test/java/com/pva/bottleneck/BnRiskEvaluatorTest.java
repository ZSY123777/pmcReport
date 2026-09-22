package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnRiskEvaluatorTest {

    @Test
    void emergencyWhenNegativeGapInEmergencyWeek() {
        LocalDate today = LocalDate.of(2026, 9, 20);
        List<String> periods = List.of("9/15~9/21", "10/22~10/28");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("9/15~9/21", BigDecimal.valueOf(-1));
        gaps.put("10/22~10/28", BigDecimal.valueOf(-2));

        String risk = evaluateAt(today, periods, gaps, 20);
        assertEquals("紧急停线风险", risk);
    }

    @Test
    void highWhenNegativeGapInLaterWeekOnly() {
        LocalDate today = LocalDate.of(2026, 9, 20);
        List<String> periods = List.of("10/22~10/28");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("10/22~10/28", BigDecimal.valueOf(-1));

        assertEquals("高风险预警", evaluateAt(today, periods, gaps, 20));
    }

    private static String evaluateAt(LocalDate today, List<String> periods, Map<String, BigDecimal> gaps, int lt) {
        LocalDate emergencyEnd = today.plusDays(30);
        boolean emergency = false;
        boolean high = false;
        boolean potential = false;
        LocalDate ltDate = today.plusDays(lt);
        for (String period : periods) {
            BigDecimal gap = gaps.get(period);
            if (gap == null || gap.compareTo(BigDecimal.ZERO) >= 0) {
                continue;
            }
            String hdr = BnPeriodUtil.exportRangeLabel(BnPeriodUtil.normalizeStoredLabel(period));
            int kind = BnRiskPeriodFlags.classify(hdr, today, emergencyEnd);
            if (kind == BnRiskPeriodFlags.KIND_EMERGENCY_WEEK) {
                emergency = true;
            } else if (kind == BnRiskPeriodFlags.KIND_HIGH_WEEK) {
                high = true;
            } else if (kind == BnRiskPeriodFlags.KIND_MONTH) {
                LocalDate month = BnPeriodUtil.parseStoredMonthLabel(hdr);
                if (month != null) {
                    LocalDate monthStart = month.withDayOfMonth(1);
                    LocalDate monthEnd = month.withDayOfMonth(month.lengthOfMonth());
                    if (!ltDate.isBefore(monthStart) && !ltDate.isAfter(monthEnd)) {
                        potential = true;
                    }
                }
            }
        }
        if (emergency) {
            return "紧急停线风险";
        }
        if (high) {
            return "高风险预警";
        }
        if (potential) {
            return "潜在风险监控";
        }
        return "";
    }
}
