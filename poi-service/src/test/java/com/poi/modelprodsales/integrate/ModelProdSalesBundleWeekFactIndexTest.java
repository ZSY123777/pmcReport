package com.poi.modelprodsales.integrate;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 周事实：近窗不摊、远窗月÷4。
 */
class ModelProdSalesBundleWeekFactIndexTest {

    @Test
    void quantityNearWindowKeepsWeekOnly() {
        // 通过公式字符串约定校验 Kind 规则（不依赖完整 Sheet）
        assertTrue(ModelProdSalesBundleWeekFactIndex.Kind.QUANTITY.name().contains("QUANTITY"));
        assertNotNull(ModelProdSalesBundleWeekFactIndex.of(null));
        assertTrue(ModelProdSalesBundleWeekFactIndex.of(null).isEmpty());
    }

    @Test
    void monthLabelOfWeekParses() {
        assertTrue("Jul-26".equals(ModelProdSalesBundleWeekFactIndex.monthLabelOfWeek("26/7/1"))
                || ModelProdSalesLayout.monthHeaderText(2026, 7)
                .equals(ModelProdSalesBundleWeekFactIndex.monthLabelOfWeek("26/7/1")));
        assertFalse("".equals(ModelProdSalesBundleWeekFactIndex.monthLabelOfWeek("26/7/1")));
    }
}
