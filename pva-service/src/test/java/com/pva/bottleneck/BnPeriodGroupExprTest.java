package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 分机种表：分配类型（瓶颈分配 / 光学投产-DP）由本表日期动态推导，
 * 而不是导出时写死——这样在本表左侧删/插周列后，后面的月份会自动重排。
 */
class BnPeriodGroupExprTest {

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
    void groupExprRecognizesWeekAndMonthOrder() {
        // 本表第 3 个周期列（W=23 起算 → Y=25）
        String f = BnFormulaBuilder.periodGroupExpr("Y$2", "$W$2", 3);
        // 周区间判定：表头含反引号
        assertTrue(f.contains("FIND(\"`\""), f);
        // 月份序号：从 A 列数到本列的数值表头个数（起点固定 A，删列不会 #REF!）
        assertTrue(f.contains("COUNTIF($A$2:Y$2,\">0\")"), "应从 A 列数到本列: " + f);
        // 三个月分界
        assertTrue(f.contains("<=3"), f);
        assertTrue(f.contains("瓶颈分配-物料"), f);
        assertTrue(f.contains("光学投产-DP"), f);
        assertTrue(balanced(f), f);
        // 不能含易失函数（会拖慢重算）
        assertFalse(f.contains("OFFSET("), "不应使用易失函数 OFFSET: " + f);
        assertFalse(f.contains("INDIRECT("), f);
    }

    @Test
    void groupExprUsesGivenMonthLimit() {
        String f = BnFormulaBuilder.periodGroupExpr("AD$2", "$W$2", 4);
        assertTrue(f.contains("<=4"), f);
    }

    /** 首列本身：区间退化为 $A$2:W$2，仍能算出「第几个月」。 */
    @Test
    void groupExprWorksOnFirstColumn() {
        String f = BnFormulaBuilder.periodGroupExpr("W$2", "$W$2", 3);
        assertTrue(f.contains("COUNTIF($A$2:W$2,\">0\")"), f);
        assertTrue(balanced(f), f);
    }

    /** 分机种表的周列公式必须带动态类型推导，不能再依赖投产计划第 1 行写死文字。 */
    @Test
    void modelDemandUsesDynamicGroup() {
        BnExportContext ctx = BnExportContext.testInstance(new BnExportBounds(30, 20, 400, 1, 1, 40),
                java.util.List.of("9/22`9/30"), BnRdDemandSheetLayout.demandSummarySample());
        String f = BnFormulaBuilder.modelDemandWeek(ctx, null, BnOutLayout.COL_WEEK_START, BnOutLayout.ROW_HDR,
                "$Q4", "$I4", "9/22`9/30");
        assertTrue(f.contains("光学投产-DP"), "应含动态推导出的类型: " + f);
        assertTrue(f.contains("瓶颈分配-物料"), f);
        assertFalse(f.contains("投产计划!$G$1"), "不应再引用投产计划第1行取类型: " + f);
        assertTrue(balanced(f), f);
    }
}
