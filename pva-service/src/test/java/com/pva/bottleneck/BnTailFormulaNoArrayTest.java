package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 尾部列不得使用 {@code t="array"} 数组公式。
 *
 * <p><b>损坏原因</b>：尾部指标列被纵向合并（{@code mergeCell AV5:AV10}），
 * 而 Excel 不允许合并单元格内使用 {@code t="array"} 数组公式。
 * 打开文件时会报「已删除的记录: /xl/worksheets/sheet12.xml 部分的 公式」，
 * 把整条公式丢掉。</p>
 */
class BnTailFormulaNoArrayTest {

    @Test
    void tailColumnsAreNeverArray() {
        for (int off = 0; off <= BnOutLayout.TAIL_COLUMN_COUNT; off++) {
            assertFalse(BnTailFormulaBuilder.isArrayTailColumn(off),
                    "尾部列 offset=" + off + " 不能标记为数组公式（会被合并单元格冲突删掉）");
        }
    }

    /** 缺料天数改成普通公式：不含 IF( 嵌套数组写法也能算，且无 CSE。 */
    @Test
    void gapDaysUsesPlainFormula() {
        String f = BnTailFormulaBuilder.gapDays(5, 14, 12);
        assertTrue(f.contains("SUMPRODUCT(MIN("), "应使用 SUMPRODUCT 包裹 MIN 实现数组求值: " + f);
        assertFalse(f.startsWith("MIN(IF("), "不能再用需要 CSE 的 MIN(IF(...)) 形式: " + f);
        // 天数行区间随周数变化（12 周 → W..AH）
        assertTrue(f.contains("$W$1:$AH$1"), "应读第 1 行天数区间: " + f);
    }

    /** 其他尾部公式本来就是普通公式（SUMPRODUCT / 四则运算）。 */
    @Test
    void otherTailFormulasArePlain() {
        String proj = BnTailFormulaBuilder.projLtDemand(5, 10, 12);
        String total = BnTailFormulaBuilder.totalLtDemand(5, 10, 12);
        assertTrue(proj.startsWith("SUMPRODUCT("), proj);
        assertTrue(total.startsWith("SUMPRODUCT("), total);
    }
}
