package com.poi.modelprodsales.rollup;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesRollupFormulaRewriterTest {

    @Test
    void weekAreaEndCellFollowsProjectSheetNotPlantDelta() {
        Map<String, Map<Integer, Integer>> maps = new HashMap<String, Map<Integer, Integer>>();
        Map<Integer, Integer> project = new HashMap<Integer, Integer>();
        project.put(Integer.valueOf(40), Integer.valueOf(55));
        maps.put("项目", project);
        Map<Integer, Integer> plant = new HashMap<Integer, Integer>();
        plant.put(Integer.valueOf(40), Integer.valueOf(70));
        maps.put("1000", plant);

        String formula = "IFERROR(LOOKUP(2,1/(ISNUMBER('项目'!AB40:AM40)*('项目'!AB40:AM40<>0)),'项目'!AB40:AM40),0)";
        ModelProdSalesRollupFormulaRewriter.RewriteResult rewritten =
                ModelProdSalesRollupFormulaRewriter.rewrite(formula, "1000", 30, maps);

        assertEquals(
                "IFERROR(LOOKUP(2,1/(ISNUMBER('项目'!AB55:AM55)*('项目'!AB55:AM55<>0)),'项目'!AB55:AM55),0)",
                rewritten.getFormula());
        assertFalse(rewritten.isIncomplete());
        assertFalse(rewritten.getFormula().contains("AM70"), rewritten.getFormula());
    }

    @Test
    void sameSheetRangeUsesCurrentSheetRowMap() {
        Map<String, Map<Integer, Integer>> maps = new HashMap<String, Map<Integer, Integer>>();
        Map<Integer, Integer> plant = new HashMap<Integer, Integer>();
        plant.put(Integer.valueOf(40), Integer.valueOf(70));
        maps.put("1000", plant);

        ModelProdSalesRollupFormulaRewriter.RewriteResult rewritten =
                ModelProdSalesRollupFormulaRewriter.rewrite("SUM(AB40:AM40)", "1000", 30, maps);

        assertEquals("SUM(AB70:AM70)", rewritten.getFormula());
        assertTrue(!rewritten.isIncomplete());
    }
}
