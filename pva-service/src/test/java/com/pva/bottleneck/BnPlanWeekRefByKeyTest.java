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
        assertTrue(f.contains("INDEX(投产计划!$H$5:$CB$40,MATCH"), f);
        assertTrue(f.contains("MATCH(W$2,投产计划!$H$4:$CB$4,0)"), "应用本表第2行日期对投产计划表头: " + f);
        assertTrue(balanced(f), f);
        assertTrue(f.length() < 8192, "公式不能超长: " + f.length());
    }

    /** 投产计划删掉这一周时对不上，填 0，不再指回原来的固定列。 */
    @Test
    void missingDateIsZero() {
        String f = BnFormulaBuilder.planWeekRefByKey(ctx(), "\"机种A\"", "$O5", 17, 1);
        assertTrue(f.startsWith("IFERROR("), f);
        assertTrue(f.endsWith(",0)"), "对不上日期应为 0: " + f);
        assertFalse(f.contains("投产计划!H$17"), f);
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

    /** 组头是 PCBA 子板时，按项目列原文去对投产计划，不能写成 U648="PCBA"。 */
    @Test
    void pcbaVariantMatchesHeaderText() {
        String f = BnFormulaBuilder.planWeekRefByKey(ctx(), "\"机种A\"", "$U648", 17, 1);
        assertTrue(f.contains("$F$5:$F$40=$U648"), "应按组头项目原文匹配制程: " + f);
        assertFalse(f.contains("\"PCBA\""), "不能把 PCBA 子板当成 PCBA: " + f);
        assertTrue(balanced(f), f);
    }

    /** 组头仍是 PCBA 时，投产计划 F 列写 504-xxxx 也要能对上。 */
    @Test
    void classicPcbaHeaderStillAccepts504() {
        String f = BnFormulaBuilder.planWeekRefByKey(ctx(), "\"机种A\"", "$U3", "PCBA", 17, 1);
        assertTrue(f.contains("504-"), f);
        assertTrue(f.contains("\"PCBA\""), f);
        assertTrue(balanced(f), f);
    }

    @Test
    void weekColumnFollowsWeekIndex() {
        String f1 = BnFormulaBuilder.planWeekRefByKey(ctx(), "\"机种A\"", "$O5", 17, 1);
        String f2 = BnFormulaBuilder.planWeekRefByKey(ctx(), "\"机种A\"", "$O5", 17, 3);
        assertTrue(f1.contains("MATCH(W$2,投产计划!$H$4:$CB$4,0)"), f1);
        assertTrue(f2.contains("MATCH(Y$2,投产计划!$H$4:$CB$4,0)"), "第3周应看本列第2行日期: " + f2);
        assertFalse(f1.equals(f2));
    }
}
