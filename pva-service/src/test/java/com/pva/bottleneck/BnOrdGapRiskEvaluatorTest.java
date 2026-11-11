package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnOrdGapRiskEvaluatorTest {

    /** 今天 2026-11-11，L/T=365 → 截止 2027-11-11；10/15~10/21 结束日落在 (LT-28, LT-14) 内。 */
    @Test
    void lowInTwoWeekBandBeforeLtEnd() {
        LocalDate today = LocalDate.of(2026, 11, 11);
        List<String> periods = List.of("2026/11/1`2026/11/7", "10/8`10/14", "10/15`10/21");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("2026/11/1`2026/11/7", BigDecimal.ONE);
        gaps.put("10/8`10/14", BigDecimal.ONE);
        gaps.put("10/15`10/21", new BigDecimal("-1"));
        assertEquals(BnOrdGapRiskLabels.LOW,
                BnOrdGapRiskEvaluator.evaluate(periods, gaps, 365, today));
    }

    /** 9/3~9/9 结束落在 (LT-56, LT-28]。 */
    @Test
    void mediumInFourWeekBandBeforeLtEnd() {
        LocalDate today = LocalDate.of(2026, 11, 11);
        List<String> periods = List.of("9/15`9/21", "10/1`10/7");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("9/15`9/21", BigDecimal.ONE);
        gaps.put("10/1`10/7", new BigDecimal("-1"));
        assertEquals(BnOrdGapRiskLabels.MEDIUM,
                BnOrdGapRiskEvaluator.evaluate(periods, gaps, 365, today));
    }

    /** 8/1~8/7 结束早于 LT-56。 */
    @Test
    void highMoreThanEightWeeksBeforeLtEnd() {
        LocalDate today = LocalDate.of(2026, 11, 11);
        List<String> periods = List.of("8/1`8/7", "10/15`10/21");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("8/1`8/7", new BigDecimal("-1"));
        assertEquals(BnOrdGapRiskLabels.HIGH,
                BnOrdGapRiskEvaluator.evaluate(periods, gaps, 365, today));
    }

    @Test
    void blankInLastFourteenDaysBeforeLtEnd() {
        LocalDate today = LocalDate.of(2026, 11, 11);
        List<String> periods = List.of("11/1`11/7");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("11/1`11/7", new BigDecimal("-1"));
        assertEquals("", BnOrdGapRiskEvaluator.evaluate(periods, gaps, 365, today));
    }
}
