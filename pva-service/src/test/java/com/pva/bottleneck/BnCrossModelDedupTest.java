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
 * 跨机种合并：同一颗料在不同机种下替代组不同时，<b>只能出一块</b>。
 *
 * <p>现场数据（荐莉莉 / PCBA / 12.8T TRO 这张合并 Sheet 含 655 + 666 两个机种）：</p>
 * <pre>
 * 655 : 100-0086  无替代组            Top 500-C2901 / Parent 504-2699
 * 666 : 100-0086  A1 组 Priority=1   Top 500-C2905 / Parent 504-3195
 * 666 : 100-0086  A3 组 Priority=4   Top 500-C2905 / Parent 504-3195（A3 主料是 100-0757）
 * </pre>
 *
 * <p>若跨机种去重键带上替代组，655 的「空组」与 666 的「A1」会被当成两个不同键，
 * 同一颗料出两块；而两块用量公式都按「料号+机种」匹配，结果一模一样
 * —— 现场看到的就是「100-0086 导出有两行完全相同」。</p>
 *
 * <p>所以跨机种去重<b>只按料号</b>（同机种内多替代组已先由
 * {@code dropZeroDemandAltDuplicates} 收敛成一块）。</p>
 */
class BnCrossModelDedupTest {

    private static final String M655 = "12.8T XPO 8DR8 TRO,Sipho,Ara T,655";
    private static final String M666 = "12.8T XPO 8DR8 TRO,Sipho,Ara T,666";
    private static final String PROC = "PCBA";

    private static BnIntegrateValues values() {
        BnIntegrateValues v = BnIntegrateValues.forTest();
        List<Map<String, Object>> rows = new ArrayList<>();
        // 655：100-0086 无替代组
        rows.add(row(M655, "100-0086", null, null, 1184, "500-C2901", "504-2699"));
        rows.add(row(M655, "100-0364", "A1", 1, 256, "500-C2901", "504-2699"));
        rows.add(row(M655, "100-0411", "A1", 2, 256, "500-C2901", "504-2699"));
        // 666：100-0086 在 A1(P1) 与 A3(P4)；A3 主料 100-0757
        rows.add(row(M666, "100-0086", "A1", 1, 256, "500-C2905", "504-3195"));
        rows.add(row(M666, "100-0086", "A3", 4, 1184, "500-C2905", "504-3195"));
        rows.add(row(M666, "100-0757", "A3", 1, 1184, "500-C2905", "504-3195"));
        rows.add(row(M666, "100-0734", "A3", 2, 1184, "500-C2905", "504-3195"));
        v.loadBomFromRowsForTest(rows);
        return v;
    }

    private static Map<String, Object> row(String model, String pn, String alt, Integer pri, int qty,
                                           String top, String parent) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ModelName", model);
        m.put("ProcessOrPcba", PROC);
        m.put("MaterialNo", pn);
        if (alt != null) {
            m.put("AlternateGroup", alt);
        }
        if (pri != null) {
            m.put("Priority", pri);
        }
        m.put("Qty", BigDecimal.valueOf(qty));
        m.put("TopPn", top);
        m.put("ParentPn", parent);
        return m;
    }

    /** 100-0086 在两个机种下的替代组不同（空 vs A1），这正是去重键不能带替代组的原因。 */
    @Test
    void samePnHasDifferentAltGroupAcrossModels() {
        BnIntegrateValues v = values();
        assertTrue(v.isAltMainInOtherGroup(M666, PROC, "100-0086", "A3"),
                "666 的 A3 组里 100-0086 是替代料，应被剔除");
        // 655 无替代组 → 不参与跨组剔除
        assertTrue(!v.isAltMainInOtherGroup(M655, PROC, "100-0086", ""),
                "655 无替代组，应保留独立块");
    }

    /** 用量口径：不带替代组时按「料号+机种」累加，带替代组时只取该组。 */
    @Test
    void qtyScopedByModelAndAlt() {
        BnIntegrateValues v = values();
        assertEquals(0, BigDecimal.valueOf(1184).compareTo(v.bomQty(M655, PROC, "100-0086")),
                "655 无组时应为 1184");
        assertEquals(0, BigDecimal.valueOf(256).compareTo(v.bomQtyInAltGroup(M666, PROC, "100-0086", "A1")),
                "666 的 A1 组应为 256");
        assertEquals(0, BigDecimal.valueOf(1184).compareTo(v.bomQtyInAltGroup(M666, PROC, "100-0086", "A3")),
                "666 的 A3 组应为 1184");
    }

    /** A3 组主料是 100-0757，不是 100-0086。 */
    @Test
    void a3MainIs0757() {
        BnIntegrateValues v = values();
        assertEquals("100-0757", v.altGroupMainPn(List.of(M666), PROC, "100-0757", "A3"));
    }
}
