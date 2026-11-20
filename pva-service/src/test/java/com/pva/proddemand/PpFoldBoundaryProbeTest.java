package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

/** 实测周界与折叠起点，确认折叠区间不该包含 2026 全年。 */
class PpFoldBoundaryProbeTest {

    @Test
    void printFoldBoundaries() {
        LocalDate today = PpWeekWindow.today();
        LocalDate keepFrom = PpWeekWindow.editableFrom(today);
        System.out.println("[fold] today=" + today);
        System.out.println("[fold] weekStart=" + PpThursdayWeeks.weekStart(today));
        System.out.println("[fold] weekIndex=" + PpThursdayWeeks.weekIndex(today));
        System.out.println("[fold] editableFrom(keepFrom)=" + keepFrom);
        System.out.println("[fold] isHistorical 2026/1/1=" + PpWeekWindow.isHistoricalWeek(LocalDate.of(2026, 1, 1)));

        PpVersionPeriodLayout.Context ctx = PpVersionPeriodLayout.fromVersion("202611W3");
        System.out.println("[fold] ctx.periodFoldEnabled=" + ctx.periodFoldEnabled());
        System.out.println("[fold] ctx.periodFoldFrom=" + ctx.periodFoldFrom());
    }
}