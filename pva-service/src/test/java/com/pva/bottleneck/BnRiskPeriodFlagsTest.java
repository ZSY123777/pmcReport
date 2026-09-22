package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnRiskPeriodFlagsTest {

    @Test
    void classifiesWeekOverlapFromExecutionDate() {
        LocalDate today = LocalDate.of(2026, 9, 20);
        LocalDate emergencyEnd = today.plusDays(30);
        assertEquals(BnRiskPeriodFlags.KIND_EMERGENCY_WEEK,
                BnRiskPeriodFlags.classify("10/15`10/21", today, emergencyEnd));
        assertEquals(BnRiskPeriodFlags.KIND_EMERGENCY_WEEK,
                BnRiskPeriodFlags.classify("9/22`9/30", today, emergencyEnd));
        assertEquals(BnRiskPeriodFlags.KIND_HIGH_WEEK,
                BnRiskPeriodFlags.classify("10/22`10/28", today, emergencyEnd));
        assertEquals(BnRiskPeriodFlags.KIND_MONTH,
                BnRiskPeriodFlags.classify("2026-10-01", today, emergencyEnd));
    }
}
