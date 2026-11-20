package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 分机种制程组头：标准制程归一化，自定义制程（OB 等）原样保留。
 * 之前 {@code startsWith("CB")} 会把 CBO 之类吞成 CB，OB 也会被判成非组头而不黄底。
 */
class BnPlanProcResolveTest {

    @Test
    void standardProcsNormalize() {
        assertEquals("PCBA", BnOutLayout.resolvePlanProc("PCBA"));
        assertEquals("PCBA", BnOutLayout.resolvePlanProc("504-2910"));
        assertEquals("COC", BnOutLayout.resolvePlanProc("COC"));
        assertEquals("CB", BnOutLayout.resolvePlanProc("CB"));
        assertEquals("CB", BnOutLayout.resolvePlanProc("cb"));
        assertEquals("CB", BnOutLayout.resolvePlanProc("CB-800G"));
        assertEquals("MODULE", BnOutLayout.resolvePlanProc("Module"));
    }

    @Test
    void customProcKeptAsIs() {
        assertEquals("OB", BnOutLayout.resolvePlanProc("OB"));
        // 大小写保留原样，只做标准制程归一化
        assertEquals("ob", BnOutLayout.resolvePlanProc("ob"));
        assertEquals("BOSA", BnOutLayout.resolvePlanProc("BOSA"));
        assertEquals("光学", BnOutLayout.resolvePlanProc("光学"));
        assertEquals("包装", BnOutLayout.resolvePlanProc("包装"));
    }

    /** CBO 这类不能被 startsWith("CB") 误吞成 CB。 */
    @Test
    void cboMustNotCollapseIntoCb() {
        assertEquals("CBO", BnOutLayout.resolvePlanProc("CBO"));
        assertFalse(BnOutLayout.isCbProcess("CBO"));
        assertTrue(BnOutLayout.isCbProcess("CB"));
        assertTrue(BnOutLayout.isCbProcess("CB-800G"));
    }

    /** OB 也要算制程组头（否则该行不是黄底、也不当组头处理）。 */
    @Test
    void customProcIsGroupHeader() {
        assertTrue(BnOutLayout.isProcGroupHeader("OB"));
        assertTrue(BnOutLayout.isProcGroupHeader("PCBA"));
        assertTrue(BnOutLayout.isProcGroupHeader("光学"));
        assertFalse(BnOutLayout.isProcGroupHeader(""));
    }
}
