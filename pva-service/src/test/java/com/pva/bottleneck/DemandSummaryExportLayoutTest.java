package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DemandSummaryExportLayoutTest {

    @Test
    void insertsGapBetweenMonthAndWeekBlocks() {
        List<Map<String, Object>> cols = new ArrayList<Map<String, Object>>();
        cols.add(column(24, "光学投产-DP", "MC", "MC"));
        cols.add(column(25, "光学投产-DP", "9月-26", "MONTH"));
        cols.add(column(26, "光学投产-DP", "9/1`9/7", "WEEK"));
        List<DemandSummaryExportLayout.ExportCol> layout = DemandSummaryExportLayout.build(cols);
        assertEquals(4, layout.size());
        assertEquals("MC", layout.get(0).kind);
        assertEquals("MONTH", layout.get(1).kind);
        assertTrue(layout.get(2).isGap());
        assertEquals("WEEK", layout.get(3).kind);
        assertEquals(27, layout.get(3).exportCol);
    }

    private static Map<String, Object> column(int colNo, String group, String label, String kind) {
        Map<String, Object> col = new HashMap<String, Object>();
        col.put("PeriodColNo", colNo);
        col.put("PeriodGroup", group);
        col.put("PeriodLabel", label);
        col.put("ColKind", kind);
        return col;
    }
}
