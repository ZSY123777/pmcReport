package com.pva.bottleneck;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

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
    void bomQtySumsSameCbPnAcrossParentsFromPrefetchRows() {
        // 同机种+CB+料号、不同 Parent：预取未 GROUP BY 时须累加，不能覆盖成最后一行 1
        BnIntegrateValues values = loadBom(List.of(
                bomRow("12.8T NPO 8DR8", "CB", "L341-0485", "1"),
                bomRow("12.8T NPO 8DR8", "CB", "L341-0485", "1")));
        assertEquals(0, new BigDecimal("2").compareTo(
                values.bomQty("12.8T NPO 8DR8", BnOutLayout.ITEM_CB, "L341-0485")));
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
        assertEquals("ALT:" + "M1".toUpperCase() + "\tCOC\tAG-1\t100-0001,100-0002",
                values.modelSheetAltKey("M1", "COC", "100-0002"));
        assertEquals(List.of("100-0009"),
                values.bomSameAlternateGroupMembers("M1", "COC", "100-0009"));
    }

    @Test
    void modelSheetSameAltDifferentExact504NotMerged() {
        // 对齐邱薷兰 8DR8：同 ALT=A1，140 挂 504-3204/3205，204 挂 504-3213，分 Sheet 不得合成一块
        BnIntegrateValues values = loadBom(List.of(
                bomAlt("12.8T NPO 8DR8", "504-3204", "140-0253", "A1", 1),
                bomAlt("12.8T NPO 8DR8", "504-3204", "140-0645", "A1", 2),
                bomAlt("12.8T NPO 8DR8", "504-3205", "140-0253", "A1", 1),
                bomAlt("12.8T NPO 8DR8", "504-3205", "140-0645", "A1", 2),
                bomAlt("12.8T NPO 8DR8", "504-3213", "204-0269-A1", "A1", 1)));
        assertEquals(List.of("140-0253", "140-0645"),
                values.bomSameAlternateGroupMembers("12.8T NPO 8DR8", "PCBA", "140-0253"));
        assertEquals(List.of("204-0269-A1"),
                values.bomSameAlternateGroupMembers("12.8T NPO 8DR8", "PCBA", "204-0269-A1"));
        assertNotEquals(
                values.modelSheetAltKey("12.8T NPO 8DR8", "PCBA", "140-0253"),
                values.modelSheetAltKey("12.8T NPO 8DR8", "PCBA", "204-0269-A1"));
        assertEquals(
                values.modelSheetAltKey("12.8T NPO 8DR8", "PCBA", "140-0253"),
                values.modelSheetAltKey("12.8T NPO 8DR8", "PCBA", "140-0645"));
    }

    @Test
    void modelSheetPrefersGroupNoOverAlternateGroup() {
        BnIntegrateValues values = loadBom(List.of(
                bomAltGroup("M1", "504-111", "100-1", "A1", "G1", 1),
                bomAltGroup("M1", "504-111", "100-2", "A1", "G1", 2),
                bomAltGroup("M1", "504-222", "100-9", "A1", "G2", 1)));
        assertEquals(List.of("100-1", "100-2"),
                values.bomSameAlternateGroupMembers("M1", "PCBA", "100-1"));
        assertEquals(List.of("100-9"),
                values.bomSameAlternateGroupMembers("M1", "PCBA", "100-9"));
        assertEquals("G:" + "M1".toUpperCase() + "\tPCBA\tG1",
                values.modelSheetAltKey("M1", "PCBA", "100-1"));
    }

    private static Map<String, Object> bomAlt(String model, String proc, String pn, String alt, int priority) {
        Map<String, Object> m = bomRow(model, proc, pn, "1");
        m.put("AlternateGroup", alt);
        m.put("Priority", priority);
        return m;
    }

    private static Map<String, Object> bomAltGroup(String model, String proc, String pn, String alt,
                                                   String groupNo, int priority) {
        Map<String, Object> m = bomAlt(model, proc, pn, alt, priority);
        m.put("GroupNo", groupNo);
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
