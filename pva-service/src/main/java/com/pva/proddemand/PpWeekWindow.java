package com.pva.proddemand;

import java.time.LocalDate;
import java.time.ZoneId;

/** 个人填写可改周：每月 1 / 8 / 15 / 22 起算，含当天所在周及之后。 */
public final class PpWeekWindow {

    static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    private PpWeekWindow() {
    }

    public static LocalDate today() {
        return LocalDate.now(SHANGHAI);
    }

    /** 1–7 → 1 日，8–14 → 8 日，15–21 → 15 日，22–月末 → 22 日。 */
    public static LocalDate weekStart(LocalDate day) {
        if (day == null) {
            return null;
        }
        int dom = day.getDayOfMonth();
        int anchor = dom >= 22 ? 22 : dom >= 15 ? 15 : dom >= 8 ? 8 : 1;
        return day.withDayOfMonth(anchor);
    }

    /** 可填从上一周起。今天 2026/10/22 时，本周是 10/22，从 2026/10/15 开始可以填。 */
    public static LocalDate editableFrom(LocalDate day) {
        LocalDate current = weekStart(day);
        if (current == null) {
            return null;
        }
        int dom = current.getDayOfMonth();
        if (dom == 1) {
            return current.minusMonths(1).withDayOfMonth(22);
        }
        int prev = dom == 8 ? 1 : dom == 15 ? 8 : 15;
        return current.withDayOfMonth(prev);
    }

    public static boolean openForEdit(LocalDate periodDate, LocalDate today) {
        if (periodDate == null || today == null) {
            return false;
        }
        LocalDate from = editableFrom(today);
        return from != null && !periodDate.isBefore(from);
    }

    /**
     * 变动差异周列窗口：上一可填周起，到下月最后周锚点。
     * 今天 2026/10/26 → 2026/10/15～2026/11/22。
     */
    public static LocalDate diffWeekWindowStart() {
        return editableFrom(today());
    }

    public static LocalDate diffWeekWindowEnd() {
        LocalDate today = today();
        LocalDate lastDayOfNextMonth = today.withDayOfMonth(1).plusMonths(2).minusDays(1);
        return weekStart(lastDayOfNextMonth);
    }

    public static boolean inDiffWeekWindow(LocalDate weekDate) {
        if (weekDate == null) {
            return false;
        }
        LocalDate start = diffWeekWindowStart();
        LocalDate end = diffWeekWindowEnd();
        if (start == null || end == null) {
            return true;
        }
        return !weekDate.isBefore(start) && !weekDate.isAfter(end);
    }
}
