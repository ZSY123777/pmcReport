package com.pva.proddemand;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** 总结 / 投产汇总-周：导出可见周列 = 上上个月 1 号起至当天（含）。 */
final class PpSummaryReportWindow {

    private static final DateTimeFormatter LABEL = DateTimeFormatter.ofPattern("yyyy/M/d");

    private PpSummaryReportWindow() {
    }

    static LocalDate start() {
        LocalDate today = PpWeekWindow.today();
        return today.withDayOfMonth(1).minusMonths(2);
    }

    static LocalDate end() {
        return PpWeekWindow.today();
    }

    static boolean contains(LocalDate weekDate) {
        if (weekDate == null) {
            return false;
        }
        LocalDate s = start();
        LocalDate e = end();
        return !weekDate.isBefore(s) && !weekDate.isAfter(e);
    }

    static String rangeLabel() {
        return LABEL.format(start()) + "～" + LABEL.format(end());
    }
}
