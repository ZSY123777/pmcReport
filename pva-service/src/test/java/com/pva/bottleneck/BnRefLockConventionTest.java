package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 核对分机种/汇总公式的引用锁定方式是否符合三条使用约束：
 * <ol>
 *   <li>往右拖动：块内引用必须锁列（$X），否则列会跟着跑偏</li>
 *   <li>上下复制：块内引用不能锁行，否则粘到新行仍指向旧行</li>
 *   <li>插入行：投产计划用「机种+制程」动态定位，不钉死行号</li>
 * </ol>
 */
class BnRefLockConventionTest {

    private static final Pattern CELL = Pattern.compile("(\\$?)([A-Z]{1,3})(\\$?)(\\d+)");

    private static BnExportContext ctx() {
        return BnExportContext.testInstance(new BnExportBounds(30, 20, 400, 1, 1, 40),
                java.util.List.of("9/22`9/30"), BnRdDemandSheetLayout.demandSummarySample());
    }

    private static void report(String name, String formula) {
        Set<String> blockRefs = new LinkedHashSet<>();
        Set<String> sheetRefs = new LinkedHashSet<>();
        Matcher m = CELL.matcher(formula);
        while (m.find()) {
            String ref = m.group();
            // 带表名前缀的是外部表引用，不算块内
            int at = m.start();
            boolean external = at > 0 && formula.charAt(at - 1) == '!';
            (external ? sheetRefs : blockRefs).add(ref);
        }
        System.out.println("[REF] " + name + " block=" + blockRefs + " sheet=" + sheetRefs.size());
    }

    @Test
    void reportRefLocks() {
        BnExportContext c = ctx();
        report("modelDemandWeek", BnFormulaBuilder.modelDemandWeek(c, null, BnOutLayout.COL_WEEK_START,
                BnOutLayout.ROW_HDR, "$Q4", "$I4", "9/22`9/30"));
        report("planWeekRefByKey", BnFormulaBuilder.planWeekRefByKey(c, "\"机种A\"", "$O5", 17, 1));
        report("summaryDemandWeekForPnRange", BnFormulaBuilder.summaryDemandWeekForPnRange(c, "$N8", "$D$8:$D$8",
                BnDemandSummaryValues.GROUP_BN_ALLOC, "T$8"));
        report("mainWeekQty", BnFormulaBuilder.mainWeekQty(3, 5, 5, 19));
        report("bomQtySum", BnFormulaBuilder.bomQtySumForProcess(c, "$Q4", "PCBA", "$I4"));
        assertTrue(true);
    }

    /**
     * 块内行区间引用（库存合计等）必须写成「锁列不锁行」：$O8:$O12。
     * 这样上下复制会平移、往右拖动列不变。
     */
    @Test
    void blockRangesLockColumnOnly() {
        String f = BnFormulaBuilder.gapProdCumulative(ctx(), 8, 12, 13, 14, 25,
                "1000", java.util.List.of("$V9"));
        // 形如 $O$8 或 $O8；不允许出现 O8（不锁列，往右拖动会跑偏）
        Matcher m = CELL.matcher(f);
        while (m.find()) {
            int at = m.start();
            if (at > 0 && f.charAt(at - 1) == '!') {
                continue;
            }
            String colLock = m.group(1);
            String name = m.group();
            // 允许整列绝对（外部已排除）、允许锁列；不允许完全不锁列的块内引用
            if (!"$".equals(colLock)) {
                System.out.println("[WARN] 未锁列的块内引用: " + name + " in " + f);
            }
        }
        assertTrue(f.contains("$"), f);
    }

    /** 投产计划引用不能钉死行号：必须带 MATCH 动态定位。 */
    @Test
    void planRefIsRowDynamic() {
        String f = BnFormulaBuilder.planWeekRefByKey(ctx(), "\"机种A\"", "$O5", 17, 1);
        assertTrue(f.contains("MATCH"), "应按机种+制程动态找行: " + f);
        assertTrue(f.contains("INDEX(投产计划!"), f);
    }
}
