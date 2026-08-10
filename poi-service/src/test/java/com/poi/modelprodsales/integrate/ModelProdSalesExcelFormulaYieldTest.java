package com.poi.modelprodsales.integrate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 投产计划-DP / 模块公式：源表数值化后公式保持短而可读。
 */
class ModelProdSalesExcelFormulaYieldTest {

    @Test
    void safeDivideByYield_isPlainDivide() {
        String f = ModelProdSalesExcelFormula.safeDivideByYield("'产销汇总'!$N$11", "'产销汇总'!$N$13");
        assertFalse(f.contains("ISNUMBER"), f);
        assertFalse(f.contains("*1"), f);
        assertTrue(f.contains("/ "), f);
        assertTrue(f.contains("\n"), f);
    }

    @Test
    void yieldDivisorOrOne_blankCellBecomesOne() {
        String wrapped = ModelProdSalesExcelFormula.yieldDivisorOrOne("'产销汇总'!$N$13");
        assertTrue(wrapped.contains("IF("), wrapped);
        assertTrue(wrapped.contains("=\"\""), wrapped);
        assertTrue(wrapped.contains(",1,"), wrapped);
        assertTrue(wrapped.contains("'产销汇总'!$N$13"), wrapped);
        assertEquals("1", ModelProdSalesExcelFormula.yieldDivisorOrOne(null));
        assertEquals("1", ModelProdSalesExcelFormula.yieldDivisorOrOne("1"));
    }

    @Test
    void safeMultiplyByYield_isPlainRound() {
        String f = ModelProdSalesExcelFormula.safeMultiplyByYield("O6", "'产销汇总'!$N$13");
        assertFalse(f.contains("ISNUMBER"), f);
        assertTrue(f.contains("ROUND("), f);
        assertTrue(f.contains("O6"), f);
        assertTrue(f.contains("IF("), "空良率格当 1: " + f);
    }
}
