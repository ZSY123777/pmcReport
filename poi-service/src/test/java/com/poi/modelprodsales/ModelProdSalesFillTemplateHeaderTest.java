package com.poi.modelprodsales;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

class ModelProdSalesFillTemplateHeaderTest {

    @Test
    void sameLinkUsesProjectHeaderName() {
        String[] out = ModelProdSalesHeaderMetaSupport.overlayByLink(
                new String[] {"部门", "小机种", "类别"},
                new String[] {"部门", "大机种", "业务分类"},
                new String[] {"部门", "大机种"},
                new String[] {"部门", "大机种"});
        assertArrayEquals(new String[] {"部门", "大机种", "类别"}, out);
    }

    @Test
    void columnWithoutProjectLinkKeepsFillName() {
        String[] out = ModelProdSalesHeaderMetaSupport.overlayByLink(
                new String[] {"小机种", "类别"},
                new String[] {"", "业务分类"},
                new String[] {"大机种"},
                new String[] {"大机种"});
        assertArrayEquals(new String[] {"小机种", "类别"}, out);
    }
}
