package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BottleneckWeekHdrExprTest {

    @Test
    void weekCumDaysMatchesVbaUdfFormula() {
        String f = BottleneckFormulaBuilder.weekCumDays(BottleneckConstants.COL_WEEK_START);
        assertTrue(f.contains("BottleneckPeriodSpanDays($S2)"), f);
        assertFalse(f.contains("@"), f);
        assertTrue(f.contains("OFFSET($S1,0,-1)"), f);
        assertTrue(f.contains("LEN(TRIM($S2))"), f);
    }

    @Test
    void weekCumDaysShiftsColumnRefs() {
        String t = BottleneckFormulaBuilder.weekCumDays(BottleneckConstants.COL_WEEK_START + 1);
        assertTrue(t.contains("$T2"), t);
        assertTrue(t.contains("$T1"), t);
        assertTrue(t.contains("BottleneckPeriodSpanDays($T2)"), t);
        assertFalse(t.contains("@"), t);
    }

    @Test
    void weekCumDaysBuiltInExpandHasNoUdf() {
        String f = BottleneckFormulaBuilder.weekCumDaysBuiltIn(BottleneckConstants.COL_WEEK_START);
        assertFalse(f.contains("BottleneckPeriodSpanDays"), f);
        assertTrue(f.contains("$S2"), f);
    }

    @Test
    void weekCumDaysUniversalRowUsesLetAndCompactPeriodSpan() {
        String f = BottleneckFormulaBuilder.weekCumDaysUniversalRow(BottleneckConstants.COL_WEEK_START);
        assertTrue(f.contains("LET("), f);
        assertTrue(f.contains("h,INDEX(2:2,COLUMN())"), f);
        assertTrue(f.contains("p,IF(COLUMN()=" + BottleneckConstants.COL_WEEK_START + ",0,INDEX(1:1,COLUMN()-1))"), f);
        assertTrue(f.contains("DATEVALUE"), f);
        assertTrue(f.contains("SWITCH("), f);
        assertTrue(f.contains("p+d"), f);
        assertFalse(f.contains("TEXTAFTER"), f);
        assertFalse(f.contains("TEXTBEFORE"), f);
        assertFalse(f.contains("BottleneckPeriodSpanDays"), f);
        assertFalse(f.contains("OFFSET("), f);
        assertFalse(f.contains("INDIRECT("), f);
        assertTrue(f.length() <= BottleneckFormulaBuilder.EXCEL_MAX_FORMULA_LEN,
                "len=" + f.length());
    }

    @Test
    void weekCumDaysForOutputDelegatesToUniversalRow() {
        assertEquals(
                BottleneckFormulaBuilder.weekCumDaysUniversalRow(BottleneckConstants.COL_WEEK_START),
                BottleneckFormulaBuilder.weekCumDaysForOutput(BottleneckConstants.COL_WEEK_START));
    }

    @Test
    void weekCumDaysBuiltInExceedsExcelLimit() {
        String f = BottleneckFormulaBuilder.weekCumDaysBuiltIn(BottleneckConstants.COL_WEEK_START);
        assertTrue(f.length() > BottleneckFormulaBuilder.EXCEL_MAX_FORMULA_LEN,
                "builtIn must not be used for output, len=" + f.length());
    }

    @Test
    void weekCumDaysValueWriteForXlsxOutput() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("FP28 BiDi");
            BottleneckExcelUtils.setWeekHdrCell(sh, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_WEEK_START, "6/22`6/30");
            BottleneckWeekLtDaysValues.writeAtColumn(sh, BottleneckConstants.COL_WEEK_START);
            assertFalse(BottleneckExcelUtils.isFormulaCell(
                    sh.getRow(BottleneckConstants.ROW_LT_DAYS - 1).getCell(BottleneckConstants.COL_WEEK_START - 1)));
            assertTrue(BottleneckExcelUtils.cellDouble(sh,
                    BottleneckConstants.ROW_LT_DAYS - 1, BottleneckConstants.COL_WEEK_START - 1) > 0);
        }
    }

    @Test
    void buildForFormulaWritesLtDaysAsUniversalLetFormula() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plan = wb.createSheet("投产计划");
            Sheet out = wb.createSheet("out");
            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsPlan(plan);
            ctx.setPlanColWeekStart(BottleneckConstants.COL_WEEK_START);
            ctx.setPlanHdrRow(1);
            BottleneckExcelUtils.setCellString(plan, 0, BottleneckConstants.COL_WEEK_START - 1, "6/22`6/30");
            BottleneckOutputWeekHeaderBuilder.buildForFormula(ctx, out, 1);
            Cell lt = out.getRow(BottleneckConstants.ROW_LT_DAYS - 1)
                    .getCell(BottleneckConstants.COL_WEEK_START - 1);
            assertTrue(BottleneckExcelUtils.isFormulaCell(lt));
            String f = BottleneckExcelUtils.cellFormulaText(lt);
            assertTrue(f.contains("LET("), f);
            assertTrue(f.contains("SWITCH("), f);
            assertFalse(f.contains("BottleneckPeriodSpanDays"), f);
        }
    }

    @Test
    void buildForFormulaUsesSameUniversalFormulaAcrossWeekColumns() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plan = wb.createSheet("投产计划");
            Sheet out = wb.createSheet("out");
            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsPlan(plan);
            ctx.setPlanColWeekStart(BottleneckConstants.COL_WEEK_START);
            ctx.setPlanHdrRow(1);
            BottleneckExcelUtils.setCellString(plan, 0, BottleneckConstants.COL_WEEK_START - 1, "6/22`6/30");
            BottleneckExcelUtils.setCellString(plan, 0, BottleneckConstants.COL_WEEK_START, "Jul-26");
            BottleneckOutputWeekHeaderBuilder.buildForFormula(ctx, out, 2);
            String s1 = BottleneckExcelUtils.cellFormulaText(out,
                    BottleneckConstants.ROW_LT_DAYS - 1, BottleneckConstants.COL_WEEK_START - 1);
            String t1 = BottleneckExcelUtils.cellFormulaText(out,
                    BottleneckConstants.ROW_LT_DAYS - 1, BottleneckConstants.COL_WEEK_START);
            assertEquals(s1, t1);
            assertTrue(s1.contains("COLUMN()=" + BottleneckConstants.COL_WEEK_START), s1);
        }
    }
}
