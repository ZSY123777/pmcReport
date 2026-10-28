package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PpDetailDisplayLinkTest {

    @Test
    void manualZeroOnPlanOutputIsNotOverwrittenByFormula() {
        Map<String, Object> pi = row(13, "Plan Input", "Lab", "");
        Map<String, Object> ri = row(14, "Real Input", "Lab", "");
        Map<String, Object> po = row(15, "Plan Output", "Lab", "0");
        pi.put("p36", "10");
        po.put("p36", "0");
        Map<String, Object> grid = new LinkedHashMap<>();
        grid.put("rows", List.of(pi, ri, po));
        grid.put("periodColumns", List.of(
                col("p36", "2026-06-08", "2026/6/8")));
        grid.put("yieldRates", Map.of("B:Proj|2026-06-08", "0.9"));
        pi.put("ProjectName", "Proj");
        po.put("ProjectName", "Proj");
        PpDetailDisplayLink.apply(grid, "202610W4");
        assertEquals("0", po.get("p36"));
    }

    @Test
    void planOutputFutureWeekMultipliesPlanInputByYield() {
        Map<String, Object> pi = row(13, "Plan Input", "Lab", "100");
        Map<String, Object> ri = row(14, "Real Input", "Lab", "");
        Map<String, Object> po = row(15, "Plan Output", "Lab", "-");
        pi.put("p55", "100");
        Map<String, Object> grid = new LinkedHashMap<>();
        grid.put("rows", List.of(pi, ri, po));
        grid.put("periodColumns", List.of(
                col("p55", "2026-11-01", "2026/11/1")));
        grid.put("yieldRates", Map.of("B:1.6T OSFP224 2xFR4 6KM|2026-11-01", "0.9"));
        PpDetailDisplayLink.apply(grid, "202610W4");
        assertEquals("90", po.get("p55"));
    }

    private static Map<String, Object> row(int rowNo, String item, String line, String p55) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rowNo", rowNo);
        m.put("PC", "PC1");
        m.put("ProductFamily", "F");
        m.put("PM", "PM");
        m.put("ProjectName", "1.6T OSFP224 2xFR4 6KM");
        m.put("ProjectCode", "500699-1");
        m.put("BatchQty", "1000");
        m.put("LineType", line);
        m.put("ProcessStage", "光学");
        m.put("ProcessSub", "");
        m.put("Item", item);
        m.put("JoinColB", "polluted");
        if (!p55.isEmpty()) {
            m.put("p55", p55);
        }
        return m;
    }

    private static Map<String, Object> col(String key, String periodDate, String label) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("key", key);
        c.put("kind", "WEEK");
        c.put("periodDate", periodDate);
        c.put("label", label);
        c.put("labelFull", label);
        return c;
    }
}
