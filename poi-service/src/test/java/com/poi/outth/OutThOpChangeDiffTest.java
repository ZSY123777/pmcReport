package com.poi.outth;

import com.poi.service.impl.OutThFormOperations;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutThOpChangeDiffTest {

    @Test
    void diffBusiness_reportsChangedFieldsOnly() {
        Map<String, Object> before = new java.util.LinkedHashMap<>();
        before.put("model", "A-1");
        before.put("quantityPc", "10");
        before.put("remark", "");
        Map<String, Object> after = new java.util.LinkedHashMap<>();
        after.put("model", "A-1");
        after.put("quantityPc", "20");
        after.put("remark", "加急");

        List<String> bits = OutThOpChangeDiff.diffBusiness(before, after);
        assertEquals(2, bits.size());
        assertTrue(bits.get(0).contains("数量（PC）"));
        assertTrue(bits.get(0).contains("「10」→「20」"));
        assertTrue(bits.get(1).contains("备注"));
        assertTrue(bits.get(1).contains("（空）"));
        assertTrue(bits.get(1).contains("加急"));

        List<String> scoped = OutThOpChangeDiff.prefixScope(
                OutThOpChangeDiff.lineScope("A-1", 2), bits);
        assertEquals(2, scoped.size());
        assertTrue(scoped.get(0).startsWith("【料号 A-1 · 第2行】"));
    }

    @Test
    void buildDetail_joinsSummaryAndChanges() {
        String detail = OutThOpChangeDiff.buildDetail("修改物料：料号 A-1",
                List.of("数量（PC）：「10」→「20」"));
        assertEquals("修改物料：料号 A-1；数量（PC）：「10」→「20」", detail);
    }

    @Test
    @SuppressWarnings("unchecked")
    void parseChanges_splitsSameModelIntoSeparateGroups() throws Exception {
        Method m = OutThFormOperations.class.getDeclaredMethod("parseChangesFromDetail", String.class);
        m.setAccessible(true);
        String detail = "保存单据；改明细「500-2654」：紧急程度：「一般」→「中」；"
                + "改明细「500-2654」：紧急程度：「中」→「高」；出苏州日期：「2026/09/11」→「2026/09/25」";
        List<Map<String, Object>> changes = (List<Map<String, Object>>) m.invoke(null, detail);
        assertEquals(3, changes.size());
        assertEquals("料号 500-2654 · 第1处", changes.get(0).get("scope"));
        assertEquals("紧急程度", changes.get(0).get("label"));
        assertEquals("料号 500-2654 · 第2处", changes.get(1).get("scope"));
        assertEquals("紧急程度", changes.get(1).get("label"));
        // 无前缀字段归属上一处（第2处）
        assertEquals("料号 500-2654 · 第2处", changes.get(2).get("scope"));
        assertEquals("出苏州日期", changes.get(2).get("label"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void parseChanges_keepsRowNumberGroups() throws Exception {
        Method m = OutThFormOperations.class.getDeclaredMethod("parseChangesFromDetail", String.class);
        m.setAccessible(true);
        String detail = "保存单据；【料号 500-2654 · 第1行】紧急程度：「中」→「高」；"
                + "【料号 500-2654 · 第2行】紧急程度：「一般」→「中」";
        List<Map<String, Object>> changes = (List<Map<String, Object>>) m.invoke(null, detail);
        assertEquals(2, changes.size());
        assertEquals("料号 500-2654 · 第1行", changes.get(0).get("scope"));
        assertEquals("料号 500-2654 · 第2行", changes.get(1).get("scope"));
    }
}
