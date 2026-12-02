package com.pva.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class ArrivalPlanSheetServiceTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @Test
    void parseMerges_v3Object() throws Exception {
        String raw = "[{\"start_row_index\":290,\"end_row_index\":291,"
                + "\"start_column_index\":14,\"end_column_index\":14}]";
        List<Map<String, Integer>> m = ArrivalPlanSheetService.parseMerges(JSON.readTree(raw));
        assertEquals(1, m.size());
        assertEquals(290, m.get(0).get("startRow"));
        assertEquals(291, m.get(0).get("endRow"));
        assertEquals(14, m.get(0).get("startColumn"));
    }

    @Test
    void parseMerges_v2RowCount() throws Exception {
        String raw = "[{\"start_row_index\":10,\"start_column_index\":2,\"row_count\":3,\"column_count\":1}]";
        List<Map<String, Integer>> m = ArrivalPlanSheetService.parseMerges(JSON.readTree(raw));
        assertEquals(10, m.get(0).get("startRow"));
        assertEquals(12, m.get(0).get("endRow"));
        assertEquals(2, m.get(0).get("startColumn"));
        assertEquals(2, m.get(0).get("endColumn"));
    }

    @Test
    void filterMerges_keepsIntersectingRow() {
        List<Map<String, Integer>> all = List.of(
                Map.of("startRow", 8, "endRow", 10, "startColumn", 0, "endColumn", 1));
        List<Map<String, Integer>> out = ArrivalPlanSheetService.filterMergesForRows(
                all, java.util.Set.of(9));
        assertFalse(out.isEmpty());
    }

    @Test
    void insertRowStyleMaxCol_respectsSheetBounds() {
        assertEquals(100, ArrivalPlanSheetService.insertRowStyleMaxCol(100));
        assertEquals(10, ArrivalPlanSheetService.insertRowStyleMaxCol(10));
    }

    @Test
    void insertRowBorderStyles_splitAtModelTypeColumn() {
        List<Map<String, Object>> batch = ArrivalPlanSheetService.buildInsertedRowBorderStyles(
                "sh1", 20, 20, 40);
        // 三段：B 列起整行全边框 → A 列 NO_BORDER 清继承 → A 列 LEFT_BORDER 只留左边框
        assertEquals(3, batch.size());
        @SuppressWarnings("unchecked")
        List<String> bodyRanges = (List<String>) batch.get(0).get("ranges");
        assertEquals("sh1!B20:AN20", bodyRanges.get(0));
        @SuppressWarnings("unchecked")
        List<String> projectRanges = (List<String>) batch.get(1).get("ranges");
        assertEquals("sh1!A20:A20", projectRanges.get(0));
        // A 列必须先清掉继承来的上下边框，再画左边框；顺序不能反
        @SuppressWarnings("unchecked")
        Map<String, Object> clearStyle = (Map<String, Object>) batch.get(1).get("style");
        assertEquals("NO_BORDER", clearStyle.get("borderType"));
        @SuppressWarnings("unchecked")
        Map<String, Object> leftStyle = (Map<String, Object>) batch.get(2).get("style");
        assertEquals("LEFT_BORDER", leftStyle.get("borderType"));
    }
}