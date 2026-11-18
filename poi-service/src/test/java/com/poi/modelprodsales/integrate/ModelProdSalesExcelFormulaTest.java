package com.poi.modelprodsales.integrate;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesExcelFormulaTest {

    @Test
    void formulasArePlainMath() {
        String sum = ModelProdSalesExcelFormula.sumRowRange("Q", "T", 124);
        assertTrue(sum.contains("Q124:T124"));
        assertEquals("SUM(Q124:T124)", sum);

        String div = ModelProdSalesExcelFormula.divide("Q124", "4");
        assertEquals("Q124/4", div);

        String week = ModelProdSalesExcelFormula.divideMonthToWeek("Q124");
        assertEquals("Q124/4", week);
        assertFalse(week.contains("ISNUMBER"), week);
        assertFalse(week.contains("*1"), "数值源表后不再 *1: " + week);
        assertFalse(week.contains("IFERROR"), week);
    }

    @Test
    void preferPrimaryOrFallbackUsesFallbackWhenEmpty() {
        String f = ModelProdSalesExcelFormula.preferPrimaryOrFallback("'汇总'!A1", "B1/4");
        assertTrue(f.contains("=\"\""), f);
        assertTrue(f.contains("=\"-\""), f);
        assertTrue(f.contains("=0"), f);
        assertTrue(f.contains("B1/4"), f);
        assertTrue(f.contains("'汇总'!A1"), f);
        assertFalse(f.contains("IFERROR"), f);
    }

    @Test
    void sumMonthRangeCoercedIsPlainSum() {
        String f = ModelProdSalesExcelFormula.sumMonthRangeCoerced("O", "BJ", 4);
        assertTrue(f.contains("SUM("), f);
        assertTrue(f.contains("O4:BJ4"), f);
        assertFalse(f.contains("SUMPRODUCT"), f);
        assertFalse(f.contains("IFERROR"), f);
    }

    @Test
    void safeMultiplyByYieldIsLet() {
        String f = ModelProdSalesExcelFormula.safeMultiplyByYield("EK15", "'汇总'!BJ27");
        assertTrue(f.startsWith("LET("), f);
        assertTrue(f.contains("ROUND(数量*良率,0)"), f);
        assertTrue(f.contains("EK15"), f);
        assertFalse(f.contains("IFERROR"), f);
        assertTrue(f.contains("IF("), f);
        assertTrue(f.contains("EK15=\"\""), f);
        assertTrue(f.contains("EK15=\"-\""), f);
        assertTrue(f.contains("'汇总'!BJ27=\"\""), f);
        assertTrue(f.contains("'汇总'!BJ27=\"-\""), f);
    }

    @Test
    void safeDpPlanWeekIsLetWithoutNote() {
        String f = ModelProdSalesExcelFormula.safeDpPlanWeek(
                "'汇总'!CU4",
                "'项目汇总'!AY13",
                "'项目汇总'!AY14",
                "'项目汇总'!AY17");
        assertTrue(f.startsWith("LET("), f);
        assertFalse(f.contains("说明"), f);
        assertTrue(f.contains("销,"), f);
        assertTrue(f.contains("'汇总'!CU4"), f);
        assertTrue(f.contains("'项目汇总'!AY13"), f);
        assertTrue(f.contains("'项目汇总'!AY17"), f);
        assertFalse(f.contains("IFERROR"), f);
        assertFalse(f.contains("*1"), "不应再 *1 强制转数值: " + f);
        assertTrue(f.contains("'项目汇总'!AY17=\"\""), f);
        assertTrue(f.contains("'项目汇总'!AY17=\"-\""), f);
    }

    @Test
    void multiRefSumIsMultiline() {
        String s = ModelProdSalesExcelFormula.sumRefs("'销售预测'!R12", "'销售预测'!R15");
        assertTrue(s.contains("\n"));
        assertTrue(s.contains("+ "));
        assertFalse(s.contains("SUMIFS"));
    }

    @Test
    void safeMultiplyCoercingDash_blankEqualsZeroPercent() {
        String left = ModelProdSalesExcelFormula.safeMultiplyByYield("'项目'!BD16", "1");
        String f = ModelProdSalesExcelFormula.safeMultiplyCoercingDash(left, "'项目'!BD25");
        assertTrue(f.startsWith("LET("), f);
        assertTrue(f.contains("半成品,"), f);
        assertTrue(f.contains("厂别比例,"), f);
        assertTrue(f.contains("'项目'!BD25"), f);
        assertFalse(f.contains("(LET(") || f.matches("(?s).*\\)\\s*\\*\\s*\\(.*"),
                "禁止 (LET)*比例: " + f);
        assertTrue(f.contains("=\"\""), f);
        assertTrue(f.contains("=\"-\""), f);
    }

    @Test
    void stripExcelAt_removesImplicitIntersection() {
        String dirty = "(@\n  LET(\n    数量, A1,\n    ROUND(@数量*1,0)\n  )\n)*B1";
        String clean = ModelProdSalesExcelFormula.stripExcelAt(dirty);
        assertFalse(clean.contains("@"), clean);
        assertTrue(clean.contains("LET("), clean);
    }

    @Test
    void factorOrOne_blankBecomesOne() {
        assertEquals("1", ModelProdSalesExcelFormula.factorOrOne(null));
        assertEquals("1", ModelProdSalesExcelFormula.factorOrOne(""));
        assertEquals("0", ModelProdSalesExcelFormula.factorOrOne("0"));
        String f = ModelProdSalesExcelFormula.factorOrOne("'项目'!BD25");
        assertTrue(f.contains("=\"\""), f);
        assertTrue(f.contains("=\"-\""), f);
        assertTrue(f.contains("1"), f);
        assertFalse(f.contains("IFERROR"), f);
        assertFalse(f.contains("\n"), "叶子函数应单行: " + f);
    }

    @Test
    void sumRefsCoerced_isPlainSum() {
        String s = ModelProdSalesExcelFormula.sumRefsCoerced("'1000'!B10", "'2000'!B10");
        assertTrue(s.contains("'1000'!B10"), s);
        assertTrue(s.contains("'2000'!B10"), s);
        assertTrue(s.contains("SUM("), s);
        assertFalse(s.contains("IFERROR"), s);
    }

    @Test
    void shiftedWeekMultiplyKeepsFormulaWhenYieldMissing() {
        List<Integer> years = Arrays.asList(2026);
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
        ModelProdSalesWeekAxis axis = ModelProdSalesWeekAxis.of(cols);
        int wc = cols.weekCol(0, 2, 0);
        String f = ModelProdSalesExcelFormula.shiftedWeekMultiply(axis, wc, 8, -4, null);
        assertTrue(f.contains("ROUND"), f);
        assertFalse(f.trim().equals("\"-\""), f);
        assertFalse(f.contains("IFERROR"), f);
    }

    @Test
    void factorOrZeroGuardsBlankWithoutIferror() {
        String f = ModelProdSalesExcelFormula.factorOrZero("'项目汇总'!AY17");
        assertFalse(f.contains("IFERROR"), f);
        assertTrue(f.contains("=\"\""), f);
        assertTrue(f.contains("=\"-\""), f);
        assertFalse(f.contains("\n"), "叶子函数应单行: " + f);
        assertTrue(f.trim().endsWith(")"), f);
        assertTrue("0".equals(ModelProdSalesExcelFormula.factorOrZero(null)));
        assertTrue("0".equals(ModelProdSalesExcelFormula.factorOrZero("0")));
    }

    @Test
    void ifEmptyOrZeroIsPlainRef() {
        String f = ModelProdSalesExcelFormula.ifEmptyOrZero("'销售预测'!R12");
        assertTrue(f.contains("'销售预测'!R12"), f);
        assertFalse(f.contains("IF("), f);
    }
}
