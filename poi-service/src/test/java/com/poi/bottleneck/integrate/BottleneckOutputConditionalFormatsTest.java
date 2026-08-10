package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import org.apache.poi.ss.usermodel.ComparisonOperator;
import org.apache.poi.ss.usermodel.ConditionType;
import org.apache.poi.ss.usermodel.ConditionalFormattingRule;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BottleneckOutputConditionalFormatsTest {

    @Test
    void periodNegativeRedFontUsesCellValueLtWithPriority() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("out");
            BottleneckOutputConditionalFormats.applyPeriodNegativeRedFont(
                    sh, BottleneckConstants.COL_WEEK_START,
                    BottleneckConstants.COL_NEGATIVE_RED_FONT_END, 20);
            assertTrue(sh.getSheetConditionalFormatting().getNumConditionalFormattings() >= 1);
            ConditionalFormattingRule rule = sh.getSheetConditionalFormatting()
                    .getConditionalFormattingAt(0).getRule(0);
            assertEquals(ConditionType.CELL_VALUE_IS, rule.getConditionType());
            assertEquals(ComparisonOperator.LT, rule.getComparisonOperation());
            assertEquals("0", rule.getFormula1());
        }
    }

    @Test
    void ordGapBlockUsesPositiveNegativeFill() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("out");
            int ordR = 18;
            BottleneckOutputConditionalFormats.applyOrdGapWeekColorsForBlock(
                    sh, ordR, BottleneckConstants.COL_WEEK_START,
                    BottleneckConstants.COL_TAIL_START - 1);
            assertTrue(sh.getSheetConditionalFormatting().getNumConditionalFormattings() >= 2);
        }
    }

    @Test
    void formulaLtNumExprMatchesVba() {
        String expr = BottleneckOutputConditionalFormats.formulaLtNumExpr("$M14");
        assertTrue(expr.contains("IFERROR($M14,0)"), expr);
    }
}
