package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 分机种/汇总周列公式的「往右拖动」行为。
 *
 * <p>公式里的本列表头必须是<b>列相对、行锁</b>（{@code W$2}）：
 * 拖动到下一列时要自动变成 {@code X$2} 去取下一周。写成 {@code $W$2}（全绝对）
 * 会把表头钉死在第 1 周，整行数值全算成同一周——这是用户实测发现的问题。</p>
 */
class BnDragAcrossColumnsTest {

    private static BnExportContext ctx() {
        return BnExportContext.testInstance(new BnExportBounds(30, 20, 400, 1, 1, 40),
                List.of("9/22`9/30"), BnRdDemandSheetLayout.demandSummarySample());
    }

    /** 每列生成的公式必须各自指向本列表头，且不带绝对列锁。 */
    @Test
    void headerRefIsColumnRelative() {
        BnExportContext c = ctx();
        int first = BnOutLayout.COL_WEEK_START;
        String f1 = BnFormulaBuilder.modelDemandWeek(c, null, first, BnOutLayout.ROW_HDR,
                "$Q4", "$I4", "9/22`9/30");
        String f2 = BnFormulaBuilder.modelDemandWeek(c, null, first + 1, BnOutLayout.ROW_HDR,
                "$Q4", "$I4", "9/22`9/30");
        String col1 = BnExcelRef.colLetter(first);
        String col2 = BnExcelRef.colLetter(first + 1);

        // 表头引用：列相对 W$2（不能是 $W$2）
        assertTrue(f1.contains(col1 + "$" + BnOutLayout.ROW_HDR), f1);
        assertFalse(f1.contains("$" + col1 + "$" + BnOutLayout.ROW_HDR),
                "本列表头不能锁列，否则往右拖动仍取第1周: " + f1);
        // 下一列公式应变成 X$2
        assertTrue(f2.contains(col2 + "$" + BnOutLayout.ROW_HDR), f2);
        assertFalse(f1.equals(f2), "每列公式应各自指向本列表头");
    }

    /** 月份计数的区间：起点锁 A 列，终点是列相对的本列 —— 拖动/删列都能自适应。 */
    @Test
    void monthCountRangeIsHalfRelative() {
        String f = BnFormulaBuilder.periodGroupExpr("W$2", "$W$2", 3);
        assertTrue(f.contains("$A$2:W$2"), "起点锁A、终点相对本列: " + f);
        assertFalse(f.contains("$A$2:$W$2"), "终点不能锁列: " + f);
    }

    /** 「其他机种」行同样要按列相对取表头。 */
    @Test
    void otherModelRowIsAlsoColumnRelative() {
        BnExportContext c = ctx();
        int first = BnOutLayout.COL_WEEK_START;
        String f = BnFormulaBuilder.modelOtherDemandWeek(c, first, BnOutLayout.ROW_HDR, "$Q4", "$I5");
        String col = BnExcelRef.colLetter(first);
        assertTrue(f.contains(col + "$" + BnOutLayout.ROW_HDR), f);
        assertFalse(f.contains("$" + col + "$" + BnOutLayout.ROW_HDR), f);
    }
}
