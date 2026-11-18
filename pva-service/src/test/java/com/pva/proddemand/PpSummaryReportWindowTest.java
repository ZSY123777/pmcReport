package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpSummaryReportWindowTest {

    @Test
    void contains_prevMonthThroughNextMonth() {
        LocalDate today = PpWeekWindow.today();
        LocalDate start = today.withDayOfMonth(1).minusMonths(1);
        LocalDate end = today.withDayOfMonth(1).plusMonths(2).minusDays(1);
        assertEquals(start, PpSummaryReportWindow.start());
        assertEquals(end, PpSummaryReportWindow.end());
        assertTrue(PpSummaryReportWindow.contains(start));
        assertTrue(PpSummaryReportWindow.contains(today));
        assertTrue(PpSummaryReportWindow.contains(end));
        assertFalse(PpSummaryReportWindow.contains(start.minusDays(1)));
        assertFalse(PpSummaryReportWindow.contains(end.plusDays(1)));
    }
}
