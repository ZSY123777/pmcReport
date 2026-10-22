package com.pva.proddemand;

import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpDetailPeriodFormulasTest {

    @Test
    void modulePlanInputIsNotTheYieldFormula() {
        PpSheetLayout layout = layout();
        Map<String, Object> meta = Map.of(
                "ProcessStage", "Module",
                "Item", "Plan Input");
        assertNull(PpDetailPeriodFormulas.defaultFormula(layout, 7, 23, meta));
    }

    @Test
    void opticalPlanOutputUsesYieldPattern() {
        PpSheetLayout layout = layout();
        Map<String, Object> meta = Map.of(
                "ProcessStage", "光学",
                "Item", "Plan Output");
        String f = PpDetailPeriodFormulas.defaultFormula(layout, 6, 19, meta);
        assertTrue(f.contains("OFFSET(S$3,0,$K$6)<=TODAY()"));
        assertTrue(f.contains("OFFSET(S6,-1,$K$6)"));
        assertTrue(f.contains("OFFSET(S6,-2,$K$6)"));
        assertTrue(f.contains("IFERROR("));
        assertTrue(f.contains("'良率'!$P:$BK"));
        assertTrue(f.contains("MATCH($A$6"));
        assertTrue(f.endsWith(",\"-\")))"));
    }

    @Test
    void planInputHasNoDefaultFormula() {
        PpSheetLayout layout = layout();
        Map<String, Object> meta = Map.of(
                "ProcessStage", "光学",
                "Item", "Plan Input");
        assertNull(PpDetailPeriodFormulas.defaultFormula(layout, 4, 19, meta));
    }

    @Test
    void blankInputOrMissingYieldShowsDashAndMatchedYieldMultiplies() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet detail = wb.createSheet("投产明细（填写）");
            Sheet yield = wb.createSheet("良率");
            LocalDate week = LocalDate.of(2027, 6, 1);
            java.util.Date excelDate = java.sql.Date.valueOf(week);
            Row head = detail.createRow(2);
            head.createCell(18).setCellValue(excelDate);
            Row planInput = detail.createRow(3);
            detail.createRow(4);
            Row output = detail.createRow(5);
            output.createCell(0).setCellValue("KEY");
            output.createCell(10).setCellValue(0);
            yield.createRow(1).createCell(0).setCellValue("KEY");
            yield.getRow(1).createCell(15).setCellValue(0.8);
            Row yieldHead = yield.createRow(2);
            yieldHead.createCell(15).setCellValue(excelDate);

            String formula = PpDetailPeriodFormulas.defaultFormula(layout(), 6, 19, Map.of(
                    "ProcessStage", "光学",
                    "Item", "Plan Output"));
            output.createCell(18).setCellFormula(formula);
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();

            assertEquals("-", ev.evaluate(output.getCell(18)).getStringValue());

            planInput.createCell(18).setCellValue(10);
            ev.clearAllCachedResultValues();
            assertEquals(8d, ev.evaluate(output.getCell(18)).getNumberValue(), 0.001);

            output.getCell(0).setCellValue("MISSING");
            ev.clearAllCachedResultValues();
            assertEquals("-", ev.evaluate(output.getCell(18)).getStringValue());
            assertEquals(CellType.STRING, ev.evaluate(output.getCell(18)).getCellType());
        }
    }

    private static PpSheetLayout layout() {
        java.util.Map<String, Integer> cols = new java.util.LinkedHashMap<>();
        cols.put("PC", 2);
        cols.put("Item", 12);
        cols.put("制程周期", 10);
        return PpSheetLayout.forNameMap(cols, true);
    }
}
