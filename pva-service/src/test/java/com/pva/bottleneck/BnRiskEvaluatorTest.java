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
    void emergencyWhenFirstNegativeInLtOverlapsNext30Days() {
        LocalDate today = LocalDate.of(2026, 9, 23);
        List<String> periods = List.of("9/15~9/21", "10/20~10/26");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("9/15~9/21", BigDecimal.valueOf(100));
        gaps.put("10/20~10/26", BigDecimal.valueOf(-1));

        assertEquals("紧急停线风险", BnRiskEvaluator.evaluate(periods, gaps, 120, today));
    }

    @Test
    void highWhenFirstNegativeInLtIsSplitWeekAfterEmergency() {
        LocalDate today = LocalDate.of(2026, 9, 23);
        List<String> periods = List.of("9/15~9/21", "11/1~11/7");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("9/15~9/21", BigDecimal.valueOf(100));
        gaps.put("11/1~11/7", BigDecimal.valueOf(-1));

        assertEquals("高风险预警", BnRiskEvaluator.evaluate(periods, gaps, 281, today));
    }

    @Test
    void emptyWhenFirstNegativeOnlyBeyondLtGrayColumn() {
        LocalDate today = LocalDate.of(2026, 9, 23);
        List<String> periods = List.of("9/15~9/21", "Nov-27");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("9/15~9/21", BigDecimal.valueOf(100));
        gaps.put("Nov-27", BigDecimal.valueOf(-1));

        assertEquals("", BnRiskEvaluator.evaluate(periods, gaps, 120, today));
    }

    @Test
    void emergencyWhenAnyEmergencyWeekNegativeEvenIfEarlierHighWeekAlsoNegative() {
        LocalDate today = LocalDate.of(2026, 9, 22);
        List<String> periods = List.of("8/1`8/7", "9/22`9/28");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("8/1`8/7", BigDecimal.valueOf(-1));
        gaps.put("9/22`9/28", BigDecimal.valueOf(-2));

        assertEquals("紧急停线风险", BnRiskEvaluator.evaluate(periods, gaps, 30, today));
    }

    @Test
    void highWhenSplitWeek1115NegativeAndEarlierLtColumnsOk() {
        LocalDate today = LocalDate.of(2026, 9, 23);
        List<String> periods = List.of("9/22~9/28", "10/20~10/26", "11/15`11/21");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("9/22~9/28", BigDecimal.valueOf(100));
        gaps.put("10/20~10/26", BigDecimal.valueOf(50));
        gaps.put("11/15`11/21", BigDecimal.valueOf(-3));

        assertEquals("高风险预警", BnRiskEvaluator.evaluate(periods, gaps, 281, today));
    }

    @Test
    void potentialWhenFirstNegativeInLtIsMonth() {
        LocalDate today = LocalDate.of(2026, 9, 20);
        List<String> periods = List.of("9/15~9/21", "Jan-27", "Feb-27");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("9/15~9/21", BigDecimal.valueOf(100));
        gaps.put("Jan-27", BigDecimal.valueOf(50));
        gaps.put("Feb-27", BigDecimal.valueOf(-1));

        assertEquals("潜在风险监控", BnRiskEvaluator.evaluate(periods, gaps, 281, today));
    }

    @Test
    void notEmergencyWhenFirstNegativeInLtIsMonthLike1000024() {
        LocalDate today = LocalDate.of(2026, 9, 23);
        List<String> periods = List.of("9/22~9/28", "10/20~10/26", "Feb-27");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("9/22~9/28", BigDecimal.valueOf(1000));
        gaps.put("10/20~10/26", BigDecimal.valueOf(500));
        gaps.put("Feb-27", BigDecimal.valueOf(-1));

        assertEquals("潜在风险监控", BnRiskEvaluator.evaluate(periods, gaps, 281, today));
    }

    @Test
    void like1000086OnlyNovNegativeInLtIsHighNotEmergency() {
        LocalDate today = LocalDate.of(2026, 9, 23);
        List<String> periods = List.of("9/22~9/28", "10/20~10/26", "11/1~11/7");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("9/22~9/28", BigDecimal.valueOf(5000));
        gaps.put("10/20~10/26", BigDecimal.valueOf(2000));
        gaps.put("11/1~11/7", BigDecimal.valueOf(-100));

        assertEquals("高风险预警", BnRiskEvaluator.evaluate(periods, gaps, 281, today));
    }

    @Test
    void emergencyRequiresNegativeInEmergencyWeekNotOnlyHighWeek() {
        LocalDate today = LocalDate.of(2026, 9, 23);
        List<String> periods = List.of("9/22~9/28", "11/1~11/7");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("9/22~9/28", BigDecimal.valueOf(-1));
        gaps.put("11/1~11/7", BigDecimal.valueOf(-1));

        assertEquals("紧急停线风险", BnRiskEvaluator.evaluate(periods, gaps, 281, today));
    }

    @Test
    void sameLtSameFirstNegativeMonthBothPotential() {
        LocalDate today = LocalDate.of(2026, 11, 5);
        List<String> periods = List.of("1/15`1/21", "Feb-27", "Mar-27", "Apr-27");
        Map<String, BigDecimal> a = new LinkedHashMap<>();
        a.put("1/15`1/21", BigDecimal.valueOf(10));
        a.put("Feb-27", BigDecimal.valueOf(5));
        a.put("Mar-27", BigDecimal.valueOf(-1));
        a.put("Apr-27", BigDecimal.valueOf(-2));
        Map<String, BigDecimal> b = new LinkedHashMap<>();
        b.put("1/15`1/21", BigDecimal.valueOf(8));
        b.put("Feb-27", BigDecimal.valueOf(3));
        b.put("Mar-27", BigDecimal.valueOf(-4));
        b.put("Apr-27", BigDecimal.valueOf(9));
        assertEquals("潜在风险监控", BnRiskEvaluator.evaluate(periods, a, 281, today));
        assertEquals("潜在风险监控", BnRiskEvaluator.evaluate(periods, b, 281, today));
    }

    @Test
    void march2027WeekFirstNegativeInLtIsHighRisk() {
        LocalDate today = LocalDate.of(2026, 9, 22);
        List<String> periods = List.of("9/15~9/21", "3/1~3/7");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("9/15~9/21", BigDecimal.valueOf(100));
        gaps.put("3/1~3/7", BigDecimal.valueOf(-1));

        assertEquals("高风险预警", BnRiskEvaluator.evaluate(periods, gaps, 281, today));
    }
}
