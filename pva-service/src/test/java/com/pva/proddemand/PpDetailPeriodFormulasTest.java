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
    void opticalPlanOutputUsesCompactYieldPattern() {
        PpSheetLayout layout = layout();
        Map<String, Object> meta = Map.of(
                "ProcessStage", "光学",
                "Item", "Plan Output");
        String f = PpDetailPeriodFormulas.defaultFormula(layout, 6, 19, meta);
        assertTrue(f.contains("IF(ISBLANK(OFFSET(S5,0,$K$6))"));
        assertTrue(f.contains("OFFSET(S5,-1,$K$6)"));
        assertTrue(f.contains("MATCH($B$6,'良率'!$A:$A,0)"));
        assertTrue(f.contains("MATCH(S$3,'良率'!$P$3:$BK$3,0)"));
        assertTrue(f.contains("IFERROR("));
        assertTrue(!f.contains("TODAY()"));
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
    void blankInputOrMissingYieldShowsDash() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet detail = wb.createSheet("投产明细（填写）");
            Sheet yield = wb.createSheet("良率");
            LocalDate week = LocalDate.of(2027, 6, 1);
            java.util.Date excelDate = java.sql.Date.valueOf(week);
            Row head = detail.createRow(2);
            head.createCell(18).setCellValue(excelDate);
            Row above = detail.createRow(4);
            Row output = detail.createRow(5);
            output.createCell(1).setCellValue("KEY");
            output.createCell(10).setCellValue(0);
            yield.createRow(2).createCell(15).setCellValue(excelDate);

            String formula = PpDetailPeriodFormulas.defaultFormula(layout(), 6, 19, Map.of(
                    "ProcessStage", "光学",
                    "Item", "Plan Output"));
            output.createCell(18).setCellFormula(formula);
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            assertEquals("-", ev.evaluate(output.getCell(18)).getStringValue());

            above.createCell(18).setCellValue(10);
            yield.createRow(0).createCell(0).setCellValue("KEY");
            yield.getRow(0).createCell(15).setCellValue(0.8);
            ev.clearAllCachedResultValues();
            assertEquals(8d, ev.evaluate(output.getCell(18)).getNumberValue(), 0.001);
        }
    }

    @Test
    void planInputAboveMultipliesByYield() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet detail = wb.createSheet("投产明细（填写）");
            Sheet yield = wb.createSheet("良率");
            java.util.Date excelDate = java.sql.Date.valueOf(LocalDate.of(2027, 6, 1));
            detail.createRow(2).createCell(18).setCellValue(excelDate);
            Row above = detail.createRow(4);
            above.createCell(18).setCellValue(1200);
            Row output = detail.createRow(5);
            output.createCell(1).setCellValue("KEY-1200");
            output.createCell(10).setCellValue(0);
            yield.createRow(0).createCell(0).setCellValue("KEY-1200");
            yield.getRow(0).createCell(15).setCellValue(0.85);
            yield.createRow(2).createCell(15).setCellValue(excelDate);
            output.createCell(18).setCellFormula(PpDetailPeriodFormulas.defaultFormula(layout(), 6, 19, Map.of(
                    "ProcessStage", "Module",
                    "Item", "Plan Output")));
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            assertEquals(1020d, ev.evaluate(output.getCell(18)).getNumberValue(), 0.01);
        }
    }

    @Test
    void applyFromSheet_writesPlanOutputFormula() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet detail = wb.createSheet("投产明细（填写）");
            wb.createSheet("良率");
            Row head = detail.createRow(2);
            head.createCell(4).setCellValue("PC");
            head.createCell(12).setCellValue("Item");
            head.createCell(10).setCellValue("制程周期");
            head.createCell(18).setCellValue(java.sql.Date.valueOf(LocalDate.of(2027, 6, 1)));
            Row pi = detail.createRow(3);
            pi.createCell(2).setCellValue("P1");
            pi.createCell(12).setCellValue("Plan Input");
            pi.createCell(18).setCellValue(10);
            Row po = detail.createRow(5);
            po.createCell(10).setCellValue(0);
            po.createCell(12).setCellValue("Plan Output");
            PpDetailExportFormulas.applyFromSheet(detail, layout(), 3, 4, 6);
            assertEquals(CellType.FORMULA, po.getCell(18).getCellType());
            assertTrue(!po.getCell(18).getCellFormula().contains("TODAY()"));
            assertTrue(po.getCell(18).getCellFormula().contains("IF(ISBLANK(OFFSET("));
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
