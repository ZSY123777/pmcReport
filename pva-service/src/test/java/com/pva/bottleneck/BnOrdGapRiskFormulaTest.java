package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 订单风险公式：与投产风险同口径，读第 1 行「天数」和 L/T 比，不再解析表头日期。
 *
 * <p>原实现用 {@code DATEVALUE}/{@code EOMONTH} 逐列拆 {@code 10/15`10/21}，
 * 公式约 700 字符，外层 {@code IFERROR} 会把解析失败吞成空串 → 整列空白。</p>
 */
class BnOrdGapRiskFormulaTest {

    @Test
    void readsLtDaysRowNotHeaderDates() {
        String f = BnOrdGapRiskFormulaLogic.riskLevel(5, 18, 60, 1, 23, 46);
        assertTrue(f.contains("$R$5"), "L/T 应引用块首行: " + f);
        assertTrue(f.contains("W1:AT1"), "应读第 1 行天数区间: " + f);
        assertTrue(f.contains("W60:AT60"), "应读订单缺口行区间: " + f);
        assertFalse(f.contains("DATEVALUE"), "不能再解析表头日期: " + f);
        assertFalse(f.contains("EOMONTH"), "不能用 EOMONTH: " + f);
        assertFalse(f.contains("FIND(CHAR(96)"), "不必再按反引号分周/月: " + f);
    }

    @Test
    void formulaIsShort() {
        String f = BnOrdGapRiskFormulaLogic.riskLevel(5, 18, 60, 1, 23, 46);
        assertTrue(f.length() < 400, "公式应显著变短，实际 " + f.length() + " 字符: " + f);
    }

    @Test
    void threeBandsWithExpectedThresholds() {
        String f = BnOrdGapRiskFormulaLogic.riskLevel(5, 18, 60, 1, 23, 46);
        // 高风险：天数 <= L/T-56；中：-56 < 天数 <= -28；低：-28 < 天数 < -14
        assertTrue(f.contains("$R$5-56"), f);
        assertTrue(f.contains("$R$5-28"), f);
        assertTrue(f.contains("$R$5-14"), f);
        assertTrue(f.contains(BnOrdGapRiskLabels.HIGH), f);
        assertTrue(f.contains(BnOrdGapRiskLabels.MEDIUM), f);
        assertTrue(f.contains(BnOrdGapRiskLabels.LOW), f);
    }

    /** 缺口必须为负才计入：和投产风险一致。 */
    @Test
    void onlyNegativeGapCounts() {
        String f = BnOrdGapRiskFormulaLogic.riskLevel(5, 18, 60, 1, 23, 46);
        int n = f.split(java.util.regex.Pattern.quote("(W60:AT60<0)"), -1).length - 1;
        assertEquals(3, n, "三档都要乘缺口为负的条件: " + f);
        assertTrue(f.startsWith("IFERROR(IF("), f);
    }
}
