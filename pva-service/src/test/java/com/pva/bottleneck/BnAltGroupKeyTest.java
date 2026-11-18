package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * 分机种替代组分块规则：同机种 + 同 AlternateGroup + 同制程（写值完全相同）才合成一块。
 * <ul>
 *   <li>全部写 {@code PCBA} → 一组</li>
 *   <li>全部写同一个 {@code 504-2881} → 一组</li>
 *   <li>{@code 504-2881} 与 {@code 504-2900} → 不同组（不冲突）</li>
 *   <li>{@code PCBA} 与 {@code 504-2881} → 不同组</li>
 *   <li>PCBA 段与 CB / COC → 不同组</li>
 * </ul>
 */
class BnAltGroupKeyTest {

    private static final String MODEL = "0.8T OSFP112 DR4 Siph,Petra,666";

    private static BnIntegrateValues valuesOf(List<Map<String, Object>> bom) {
        BnIntegrateValues v = BnIntegrateValues.forTest();
        v.loadBomFromRowsForTest(bom);
        return v;
    }

    private static Map<String, Object> bomRow(String pn, int priority, String proc) {
        Map<String, Object> row = new HashMap<>();
        row.put("ModelName", MODEL);
        row.put("ProcessOrPcba", proc);
        row.put("MaterialNo", pn);
        row.put("Qty", 1);
        row.put("Priority", priority);
        row.put("GroupNo", "");
        row.put("AlternateGroup", "CC");
        row.put("TopPn", "500-B9426");
        row.put("ParentPn", "504-2737");
        return row;
    }

    private static List<Map<String, Object>> threeWith(String proc) {
        return List.of(bomRow("204-0244-A1", 1, proc), bomRow("204-0244-A2", 2, proc),
                bomRow("204-0244-A3", 3, proc));
    }

    @Test
    void allLiteralPcbaGroupsTogether() {
        BnIntegrateValues v = valuesOf(threeWith("PCBA"));
        List<String> members = v.bomSameAlternateGroupMembers(MODEL, "PCBA", "204-0244-A1");
        assertEquals(3, members.size(), "全部写 PCBA 应成一组: " + members);
        assertEquals(members, v.bomSameAlternateGroupMembers(MODEL, "PCBA", "204-0244-A2"));
        assertEquals(members, v.bomSameAlternateGroupMembers(MODEL, "PCBA", "204-0244-A3"));
        assertEquals(v.sheetMergedAltKey(List.of(MODEL), "PCBA", "204-0244-A1"),
                v.sheetMergedAltKey(List.of(MODEL), "PCBA", "204-0244-A3"),
                "同组三颗料的 key 必须一致");
    }

    @Test
    void allSame504GroupsTogether() {
        BnIntegrateValues v = valuesOf(threeWith("504-2881"));
        List<String> members = v.bomSameAlternateGroupMembers(MODEL, "PCBA", "204-0244-A1");
        assertEquals(3, members.size(), "全部写同一个 504-2881 应成一组: " + members);
        assertEquals(v.sheetMergedAltKey(List.of(MODEL), "PCBA", "204-0244-A1"),
                v.sheetMergedAltKey(List.of(MODEL), "PCBA", "204-0244-A2"),
                "同组 key 必须一致");
    }

    /** 两个不同 504-xxxx 属于不同制程端，不能并组。 */
    @Test
    void different504MustNotMerge() {
        List<Map<String, Object>> bom = List.of(
                bomRow("204-0244-A1", 1, "504-2881"),
                bomRow("204-0244-A2", 2, "504-2900"));
        BnIntegrateValues v = valuesOf(bom);
        assertEquals(1, v.bomSameAlternateGroupMembers(MODEL, "PCBA", "204-0244-A1").size(),
                "504-2881 与 504-2900 不能成一组");
        assertFalse(v.sheetMergedAltKey(List.of(MODEL), "PCBA", "204-0244-A1")
                        .equals(v.sheetMergedAltKey(List.of(MODEL), "PCBA", "204-0244-A2")),
                "不同制程端 block key 不能相同");
    }

    /** PCBA 字面值与 504-xxxx 是不同写值，不能并组。 */
    @Test
    void pcbaAnd504MustNotMerge() {
        List<Map<String, Object>> bom = List.of(
                bomRow("204-0244-A1", 1, "PCBA"),
                bomRow("204-0244-A2", 2, "504-2881"));
        BnIntegrateValues v = valuesOf(bom);
        assertEquals(1, v.bomSameAlternateGroupMembers(MODEL, "PCBA", "204-0244-A1").size(),
                "PCBA 与 504-* 不能成一组");
        assertFalse(v.sheetMergedAltKey(List.of(MODEL), "PCBA", "204-0244-A1")
                        .equals(v.sheetMergedAltKey(List.of(MODEL), "PCBA", "204-0244-A2")),
                "PCBA 与 504-* 的 block key 不能相同");
    }

    @Test
    void pcbaMustNotMergeWithOtherProcess() {
        List<Map<String, Object>> bom = List.of(
                bomRow("204-0244-A1", 1, "PCBA"),
                bomRow("204-0244-A2", 2, "CB"));
        BnIntegrateValues v = valuesOf(bom);
        assertEquals(1, v.bomSameAlternateGroupMembers(MODEL, "PCBA", "204-0244-A1").size(),
                "PCBA 与 CB 不能混组");
    }
}
