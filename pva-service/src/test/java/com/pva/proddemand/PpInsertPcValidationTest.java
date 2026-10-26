package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PpInsertPcValidationTest {

    @Test
    void emptyExcelPc_allowedForInsert() {
        assertNull(PpPlanScope.insertPcViolation("付海飞", ""));
    }

    @Test
    void ownPc_allowed() {
        assertNull(PpPlanScope.insertPcViolation("付海飞", "付海飞"));
        assertNull(PpPlanScope.insertPcViolation("孙海霞", "海霞"));
    }

    @Test
    void otherPc_rejected() {
        assertEquals("新增行 PC 只能为本人「付海飞」，不能提交他人 PC",
                PpPlanScope.insertPcViolation("付海飞", "张三"));
    }
}
