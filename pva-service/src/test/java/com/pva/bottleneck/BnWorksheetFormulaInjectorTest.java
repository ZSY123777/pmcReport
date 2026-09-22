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
                formulas.add(new BnFormulaRegistry.Entry(r, c, "SUM(A1:" + BnExcelRef.addr(c, r) + ")"));
            }
        }
        long t0 = System.nanoTime();
        byte[] out = BnWorksheetFormulaInjector.inject(raw, formulas);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        String result = new String(out, StandardCharsets.UTF_8);
        assertTrue(result.contains("<f t=\"normal\">"), result.substring(0, 200));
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
                new BnFormulaRegistry.Entry(6, 20, "LET(x,1,x+1)"),
                new BnFormulaRegistry.Entry(6, 21, "LET(x,1,x+1)"),
                new BnFormulaRegistry.Entry(8, 20, "SUM(T8:U8)")
        );
        String result = new String(BnWorksheetFormulaInjector.inject(
                xml.getBytes(StandardCharsets.UTF_8), formulas), StandardCharsets.UTF_8);
        assertTrue(result.contains("<c r=\"T6\"><f t=\"normal\">"), result);
        assertTrue(result.contains("<c r=\"U6\"><f t=\"normal\">"), result);
        assertTrue(result.contains("<c r=\"T8\"><f t=\"normal\">SUM(T8:U8)</f></c>"), result);
        assertTrue(result.contains("<v>100-0024</v>"), result);
    }
}
