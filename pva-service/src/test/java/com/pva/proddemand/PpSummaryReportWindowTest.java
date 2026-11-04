package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpSummaryReportWindowTest {

    @Test
    void contains_twoMonthsBackThroughToday() {
        LocalDate today = PpWeekWindow.today();
        LocalDate start = today.withDayOfMonth(1).minusMonths(2);
        assertTrue(PpSummaryReportWindow.contains(start));
        assertTrue(PpSummaryReportWindow.contains(today));
        assertFalse(PpSummaryReportWindow.contains(start.minusDays(1)));
        assertFalse(PpSummaryReportWindow.contains(today.plusDays(1)));
    }
}
