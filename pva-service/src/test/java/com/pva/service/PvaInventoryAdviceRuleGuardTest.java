package com.pva.service;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 库存防呆：处理建议=继续使用 时，消耗规则不能是「无法消耗」。
 *
 * <p>三条入口：页面保存 / 页面提交与导入 / 本地 Excel 宏提交。
 * 这里验证后两条共用的校验函数 {@code validateAdviceRuleNotConflict}。</p>
 *
 * <p>关键约束：库里已经存在这种组合的行（202611 有上百行）不能被拦，
 * 否则「提交全部」会被存量数据卡死。</p>
 */
class PvaInventoryAdviceRuleGuardTest {

    @Test
    void newConflictIsRejected() throws Exception {
        // 库内是「待报废 + 正常消耗」，本次改成「继续使用 + 无法消耗」→ 应拦
        Map<String, String> parsed = parsed("继续使用", "无法消耗");
        Map<String, String> db = db("待报废", "正常消耗");
        assertNotNull(invoke(parsed, db, "物料号 M1"), "新改出来的冲突必须拦下");
    }

    @Test
    void legacyConflictIsAllowed() throws Exception {
        // 库内本来就是「继续使用 + 无法消耗」，本次未改这两个字段 → 放行，避免卡死提交全部
        Map<String, String> parsed = parsed("继续使用", "无法消耗");
        Map<String, String> db = db("继续使用", "无法消耗");
        assertNull(invoke(parsed, db, "物料号 M1"), "存量矛盾行不应被拦");
    }

    @Test
    void onlyOneFieldChangedStillCaught() throws Exception {
        // 只把处理建议改成「继续使用」，消耗规则沿用库内「无法消耗」→ 最终状态冲突，应拦
        Map<String, String> parsed = new LinkedHashMap<String, String>();
        parsed.put("处理建议", "继续使用");
        Map<String, String> db = db("待报废", "无法消耗");
        assertNotNull(invoke(parsed, db, "物料号 M1"), "单改处理建议也要按最终状态判断");
    }

    @Test
    void onlyRuleChangedStillCaught() throws Exception {
        // 只把消耗规则改成「无法消耗」，处理建议沿用库内「继续使用」→ 应拦
        Map<String, String> parsed = new LinkedHashMap<String, String>();
        parsed.put("消耗规则", "无法消耗");
        Map<String, String> db = db("继续使用", "缓慢消耗");
        assertNotNull(invoke(parsed, db, "物料号 M1"), "单改消耗规则也要按最终状态判断");
    }

    @Test
    void otherCombinationsPass() throws Exception {
        assertNull(invoke(parsed("继续使用", "正常消耗"), db("待报废", "无法消耗"), "M1"));
        assertNull(invoke(parsed("待报废", "无法消耗"), db("继续使用", "正常消耗"), "M1"));
        assertNull(invoke(parsed("继续使用", "缓慢消耗"), db("待报废", "正常消耗"), "M1"));
    }

    @Test
    void messageExplainsRule() throws Exception {
        String msg = invoke(parsed("继续使用", "无法消耗"), db("待报废", "正常消耗"), "M1");
        assertNotNull(msg);
        assertTrue(msg.contains("继续使用") && msg.contains("无法消耗"), msg);
    }

    private static String invoke(Map<String, String> parsed, Map<String, String> db, String label)
            throws Exception {
        java.lang.reflect.Method m = PvaInventoryEditService.class.getDeclaredMethod(
                "validateAdviceRuleNotConflict", Map.class, Map.class, String.class);
        m.setAccessible(true);
        try {
            return (String) m.invoke(null, parsed, db, label);
        } catch (java.lang.reflect.InvocationTargetException e) {
            Throwable cause = e.getCause();
            // 方法若改成抛异常，也视为「拦下」
            if (cause instanceof IllegalArgumentException) {
                return cause.getMessage();
            }
            throw e;
        }
    }

    private static Map<String, String> parsed(String advice, String rule) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("处理建议", advice);
        m.put("消耗规则", rule);
        return m;
    }

    private static Map<String, String> db(String advice, String rule) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("Advice", advice);
        m.put("ConsumeRule", rule);
        return m;
    }
}
