package com.pva.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class QuarterlyReportVersionTest {

    @Test
    void versionNoForQuarter_usesYyyyMmAtQuarterEnd() {
        assertEquals("202603", QuarterlyReportService.versionNoForQuarter(2026, "q1"));
        assertEquals("202606", QuarterlyReportService.versionNoForQuarter(2026, "q2"));
        assertEquals("202609", QuarterlyReportService.versionNoForQuarter(2026, "q3"));
        assertEquals("202612", QuarterlyReportService.versionNoForQuarter(2026, "q4"));
    }
}
