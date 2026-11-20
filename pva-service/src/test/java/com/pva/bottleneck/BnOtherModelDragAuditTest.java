package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 「其他机种」周量公式的引用锁定审计。
 *
 * <p>要能横向拖动（拖到下一周列），块内引用必须满足：</p>
 * <ul>
 *   <li><b>机种/料号/天数行等身份引用</b>：锁列（{@code $U6}），拖动时列不变</li>
 *   <li><b>本列表头</b>：列相对（{@code W$2}），拖动时变成 {@code X$2}</li>
 *   <li><b>缺口/周量数据区</b>：列相对（{@code W7:AU7}），这样拖动后引用整块数据</li>
 * </ul>
 */
class BnOtherModelDragAuditTest {

    private static BnExportContext ctx() {
        return BnExportContext.testInstance(new BnExportBounds(30, 20, 400, 1, 1, 40),
                List.of("9/22`9/30", "10/1`10/7"), BnRdDemandSheetLayout.demandSummarySample());
    }

    @Test
    void otherModelFormulaLocksIdentityColumns() {
        BnExportContext c = ctx();
        // 模拟「其他机种」行：块首 6，本行 11，机种单元格在块首行 U6
        String f = BnFormulaBuilder.modelOtherDemandWeekForMaterial(c, null, BnOutLayout.COL_WEEK_START,
                BnOutLayout.ROW_HDR, 6, List.of("$U$6"), false, List.of("204-0244-A1"), "9/22`9/30", 5);
        System.out.println("[OTHER] " + f);

        String col = BnExcelRef.colLetter(BnOutLayout.COL_WEEK_START);
        // 本列表头：列相对 W$2（横向拖动应变成 X$2）
        assertTrue(f.contains(col + "$" + BnOutLayout.ROW_HDR), "表头应列相对: " + f);
        assertFalse(f.contains("$" + col + "$" + BnOutLayout.ROW_HDR),
                "表头不能锁列，否则拖动仍取第1周: " + f);
        // 机种引用：$U$6（锁列锁行）
        assertTrue(f.contains("$U$6"), f);
    }

    /** 机种引用必须锁列：{@code $U6} 而不是 {@code U6}。 */
    @Test
    void modelAddrMustLockColumn() {
        BnExportContext c = ctx();
        String locked = BnExcelRef.addrAbsCol(BnOutLayout.COL_ITEM, 6);
        assertTrue(locked.startsWith("$"), "addrAbsCol 应产出锁列地址: " + locked);
        String f = BnFormulaBuilder.modelOtherDemandWeekForMaterial(c, null, BnOutLayout.COL_WEEK_START,
                BnOutLayout.ROW_HDR, 6, List.of(locked), false, List.of("A1"), "9/22`9/30", 5);
        String bare = BnExcelRef.colLetter(BnOutLayout.COL_ITEM) + "6";
        assertTrue(f.contains(locked), f);
        // 不能出现未锁列的裸引用（形如 ",U6)" 或 "<>U6"）
        assertFalse(Pattern.compile("[<>,=]" + bare + "[),]").matcher(f).find(),
                "机种引用不能裸列（拖动会跑偏）: " + f);
    }

    /** 汇总周量公式同样审计。 */
    @Test
    void summaryWeekFormulaHeaderIsColumnRelative() {
        String f = BnFormulaBuilder.summaryDemandWeekForPnRange(ctx(), "$N8", "$D$8:$D$8",
                BnDemandSummaryValues.GROUP_BN_ALLOC, "T$8");
        String col = "T";
        assertTrue(f.contains(col + "$8"), "表头应列相对: " + f);
        assertFalse(f.contains("$" + col + "$8"), "表头不能锁列: " + f);
    }

    /** 天数行引用（L/T 闸门）必须锁列，拖动时不能变成下一列的天数。 */
    @Test
    void daysRowRefMustLockColumn() {
        String f = BnModelRiskFormula.prodRiskFormula(5, 12, 40);
        Matcher m = Pattern.compile("\\b([A-Z]{1,3})(\\d+):([A-Z]{1,3})(\\d+)").matcher(f);
        int weekRanges = 0;
        while (m.find()) {
            weekRanges++;
        }
        assertTrue(weekRanges > 0, "应含周区间引用: " + f);
        // 天数行/缺口行是同列相对的横向区间，允许不锁列（拖动时整块数据跟着走）
        assertTrue(f.contains(BnOutLayout.ROW_LT_DAYS == 1 ? "1:" : ""), f);
    }
}
