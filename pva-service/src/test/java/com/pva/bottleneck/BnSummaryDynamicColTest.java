package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 汇总表（需求汇总/瓶颈汇总）的周列公式必须<b>按日期动态找 RD 列</b>，不能写死列字母。
 * 否则用户在 RD总需求 里删掉一列（AT 变 AU）后，公式仍指向原列取不到数。
 */
class BnSummaryDynamicColTest {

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
    void summaryWeekUsesDynamicColumnLookup() {
        String f = BnFormulaBuilder.summaryDemandWeekForPnRange(ctx(), "$N8", "$D$8:$D$8",
                BnDemandSummaryValues.GROUP_BN_ALLOC, "T$8");
        // 按分配类型 + 日期表头匹配列
        assertTrue(f.contains("MATCH(1,INDEX"), f);
        assertTrue(f.contains("\"瓶颈分配-物料\""), f);
        assertTrue(f.contains("T$8"), "应使用本列表头做匹配: " + f);
        // 整片周期区 + INDEX(...,0,c)，而不是单列写死
        assertTrue(f.contains("INDEX("), f);
        assertTrue(f.contains(",0,c)"), f);
        assertTrue(balanced(f), f);
        assertTrue(f.length() < 8192, "公式不能超长: " + f.length());
    }

    /** 不能出现 {@code RD总需求!$AT$3:$AT$11546} 这种固化单列。 */
    @Test
    void summaryWeekHasNoHardcodedSingleColumn() {
        String f = BnFormulaBuilder.summaryDemandWeekForPnRange(ctx(), "$N8", "$D$8:$D$8",
                BnDemandSummaryValues.GROUP_BN_ALLOC, "T$8");
        assertFalse(java.util.regex.Pattern
                        .compile("RD总需求!\\$[A-Z]+\\$\\d+:\\$[A-Z]+\\$\\d+")
                        .matcher(f).find()
                        && !f.contains(",0,c)"),
                "不应写死单列引用: " + f);
    }

    @Test
    void summaryOpticalDpAlsoDynamic() {
        String f = BnFormulaBuilder.summaryDemandWeekForPnRange(ctx(), "$N10", "$D$8:$D$8",
                BnDemandSummaryValues.GROUP_OPTICAL_DP, "T$8");
        assertTrue(f.contains("\"光学投产-DP\""), f);
        assertTrue(f.contains(",0,c)"), f);
        assertTrue(balanced(f), f);
    }

    /** 多料号（大替代组）走 SUMPRODUCT，同样套在动态列上。 */
    @Test
    void summaryRangeUsesSumproductOnDynamicColumn() {
        String f = BnFormulaBuilder.summaryDemandWeekForPnRange(ctx(), "$N8", "$D$8:$D$12",
                BnDemandSummaryValues.GROUP_BN_ALLOC, "T$8");
        assertTrue(f.contains("SUMPRODUCT(SUMIFS(INDEX("), f);
        assertTrue(balanced(f), f);
    }
}
