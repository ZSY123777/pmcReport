package com.poi.modelprodsales.integrate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 投产计划-DP / 模块公式：中文 LET，无 IFERROR。
 */
class ModelProdSalesExcelFormulaYieldTest {

    @Test
    void safeDivideByYield_isLet() {
        String f = ModelProdSalesExcelFormula.safeDivideByYield("'汇总'!N11", "'汇总'!N13");
        assertFalse(f.contains("ISNUMBER"), f);
        assertFalse(f.contains("*1"), f);
        assertFalse(f.contains("IFERROR"), f);
        assertTrue(f.startsWith("LET("), f);
        assertTrue(f.contains("销/良率"), f);
        assertTrue(f.contains("'汇总'!N11"), f);
    }

    @Test
    void yieldDivisorOrOne_blankCellBecomesOne() {
        String wrapped = ModelProdSalesExcelFormula.yieldDivisorOrOne("'汇总'!N13");
        assertTrue(wrapped.contains("IF("), wrapped);
        assertTrue(wrapped.contains("=\"\""), wrapped);
        assertTrue(wrapped.contains("=\"-\""), wrapped);
        assertFalse(wrapped.contains("IFERROR"), wrapped);
        assertFalse(wrapped.contains("\n"), "叶子函数应单行: " + wrapped);
        assertTrue(wrapped.contains("'汇总'!N13"), wrapped);
        assertEquals("1", ModelProdSalesExcelFormula.yieldDivisorOrOne(null));
        assertEquals("1", ModelProdSalesExcelFormula.yieldDivisorOrOne("1"));
    }

    @Test
    void safeMultiplyByYield_isLet() {
        String f = ModelProdSalesExcelFormula.safeMultiplyByYield("O6", "'汇总'!N13");
        assertFalse(f.contains("ISNUMBER"), f);
        assertFalse(f.contains("IFERROR"), f);
        assertTrue(f.startsWith("LET("), f);
        assertTrue(f.contains("ROUND(数量*良率,0)"), f);
        assertTrue(f.contains("O6=\"-\""), "数量源 \"-\" 当 0: " + f);
        assertTrue(f.contains("IF("), "空良率格当 1: " + f);
    }
}
