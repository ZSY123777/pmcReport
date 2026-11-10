package com.pva.proddemand;

import java.time.LocalDate;
import java.time.ZoneId;

/** 个人填写可改周：按当月周四锚点；可填从上一周四起（含）。 */
public final class PpWeekWindow {

    static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    private PpWeekWindow() {
    }

    public static LocalDate today() {
        return LocalDate.now(SHANGHAI);
    }

    /** 当前所在周的周四起点。 */
    public static LocalDate weekStart(LocalDate day) {
        return PpThursdayWeeks.weekStart(day);
    }

    /**
     * 可填从上一周四起。
     * 例：今天 2026/10/29（W5）→ 可填从 2026/10/22；今天 2026/10/22 → 从 2026/10/15。
     */
    public static LocalDate editableFrom(LocalDate day) {
        return PpThursdayWeeks.editableFrom(day);
    }

    /**
     * 历史周：早于当前可填起点；导入落库、导出只写数值不写联动公式。
     * 与 {@link com.pva.proddemand.PpProdDemandImporter} 判定一致。
     */
    public static boolean isHistoricalWeek(LocalDate periodDate) {
        if (periodDate == null) {
            return true;
        }
        LocalDate openFrom = editableFrom(today());
        return openFrom != null && periodDate.isBefore(openFrom);
    }

    public static boolean openForEdit(LocalDate periodDate, LocalDate today) {
        if (periodDate == null || today == null) {
            return false;
        }
        LocalDate from = editableFrom(today);
        return from != null && !periodDate.isBefore(from);
    }

    /**
     * 变动差异周列窗口：上一可填周起，到下月最后一周四。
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
