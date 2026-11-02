package com.pva.service;

import org.junit.jupiter.api.Test;

import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PvaSubmitVersionTest {

    @Test
    void submitVersion_isPreviousCalendarMonth() {
        assertEquals("202610", PvaImportService.submitVersionFor(YearMonth.of(2026, 11)));
        assertEquals("202612", PvaImportService.submitVersionFor(YearMonth.of(2027, 1)));
        assertEquals("202701", PvaImportService.submitVersionFor(YearMonth.of(2027, 2)));
    }
}
