package com.pva.bottleneck;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnIntegrateValuesBomQtyTest {

    @Test
    void bomQtyMatches504ProcUnderPcbaPlanProc() {
        BnIntegrateValues values = loadBom(List.of(
                bomRow("12.8T XPO Model", "504-SMT", "350-0016", "0.2")));
        assertEquals(0, new BigDecimal("0.2").compareTo(
                values.bomQty("12.8T XPO Model", BnOutLayout.ITEM_PCBA, "350-0016")));
    }

    @Test
    void bomQtySumsMultiple504LinesUnderPcba() {
        BnIntegrateValues values = loadBom(List.of(
                bomRow("M1", "504-A", "350-0016", "0.2"),
                bomRow("M1", "504-B", "350-0016", "0.2")));
        assertEquals(0, new BigDecimal("0.4").compareTo(
                values.bomQty("M1", BnOutLayout.ITEM_PCBA, "350-0016")));
    }

    @Test
    void modelSheetAltsStayInsideBomAlternateGroup() {
        BnIntegrateValues values = loadBom(List.of(
                bomAlt("M1", "COC", "100-0001", "AG-1", 1),
                bomAlt("M1", "COC", "100-0002", "AG-1", 2),
                bomAlt("M1", "COC", "100-0009", "AG-2", 1),
                bomAlt("M1", "504-SMT", "100-0003", "AG-1", 1)));
        assertEquals(List.of("100-0001", "100-0002"),
                values.bomSameAlternateGroupMembers("M1", "COC", "100-0002"));
        assertEquals("ALT:" + "M1".toUpperCase() + "\tCOC\tAG-1",
                values.modelSheetAltKey("M1", "COC", "100-0002"));
        assertEquals(List.of("100-0009"),
                values.bomSameAlternateGroupMembers("M1", "COC", "100-0009"));
    }

    private static Map<String, Object> bomAlt(String model, String proc, String pn, String alt, int priority) {
        Map<String, Object> m = bomRow(model, proc, pn, "1");
        m.put("AlternateGroup", alt);
        m.put("Priority", priority);
        return m;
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

    private static Map<String, Object> bomRow(String model, String proc, String pn, String qty) {
        Map<String, Object> m = new HashMap<>();
        m.put("ModelName", model);
        m.put("ProcessOrPcba", proc);
        m.put("MaterialNo", pn);
        m.put("Qty", new BigDecimal(qty));
        m.put("Supplier", "");
        m.put("IsDo", "");
        m.put("ScrapRate", "");
        m.put("Priority", 1);
        m.put("GroupNo", "");
        m.put("Description", "");
        m.put("PartType", "");
        m.put("MaterialRev", "");
        return m;
    }
}
