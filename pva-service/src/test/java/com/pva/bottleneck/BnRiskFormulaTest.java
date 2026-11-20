package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 风险列公式：读「类型标记行 + 天数行」，不解析表头文字。
 *
 * <p>之前用 {@code IFERROR(FIND("`",表头区域),0)} 把区域压成了标量，
 * 导致整列风险恒为空 —— 这里锁死新写法不再出现该问题。</p>
 */
class BnRiskFormulaTest {

    private static boolean balanced(String f) {
        int a = 0;
        for (char c : f.toCharArray()) {
            if (c == '(') {
                a++;
            } else if (c == ')') {
                a--;
                if (a < 0) {
                    return false;
                }
            }
        }
        return a == 0;
    }

    /**
     * 三档判定：用表头行区分周/月（周列含反引号、月列是日期数值），不依赖辅助行。
     * 关键是不能用 {@code IFERROR(FIND(区域),0)} —— 那会把数组压成标量导致整列空白。
     */
    @Test
    void riskFormulaSplitsWeekAndMonthByHeader() {
        String f = BnModelRiskFormula.prodRiskFormula(5, 12, 40);
        String wL = BnExcelRef.colLetter(BnOutLayout.COL_WEEK_START);
        String wR = BnExcelRef.colLetter(40);
        // 周列判定：ISNUMBER(FIND("`", 表头区域))，必须是数组
        assertTrue(f.contains("ISNUMBER(FIND(CHAR(96),$" + wL + "$" + BnOutLayout.ROW_HDR
                + ":$" + wR + "$" + BnOutLayout.ROW_HDR + "))"), "周列应按表头反引号判定: " + f);
        assertTrue(f.contains("ISNUMBER($" + wL + "$" + BnOutLayout.ROW_HDR + ":$" + wR + "$"
                + BnOutLayout.ROW_HDR + ")"), "月列应按数值表头判定: " + f);
        assertTrue(f.contains("紧急停线风险") && f.contains("高风险预警") && f.contains("潜在风险监控"), f);
        assertTrue(balanced(f), f);
        assertTrue(f.length() < 8192, "公式不能超长: " + f.length());
    }

    /** 不能把 FIND 的结果套 IFERROR（会把区域压成标量 → SUMPRODUCT 恒 0 → 整列空白）。 */
    @Test
    void mustNotCollapseHeaderArray() {
        String f = BnModelRiskFormula.prodRiskFormula(5, 12, 40);
        assertFalse(f.contains("IFERROR(FIND("), "FIND 不能被 IFERROR 包住（会压成标量）: " + f);
        assertFalse(f.contains("DATEVALUE"), "不应依赖 DATEVALUE 解析表头: " + f);
    }

    @Test
    void riskFormulaUsesDaysRowAsLtGate() {
        String f = BnModelRiskFormula.prodRiskFormula(5, 12, 40);
        String daysRow = BnExcelRef.colLetter(BnOutLayout.COL_WEEK_START) + BnOutLayout.ROW_LT_DAYS
                + ":" + BnExcelRef.colLetter(40) + BnOutLayout.ROW_LT_DAYS;
        assertTrue(f.contains(daysRow), "应用第1行天数做L/T闸门: " + f);
        assertTrue(f.contains("<="), f);
    }

    /** 缺口列范围必须相对（首周~末周），删列后 Excel 自动收缩。 */
    @Test
    void gapRangeIsRelative() {
        String f = BnModelRiskFormula.prodRiskFormula(5, 12, 40);
        String first = BnExcelRef.colLetter(BnOutLayout.COL_WEEK_START);
        String last = BnExcelRef.colLetter(40);
        assertTrue(f.contains(first + "12:" + last + "12"), f);
        assertFalse(f.contains("$" + first + "$12:$" + last + "$12"), f);
    }

    @Test
    void ordRiskFormulaExists() {
        String f = BnModelRiskFormula.ordRiskFormula(5, 14, 40);
        assertTrue(f.contains("IFERROR"), f);
        assertTrue(balanced(f), f);
        assertTrue(f.length() < 8192, f);
    }
}
