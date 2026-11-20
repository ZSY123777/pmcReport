package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 替代组：同一颗料挂在两个组时的用量与主料定位。
 *
 * <p>现场数据（荐莉莉 / {@code 12.8T XPO 8DR8 TRO,Sipho,Ara T,666} / PCBA）：</p>
 * <pre>
 * A1 组：100-0086 P1 256 / 100-0411 P2 / 100-0364 P3 / 100-0399 P4
 * A3 组：100-0757 P1 1184 / 100-0734 P2 / 100-0840 P3 / 100-0086 P4
 * </pre>
 *
 * <p>两个必须成立的结论：</p>
 * <ol>
 *   <li>{@code 100-0086} 在 A1 组用量 256、在 A3 组用量 1184，<b>不能相加成 1440</b></li>
 *   <li>A3 组的用量/主料判定<b>不能</b>被它在 A1 组的 Priority=1 影响</li>
 * </ol>
 */
class BnAltGroupCrossGroupTest {

    private static final String MODEL = "12.8T XPO 8DR8 TRO,Sipho,Ara T,666";
    private static final String PROC = "PCBA";
    private static final String TOP = "500-C2905";
    private static final String PARENT = "504-3195";

    private static BnIntegrateValues values(String... ignored) {
        BnIntegrateValues v = BnIntegrateValues.forTest();
        List<Map<String, Object>> rows = new ArrayList<>();
        // A1 组
        rows.add(row("100-0086", "A1", 1, 256));
        rows.add(row("100-0411", "A1", 2, 256));
        rows.add(row("100-0364", "A1", 3, 256));
        rows.add(row("100-0399", "A1", 4, 256));
        // A3 组
        rows.add(row("100-0757", "A3", 1, 1184));
        rows.add(row("100-0734", "A3", 2, 1184));
        rows.add(row("100-0840", "A3", 3, 1184));
        rows.add(row("100-0086", "A3", 4, 1184));
        v.loadBomFromRowsForTest(rows);
        return v;
    }

    private static Map<String, Object> row(String pn, String alt, int priority, int qty) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ModelName", MODEL);
        m.put("ProcessOrPcba", PROC);
        m.put("MaterialNo", pn);
        m.put("AlternateGroup", alt);
        m.put("TopPn", TOP);
        m.put("ParentPn", PARENT);
        m.put("Priority", priority);
        m.put("Qty", BigDecimal.valueOf(qty));
        return m;
    }

    /** 关键回归：按替代组取用量，不能把 A1 的 256 和 A3 的 1184 相加。 */
    @Test
    void qtyIsScopedByAltGroup() {
        BnIntegrateValues v = values();
        assertEquals(0, new BigDecimal("256").compareTo(
                v.bomQtyInAltGroup(MODEL, PROC, "100-0086", "A1")), "A1 组应为 256");
        assertEquals(0, new BigDecimal("1184").compareTo(
                v.bomQtyInAltGroup(MODEL, PROC, "100-0086", "A3")), "A3 组应为 1184");
        assertEquals(0, new BigDecimal("1440").compareTo(
                v.bomQty(MODEL, PROC, "100-0086")), "不带组时才是两组合计 1440（汇总口径）");
    }

    /**
     * 最终期望：{@code 100-0086} 只出现一次（A1 组，256），A3 组只由 757/734/840 组成。
     *
     * <p>它不是「被跳过」，而是它自己独立成一块；被剔除的只是它在 A3 组那条替代料行。</p>
     */
    @Test
    void crossGroupMaterialAppearsExactlyOnce() {
        BnIntegrateValues v = values();
        int a1Has = v.bomSameAlternateGroupMembers(MODEL, PROC, "100-0086", "A1").contains("100-0086") ? 1 : 0;
        int a3Has = v.bomSameAlternateGroupMembers(MODEL, PROC, "100-0086", "A3").contains("100-0086") ? 1 : 0;
        assertEquals(1, a1Has, "A1 组必须保留 100-0086（它有真实需求 256）");
        assertEquals(0, a3Has, "A3 组不能再出现 100-0086");
        assertEquals(1, a1Has + a3Has, "100-0086 必须恰好出现一次");
    }

    /** A3 组用 100-0757 查出来的成员，与用 100-0734 查出来的必须完全一致（否则同组被拆成多个块）。 */
    @Test
    void sameGroupYieldsIdenticalMembersFromAnyMember() {
        BnIntegrateValues v = values();
        List<String> from757 = v.bomSameAlternateGroupMembers(MODEL, PROC, "100-0757", "A3");
        List<String> from734 = v.bomSameAlternateGroupMembers(MODEL, PROC, "100-0734", "A3");
        List<String> from840 = v.bomSameAlternateGroupMembers(MODEL, PROC, "100-0840", "A3");
        assertEquals(from757, from734, "同组成员集合必须一致");
        assertEquals(from757, from840, "同组成员集合必须一致");
        assertEquals(List.of("100-0757", "100-0734", "100-0840"), from757);
    }

    /** 100-0086 在 A1 是主料 → 判为「别组主料」；100-0757 在 A3 是主料，也不该出现在别的组当替代料。 */
    @Test
    void crossGroupMainDetection() {
        BnIntegrateValues v = values();
        assertTrue(v.isAltMainInOtherGroup(MODEL, PROC, "100-0086", "A3"),
                "100-0086 在 A1 是主料，作为 A3 替代料时应为 true");
        assertTrue(!v.isAltMainInOtherGroup(MODEL, PROC, "100-0086", "A1"),
                "100-0086 在 A1 自己是主料，不应被排除");
        assertTrue(v.isAltMainInOtherGroup(MODEL, PROC, "100-0757", "A1"),
                "100-0757 在 A3 是主料");
        assertTrue(!v.isAltMainInOtherGroup(MODEL, PROC, "100-0734", "A1"),
                "100-0734 在各组都是替代料，不应被排除");
    }

    /** A1 组主料是 100-0086 自己（Priority=1），用量 256。 */
    @Test
    void a1MainPnIs0086Itself() {
        BnIntegrateValues v = values();
        assertEquals(List.of("100-0086", "100-0411", "100-0364", "100-0399"),
                v.bomSameAlternateGroupMembers(MODEL, PROC, "100-0086", "A1"));
        assertEquals("100-0086", v.altGroupMainPn(List.of(MODEL), PROC, "100-0086", "A1"));
    }

    /** 不同替代组必须是不同块（去重键不能撞在一起）。 */
    @Test
    void differentGroupsProduceDifferentBlockKeys() {
        BnIntegrateValues v = values();
        String k1 = v.sheetMergedAltKey(List.of(MODEL), PROC, "100-0086", "A1");
        String k3 = v.sheetMergedAltKey(List.of(MODEL), PROC, "100-0086", "A3");
        assertTrue(!k1.equals(k3), "A1/A3 的块键必须不同: " + k1 + " vs " + k3);
    }

    /** Priority 查询必须按组，否则 A3 组会读到 A1 组的 Priority=1。 */
    @Test
    void priorityIsScopedByAltGroup() {
        BnIntegrateValues v = values();
        assertEquals(1, v.bomPriorityInAltGroup(MODEL, PROC, "100-0086", "A1"));
        assertEquals(4, v.bomPriorityInAltGroup(MODEL, PROC, "100-0086", "A3"),
                "A3 组里 100-0086 是 Priority 4，不能被 A1 组的 1 覆盖");
    }
}
