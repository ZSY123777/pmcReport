package com.pva.excel;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PvaBomCatalogSheetParserTest {

    private static Map<Integer, String> hdr(String... pairs) {
        Map<Integer, String> m = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            m.put(Integer.parseInt(pairs[i]), pairs[i + 1]);
        }
        return m;
    }

    @Test
    void resolveDemandCols_stopsAtDp() {
        Map<Integer, String> alloc = hdr("21", "精准分配", "25", "预分配", "30", "DP");
        Map<Integer, String> header = hdr("20", "需求用量");
        for (int c = 21; c <= 29; c++) {
            header.put(c, "w" + c);
        }
        header.put(30, "Jun");
        List<Integer> cols = PvaBomCatalogSheetParser.resolveDemandCols(alloc, header);
        assertEquals(List.of(21, 22, 23, 24, 25, 26, 27, 28, 29), cols);
    }

    @Test
    void resolveDemandCols_preAllocMergeForwardFill_stopsAtDp() {
        Map<Integer, String> alloc = hdr("21", "精准分配", "24", "预分配", "28", "DP");
        Map<Integer, String> header = hdr("20", "需求用量");
        for (int c = 21; c <= 27; c++) {
            header.put(c, "w" + c);
        }
        List<Integer> cols = PvaBomCatalogSheetParser.resolveDemandCols(alloc, header);
        assertEquals(List.of(21, 22, 23, 24, 25, 26, 27), cols);
    }

    @Test
    void resolveDemandCols_preAllocOnly_cappedScanNotUnbounded() {
        Map<Integer, String> alloc = hdr("21", "预分配");
        Map<Integer, String> header = hdr("20", "需求用量");
        for (int c = 21; c <= 400; c++) {
            header.put(c, "w" + c);
        }
        List<Integer> cols = PvaBomCatalogSheetParser.resolveDemandCols(alloc, header);
        assertTrue(cols.size() <= 121, "demand scan must be capped");
        assertEquals(21, cols.get(0).intValue());
    }

    @Test
    void resolveDemandCols_skipsFixedPreAllocSummaryColumn() {
        Map<Integer, String> alloc = hdr("21", "预分配", "22", "预分配");
        Map<Integer, String> header = hdr("20", "需求用量", "21", "预分配", "22", "12/1", "23", "12/8");
        List<Integer> cols = PvaBomCatalogSheetParser.resolveDemandCols(alloc, header);
        assertEquals(List.of(22, 23), cols);
    }
}