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

    /** 分配后全程不缺（缺口均 >= 0）→ 空串，不得生成瓶颈汇总行。 */
    @Test
    void likeSheetFormulaEmptyWhenNoNegativeGap() {
        LocalDate today = LocalDate.of(2026, 12, 14);
        List<String> periods = List.of("12/1`12/7", "12/8`12/14", "1月-27");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("12/1`12/7", BigDecimal.valueOf(10));
        gaps.put("12/8`12/14", BigDecimal.valueOf(5));
        gaps.put("1月-27", BigDecimal.ZERO);

        assertEquals("", BnRiskEvaluator.evaluateLikeSheetFormula(periods, gaps, 60, today));
    }

    /**
     * 公式与旧口径的真实分叉点：表格从过去某周开始时，「30 天」是按<b>从首列累计的天数</b>算的，
     * 而不是从今天算。缺口为负的列累计天数 14（≤30）→ 公式判紧急停线；
     * 旧口径按「该周是否与今天~+30 天相交」→ 判高风险。两边不一致就会出现「有底色、没文字」。
     */
    @Test
    void likeSheetFormulaCountsDaysFromFirstColumnNotToday() {
        LocalDate today = LocalDate.of(2026, 12, 14);
        List<String> periods = List.of("11/1`11/7", "12/1`12/7");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("11/1`11/7", BigDecimal.valueOf(100));
        gaps.put("12/1`12/7", BigDecimal.valueOf(-1));

        // 公式口径：累计 14 天 ≤ 30 → 紧急停线
        assertEquals("紧急停线风险", BnRiskEvaluator.evaluateLikeSheetFormula(periods, gaps, 60, today));
        // 旧口径：12/1`12/7 已过去，不与今天~+30 天相交 → 只会判到高风险
        assertEquals("高风险预警", BnRiskEvaluator.evaluate(periods, gaps, 60, today));
    }

    /**
     * 公式里「紧急停线」只用累计天数 {@code <=30}，<b>完全不看 L/T</b>：
     * 所以即使 L/T 很小，前面几周累计天数仍 ≤30，缺口为负就判紧急停线。
     * Java 必须照抄这个语义，否则又会与备注文字分叉。
     */
    @Test
    void likeSheetFormulaEmergencyIgnoresLt() {
        LocalDate today = LocalDate.of(2026, 12, 14);
        List<String> periods = List.of("12/1`12/7", "12/8`12/14");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("12/1`12/7", BigDecimal.valueOf(100));
        gaps.put("12/8`12/14", BigDecimal.valueOf(-5));

        // 累计天数 14 <= 30 → 紧急停线，与 L/T=7 无关
        assertEquals("紧急停线风险", BnRiskEvaluator.evaluateLikeSheetFormula(periods, gaps, 7, today));
    }

    /** 累计天数 ≤ 30 的周列缺口为负 → 紧急停线；与公式 daysR<=30 一致。 */
    @Test
    void likeSheetFormulaEmergencyWithinCumulative30Days() {
        LocalDate today = LocalDate.of(2026, 12, 14);
        List<String> periods = List.of("12/1`12/7", "12/8`12/14");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("12/1`12/7", BigDecimal.valueOf(10));
        gaps.put("12/8`12/14", BigDecimal.valueOf(-1));

        assertEquals("紧急停线风险", BnRiskEvaluator.evaluateLikeSheetFormula(periods, gaps, 281, today));
    }

    /** 月列缺口为负且累计天数在 L/T 内 → 潜在风险；周列都已回正。 */
    @Test
    void likeSheetFormulaPotentialForNegativeMonth() {
        LocalDate today = LocalDate.of(2026, 12, 14);
        List<String> periods = List.of("12/1`12/7", "1月-27");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("12/1`12/7", BigDecimal.valueOf(100));
        gaps.put("1月-27", BigDecimal.valueOf(-1));

        assertEquals("潜在风险监控", BnRiskEvaluator.evaluateLikeSheetFormula(periods, gaps, 281, today));
    }

    /**
     * 287-0136 这类：L/T 很短，L/T 内的周不缺，拆周后面的周缺口为负。
     * 累计天数已超过 30，所以不是紧急停线；周列不看 L/T，判高风险（拆周缺料）。
     */
    @Test
    void likeSheetFormulaSplitWeekBeyondShortLtIsHigh() {
        LocalDate today = LocalDate.of(2026, 12, 15);
        List<String> periods = List.of("12/8`12/14", "12/15`12/21", "12/22`12/31", "1/1`1/11", "2/2`2/8");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("12/8`12/14", BigDecimal.valueOf(100));
        gaps.put("12/15`12/21", BigDecimal.valueOf(50));
        gaps.put("12/22`12/31", BigDecimal.valueOf(20));
        gaps.put("1/1`1/11", BigDecimal.valueOf(10));
        gaps.put("2/2`2/8", BigDecimal.valueOf(-5));

        // 2 月这列累计天数已超过 30，也超过 L/T=14，但仍是拆周周列 → 高风险
        assertEquals("高风险预警", BnRiskEvaluator.evaluateLikeSheetFormula(periods, gaps, 14, today));
        assertEquals("高风险预警", BnRiskEvaluator.evaluate(periods, gaps, 14, today));
    }

    /** 只有月列缺口、且累计天数已超过 L/T → 空串。L/T 闸门只留在月份列。 */
    @Test
    void likeSheetFormulaMonthBeyondLtStaysEmpty() {
        LocalDate today = LocalDate.of(2026, 12, 15);
        List<String> periods = List.of("12/8`12/14", "6月-27");
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        gaps.put("12/8`12/14", BigDecimal.valueOf(100));
        gaps.put("6月-27", BigDecimal.valueOf(-5));

        assertEquals("", BnRiskEvaluator.evaluateLikeSheetFormula(periods, gaps, 14, today));
        assertEquals("", BnRiskEvaluator.evaluate(periods, gaps, 14, today));
    }
}
