package com.pva.excel;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PvaStockKindTest {

    @Test
    void field280UsesCategoryDescNotAlwaysSemi() {
        Map<String, Object> row = new HashMap<String, Object>();
        row.put("MaterialField", "280");
        row.put("MaterialNo", "280-ABC1");
        row.put("MaterialCategoryDesc", "原材料-光器件");
        assertEquals(PvaStockKind.RAW, PvaStockKind.of(row));

        row.put("MaterialCategoryDesc", "半成品-CB");
        assertEquals(PvaStockKind.SEMI, PvaStockKind.of(row));

        row.put("MaterialCategoryDesc", "成品模块");
        assertEquals(PvaStockKind.FINISHED, PvaStockKind.of(row));
    }

    @Test
    void field280WithoutDescDefaultsRaw() {
        Map<String, Object> row = new HashMap<String, Object>();
        row.put("MaterialField", "280");
        row.put("MaterialNo", "280-X");
        assertEquals(PvaStockKind.RAW, PvaStockKind.of(row));
    }

    @Test
    void otherSemiFieldCodesUnchanged() {
        Map<String, Object> row = new HashMap<String, Object>();
        row.put("MaterialField", "263");
        assertEquals(PvaStockKind.SEMI, PvaStockKind.of(row));
    }

    @Test
    void part280PrefixUsesDescEvenWhenFieldDiffers() {
        Map<String, Object> row = new HashMap<String, Object>();
        row.put("MaterialField", "100");
        row.put("MaterialNo", "280-ONLY-PN");
        row.put("MaterialCategoryDesc", "原材料");
        assertTrue(PvaStockKind.in280Scope(row));
        assertEquals(PvaStockKind.RAW, PvaStockKind.of(row));
    }

    @Test
    void non280PartNotInScope() {
        Map<String, Object> row = new HashMap<String, Object>();
        row.put("MaterialField", "100");
        row.put("MaterialNo", "100-0024");
        assertFalse(PvaStockKind.in280Scope(row));
    }

    @Test
    void field203And564UseCategoryDesc() {
        Map<String, Object> row = new HashMap<String, Object>();
        row.put("MaterialField", "203");
        row.put("MaterialCategoryDesc", "半成品模块");
        assertEquals(PvaStockKind.SEMI, PvaStockKind.of(row));

        row.put("MaterialField", "564");
        row.put("MaterialCategoryDesc", "原材料-专用");
        assertEquals(PvaStockKind.RAW, PvaStockKind.of(row));
    }

    @Test
    void opoPartNoPrefixSplitsFinishedAndRaw() {
        assertEquals(PvaStockKind.RAW, PvaStockKind.ofPartNo("161-0292"));
        assertEquals(PvaStockKind.FINISHED, PvaStockKind.ofPartNo("500-1001"));
        assertEquals(PvaStockKind.SEMI, PvaStockKind.ofPartNo("260123"));
    }
}
