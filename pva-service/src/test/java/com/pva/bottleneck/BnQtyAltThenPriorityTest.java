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
 * 用量列：<b>先用替代组，再在组内用 Priority=1</b>。
 *
 * <p>现场数据（荐莉莉 / PCBA / 12.8T TRO = 655 + 666）：</p>
 * <pre>
 * 655 : 100-0086  无替代组                   用量 1184 → 1184
 * 666 : 100-0086  A1 Priority=1  用量 256
 * 666 : 100-0086  A3 Priority=4  用量 1184  → 替代料，不计入 → 666 应为 256
 * </pre>
 *
 * <p>所以 666 的条件是 {@code P="A1" AND Q=1}，不能只写 {@code Q=1}
 * （只写 Q=1 会把别的组的主料也算进来），也不能只写 {@code P="A1"}。</p>
 */
class BnQtyAltThenPriorityTest {

    private static final String M655 = "12.8T XPO 8DR8 TRO,Sipho,Ara T,655";
    private static final String M666 = "12.8T XPO 8DR8 TRO,Sipho,Ara T,666";
    private static final String PROC = "PCBA";

    private static BnIntegrateValues values() {
        BnIntegrateValues v = BnIntegrateValues.forTest();
        List<Map<String, Object>> rows = new ArrayList<>();
        rows.add(row(M655, "100-0086", null, null, 1184, "500-C2901", "504-2699"));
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

    /** 666：主料组是 A1（Priority 最优）。 */
    @Test
    void mainAltGroupIsA1For666() {
        BnIntegrateValues v = values();
        assertEquals("A1", v.mainAltGroupOf(M666, PROC, "100-0086"),
                "666 的主料组应为 A1（Priority=1）");
    }

    /** 655 / 单组情形不加组条件。 */
    @Test
    void noGroupFilterWhenSingle() {
        BnIntegrateValues v = values();
        assertEquals("", v.mainAltGroupOf(M655, PROC, "100-0086"), "655 只有一条，不加组条件");
        assertEquals("", v.mainAltGroupOf(M666, PROC, "100-0757"), "100-0757 只在 A3，不加组条件");
    }

    /** 666 的公式必须同时含 替代组="A1" 和 Priority=1 两个条件对。 */
    @Test
    void formulaHasBothAltAndPriority() {
        BnExportContext ctx = BnExportContext.testInstance(
                new BnExportBounds(10, 10, 10, 10, 10, 10), List.of("W1"));
        String f = BnFormulaBuilder.bomQtySumInAltGroup(ctx, "$U5", PROC, "$N5", "A1", true);

        assertTrue(f.contains("$P$"), "必须含替代组(P)列: " + f);
        assertTrue(f.contains("\"A1\""), "必须含 A1 条件: " + f);
        assertTrue(f.contains("$Q$"), "必须含 Priority(Q)列: " + f);
        assertTrue(f.contains(",1)"), "Priority 条件是数字 1: " + f);
        // 顺序：先替代组、再 Priority
        assertTrue(f.indexOf("$P$") < f.indexOf("$Q$"), "替代组条件应在 Priority 之前: " + f);
    }

    /** 655 的公式不含组条件，整列求和。 */
    @Test
    void formulaWithoutGroupHasNoAltOrPriority() {
        BnExportContext ctx = BnExportContext.testInstance(
                new BnExportBounds(10, 10, 10, 10, 10, 10), List.of("W1"));
        String f = BnFormulaBuilder.bomQtySumInAltGroup(ctx, "$U5", PROC, "$N5", "", false);
        assertFalse(f.contains("$P$"), f);
        assertFalse(f.contains("$Q$"), f);
        assertTrue(f.contains("SUMIFS("), f);
    }

    /** SUMIFS 参数始终是 1 个求和区 + N 对区域/条件。 */
    @Test
    void sumifsArgsPaired() {
        BnExportContext ctx = BnExportContext.testInstance(
                new BnExportBounds(10, 10, 10, 10, 10, 10), List.of("W1"));
        String[][] cases = {{"A1", "true"}, {"", "true"}, {"A1", "false"}, {"", "false"}};
        for (String[] c : cases) {
            String f = BnFormulaBuilder.bomQtySumInAltGroup(ctx, "$U5", PROC, "$N5",
                    c[0], Boolean.parseBoolean(c[1]));
            int i = 0;
            while ((i = f.indexOf("SUMIFS(", i)) >= 0) {
                int start = i + 7;
                int depth = 1;
                int j = start;
                boolean inStr = false;
                while (j < f.length() && depth > 0) {
                    char ch = f.charAt(j);
                    if (ch == '"') {
                        inStr = !inStr;
                    } else if (!inStr) {
                        if (ch == '(') {
                            depth++;
                        } else if (ch == ')') {
                            depth--;
                        }
                    }
                    j++;
                }
                String call = f.substring(start, j - 1);
                assertEquals(1, splitTop(call).size() % 2,
                        "alt='" + c[0] + "' main=" + c[1] + " 参数应奇数: " + call);
                i = j;
            }
        }
    }

    private static List<String> splitTop(String s) {
        List<String> out = new ArrayList<>();
        int depth = 0;
        boolean inStr = false;
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '"') {
                inStr = !inStr;
                cur.append(ch);
                continue;
            }
            if (!inStr) {
                if (ch == '(') {
                    depth++;
                } else if (ch == ')') {
                    depth--;
                } else if (ch == ',' && depth == 0) {
                    out.add(cur.toString().trim());
                    cur.setLength(0);
                    continue;
                }
            }
            cur.append(ch);
        }
        if (cur.length() > 0) {
            out.add(cur.toString().trim());
        }
        return out;
    }
}
