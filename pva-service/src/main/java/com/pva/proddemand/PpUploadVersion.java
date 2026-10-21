package com.pva.proddemand;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;

/** 上传版本：yyyyMM + W1~W4（当月 1~7 / 8~14 / 15~21 / 其余为 W4）。 */
public final class PpUploadVersion {

    private static final DateTimeFormatter YM = DateTimeFormatter.ofPattern("yyyyMM");

    private PpUploadVersion() {
    }

    public static String from(LocalDateTime at) {
        LocalDate d = at.toLocalDate();
        int week = weekOfMonth(d.getDayOfMonth());
        return YM.format(d) + "W" + week;
    }

    public static String now() {
        return from(LocalDateTime.now());
    }

    /** 版本号对应自然周区间起点（W1=1 日…W4=22 日），用于导出差异只保留该日及之后的 WEEK 列。 */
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
            int day = w <= 1 ? 1 : w == 2 ? 8 : w == 3 ? 15 : 22;
            if (day > ym.lengthOfMonth()) {
                day = ym.lengthOfMonth();
            }
            return ym.atDay(day);
        } catch (Exception e) {
            return null;
        }
    }

    static int weekOfMonth(int dayOfMonth) {
        if (dayOfMonth <= 7) {
            return 1;
        }
        if (dayOfMonth <= 14) {
            return 2;
        }
        if (dayOfMonth <= 21) {
            return 3;
        }
        return 4;
    }

    /** 排序键：越大表示周次越新（同 yyyyMM 下 W1<W4）。 */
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

    /** 上一上传周次：同月 W4→W3…W1→上月 W4。 */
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
            return prev.format(YM) + "W4";
        } catch (Exception e) {
            return null;
        }
    }
}
