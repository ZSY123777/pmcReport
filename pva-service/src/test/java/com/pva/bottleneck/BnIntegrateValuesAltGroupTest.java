package com.pva.bottleneck;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class BnIntegrateValuesAltGroupTest {

    @Test
    void stackedPnJoinsAltGroupMembers() {
        BnIntegrateValues values = load(
                List.of(
                        altRow("140-1694", "G1"),
                        altRow("140-1473", "G1"),
                        altRow("140-1319", "G1")),
                List.of());
        assertEquals("140-1319\n140-1473\n140-1694", values.stackedAltGroupPn("140-1694"));
    }

    @Test
    void bomMainMaterialNoPicksPriorityOneInSameGroupNo() {
        BnIntegrateValues values = load(
                List.of(
                        altRow("140-1694", "ALT-A"),
                        altRow("140-1473", "ALT-A")),
                List.of(
                        bomRow("M1", "504-A", "140-1694", "A1", "1"),
                        bomRow("M1", "504-A", "140-1473", "A1", "2")));
        assertEquals("140-1694", values.bomMainMaterialNo("M1", "504-A", "140-1473"));
    }

    @Test
    void bomMainInBomScopeIgnoresMainAlternateGroupOutsideBomUnion() {
        BnIntegrateValues values = load(
                List.of(
                        altRow("140-1694", "G1"),
                        altRow("140-1473", "G1"),
                        altRow("140-9999", "G1")),
                List.of(
                        bomRow("M1", "504-A", "140-1473", "A1", "2"),
                        bomRow("M2", "504-A", "140-1694", "A1", "1")));
        List<String> bomUnion = List.of("140-1473", "140-1694");
        assertEquals("140-1694", values.bomMainMaterialNoInBomScope("M2", "504-A", "140-1473", bomUnion));
        assertFalse(bomUnion.contains("140-9999"));
    }

    private static BnIntegrateValues load(List<Map<String, Object>> altRows, List<Map<String, Object>> bomRows) {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_AltGroup")) {
                    return altRows;
                }
                if (sql.contains("BN_BomList")) {
                    return bomRows;
                }
                return List.of();
            }
        };
        return BnIntegrateValues.load(jdbc, "u1");
    }

    private static Map<String, Object> altRow(String pn, String group) {
        Map<String, Object> m = new HashMap<>();
        m.put("BomMaterialNo", pn);
        m.put("AltGroup", group);
        return m;
    }

    private static Map<String, Object> bomRow(String model, String proc, String pn, String groupNo, String priority) {
        Map<String, Object> m = new HashMap<>();
        m.put("ModelName", model);
        m.put("ProcessOrPcba", proc);
        m.put("MaterialNo", pn);
        m.put("Qty", 1);
        m.put("Supplier", "");
        m.put("IsDo", "");
        m.put("ScrapRate", "");
        m.put("GroupNo", groupNo);
        m.put("Priority", priority);
        return m;
    }
}
