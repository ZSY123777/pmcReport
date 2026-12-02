package com.poi.modelprodsales;

import com.poi.mtrpart.MtrProjectMirrorService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesHeaderNamesTest {

    @AfterEach
    void reset() {
        ModelProdSalesHeaderNames.install(null);
        ModelProdSalesHeaderNames.installScopes(null);
    }

    @Test
    void builtinOldNamesMapToCurrent() {
        assertEquals("量产PC", ModelProdSalesHeaderNames.canonical("厂区-DP"));
        assertEquals("未清销售PO", ModelProdSalesHeaderNames.canonical("未清销售PC"));
        assertEquals("PIC版本", ModelProdSalesHeaderNames.canonical("PIC 版本"));
        assertEquals("项目号", ModelProdSalesHeaderNames.canonical("项目代码"));
        assertEquals("机种-DP/MRP", ModelProdSalesHeaderNames.canonical("机种"));
    }

    @Test
    void projectInfoFieldsFollowRenamedHeaderOrder() {
        Map<String, String> former = new LinkedHashMap<String, String>();
        former.put("大机种", "小机种");
        ModelProdSalesHeaderNames.install(former);
        LinkedHashMap<String, String> stored = new LinkedHashMap<String, String>();
        stored.put("部门", "一厂");
        stored.put("大机种", "X1");
        Map<String, String> aligned = ModelProdSalesUserSuiteService.alignFields(
                stored, new String[] { "小机种", "部门" });
        assertEquals(Arrays.asList("小机种", "部门"), new java.util.ArrayList<String>(aligned.keySet()));
        assertEquals("X1", aligned.get("小机种"));
        assertEquals("一厂", aligned.get("部门"));
        assertEquals("小机种", ModelProdSalesHeaderNames.currentLabels().get("大机种"));
        assertEquals("项目号", ModelProdSalesHeaderNames.currentLabels().get("项目号"));
    }

    @Test
    void renamedHeaderStillMatchesOldSheet() {
        Map<String, String> former = new LinkedHashMap<String, String>();
        former.put("PIC版本", "版本号");
        former.put("PIC 版本", "版本号");
        ModelProdSalesHeaderNames.install(former);
        assertEquals("版本号", ModelProdSalesHeaderNames.canonical("PIC版本"));
        assertEquals("版本号", ModelProdSalesHeaderNames.canonical("PIC 版本"));
        assertTrue(ModelProdSalesHeaderNames.same("版本号", "PIC版本"));
        Map<String, Integer> cols = new HashMap<String, Integer>();
        cols.put("PIC版本", 18);
        assertEquals(Integer.valueOf(18), ModelProdSalesConstants.findHeaderCol(cols, "版本号"));
    }

    @Test
    void olderAliasFollowsALaterRename() {
        Map<String, String> former = new LinkedHashMap<String, String>();
        former.put("量产PC", "量产厂");
        ModelProdSalesHeaderNames.install(former);
        assertEquals("量产厂", ModelProdSalesHeaderNames.canonical("厂区-DP"));
        assertEquals("厂区-DP\n量产PC", ModelProdSalesHeaderMetaSupport.appendFormer("厂区-DP", "量产PC", "量产厂"));
    }

    @Test
    void eachHeaderSetKeepsItsOwnName() {
        Map<String, Map<String, String>> scopes = new LinkedHashMap<String, Map<String, String>>();
        Map<String, String> master = new LinkedHashMap<String, String>();
        master.put("大机种", "小机种");
        scopes.put("master", master);
        ModelProdSalesHeaderNames.installScopes(scopes);
        assertEquals("小机种", ModelProdSalesHeaderNames.canonical("master", "大机种"));
        assertEquals("大机种", ModelProdSalesHeaderNames.canonical("plant", "大机种"));
        assertTrue(ModelProdSalesHeaderNames.same("大机种", "小机种"));
        LinkedHashMap<String, String> stored = new LinkedHashMap<String, String>();
        stored.put("小机种", "1.6T OSFP");
        stored.put("项目号", "500603-2");
        assertEquals("1.6T OSFP", MtrProjectMirrorService.suiteValue(stored, "大机种"));
        assertEquals("500603-2", MtrProjectMirrorService.suiteValue(stored, "项目号"));
    }

    @Test
    void columnOrderFollowsConfiguredHeadersAndKeepsScopeOnlyColumns() {
        List<String> plant = Arrays.asList("客户", "部门", "速率", "倍数", "类别");
        assertEquals(Arrays.asList("客户", "部门", "速率", "倍数"),
                ModelProdSalesHeaderMetaSupport.alignHeaderOrder(
                        Arrays.asList("部门", "速率", "客户", "倍数"), plant));
        assertEquals(Arrays.asList("客户", "部门", "速率", "倍数", "业务分类"),
                ModelProdSalesHeaderMetaSupport.alignHeaderOrder(
                        Arrays.asList("部门", "速率", "客户", "倍数", "业务分类"), plant));
    }
}
