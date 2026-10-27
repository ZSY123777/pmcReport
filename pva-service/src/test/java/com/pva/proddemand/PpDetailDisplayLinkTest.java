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
        po.put("notes", Map.of("p36", "hand"));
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

    @Test
    void planOutputPastWeekUsesRealInputNotPlanTimesYield() {
        Map<String, Object> pi = row(13, "Plan Input", "Lab", "");
        Map<String, Object> ri = row(14, "Real Input", "Lab", "");
        Map<String, Object> po = row(15, "Plan Output", "Lab", "-");
        po.put("ProcessSub", "-4");
        pi.put("p22", "1000");
        ri.put("p22", "80");
        pi.put("p26", "900");
        ri.put("p26", "70");
        Map<String, Object> grid = new LinkedHashMap<>();
        grid.put("rows", List.of(pi, ri, po));
        grid.put("periodColumns", List.of(
                col("p22", "2026-09-22", "2026/9/22"),
                col("p23", "2026-10-01", "2026/10/1"),
                col("p24", "2026-10-08", "2026/10/8"),
                col("p25", "2026-10-15", "2026/10/15"),
                col("p26", "2026-10-22", "2026/10/22")));
        grid.put("yieldRates", Map.of("B:1.6T OSFP224 2xFR4 6KM|2026-09-22", "0.9"));
        PpDetailDisplayLink.apply(grid, "202610W4");
        assertEquals("72", po.get("p26"));
    }

    @Test
    void xjyModulePlanOutputUses1000Yield() {
        Map<String, Object> pi = row(13, "Plan Input", "Lab", "");
        Map<String, Object> ri = row(14, "Real Input", "Lab", "");
        Map<String, Object> po = row(15, "Plan Output", "Lab", "-");
        pi.put("BatchQty", "1000-XJY");
        ri.put("BatchQty", "1000-XJY");
        po.put("BatchQty", "1000-XJY");
        po.put("ProcessStage", "Module");
        pi.put("ProcessStage", "Module");
        ri.put("ProcessStage", "Module");
        po.put("ProjectCode", "500613-2");
        pi.put("ProjectCode", "500613-2");
        ri.put("ProjectCode", "500613-2");
        pi.put("p55", "100");
        Map<String, Object> grid = new LinkedHashMap<>();
        grid.put("rows", List.of(pi, ri, po));
        grid.put("periodColumns", List.of(col("p55", "2026-11-01", "2026/11/1")));
        grid.put("yieldRates", Map.of("F:1.6T OSFP224 2xFR4 6KM|500613-2|1000|2026-11-01", "0.9"));
        PpDetailDisplayLink.apply(grid, "202610W4");
        assertEquals("90", po.get("p55"));
    }

    @Test
    void planOutputFutureWeekOffsetsPlanInputTimesYield() {
        Map<String, Object> pi = row(13, "Plan Input", "Lab", "");
        Map<String, Object> ri = row(14, "Real Input", "Lab", "");
        Map<String, Object> po = row(15, "Plan Output", "Lab", "-");
        po.put("ProcessSub", "-4");
        pi.put("p22", "1000");
        ri.put("p22", "136");
        pi.put("p23", "325");
        ri.put("p23", "999");
        Map<String, Object> grid = new LinkedHashMap<>();
        grid.put("rows", List.of(pi, ri, po));
        grid.put("periodColumns", List.of(
                col("p22", "2026-09-22", "2026/9/22"),
                col("p23", "2026-10-01", "2026/10/1"),
                col("p24", "2026-10-08", "2026/10/8"),
                col("p25", "2026-10-15", "2026/10/15"),
                col("p26", "2026-10-22", "2026/10/22"),
                col("p27", "2026-11-19", "2026/11/19")));
        grid.put("yieldRates", Map.of("B:1.6T OSFP224 2xFR4 6KM|2026-10-01", "0.8"));
        PpDetailDisplayLink.apply(grid, "202610W4");
        assertEquals("260", po.get("p27"));
        assertEquals("136", po.get("p26"));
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
