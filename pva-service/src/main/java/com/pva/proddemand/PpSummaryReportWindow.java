package com.pva.proddemand;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** 总结 / 投产汇总-周：导出可见周列 = 上个月 1 号起至下个月最后一天（含）。 */
final class PpSummaryReportWindow {

    private static final DateTimeFormatter LABEL = DateTimeFormatter.ofPattern("yyyy/M/d");

    private PpSummaryReportWindow() {
    }

    /** 上个月 1 号。 */
    static LocalDate start() {
        LocalDate today = PpWeekWindow.today();
        return today.withDayOfMonth(1).minusMonths(1);
    }

    /** 下个月最后一天。 */
    static LocalDate end() {
        LocalDate today = PpWeekWindow.today();
        return today.withDayOfMonth(1).plusMonths(2).minusDays(1);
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
