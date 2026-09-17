package com.poi.modelprodsales;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesColumnFormulaRewriterTest {

    @Test
    void rewrite_quotedSheet_absoluteColAndRow() {
        Map<String, Map<Integer, Integer>> maps = maps("项目汇总", 50, 54);
        String out = ModelProdSalesColumnFormulaRewriter.rewrite(
                "IF('项目汇总'!$AY$13=\"\",0,'项目汇总'!$AY$13)",
                ModelProdSalesConstants.SUMMARY_SHEET_NAME,
                maps);
        assertTrue(out.contains("'项目汇总'!BC13"), out);
        assertFalse(out.contains("$"), out);
    }

    @Test
    void rewrite_unquotedSheet_relativeCol() {
        Map<String, Map<Integer, Integer>> maps = maps("项目汇总", 10, 14); // K→O
        String out = ModelProdSalesColumnFormulaRewriter.rewrite(
                "项目汇总!K5/4",
                "1000",
                maps);
        assertEquals("项目汇总!O5/4", out);
    }

    @Test
    void rewrite_sameSheetUsesCurrentSheetMap() {
        Map<String, Map<Integer, Integer>> maps = maps(ModelProdSalesConstants.SUMMARY_SHEET_NAME, 12, 16); // M→Q
        String out = ModelProdSalesColumnFormulaRewriter.rewrite(
                "M4+N4",
                ModelProdSalesConstants.SUMMARY_SHEET_NAME,
                maps);
        // 仅 M 有映射；N 未映射保持
        assertEquals("Q4+N4", out);
    }

    @Test
    void rewrite_sumAcrossPlantSheets() {
        Map<String, Map<Integer, Integer>> maps = new HashMap<>();
        maps.put("1000", Map.of(20, 24));
        maps.put("2000", Map.of(20, 24));
        String out = ModelProdSalesColumnFormulaRewriter.rewrite(
                "SUM('1000'!U10,'2000'!U10)",
                ModelProdSalesConstants.SUMMARY_SHEET_NAME,
                maps);
        assertTrue(out.contains("'1000'!Y10"), out);
        assertTrue(out.contains("'2000'!Y10"), out);
        assertFalse(out.contains("!U10"), out);
    }

    @Test
    void rewrite_mixedAbsoluteRelative() {
        Map<String, Map<Integer, Integer>> maps = maps("项目汇总", 2, 5); // C→F
        String out = ModelProdSalesColumnFormulaRewriter.rewrite(
                "'项目汇总'!$C13+'项目汇总'!C$14+'项目汇总'!$C$15",
                "产销xxxx",
                maps);
        assertEquals("'项目汇总'!F13+'项目汇总'!F14+'项目汇总'!F15", out);
    }

    @Test
    void rewrite_sheetNameWithSpace_requiresQuotes() {
        Map<String, Map<Integer, Integer>> maps = maps("项目汇总", 0, 1);
        String out = ModelProdSalesColumnFormulaRewriter.rewrite(
                "'项目汇总'!A1",
                ModelProdSalesConstants.SUMMARY_SHEET_NAME,
                maps);
        assertEquals("'项目汇总'!B1", out);
    }

    @Test
    void rewrite_stripsDollarEvenWhenColumnUnchanged() {
        String out = ModelProdSalesColumnFormulaRewriter.rewrite(
                "'项目汇总'!$AY$13+$A$5",
                ModelProdSalesConstants.SUMMARY_SHEET_NAME,
                Map.of());
        assertEquals("'项目汇总'!AY13+A5", out);
    }

    @Test
    void rewrite_nullOrEmpty_passthrough() {
        assertEquals(null, ModelProdSalesColumnFormulaRewriter.rewrite(null, "x", Map.of()));
        assertEquals("", ModelProdSalesColumnFormulaRewriter.rewrite("", "x", Map.of()));
    }

    @Test
    void rewrite_unmappedSheetKeepsOriginal() {
        Map<String, Map<Integer, Integer>> maps = maps("项目汇总", 50, 54);
        String out = ModelProdSalesColumnFormulaRewriter.rewrite(
                "'公共数据'!AY1+'项目汇总'!AY1",
                ModelProdSalesConstants.SUMMARY_SHEET_NAME,
                maps);
        assertTrue(out.contains("'公共数据'!AY1"), out);
        assertTrue(out.contains("'项目汇总'!BC1"), out);
    }

    @Test
    void rewrite_complexIfAndDivide() {
        Map<String, Map<Integer, Integer>> maps = maps("项目汇总", 50, 60);
        String out = ModelProdSalesColumnFormulaRewriter.rewrite(
                "IF(OR('项目汇总'!$AY$13=\"\",'项目汇总'!$AY$13=\"-\"),0,'项目汇总'!$AY$13)/4",
                ModelProdSalesConstants.SUMMARY_SHEET_NAME,
                maps);
        assertEquals(3, countOccurrences(out, "BI13"));
        assertFalse(out.contains("$"), out);
    }

    private static Map<String, Map<Integer, Integer>> maps(String sheet, int from, int to) {
        Map<String, Map<Integer, Integer>> maps = new HashMap<>();
        maps.put(sheet, Map.of(from, to));
        return maps;
    }

    private static int countOccurrences(String s, String token) {
        int n = 0;
        int i = 0;
        while ((i = s.indexOf(token, i)) >= 0) {
            n++;
            i += token.length();
        }
        return n;
    }
}
