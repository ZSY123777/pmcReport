package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 投产缺口要加「累计到料计划」，订单缺口<b>不</b>加。
 *
 * <pre>
 * 投产缺口 = 库存(RD+MFG) + 累计到料 − 累计需求
 * 订单缺口 = 库存(RD+MFG) + 未清 + OPR − 累计需求      ← 不含到料
 * </pre>
 *
 * <p>累计到料必须是<b>动态</b>的：从首周累加到公式所在列，不写死周列字母，
 * 删掉任意时间列后仍自适应。</p>
 */
class BnGapArrivalTest {

    private static BnExportContext ctx() {
        return BnExportContext.testInstance(new BnExportBounds(10, 10, 10, 10, 10, 10),
                java.util.List.of("W1"));
    }

    /** 投产缺口公式里应出现「累计到料」项。 */
    @Test
    void prodGapIncludesCumulativeArrival() {
        // mainRow=5, otherRow=7, arrRow=8, ordRow=9
        String f = BnFormulaBuilder.gapProdCumulative(ctx(), 5, 7, 8, 9, 30, "5000",
                java.util.List.of("$U5", "$U6"));
        assertTrue(f.contains("INDEX(8:8"), "应含到料行(第8行)的累计求和: " + f);
        assertTrue(f.contains("COLUMN()"), "到料累计应动态定位当前列: " + f);
        assertTrue(f.contains("-"), "仍要有减累计需求: " + f);
    }

    /** 订单缺口公式里<b>不能</b>出现到料行累计。 */
    @Test
    void ordGapExcludesArrival() {
        String f = BnFormulaBuilder.gapOrdCumulative(ctx(), 5, 7, 8, 9, 30, "5000",
                java.util.List.of("$U5", "$U6"));
        assertFalse(f.contains("INDEX(8:8"), "订单缺口不能加到料行(第8行): " + f);
    }

    /** 到料累计必须是动态区间：用 COLUMN() 锚定，不能写死 W/AU 这类列字母做区间终点。 */
    @Test
    void arrivalCumIsDynamicNotHardcoded() {
        String f = BnFormulaBuilder.gapProdCumulative(ctx(), 5, 7, 8, 9, 30, "5000",
                java.util.List.of("$U5"));
        // 形如 SUM(INDEX(8:8,1,COLUMN($V$2)+1):INDEX(8:8,1,COLUMN()))
        assertTrue(f.matches("(?s).*SUM\\(INDEX\\(8:8,1,COLUMN\\(\\$V\\$2\\)\\+1\\):INDEX\\(8:8,1,COLUMN\\(\\)\\)\\).*"),
                "到料累计应为动态区间: " + f);
        // 不应出现写死的周列区间（如 $W8:$AU8）
        assertFalse(f.matches("(?s).*\\$[A-Z]{1,2}8:\\$[A-Z]{1,2}8.*"),
                "不能写死到料列区间: " + f);
    }

    /** 投产缺口的整体结构：库存项 + 到料累计 − 需求累计。 */
    @Test
    void prodGapStructure() {
        String f = BnFormulaBuilder.gapProdCumulative(ctx(), 5, 7, 8, 9, 30, "5000",
                java.util.List.of("$U5"));
        int arriveIdx = f.indexOf("INDEX(8:8");
        int minusIdx = f.indexOf('-' , arriveIdx);
        assertTrue(arriveIdx > 0, "应有到料项: " + f);
        assertTrue(minusIdx > arriveIdx, "到料项在减号(需求)之前: " + f);
    }
}
