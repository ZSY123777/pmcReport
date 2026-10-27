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
    void opticalPlanOutputLinksRiOrPiTimesYield() {
        PpSheetLayout layout = layout();
        Map<String, Object> meta = Map.of(
                "ProcessStage", "光学",
                "Item", "Plan Output");
        String f = PpDetailPeriodFormulas.defaultFormula(layout, 6, 19, meta);
        assertTrue(f.contains("OFFSET(S5,0,$K6)"));
        assertTrue(f.contains("OFFSET(S5,-1,$K6)"));
        assertTrue(f.contains("MATCH($B6,良率!$A:$A,0)"));
        assertTrue(f.contains("MATCH(S$3,良率!$P$3:$BK$3,0)"));
        assertTrue(f.contains("OFFSET(INDEX(良率!$P:$BK"));
    }

    @Test
    void planOutputSiblingIgnores1000Vs1000XjyFactory() {
        java.util.List<PpModuleInputFormulas.RowRef> placed = new java.util.ArrayList<>();
        java.util.Map<String, Object> base = new java.util.LinkedHashMap<>();
        base.put("ProjectName", "Proj");
        base.put("ProjectCode", "001");
        base.put("LineType", "G-1");
        base.put("ProcessStage", "光学");
        java.util.Map<String, Object> pi = new java.util.LinkedHashMap<>(base);
        pi.put("BatchQty", "1000");
        pi.put("Item", "Plan Input");
        java.util.Map<String, Object> po = new java.util.LinkedHashMap<>(base);
        po.put("BatchQty", "1000-XJY");
        po.put("Item", "Plan Output");
        placed.add(new PpModuleInputFormulas.RowRef(4, pi, java.util.Set.of(), 11));
        placed.add(new PpModuleInputFormulas.RowRef(15, po, java.util.Set.of(), 11));
        PpModuleInputFormulas.RowRef poRef = placed.get(1);
        assertEquals(4, PpPlanOutputValues.sibling(placed, poRef, "PI").excelRow1);
        String f = PpDetailPeriodFormulas.defaultFormula(layout(), 15, 19, po, java.util.List.of(19), null, placed);
        assertTrue(f.contains("S4"));
    }

    @Test
    void planOutputResolvesPiRiByTrioWhenNotAdjacent() {
        PpSheetLayout layout = layout();
        java.util.List<PpModuleInputFormulas.RowRef> placed = new java.util.ArrayList<>();
        java.util.Map<String, Object> base = new java.util.LinkedHashMap<>();
        base.put("ProjectName", "Proj");
        base.put("ProjectCode", "001");
        base.put("LineType", "G-1");
        base.put("ProcessStage", "光学");
        base.put("BatchQty", "1000厂");
        java.util.Map<String, Object> pi = new java.util.LinkedHashMap<>(base);
        pi.put("Item", "Plan Input");
        java.util.Map<String, Object> ri = new java.util.LinkedHashMap<>(base);
        ri.put("Item", "Real Input");
        java.util.Map<String, Object> po = new java.util.LinkedHashMap<>(base);
        po.put("Item", "Plan Output");
        placed.add(new PpModuleInputFormulas.RowRef(4, pi, java.util.Set.of(), 11));
        placed.add(new PpModuleInputFormulas.RowRef(8, ri, java.util.Set.of(), 11));
        placed.add(new PpModuleInputFormulas.RowRef(15, po, java.util.Set.of(), 11));
        String f = PpDetailPeriodFormulas.defaultFormula(layout, 15, 19, po, java.util.List.of(19), null, placed);
        assertTrue(f.contains("S4"));
        assertTrue(f.contains("S8"));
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
            Row pi = detail.createRow(3);
            detail.createRow(4);
            Row output = detail.createRow(5);
            output.createCell(1).setCellValue("KEY");
            output.createCell(10).setCellValue(0);
            yield.createRow(2).createCell(15).setCellValue(excelDate);

            String formula = PpDetailPeriodFormulas.defaultFormula(layout(), 6, 19, Map.of(
                    "ProcessStage", "光学",
                    "Item", "Plan Output"));
            output.createCell(18).setCellFormula(formula);
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            assertEquals(org.apache.poi.ss.usermodel.CellType.ERROR, ev.evaluate(output.getCell(18)).getCellType());

            pi.createCell(18).setCellValue(10);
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
            Row pi = detail.createRow(3);
            pi.createCell(18).setCellValue(1200);
            detail.createRow(4);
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
            assertTrue(po.getCell(18).getCellFormula().contains("OFFSET("));
            assertTrue(po.getCell(18).getCellFormula().contains("MATCH($B6,良率!$A:$A,0)"));
        }
    }

    @Test
    void applyFromSheet_keepsDbPlanOutputNumber() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet detail = wb.createSheet("投产明细（填写）");
            wb.createSheet("良率");
            Row head = detail.createRow(2);
            head.createCell(4).setCellValue("PC");
            head.createCell(12).setCellValue("Item");
            head.createCell(10).setCellValue("制程周期");
            head.createCell(18).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 10, 1)));
            Row po = detail.createRow(5);
            po.createCell(2).setCellValue("P1");
            po.createCell(10).setCellValue(-4);
            po.createCell(12).setCellValue("Plan Output");
            po.createCell(18).setCellValue(85);
            PpDetailExportFormulas.applyFromSheet(detail, layout(), 3, 4, 6);
            assertEquals(CellType.NUMERIC, po.getCell(18).getCellType());
            assertEquals(85d, po.getCell(18).getNumericCellValue(), 0.001);
        }
    }

    @Test
    void pastWeekTakesInputFromFourWeeksEarlier() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet detail = wb.createSheet("投产明细（填写）");
            Sheet yield = wb.createSheet("良率");
            Row head = detail.createRow(2);
            head.createCell(18).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 9, 22)));
            head.createCell(19).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 10, 1)));
            head.createCell(20).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 10, 8)));
            head.createCell(21).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 10, 15)));
            head.createCell(22).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 10, 22)));
            detail.createRow(3).createCell(18).setCellValue(325);
            Row ri = detail.createRow(4);
            ri.createCell(18).setCellValue(136);
            Row output = detail.createRow(5);
            output.createCell(1).setCellValue("KEY");
            output.createCell(10).setCellValue(-4);
            Row yHead = yield.createRow(2);
            yHead.createCell(15).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 9, 22)));
            yHead.createCell(16).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 10, 1)));
            yHead.createCell(17).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 10, 8)));
            yHead.createCell(18).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 10, 15)));
            yHead.createCell(19).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 10, 22)));
            yield.createRow(0).createCell(0).setCellValue("KEY");
            yield.getRow(0).createCell(15).setCellValue(0.8);
            output.createCell(22).setCellFormula(PpDetailPeriodFormulas.defaultFormula(layout(), 6, 23, Map.of(
                    "ProcessStage", "光学",
                    "Item", "Plan Output",
                    "ProcessSub", "-4"), java.util.List.of(19, 20, 21, 22, 23)));
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            assertEquals(108.8d, ev.evaluate(output.getCell(22)).getNumberValue(), 0.001);
        }
    }

    @Test
    void futureWeekOffsetsPlanInputTimesYield() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet detail = wb.createSheet("投产明细（填写）");
            Sheet yield = wb.createSheet("良率");
            Row head = detail.createRow(2);
            head.createCell(18).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 9, 22)));
            head.createCell(19).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 10, 1)));
            head.createCell(20).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 10, 8)));
            head.createCell(21).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 10, 15)));
            head.createCell(22).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 11, 19)));
            Row pi = detail.createRow(3);
            pi.createCell(18).setCellValue(325);
            Row ri = detail.createRow(4);
            ri.createCell(18).setCellValue(136);
            Row output = detail.createRow(5);
            output.createCell(1).setCellValue("KEY");
            output.createCell(10).setCellValue(-4);
            Row yHead = yield.createRow(2);
            yHead.createCell(15).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 9, 22)));
            yHead.createCell(16).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 10, 1)));
            yHead.createCell(17).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 10, 8)));
            yHead.createCell(18).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 10, 15)));
            yHead.createCell(19).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 11, 19)));
            yield.createRow(0).createCell(0).setCellValue("KEY");
            yield.getRow(0).createCell(15).setCellValue(0.8);
            ri.getCell(18).setBlank();
            output.createCell(22).setCellFormula(PpDetailPeriodFormulas.defaultFormula(layout(), 6, 23, Map.of(
                    "ProcessStage", "光学",
                    "Item", "Plan Output",
                    "ProcessSub", "-4"), java.util.List.of(19, 20, 21, 22, 23)));
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            assertEquals(260d, ev.evaluate(output.getCell(22)).getNumberValue(), 0.001);
        }
    }

    @Test
    void textWeekHeaderStillUsesRealInputWhenPast() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet detail = wb.createSheet("投产明细（填写）");
            Sheet yield = wb.createSheet("良率");
            detail.createRow(2).createCell(18).setCellValue(" 2026/10/22");
            Row pi = detail.createRow(3);
            pi.createCell(18).setCellValue(325);
            Row ri = detail.createRow(4);
            ri.createCell(18).setCellValue(136);
            Row output = detail.createRow(5);
            output.createCell(1).setCellValue("KEY");
            output.createCell(10).setCellValue(0);
            yield.createRow(0).createCell(0).setCellValue("KEY");
            yield.getRow(0).createCell(15).setCellValue(0.8);
            yield.createRow(2).createCell(15).setCellValue(" 2026/10/22");
            output.createCell(18).setCellFormula(PpDetailPeriodFormulas.defaultFormula(layout(), 6, 19, Map.of(
                    "ProcessStage", "光学",
                    "Item", "Plan Output")));
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            assertEquals(108.8d, ev.evaluate(output.getCell(18)).getNumberValue(), 0.001);
        }
    }

    @Test
    void periodQtyZeroKeepsNumberAndDashFormat() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet detail = wb.createSheet("投产明细（填写）");
            detail.createRow(2).createCell(12).setCellValue("Item");
            Row row = detail.createRow(5);
            row.createCell(18).setCellValue(0d);
            PpExportSheetStyles.applyPeriodQtyIntegerFormat(detail, layout(), 4, 6);
            org.apache.poi.ss.usermodel.Cell cell = row.getCell(18);
            assertEquals(CellType.NUMERIC, cell.getCellType());
            assertEquals(0d, cell.getNumericCellValue(), 0);
            assertTrue(cell.getCellStyle().getDataFormatString().contains("\"-\""),
                    cell.getCellStyle().getDataFormatString());
        }
    }

    @Test
    void yieldMatchUsesHelperColBAndOffsetsByCycle() {
        java.util.Map<String, Integer> cols = new java.util.LinkedHashMap<>();
        cols.put("PC", 4);
        cols.put("项目名称", 7);
        cols.put("厂区", 9);
        cols.put("制程周期", 10);
        cols.put("Item", 12);
        String f = PpDetailPeriodFormulas.defaultFormula(PpSheetLayout.forNameMap(cols, true), 696, 53, Map.of(
                "ProcessStage", "Module",
                "Item", "Plan Output"));
        assertEquals("IF(ISBLANK(OFFSET(BA695,0,$K696)),OFFSET(BA695,-1,$K696),OFFSET(BA695,0,$K696))"
                + "*OFFSET(INDEX(良率!$P:$BK,MATCH($B696,良率!$A:$A,0),MATCH(BA$3,良率!$P$3:$BK$3,0)),0,$K696)", f);
        java.util.Map<String, Object> meta = new java.util.LinkedHashMap<>();
        meta.put("ProjectName", "Proj");
        meta.put("ProjectCode", "500613-2");
        meta.put("BatchQty", "1000-XJY");
        meta.put("LineType", "G-1");
        meta.put("ProcessStage", "光学");
        meta.put("Item", "Plan Output");
        String helper = PpJoinKeyText.values(meta, true)[1];
        assertTrue(helper.contains("Proj500613-21000-XJYG-1光学良率"));
    }

    @Test
    void writeStoredWeekDatesUsesVersionYearTwoYears() throws Exception {
        java.lang.reflect.Method m = PpExportXmlFill.class.getDeclaredMethod("writeStoredWeekDates",
                Class.forName("com.pva.proddemand.PpExportXmlFill$SheetXml"),
                Class.forName("com.pva.proddemand.PpExportXmlFill$Grouped"),
                int.class, String.class);
        m.setAccessible(true);
        String sheetXml = "<worksheet><sheetData><row r=\"3\"><c r=\"A3\" t=\"inlineStr\"><is><t>PC</t></is></c>"
                + "<c r=\"O3\"><v>0</v></c><c r=\"P3\"><v>0</v></c></row></sheetData></worksheet>";
        Class<?> sheetXmlCls = Class.forName("com.pva.proddemand.PpExportXmlFill$SheetXml");
        java.lang.reflect.Method parse = sheetXmlCls.getDeclaredMethod("parse", String.class, String[].class);
        parse.setAccessible(true);
        Object xml = parse.invoke(null, sheetXml, new String[0]);
        Class<?> groupedCls = Class.forName("com.pva.proddemand.PpExportXmlFill$Grouped");
        Object grouped = groupedCls.getDeclaredConstructor().newInstance();
        m.invoke(null, xml, grouped, 15, "202610W4");
        java.lang.reflect.Method toXml = sheetXmlCls.getDeclaredMethod("toXml");
        toXml.setAccessible(true);
        String out = (String) toXml.invoke(xml);
        assertTrue(out.contains("<v>46023</v>"), "2026/1/1 序列");
        assertTrue(out.contains("<v>46388</v>"), "2027/1/1 序列");
        assertTrue(!out.contains("<v>0</v>"), "周头不应再是 0");
    }

    private static PpSheetLayout layout() {
        java.util.Map<String, Integer> cols = new java.util.LinkedHashMap<>();
        cols.put("PC", 2);
        cols.put("Item", 12);
        cols.put("制程周期", 10);
        return PpSheetLayout.forNameMap(cols, true);
    }
}
