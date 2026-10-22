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

    public static boolean openForEdit(LocalDate periodDate, LocalDate today) {
        if (periodDate == null || today == null) {
            return false;
        }
        LocalDate from = weekStart(today);
        return from != null && !periodDate.isBefore(from);
    }
}
