package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpExportDiffWeekFilterTest {

    @Test
    void diffWindow_oct26Scenario() {
        LocalDate start = LocalDate.of(2026, 10, 15);
        LocalDate end = LocalDate.of(2026, 11, 22);
        assertTrue(PpExportDiffWeekFilter.inDiffWindow("W2026-10-15", start, end));
        assertTrue(PpExportDiffWeekFilter.inDiffWindow("W2026-10-22", start, end));
        assertTrue(PpExportDiffWeekFilter.inDiffWindow("W2026-11-22", start, end));
        assertFalse(PpExportDiffWeekFilter.inDiffWindow("W2026-10-08", start, end));
        assertFalse(PpExportDiffWeekFilter.inDiffWindow("W2026-12-01", start, end));
    }
}
