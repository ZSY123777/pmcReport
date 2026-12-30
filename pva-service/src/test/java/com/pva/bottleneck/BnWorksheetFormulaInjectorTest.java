package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnWorksheetFormulaInjectorTest {

    @Test
    void injectManyFormulasInSinglePass() {
        StringBuilder xml = new StringBuilder("<worksheet><sheetData>");
        for (int r = 1; r <= 500; r++) {
            for (int c = 1; c <= 20; c++) {
                String addr = BnExcelRef.addr(c, r);
                xml.append("<c r=\"").append(addr).append("\" s=\"1\"/>");
            }
        }
        xml.append("</sheetData></worksheet>");
        byte[] raw = xml.toString().getBytes(StandardCharsets.UTF_8);
        List<BnFormulaRegistry.Entry> formulas = new java.util.ArrayList<>();
        for (int r = 1; r <= 500; r++) {
            for (int c = 1; c <= 20; c++) {
                formulas.add(new BnFormulaRegistry.Entry(null, r, c, "SUM(A1:" + BnExcelRef.addr(c, r) + ")", false));
            }
        }
        long t0 = System.nanoTime();
        byte[] out = BnWorksheetFormulaInjector.inject(raw, formulas);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        String result = new String(out, StandardCharsets.UTF_8);
        assertTrue(result.contains("<f>SUM("), result.substring(0, 200));
        assertFalse(result.contains("<f/>"));
        assertTrue(ms < 3000, "inject too slow: " + ms + "ms");
    }

    @Test
    void injectAppendsMissingPlaceholderCells() {
        String xml = "<worksheet><sheetData>"
                + "<row r=\"6\"><c r=\"A6\" s=\"1\"><v>hdr</v></c></row>"
                + "<row r=\"8\"><c r=\"D8\" s=\"2\"><v>100-0024</v></c></row>"
                + "</sheetData></worksheet>";
        List<BnFormulaRegistry.Entry> formulas = List.of(
                new BnFormulaRegistry.Entry(null, 6, 20, "LET(x,1,x+1)", false),
                new BnFormulaRegistry.Entry(null, 6, 21, "LET(x,1,x+1)", false),
                new BnFormulaRegistry.Entry(null, 8, 20, "SUM(T8:U8)", false)
        );
        String result = new String(BnWorksheetFormulaInjector.inject(
                xml.getBytes(StandardCharsets.UTF_8), formulas), StandardCharsets.UTF_8);
        // 公式格不能带 t="e"：t="e" 要求缓存值是错误文本，配 <v>0</v> 属非法，Excel 会删整表公式
        assertTrue(result.contains("<c r=\"T6\"><f>_xlfn.LET"), result);
        assertTrue(result.contains("<c r=\"U6\"><f>"), result);
        assertFalse(result.contains("t=\"e\""), result);
        assertTrue(result.contains("<c r=\"T8\"><f>SUM(T8:U8)</f><v>0</v></c>"), result);
        assertTrue(result.contains("</f><v>0</v></c>"), result);
        assertTrue(result.contains("<v>100-0024</v>"), result);
    }

    @Test
    void appendMissingOnManyRowsStaysFast() {
        StringBuilder xml = new StringBuilder("<worksheet><sheetData>");
        for (int r = 1; r <= 20_000; r++) {
            xml.append("<row r=\"").append(r).append("\"><c r=\"A").append(r)
                    .append("\" s=\"1\"><v>x</v></c></row>");
        }
        xml.append("</sheetData></worksheet>");
        List<BnFormulaRegistry.Entry> formulas = new java.util.ArrayList<>();
        for (int r = 1; r <= 20_000; r++) {
            formulas.add(new BnFormulaRegistry.Entry(null, r, 20, "1+1", false));
            formulas.add(new BnFormulaRegistry.Entry(null, r, 21, "2+2", false));
        }
        long t0 = System.nanoTime();
        byte[] out = BnWorksheetFormulaInjector.inject(
                xml.toString().getBytes(StandardCharsets.UTF_8), formulas);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        String result = new String(out, StandardCharsets.UTF_8);
        assertTrue(result.contains("<c r=\"T15000\"><f>1+1</f><v>0</v></c>"), result.substring(0, 180));
        assertTrue(ms < 8000, "append missing too slow: " + ms + "ms");
    }

    @Test
    void stringCachedFormulaUsesStrValueNotInlineString() {
        String xml = "<worksheet><sheetData><row r=\"18\">"
                + "<c r=\"C18\" s=\"148\" t=\"inlineStr\"><is><t>Module</t></is></c>"
                + "</row></sheetData></worksheet>";
        List<BnFormulaRegistry.Entry> formulas = List.of(
                new BnFormulaRegistry.Entry(null, 18, 3, "IF(TRUE,\"Module\",\"\")", false));
        String result = new String(BnWorksheetFormulaInjector.inject(
                xml.getBytes(StandardCharsets.UTF_8), formulas), StandardCharsets.UTF_8);
        assertTrue(result.contains("t=\"str\""), result);
        assertTrue(result.contains("<v>Module</v>"), result);
        assertFalse(result.contains("<is>"), result);
        assertFalse(result.contains("</f><is>"), result);
    }

    @Test
    void stringCachedFormulaKeepsExistingStrValue() {
        String xml = "<worksheet><sheetData><row r=\"18\">"
                + "<c r=\"C18\" s=\"148\" t=\"str\"><v>Module</v></c>"
                + "</row></sheetData></worksheet>";
        List<BnFormulaRegistry.Entry> formulas = List.of(
                new BnFormulaRegistry.Entry(null, 18, 3, "IF(TRUE,\"Module\",\"\")", false));
        String result = new String(BnWorksheetFormulaInjector.inject(
                xml.getBytes(StandardCharsets.UTF_8), formulas), StandardCharsets.UTF_8);
        assertTrue(result.contains("t=\"str\""), result);
        assertTrue(result.contains("<v>Module</v>"), result);
        assertFalse(result.contains("<is>"), result);
    }

    @Test
    void injectArrayFormulaUsesRefAttribute() {
        String xml = "<worksheet><sheetData><row r=\"4\"><c r=\"AV4\" s=\"1\"/></row></sheetData></worksheet>";
        List<BnFormulaRegistry.Entry> formulas = List.of(
                new BnFormulaRegistry.Entry(null, 4, 48, "MIN(IF(S8:S8<0,1,0))", true));
        String result = new String(BnWorksheetFormulaInjector.inject(
                xml.getBytes(StandardCharsets.UTF_8), formulas), StandardCharsets.UTF_8);
        assertTrue(result.contains("<f t=\"array\" ref=\"AV4\" aca=\"1\" ca=\"1\">"), result);
        assertTrue(result.contains("</f><v>0</v></c>"), result);
    }
}
