package com.poi.modelprodsales.integrate;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesExcelFormulaTest {

    @Test
    void formulasContainLineBreaks() {
        String sum = ModelProdSalesExcelFormula.sumRowRange("Q", "T", 124);
        assertTrue(sum.contains("\n"));
        assertTrue(sum.contains("Q124:T124"));

        String div = ModelProdSalesExcelFormula.divide("Q124", "4");
        assertTrue(div.contains("\n"));
        assertTrue(div.contains("/ 4"));

        String week = ModelProdSalesExcelFormula.divideMonthToWeek("Q124");
        assertTrue(week.contains("\n"), week);
        assertTrue(week.contains("/ 4"), week);
        assertFalse(week.contains("ISNUMBER"), week);
        assertFalse(week.contains("*1"), "数值源表后不再 *1: " + week);
    }

    @Test
    void preferPrimaryOrFallbackUsesFallbackWhenEmpty() {
        String f = ModelProdSalesExcelFormula.preferPrimaryOrFallback("'汇总'!A1", "B1/4");
        assertTrue(f.contains("=\"\""), f);
        assertTrue(f.contains("=\"-\""), f);
        assertTrue(f.contains("=0"), f);
        assertTrue(f.contains("B1/4"), f);
        assertTrue(f.contains("'汇总'!A1"), f);
        assertTrue(f.contains("\n"), f);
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
    void safeMultiplyByYieldIsMultilineReadable() {
        String f = ModelProdSalesExcelFormula.safeMultiplyByYield("EK15", "'汇总'!BJ27");
        assertTrue(f.contains("\n"), f);
        assertTrue(f.contains("ROUND("), f);
        assertTrue(f.contains("EK15"), f);
        assertTrue(f.contains("IFERROR"), f);
        assertTrue(f.contains("IF("), f);
        assertTrue(f.contains("'汇总'!BJ27=\"\""), f);
        assertTrue(f.contains("'汇总'!BJ27"), f);
    }

    @Test
    void safeDpPlanWeekIsShortAndMultiline() {
        String f = ModelProdSalesExcelFormula.safeDpPlanWeek(
                "'汇总'!CU4",
                "'项目汇总'!AY13",
                "'项目汇总'!AY14",
                "'项目汇总'!AY17");
        assertTrue(f.contains("\n"), f);
        assertTrue(f.contains("ROUND("), f);
        assertTrue(f.contains("'汇总'!CU4"), f);
        assertTrue(f.contains("'项目汇总'!AY13"), f);
        assertTrue(f.contains("'项目汇总'!AY17"), f);
        assertTrue(f.contains("IFERROR"), "仅保留一层 IFERROR: " + f);
        assertFalse(f.contains("*1"), "不应再 *1 强制转数值: " + f);
        // 厂别比例经 factorOrZero：空 / "-" → 0（跨厂显式 0% 仍为 0）
        assertTrue(f.contains("'项目汇总'!AY17=\"\""), f);
        assertTrue(f.contains("'项目汇总'!AY17=\"-\""), f);
        assertTrue(f.contains("'项目汇总'!AY17"), f);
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
        String f = ModelProdSalesExcelFormula.safeMultiplyCoercingDash(
                "IFERROR(ROUND(('项目'!BD16)*1,0),\"-\")", "'项目'!BD25");
        assertTrue(f.contains("IFERROR("), f);
        assertTrue(f.contains("*1"), f);
        assertTrue(f.contains("'项目'!BD25"), f);
        assertTrue(f.contains("\n"), f);
        assertFalse(f.endsWith("\"-\")"), f);
        // 默认空/"-" → 0（空 ≡ 0%）
        assertTrue(f.contains("=\"\""), f);
        assertTrue(f.contains("=\"-\""), f);
        assertTrue(f.contains("0"), f);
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
        assertTrue(f.contains("\n"), f);
    }

    @Test
    void sumRefsCoerced_guardsDashTextFromPlantSheets() {
        String s = ModelProdSalesExcelFormula.sumRefsCoerced("'1000'!B10", "'2000'!B10");
        assertTrue(s.contains("'1000'!B10"), s);
        assertTrue(s.contains("'2000'!B10"), s);
        assertTrue(s.contains("IFERROR("), s);
        assertTrue(s.contains("\n"), s);
        assertTrue(s.contains("SUM("), s);
        assertTrue(s.contains("\"-\""), s);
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
    }

    @Test
    void factorOrZeroGuardsBlankAndRefErrors() {
        String f = ModelProdSalesExcelFormula.factorOrZero("'项目汇总'!AY17");
        assertTrue(f.contains("IFERROR"), f);
        assertTrue(f.contains("=\"\""), f);
        assertTrue(f.contains("=\"-\""), f);
        assertTrue(f.contains("\n"), f);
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
