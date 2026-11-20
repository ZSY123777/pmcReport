package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用量公式 SUMIFS 参数必须严格「区域, 条件」成对。
 *
 * <p><b>曾经的事故</b>：给 PCBA 分支加替代组过滤时，把「替代组区域,替代组条件」插在了
 * 制程条件 {@code "504-*"} 之前，生成：</p>
 * <pre>
 * SUMIFS(..., 制程区, 替代组区, "B6", "504-*")
 *                     ^^^^^^^^  ^^^^  ^^^^^^  ← 两个区域连在一起、两个条件连在一起
 * </pre>
 * <p>Excel 判定参数结构非法，打开时把这些公式全部当损坏记录删除
 * （现场「已删除的记录: sheet12/13/14 的公式」）。</p>
 */
class BnBomQtySumArgsTest {

    private static BnExportContext ctx() {
        return BnExportContext.testInstance(new BnExportBounds(10, 10, 10, 10, 10, 10),
                java.util.List.of("W1"));
    }

    /** 无替代组：PCBA 分支两次 SUMIFS，各 7 个参数（6 区域条件对 + 制程）。 */
    @Test
    void pcbaWithoutAltGroup() {
        String f = BnFormulaBuilder.bomQtySum(ctx(), "$U5", "PCBA", "$N5");
        assertEquals(2, countOccurrences(f, "SUMIFS("), f);
        assertFalse(f.contains("$P$"), "无替代组时不应含 P 列条件: " + f);
        assertTrue(f.contains("\"504-*\"") && f.contains("\"PCBA\""), f);
    }

    /** 有替代组：替代组对必须追加在制程条件之后，不能插在制程区与制程条件之间。 */
    @Test
    void pcbaWithAltGroupKeepsArgPairs() {
        String f = BnFormulaBuilder.bomQtySumInAltGroup(ctx(), "$U5", "PCBA", "$N5", "A3");

        // SUMIFS 参数 = 1 个求和区 + N 对(区域,条件) → 总数为奇数且 >= 7
        for (String call : sumifsCalls(f)) {
            java.util.List<String> args = splitTopLevel(call);
            assertEquals(1, args.size() % 2,
                    "SUMIFS 参数应为 1+2N 个（奇数），实际 " + args.size() + " 个: " + call);
            assertTrue(args.size() >= 7, "至少 求和区+3对条件: " + call);
            // 偶数位（1,3,5...）必须是区域，奇数位（2,4,6...）必须是条件
            for (int i = 1; i < args.size(); i += 2) {
                assertTrue(args.get(i).contains("!"),
                        "第 " + (i + 1) + " 个参数应是区域，实际=" + args.get(i) + " in " + call);
            }
        }
        // 制程条件后面紧跟替代组对
        assertTrue(f.contains("\"504-*\","), f);
        assertTrue(f.contains("\"PCBA\","), f);
        // 不能出现「区域,区域」相邻
        assertFalse(f.contains("$P$5:$P$10,$C$5:$C$10"),
                "不能出现两个区域相邻: " + f);
        // 不能出现「条件,条件」相邻
        assertFalse(f.contains("\"A3\",\"504-*\""), f);
    }

    /** 非 PCBA + matchProcess=false 分支：只有机种条件 + 替代组对。 */
    @Test
    void nonPcbaWithProcessAndAltGroup() {
        String f = BnFormulaBuilder.bomQtySumInAltGroup(ctx(), "$U5", "COC", "$N5", "A1");
        java.util.List<String> calls = sumifsCalls(f);
        assertEquals(1, calls.size(), f);
        java.util.List<String> args = splitTopLevel(calls.get(0));
        assertEquals(1, args.size() % 2, "参数应为 1+2N 个（奇数）: " + calls.get(0));
        for (int i = 1; i < args.size(); i += 2) {
            assertTrue(args.get(i).contains("!"),
                    "第 " + (i + 1) + " 个参数应是区域，实际=" + args.get(i));
        }
        // 最后一个条件是替代组值，且紧跟在替代组区域之后
        assertEquals("\"A1\"", args.get(args.size() - 1), "最后应是替代组条件: " + f);
        assertTrue(args.get(args.size() - 2).contains("$P$"),
                "替代组条件前面必须是 P 列区域: " + f);
    }

    /** 无替代组时与非带组版本等价。 */
    @Test
    void emptyAltGroupSameAsPlain() {
        String plain = BnFormulaBuilder.bomQtySum(ctx(), "$U5", "PCBA", "$N5");
        String empty = BnFormulaBuilder.bomQtySumInAltGroup(ctx(), "$U5", "PCBA", "$N5", "");
        assertEquals(plain, empty);
    }

    private static int countOccurrences(String s, String needle) {
        int n = 0;
        int i = 0;
        while ((i = s.indexOf(needle, i)) >= 0) {
            n++;
            i += needle.length();
        }
        return n;
    }

    /** 取出每个 SUMIFS(...) 括号内的内容。 */
    private static java.util.List<String> sumifsCalls(String f) {
        java.util.List<String> out = new java.util.ArrayList<>();
        int i = 0;
        while ((i = f.indexOf("SUMIFS(", i)) >= 0) {
            int start = i + "SUMIFS(".length();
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
            out.add(f.substring(start, j - 1));
            i = j;
        }
        return out;
    }

    /** 按顶层逗号切参数。 */
    private static java.util.List<String> splitTopLevel(String s) {
        java.util.List<String> parts = new java.util.ArrayList<>();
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
                    parts.add(cur.toString().trim());
                    cur.setLength(0);
                    continue;
                }
            }
            cur.append(ch);
        }
        if (cur.length() > 0) {
            parts.add(cur.toString().trim());
        }
        return parts;
    }
}
