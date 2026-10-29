package com.pva.proddemand;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * 投产周次按自然月内的周四划分：有几个周四就有几周（W1…W4 或 W5）。
 * 例：2026-10 周四为 1/8/15/22/29 → 29 日起为 W5；可填从上一周四（22）起。
 */
public final class PpThursdayWeeks {

    private PpThursdayWeeks() {
    }

    /** 当月全部周四（升序）。 */
    public static List<LocalDate> thursdaysInMonth(YearMonth ym) {
        List<LocalDate> out = new ArrayList<LocalDate>(5);
        if (ym == null) {
            return out;
        }
        LocalDate d = ym.atDay(1);
        LocalDate end = ym.atEndOfMonth();
        while (!d.isAfter(end)) {
            if (d.getDayOfWeek() == DayOfWeek.THURSDAY) {
                out.add(d);
            }
            d = d.plusDays(1);
        }
        return out;
    }

    public static List<LocalDate> thursdaysInMonth(LocalDate day) {
        return thursdaysInMonth(day == null ? null : YearMonth.from(day));
    }

    /**
     * 1-based 周序号：落在第几个周四区间（含该周四当天起，直至下一周四前）。
     * 月初若早于第一个周四，仍算 W1。
     */
    public static int weekIndex(LocalDate day) {
        if (day == null) {
            return 1;
        }
        List<LocalDate> thurs = thursdaysInMonth(day);
        if (thurs.isEmpty()) {
            return 1;
        }
        int idx = 0;
        for (int i = 0; i < thurs.size(); i++) {
            if (!day.isBefore(thurs.get(i))) {
                idx = i;
            }
        }
        return idx + 1;
    }

    /** 当前周的周四锚点。 */
    public static LocalDate weekStart(LocalDate day) {
        if (day == null) {
            return null;
        }
        List<LocalDate> thurs = thursdaysInMonth(day);
        if (thurs.isEmpty()) {
            return day.withDayOfMonth(1);
        }
        return thurs.get(weekIndex(day) - 1);
    }

    /** 可填从上一周四起（W1 则取上月最后一个周四）。 */
    public static LocalDate editableFrom(LocalDate day) {
        LocalDate current = weekStart(day);
        if (current == null) {
            return null;
        }
        int idx = weekIndex(day);
        if (idx <= 1) {
            YearMonth prev = YearMonth.from(day).minusMonths(1);
            List<LocalDate> prevThurs = thursdaysInMonth(prev);
            if (prevThurs.isEmpty()) {
                return prev.atEndOfMonth();
            }
            return prevThurs.get(prevThurs.size() - 1);
        }
        return thursdaysInMonth(day).get(idx - 2);
    }

    /** 版本 W{n} 对应的当月第 n 个周四；超出则取当月最后一天。 */
    public static LocalDate thursdayForWeek(YearMonth ym, int week1Based) {
        if (ym == null || week1Based < 1) {
            return null;
        }
        List<LocalDate> thurs = thursdaysInMonth(ym);
        if (thurs.isEmpty()) {
            return ym.atDay(1);
        }
        if (week1Based > thurs.size()) {
            return thurs.get(thurs.size() - 1);
        }
        return thurs.get(week1Based - 1);
    }

    public static int weekCount(YearMonth ym) {
        return thursdaysInMonth(ym).size();
    }
}
