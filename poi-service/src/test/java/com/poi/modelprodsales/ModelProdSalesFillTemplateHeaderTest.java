package com.poi.modelprodsales;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesFillTemplateHeaderTest {

    @AfterEach
    void clearAliases() {
        ModelProdSalesHeaderNames.install(Collections.<String, String>emptyMap());
        ModelProdSalesHeaderNames.installScopes(Collections.<String, Map<String, String>>emptyMap());
    }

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

    @Test
    void crossLinkAliasMatchesFillStoredNameToMaster() {
        Map<String, String> cross = new LinkedHashMap<String, String>();
        cross.put("小机种", "大机种");
        ModelProdSalesHeaderNames.install(cross);
        assertTrue(ModelProdSalesHeaderNames.same("小机种", "大机种"));
    }
}
