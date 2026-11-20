package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 替代组规则：无替代组 → 默认独立块（Priority 空无所谓）；有替代组 → 额外一道主料/跨组剔除。
 *
 * @see BnAltGroupRules
 */
class BnAltGroupRulesTest {

    private static final String MODEL = "12.8T XPO 8DR8 TRO,Sipho,Ara T,666";
    private static final String PROC = "PCBA";
    private static final String TOP = "500-C2905";
    private static final String PARENT = "504-3195";

    private static BnIntegrateValues values() {
        BnIntegrateValues v = BnIntegrateValues.forTest();
        List<Map<String, Object>> rows = new ArrayList<>();
        // 有替代组：A1 / A3
        rows.add(row("100-0086", "A1", 1, 256));
        rows.add(row("100-0411", "A1", 2, 256));
        rows.add(row("100-0757", "A3", 1, 1184));
        rows.add(row("100-0734", "A3", 2, 1184));
        rows.add(row("100-0086", "A3", 4, 1184));
        // 无替代组、Priority 为空（现场真实情况：大量普通料就是没 Priority）
        rows.add(rowNoAlt("110-0244", null, 8));
        rows.add(rowNoAlt("110-0377", null, 102));
        v.loadBomFromRowsForTest(rows);
        return v;
    }

    private static Map<String, Object> row(String pn, String alt, Integer priority, int qty) {
        Map<String, Object> m = base(pn, alt, priority, qty);
        return m;
    }

    private static Map<String, Object> rowNoAlt(String pn, Integer priority, int qty) {
        return base(pn, null, priority, qty);
    }

    private static Map<String, Object> base(String pn, String alt, Integer priority, int qty) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ModelName", MODEL);
        m.put("ProcessOrPcba", PROC);
        m.put("MaterialNo", pn);
        if (alt != null) {
            m.put("AlternateGroup", alt);
        }
        m.put("TopPn", TOP);
        m.put("ParentPn", PARENT);
        if (priority != null) {
            m.put("Priority", priority);
        }
        m.put("Qty", BigDecimal.valueOf(qty));
        return m;
    }

    // ── 规则单元 ──

    @Test
    void standaloneWhenNoAltGroup() {
        assertTrue(BnAltGroupRules.isStandalone(null));
        assertTrue(BnAltGroupRules.isStandalone(""));
        assertTrue(BnAltGroupRules.isStandalone("   "));
        assertFalse(BnAltGroupRules.isStandalone("A1"));
    }

    /** 无替代组的料永远不被跨组剔除，即便它恰好 Priority=1 或为空。 */
    @Test
    void standaloneNeverExcluded() {
        assertFalse(BnAltGroupRules.shouldExcludeAsCrossGroupSubstitute(null, true));
        assertFalse(BnAltGroupRules.shouldExcludeAsCrossGroupSubstitute("", true));
        assertTrue(BnAltGroupRules.shouldExcludeAsCrossGroupSubstitute("A3", true));
        assertFalse(BnAltGroupRules.shouldExcludeAsCrossGroupSubstitute("A3", false));
    }

    /** 只有 Priority=1 才算组内主料；Priority 为空永远不是主料。 */
    @Test
    void groupMainOnlyWhenPriority1() {
        assertTrue(BnAltGroupRules.isGroupMain("A1", 1));
        assertFalse(BnAltGroupRules.isGroupMain("A1", 2));
        assertFalse(BnAltGroupRules.isGroupMain("A1", BnAltGroupRules.NO_PRIORITY));
        assertFalse(BnAltGroupRules.isGroupMain(null, 1));
        assertFalse(BnAltGroupRules.isGroupMain("", 1));
    }

    /** Priority 为空按 NO_PRIORITY 排最后，不当主料。 */
    @Test
    void emptyPrioritySortsLast() {
        assertEquals(BnAltGroupRules.NO_PRIORITY, BnAltGroupRules.sortWeight(0));
        assertEquals(BnAltGroupRules.NO_PRIORITY, BnAltGroupRules.sortWeight(-1));
        assertEquals(1, BnAltGroupRules.sortWeight(1));
        assertEquals(3, BnAltGroupRules.sortWeight(3));
    }

    // ── 真实数据下的行为 ──

    /** 无替代组的料自己就是一块，成员只有它自己。 */
    @Test
    void noAltGroupMaterialIsItsOwnBlock() {
        BnIntegrateValues v = values();
        assertEquals(List.of("110-0244"), v.bomSameAlternateGroupMembers(MODEL, PROC, "110-0244", ""));
        assertEquals("110-0244", v.altGroupMainPn(List.of(MODEL), PROC, "110-0244", ""));
        assertFalse(v.isAltMainInOtherGroup(MODEL, PROC, "110-0244", ""),
                "无替代组的料不参与跨组剔除");
    }

    /** 有替代组：A1 主料 100-0086，A3 主料 100-0757，且 100-0086 不在 A3 里。 */
    @Test
    void altGroupAppliesExtraRules() {
        BnIntegrateValues v = values();
        assertEquals(List.of("100-0086", "100-0411"), v.bomSameAlternateGroupMembers(MODEL, PROC, "100-0086", "A1"));
        // 用 A3 的主料 100-0757 查才是这一组的正确入口
        assertEquals(List.of("100-0757", "100-0734"), v.bomSameAlternateGroupMembers(MODEL, PROC, "100-0757", "A3"));
        // 用被剔除的 100-0086 查 A3 → 空集合表示「本组不由它代表」
        assertEquals(List.of(), v.bomSameAlternateGroupMembers(MODEL, PROC, "100-0086", "A3"));
        assertEquals("100-0086", v.altGroupMainPn(List.of(MODEL), PROC, "100-0086", "A1"));
        assertEquals("100-0757", v.altGroupMainPn(List.of(MODEL), PROC, "100-0757", "A3"));
    }

    /** 100-0086 恰好出现一次：A1 保留（它有 256 的真实需求），A3 剔除。 */
    @Test
    void crossGroupMaterialAppearsOnce() {
        BnIntegrateValues v = values();
        boolean inA1 = v.bomSameAlternateGroupMembers(MODEL, PROC, "100-0086", "A1").contains("100-0086");
        boolean inA3 = v.bomSameAlternateGroupMembers(MODEL, PROC, "100-0086", "A3").contains("100-0086");
        assertTrue(inA1, "A1 必须保留 100-0086（真实需求 256）");
        assertFalse(inA3, "A3 不能再出现 100-0086");
    }

    /** 无替代组料的用量照常按料号取，不受规则影响。 */
    @Test
    void standaloneQtyUnaffected() {
        BnIntegrateValues v = values();
        assertEquals(0, new BigDecimal("8").compareTo(v.bomQtyInAltGroup(MODEL, PROC, "110-0244", "")));
        assertEquals(0, new BigDecimal("102").compareTo(v.bomQtyInAltGroup(MODEL, PROC, "110-0377", "")));
    }
}
