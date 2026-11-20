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
    void opticalPlanOutputUsesSumifsWithoutOffsetWrap() {
        PpSheetLayout layout = layoutWithProjectKeys();
        PpSheetLayout yield = layoutWithProjectKeys();
        Map<String, Object> meta = Map.of(
                "ProcessStage", "光学",
                "Item", "Plan Output");
        String f = PpDetailPeriodFormulas.defaultFormula(layout, yield, 6, 19, meta);
        assertTrue(f.contains("OFFSET(S5,0,IF(COUNT($K$6),$K$6,0))"), f);
        assertTrue(f.contains("OFFSET(S5,-1,IF(COUNT($K$6),$K$6,0))"), f);
        assertTrue(f.contains("SUMIFS('良率'!S$4:S$4000"), f);
        assertTrue(!f.contains("OFFSET('良率'!"), f);
        assertTrue(f.contains("IFERROR(IF(COUNT("), f);
        assertTrue(!f.contains("TODAY()"), f);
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
    void blankInputShowsEmptyNotValueError() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet detail = wb.createSheet("投产明细（填写）");
            Sheet yield = wb.createSheet("良率");
            LocalDate week = LocalDate.of(2027, 6, 1);
            java.util.Date excelDate = java.sql.Date.valueOf(week);
            Row head = detail.createRow(2);
            head.createCell(5).setCellValue("项目名称");
            head.createCell(6).setCellValue("项目代码");
            head.createCell(9).setCellValue("制程");
            head.createCell(10).setCellValue("制程周期");
            head.createCell(18).setCellValue(excelDate);
            Row above = detail.createRow(4);
            Row output = detail.createRow(5);
            output.createCell(5).setCellValue("P1");
            output.createCell(6).setCellValue("C1");
            output.createCell(9).setCellValue("光学");
            output.createCell(10).setCellValue(0);
            Row yHead = yield.createRow(2);
            yHead.createCell(5).setCellValue("项目名称");
            yHead.createCell(6).setCellValue("项目代码");
            yHead.createCell(9).setCellValue("制程");
            yHead.createCell(18).setCellValue(excelDate);

            PpSheetLayout layout = layoutWithProjectKeys();
            String formula = PpDetailPeriodFormulas.defaultFormula(layout, layout, 6, 19, Map.of(
                    "ProcessStage", "光学",
                    "Item", "Plan Output"));
            output.createCell(18).setCellFormula(formula.startsWith("=") ? formula.substring(1) : formula);
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            assertEquals("", ev.evaluate(output.getCell(18)).getStringValue());

            above.createCell(18).setCellValue(10);
            Row yRow = yield.createRow(3);
            yRow.createCell(5).setCellValue("P1");
            yRow.createCell(6).setCellValue("C1");
            yRow.createCell(9).setCellValue("光学");
            yRow.createCell(18).setCellValue(0.8);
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
            Row dHead = detail.createRow(2);
            dHead.createCell(5).setCellValue("项目名称");
            dHead.createCell(6).setCellValue("项目代码");
            dHead.createCell(9).setCellValue("制程");
            dHead.createCell(10).setCellValue("制程周期");
            dHead.createCell(18).setCellValue(excelDate);
            Row above = detail.createRow(4);
            above.createCell(18).setCellValue(1200);
            Row output = detail.createRow(5);
            output.createCell(5).setCellValue("KEY-1200");
            output.createCell(6).setCellValue("C-1200");
            output.createCell(9).setCellValue("Module");
            output.createCell(10).setCellValue(0);
            Row yHead = yield.createRow(2);
            yHead.createCell(5).setCellValue("项目名称");
            yHead.createCell(6).setCellValue("项目代码");
            yHead.createCell(9).setCellValue("制程");
            yHead.createCell(18).setCellValue(excelDate);
            Row yRow = yield.createRow(3);
            yRow.createCell(5).setCellValue("KEY-1200");
            yRow.createCell(6).setCellValue("C-1200");
            yRow.createCell(9).setCellValue("Module");
            yRow.createCell(18).setCellValue(0.85);
            PpSheetLayout layout = layoutWithProjectKeys();
            String formula = PpDetailPeriodFormulas.defaultFormula(layout, layout, 6, 19, Map.of(
                    "ProcessStage", "Module",
                    "Item", "Plan Output"));
            output.createCell(18).setCellFormula(formula.startsWith("=") ? formula.substring(1) : formula);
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
            String formula = po.getCell(18).getCellFormula();
            assertTrue(formula.contains("COUNT(") && formula.contains("OFFSET("), formula);
            assertTrue(formula.contains("SUMIFS("), formula);
        }
    }

    private static PpSheetLayout layout() {
        java.util.Map<String, Integer> cols = new java.util.LinkedHashMap<>();
        cols.put("PC", 2);
        cols.put("Item", 12);
        cols.put("制程周期", 10);
        return PpSheetLayout.forNameMap(cols, true);
    }

    private static PpSheetLayout layoutWithProjectKeys() {
        java.util.Map<String, Integer> cols = new java.util.LinkedHashMap<>();
        cols.put("PC", 2);
        cols.put("项目名称", 5);
        cols.put("项目代码", 6);
        cols.put("制程", 9);
        cols.put("制程周期", 10);
        cols.put("Item", 12);
        return PpSheetLayout.forNameMap(cols, true);
    }
}
