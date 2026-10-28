package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Plan Output 按「目标周」相对版本 INPUT 周：已发生(≤INPUT)用库值，未发生才联动。
 * 例：INPUT=2026-10-22 → 10/15 格走库内 17，11/1 格走 PI/RI 算出的数。
 */
class PpPlanOutputDestWeekRuleTest {

    @Test
    void pastDestWeekUsesStoredFutureDestUsesLink() {
        List<Integer> colNos = List.of(36, 37, 38, 39, 40);
        LocalDate d1001 = LocalDate.of(2026, 10, 1);
        LocalDate d1015 = LocalDate.of(2026, 10, 15);
        LocalDate d1101 = LocalDate.of(2026, 11, 1);
        Map<String, Object> grid = new LinkedHashMap<>();
        grid.put("sheetKind", "detail");
        grid.put("yieldRates", Map.of());
        grid.put("periodColumns", List.of(
                weekCol("p36", d1001),
                weekCol("p37", LocalDate.of(2026, 10, 8)),
                weekCol("p38", d1015),
                weekCol("p39", LocalDate.of(2026, 10, 22)),
                weekCol("p40", d1101)));
        Map<String, Object> pi = row("Plan Input");
        Map<String, Object> ri = row("Real Input");
        ri.put("p36", "10");
        Map<String, Object> po = row("Plan Output");
        po.put("p38", "17");
        po.put("ProcessSub", "-4");
        grid.put("rows", List.of(pi, ri, po));

        PpDetailDisplayLink.apply(grid, "202610W4");

        assertEquals("17", str(po.get("p38")), "10/15 已发生 → 保留库内 Plan Output");
        assertEquals("10", str(po.get("p40")),
                "11/1 未发生 → 周期-4 取源周 10/1 Real Input=10");
    }

    private static Map<String, Object> weekCol(String key, LocalDate d) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("key", key);
        c.put("kind", "WEEK");
        c.put("label", d.getYear() + "/" + d.getMonthValue() + "/" + d.getDayOfMonth());
        c.put("periodDate", d.toString());
        return c;
    }

    private static Map<String, Object> row(String item) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rowNo", item.contains("Output") ? 3 : item.contains("Real") ? 2 : 1);
        m.put("Item", item);
        m.put("ProcessStage", "光学");
        m.put("BatchQty", "1000");
        m.put("ProjectCode", "T");
        m.put("LineType", "Lab");
        m.put("PC", "pc");
        m.put("ProjectName", "n");
        return m;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}
