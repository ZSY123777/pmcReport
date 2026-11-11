package com.pva.proddemand;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;

/**
 * 上传版本：yyyyMM + W1~Wn。
 * n = 当月周四个数（通常 4，偶发 5）；第 n 个周四当天起记为 Wn（例 2026-10-29 → 202610W5）。
 */
public final class PpUploadVersion {

    private static final DateTimeFormatter YM = DateTimeFormatter.ofPattern("yyyyMM");

    private PpUploadVersion() {
    }

    public static String from(LocalDateTime at) {
        LocalDate d = at.toLocalDate();
        // 版本周 = 当前自然周（周一~周日）里的那个周四；月与 W 序号都按该周四算。
        // 例：周一 11.9 ~ 周日 11.15 里周四为 11.12（11 月第 2 个周四）→ 202611W2；
        //     周一 9.28 的周四为 10.1 → 202610W1（10 月 5 个周四就有 W1~W5 五版）。
        LocalDate thursday = d.with(java.time.DayOfWeek.THURSDAY);
        int week = PpThursdayWeeks.weekIndex(thursday);
        return YM.format(thursday) + "W" + week;
    }

    public static String now() {
        return from(LocalDateTime.now());
    }

    /** 版本号对应周区间起点（该月第 n 个周四）。 */
    public static LocalDate weekPeriodStart(String versionNo) {
        if (versionNo == null || versionNo.isEmpty()) {
            return null;
        }
        int wIdx = versionNo.lastIndexOf('W');
        if (wIdx < 1) {
            return null;
        }
        try {
            YearMonth ym = YearMonth.parse(versionNo.substring(0, wIdx), YM);
            int w = Integer.parseInt(versionNo.substring(wIdx + 1));
            return PpThursdayWeeks.thursdayForWeek(ym, w);
        } catch (Exception e) {
            return null;
        }
    }

    /** @deprecated 用 {@link #weekOfMonth(LocalDate)}；保留 int 重载以免旧测试/调用编译断。 */
    static int weekOfMonth(int dayOfMonth) {
        // 无年月时无法数周四；退回旧锚点（仅兼容）。
        if (dayOfMonth <= 7) {
            return 1;
        }
        if (dayOfMonth <= 14) {
            return 2;
        }
        if (dayOfMonth <= 21) {
            return 3;
        }
        if (dayOfMonth <= 28) {
            return 4;
        }
        return 5;
    }

    static int weekOfMonth(LocalDate day) {
        return PpThursdayWeeks.weekIndex(day);
    }

    /** 排序键：越大表示周次越新（同 yyyyMM 下 W1&lt;W5）。 */
    public static long sortKey(String versionNo) {
        if (versionNo == null || versionNo.isEmpty()) {
            return Long.MIN_VALUE;
        }
        int wIdx = versionNo.lastIndexOf('W');
        if (wIdx < 1) {
            return Long.MIN_VALUE;
        }
        try {
            long ym = Long.parseLong(versionNo.substring(0, wIdx));
            int w = Integer.parseInt(versionNo.substring(wIdx + 1));
            return ym * 10L + w;
        } catch (NumberFormatException e) {
            return Long.MIN_VALUE;
        }
    }

    /** 上一上传周次：同月 Wn→W(n-1)；W1→上月最后一个周四周次（W4 或 W5）。 */
    public static String previous(String versionNo) {
        if (versionNo == null || versionNo.length() < 8) {
            return null;
        }
        int wIdx = versionNo.lastIndexOf('W');
        if (wIdx < 0) {
            return null;
        }
        int w;
        try {
            w = Integer.parseInt(versionNo.substring(wIdx + 1));
        } catch (NumberFormatException e) {
            return null;
        }
        String ym = versionNo.substring(0, wIdx);
        if (w > 1) {
            return ym + "W" + (w - 1);
        }
        try {
            YearMonth prev = YearMonth.parse(ym, YM).minusMonths(1);
            int last = PpThursdayWeeks.weekCount(prev);
            if (last < 1) {
                last = 4;
            }
            return prev.format(YM) + "W" + last;
        } catch (Exception e) {
            return null;
        }
    }
}
