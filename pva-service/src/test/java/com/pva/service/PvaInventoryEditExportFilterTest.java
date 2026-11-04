package com.pva.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PvaInventoryEditExportFilterTest {

    @Test
    void applyColumnFilters_matchesMaterialNoLikeFrontend() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("MaterialNo", "100-0001");
        row.put("Plant", "SZ");
        List<Map<String, Object>> rows = new ArrayList<>();
        rows.add(row);

        Map<String, List<String>> filters = new LinkedHashMap<>();
        filters.put("MaterialNo", Collections.singletonList("100-0001"));

        List<Map<String, Object>> out = PvaInventoryEditExportFilter.applyColumnFilters(rows, filters);
        assertEquals(1, out.size());
    }

    @Test
    void applyDisplayRows_matchesPageVisibleRows() {
        Map<String, Object> raw = new LinkedHashMap<>();
        raw.put("Plant", "SZ");
        raw.put("MaterialNo", "100-0001");
        raw.put("StorageLocation", "1001");
        List<Map<String, Object>> query = Collections.singletonList(raw);

        Map<String, Object> vis = new LinkedHashMap<>();
        vis.put("plant", "SZ");
        vis.put("materialNo", "100-0001");
        vis.put("storageLocation", "1001");

        List<Map<String, Object>> out = PvaInventoryEditExportFilter.applyDisplayRows(
                query, Collections.singletonList(vis));
        assertEquals(1, out.size());
        assertTrue(out.get(0) == raw);
    }

    @Test
    void applyKeyword_matchesPartialMaterial() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("MaterialNo", "100-0001");
        List<Map<String, Object>> rows = Collections.singletonList(row);

        List<Map<String, Object>> out = PvaInventoryEditExportFilter.applyKeyword(rows, "100-0001");
        assertEquals(1, out.size());
        assertTrue(out.get(0) == row);
    }
}
