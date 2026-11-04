package com.pva.bottleneck;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnMaterialLtTest {

    @Test
    void sameLeadTimesWhenAllEqual() {
        BnIntegrateValues values = loadMat(List.of(
                mat("C", 10, 0),
                mat("D", 10, 0),
                mat("E", 5, 5)));
        assertTrue(BnMaterialLt.sameLeadTimes(values, List.of("C", "D", "E")));
        assertEquals(10, BnMaterialLt.mainDays(values, "C"));
    }

    @Test
    void differentLeadTimesWhenMainAndAltDiffer() {
        BnIntegrateValues values = loadMat(List.of(
                mat("C", 10, 0),
                mat("D", 20, 0)));
        assertFalse(BnMaterialLt.sameLeadTimes(values, List.of("C", "D")));
        assertEquals(10, BnMaterialLt.mainDays(values, "C"));
        assertEquals(20, BnMaterialLt.mainDays(values, "D"));
    }

    @Test
    void calcUsesMainOnlyEvenIfAltHasLt() {
        BnIntegrateValues values = loadMat(List.of(mat("ALT", 30, 0)));
        assertEquals(0, BnMaterialLt.mainDays(values, "MAIN"));
    }

    @Test
    void sameLeadTimesIgnoresMembersWithoutMasterLt() {
        BnIntegrateValues values = loadMat(List.of(mat("C", 10, 0)));
        assertTrue(BnMaterialLt.sameLeadTimes(values, List.of("C", "D", "E")));
    }

    @Test
    void lookupPnPrefersAnchorOverBomMainInAltGroup() {
        BnIntegrateValues values = loadWithBom(
                List.of(mat("140-1473", 45, 0)),
                List.of(
                        altRow("140-1694", "G1"),
                        altRow("140-1473", "G1")),
                List.of(
                        bomRow("M1", "504-A", "140-1694", "A1", "1"),
                        bomRow("M2", "504-A", "140-1473", "A1", "1")));
        assertEquals("140-1473",
                BnMaterialLt.lookupPn(values, List.of("M1", "M2"), "PCBA", "140-1473", List.of("140-1473", "140-1694")));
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

    private static BnIntegrateValues loadWithBom(List<Map<String, Object>> matRows,
                                                 List<Map<String, Object>> altRows,
                                                 List<Map<String, Object>> bomRows) {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_MaterialMaster")) {
                    return matRows;
                }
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

    private static Map<String, Object> mat(String pn, int delivery, int receipt) {
        Map<String, Object> m = new HashMap<>();
        m.put("MaterialNo", pn);
        m.put("DeliveryDays", delivery);
        m.put("ReceiptProcessDays", receipt);
        return m;
    }

    private static BnIntegrateValues loadMat(List<Map<String, Object>> matRows) {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_MaterialMaster")) {
                    return matRows;
                }
                return List.of();
            }
        };
        return BnIntegrateValues.load(jdbc, "u1");
    }
}
