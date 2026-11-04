package com.pva.bottleneck;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnIntegrateValuesMergedAltTest {

    @Test
    void mergedAltUnionAcrossModels() {
        // A: 主料 C + 替代 D；B: 主料 C + 替代 E → 并集 C/D/E
        BnIntegrateValues values = loadBom(List.of(
                bom("A", "504-1", "C", "ALT1", 1),
                bom("A", "504-1", "D", "ALT1", 2),
                bom("B", "504-1", "C", "ALT1", 1),
                bom("B", "504-1", "E", "ALT1", 2)));
        List<String> members = values.bomMergedAlternateGroupMembers(List.of("A", "B"), "PCBA", "C");
        assertEquals(List.of("C", "D", "E"), members);
        String key = values.sheetMergedAltKey(List.of("A", "B"), "PCBA", "C");
        assertTrue(key.startsWith("ALT:"));
        assertEquals(key, values.sheetMergedAltKey(List.of("A", "B"), "PCBA", "D"));
        assertEquals(key, values.sheetMergedAltKey(List.of("A", "B"), "PCBA", "E"));
    }

    private static Map<String, Object> bom(String model, String proc, String pn, String alt, int priority) {
        Map<String, Object> row = new HashMap<>();
        row.put("ModelName", model);
        row.put("ProcessOrPcba", proc);
        row.put("MaterialNo", pn);
        row.put("AlternateGroup", alt);
        row.put("Priority", priority);
        row.put("Qty", 1);
        row.put("TopPn", "T1");
        row.put("ParentPn", "P1");
        row.put("GroupNo", "");
        return row;
    }

    private static BnIntegrateValues loadBom(List<Map<String, Object>> bomRows) {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_BomList")) {
                    return bomRows;
                }
                return List.of();
            }
        };
        return BnIntegrateValues.load(jdbc, "u1");
    }
}
