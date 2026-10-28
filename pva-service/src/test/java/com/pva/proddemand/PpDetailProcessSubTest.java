package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PpDetailProcessSubTest {

    @Test
    void onlyPlanOutputRowKeepsCycle() {
        List<Map<String, Object>> rows = new ArrayList<>();
        rows.add(row("Plan Input", "-4"));
        rows.add(row("Real Input", "-4"));
        rows.add(row("Plan Output", "-1"));
        PpDetailProcessSub.clearOnNonPlanOutputRows(rows);
        assertEquals("", rows.get(0).get("ProcessSub"));
        assertEquals("", rows.get(1).get("ProcessSub"));
        assertEquals("-1", rows.get(2).get("ProcessSub"));
        assertEquals("-1", PpDetailProcessSub.forDisplay(rows.get(2)));
        assertEquals("", PpDetailProcessSub.forDisplay(rows.get(0)));
    }

    private static Map<String, Object> row(String item, String cycle) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("Item", item);
        m.put("ProcessSub", cycle);
        return m;
    }
}
