package com.pva.proddemand;

import java.time.LocalDate;
import java.time.LocalDateTime;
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
}
