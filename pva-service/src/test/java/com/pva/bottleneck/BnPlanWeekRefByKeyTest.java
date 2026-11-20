package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 分机种制程组头周量：按「机种 + 制程」在投产计划里现场找行，
 * 用户插/删行后（如 BOSA 上方插 10 行）仍能定位到正确行，而不是钉死原行号。
 *
 * <p>实现用 {@code IFERROR(INDEX(列区间, MATCH(...)), 回退行)}：
 * 只做一次 MATCH，不套 LET / IF(r<1) 两层判断，公式更短也更快。</p>
 */
class BnPlanWeekRefByKeyTest {

    private static BnExportContext ctx() {
        return BnExportContext.testInstance(new BnExportBounds(30, 20, 400, 1, 1, 40),
                java.util.List.of("9/22`9/30"), BnRdDemandSheetLayout.demandSummarySample());
    }

    private static boolean balanced(String f) {
        int a = 0;
        for (char c : f.toCharArray()) {
            if (c == '(') {
                a++;
            } else if (c == ')') {
                a--;
                if (a < 0) {
                    return false;
                }
            }
        }
        return a == 0;
    }

    @Test
    void locatesRowByModelAndProcess() {
        String f = BnFormulaBuilder.planWeekRefByKey(ctx(), "\"机种A\"", "$O5", 17, 1);
        assertTrue(f.contains("MATCH(1,INDEX"), f);
        assertTrue(f.contains("SEARCH"), "机种应做包含匹配: " + f);
        assertTrue(f.contains("投产计划"), f);
        // 取该周整列区间 + MATCH 行号，而不是钉死 G$17
        assertTrue(f.contains("INDEX(投产计划!G$5:$G$40,MATCH"), f);
        assertTrue(balanced(f), f);
        assertTrue(f.length() < 8192, "公式不能超长: " + f.length());
    }

    /** 找不到时回退到导出时算出的行，避免整列空白。 */
    @Test
    void fallsBackToOriginalRow() {
        String f = BnFormulaBuilder.planWeekRefByKey(ctx(), "\"机种A\"", "$O5", 17, 1);
        assertTrue(f.startsWith("IFERROR("), "外层 IFERROR 直接兜到回退行: " + f);
        assertTrue(f.endsWith(",投产计划!G$17)"), "回退应指回原行: " + f);
    }

    /** 不套 LET：只算一次 MATCH，不需要中间变量。 */
    @Test
    void noLetWrapper() {
        String f = BnFormulaBuilder.planWeekRefByKey(ctx(), "\"机种A\"", "$O5", 17, 1);
        assertFalse(f.startsWith("LET("), "不需要 LET 缓存行号: " + f);
        assertEqualsOne("IFERROR(", f);
    }

    private static void assertEqualsOne(String token, String f) {
        int n = f.split(java.util.regex.Pattern.quote(token), -1).length - 1;
        assertTrue(n == 1, "期望只有 1 个 " + token + "，实际 " + n + ": " + f);
    }

    /** PCBA 段要容「F 列写 504-xxxx 或写 PCBA」两写。 */
    @Test
    void pcbaAccepts504Prefix() {
        String f = BnFormulaBuilder.planWeekRefByKey(ctx(), "\"机种A\"", "$O5", 17, 1);
        assertTrue(f.contains("504-"), "应兼容 504-* 写法: " + f);
        assertTrue(f.contains("\"PCBA\""), f);
    }

    @Test
    void weekColumnFollowsWeekIndex() {
        String f1 = BnFormulaBuilder.planWeekRefByKey(ctx(), "\"机种A\"", "$O5", 17, 1);
        String f2 = BnFormulaBuilder.planWeekRefByKey(ctx(), "\"机种A\"", "$O5", 17, 3);
        assertTrue(f1.contains("INDEX(投产计划!G$5:$G$40,"), f1);
        assertTrue(f2.contains("INDEX(投产计划!I$5:$I$40,"), "第3周应取 I 列: " + f2);
        assertFalse(f1.equals(f2));
    }
}
