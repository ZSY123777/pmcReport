package com.pva.materialplan;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 大替代组算法单测：并查集求互替组（A↔B、B↔C ⇒ A/B/C 同组）+ 库存堆龄排优先级。
 */
class AltGroupLargeServiceTest {

    @Test
    void transitiveAlternatesFormOneGroup() throws Exception {
        // A~B 互替、B~C 互替（通过 alt-x / alt-y 两条边以 B 相连）⇒ A/B/C 同属一个大替代组
        AltGroupLargeService.UnionFind uf = new AltGroupLargeService.UnionFind();
        uf.add("A");
        uf.add("B");
        uf.add("C");
        uf.union("A", "B");
        uf.union("B", "C");

        assertEquals(uf.find("A"), uf.find("B"));
        assertEquals(uf.find("B"), uf.find("C"));
        assertEquals(uf.find("A"), uf.find("C"), "A 与 C 应传递连通");
    }

    @Test
    void unrelatedPartsStaySeparate() throws Exception {
        AltGroupLargeService.UnionFind uf = new AltGroupLargeService.UnionFind();
        uf.add("A");
        uf.add("B");
        uf.add("X");
        uf.union("A", "B");

        assertEquals(uf.find("A"), uf.find("B"));
        assertEquals(false, uf.find("A").equals(uf.find("X")), "X 不参与任何替代 → 独立成组");
    }

    @Test
    void olderStockWinsHigherPriority() throws Exception {
        // 老料（>365 天库存多）应排在前面 → 优先级 1
        AltGroupLargeService.Aging old = new AltGroupLargeService.Aging();
        old.add(0, new BigDecimal("12588"));       // >365 天
        old.add(1, new BigDecimal("168000"));

        AltGroupLargeService.Aging fresh = new AltGroupLargeService.Aging();
        fresh.add(0, BigDecimal.ZERO);             // 无 >365 天
        fresh.add(1, new BigDecimal("500000"));

        Method m = AltGroupLargeService.class.getDeclaredMethod(
                "compareAging", AltGroupLargeService.Aging.class, AltGroupLargeService.Aging.class);
        m.setAccessible(true);
        int cmp = ((Integer) m.invoke(null, old, fresh)).intValue();

        // 降序：old（>365 多）应排在前 → 比较结果为负
        assertEquals(true, cmp < 0, "老料排前（compareAging 返回负数）");
    }

    @Test
    void tieBreaksByNextAgingBucket() throws Exception {
        // >365 都为 0，则比 181~360：多的排前
        AltGroupLargeService.Aging a = new AltGroupLargeService.Aging();
        a.add(0, BigDecimal.ZERO);
        a.add(1, new BigDecimal("100"));

        AltGroupLargeService.Aging b = new AltGroupLargeService.Aging();
        b.add(0, BigDecimal.ZERO);
        b.add(1, new BigDecimal("900"));

        Method m = AltGroupLargeService.class.getDeclaredMethod(
                "compareAging", AltGroupLargeService.Aging.class, AltGroupLargeService.Aging.class);
        m.setAccessible(true);
        int cmp = ((Integer) m.invoke(null, a, b)).intValue();

        assertEquals(true, cmp > 0, "181~360 更多的排前（返回正数）");
    }

    @Test
    void purchaseAdviceSkipsOrderForTopOldStock() throws Exception {
        AltGroupLargeService.Aging aged = new AltGroupLargeService.Aging();
        aged.add(0, new BigDecimal("12588"));
        aged.stockQty = new BigDecimal("363588");

        AltGroupLargeService.Aging empty = new AltGroupLargeService.Aging();

        Method m = AltGroupLargeService.class.getDeclaredMethod(
                "purchaseAdvice", Integer.class, AltGroupLargeService.Aging.class);
        m.setAccessible(true);

        // 组内优先级 1 且 >365 有库存 → 先消耗不下单
        assertEquals("先消耗旧库存，不下单",
                m.invoke(null, Integer.valueOf(1), aged));
        // 优先级 1 但无任何库存 → 仍需下单
        assertEquals("建议下单", m.invoke(null, Integer.valueOf(1), empty));

        // 有库存但不是老料、也不是优先级 1 → 空建议（够用不必下单）
        AltGroupLargeService.Aging freshWithStock = new AltGroupLargeService.Aging();
        freshWithStock.add(5, new BigDecimal("500"));
        freshWithStock.stockQty = new BigDecimal("500");
        assertEquals("", m.invoke(null, Integer.valueOf(2), freshWithStock));
        // 非优先级 1 且无库存 → 建议下单
        assertEquals("建议下单", m.invoke(null, Integer.valueOf(3), empty));
    }
}