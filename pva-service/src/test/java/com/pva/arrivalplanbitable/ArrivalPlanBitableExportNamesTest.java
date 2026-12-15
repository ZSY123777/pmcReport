package com.pva.arrivalplanbitable;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ArrivalPlanBitableExportNamesTest {

    @Test
    void scheduledSlotsFixedSequence() {
        assertEquals(1, ArrivalPlanBitableExportNames.notifySequence("schedule", "scheduler@08:00", 5));
        assertEquals(2, ArrivalPlanBitableExportNames.notifySequence("schedule", "scheduler@12:00", 1));
    }

    @Test
    void manualUsesTodayCount() {
        assertEquals(3, ArrivalPlanBitableExportNames.notifySequence("manual", "eva", 3));
        assertEquals(1, ArrivalPlanBitableExportNames.notifySequence("manual", "eva", 0));
    }

    @Test
    void baseNameFormat() {
        assertEquals("到料明细-结果2026120401", ArrivalPlanBitableExportNames.baseName(LocalDate.of(2026, 12, 4), 1));
        assertEquals("到料明细-结果2026120402.xlsx",
                ArrivalPlanBitableExportNames.xlsxName(LocalDate.of(2026, 12, 4), 2));
    }
}