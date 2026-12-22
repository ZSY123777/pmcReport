package com.pva.mrp.mps;

import java.time.LocalDate;
import java.time.YearMonth;

/**
 * 机种产销动态周列：每月 4 段（非自然周）。
 * <ul>
 *   <li>第 1 周：1–7 日（表头第三段为 1）</li>
 *   <li>第 2 周：8–14 日（8）</li>
 *   <li>第 3 周：15–21 日（15）</li>
 *   <li>第 4 周：22 日–月末（22）</li>
 * </ul>
 * 表头示例：{@code 26/12/15} = 2026 年 12 月第 3 段。
 */
public final class MpsWeekLabelParse {

    private MpsWeekLabelParse() {
    }

    public static LocalDate parseBucketStart(String timeLabel) {
        if (timeLabel == null || timeLabel.trim().isEmpty()) {
            return null;
        }
        String t = timeLabel.trim();
        int[] week = parseWeekLabel(t);
        if (week != null) {
            int day = weekDay(week[2]);
            try {
                return LocalDate.of(week[0], week[1], day);
            } catch (Exception e) {
                return null;
            }
        }
        return parseMonthBucketFirstDay(t);
    }

    /** 该月内分段结束日（含）。 */
    public static LocalDate bucketEnd(LocalDate bucketStart) {
        if (bucketStart == null) {
            return null;
        }
        int y = bucketStart.getYear();
        int m = bucketStart.getMonthValue();
        int d = bucketStart.getDayOfMonth();
        int last = bucketStart.lengthOfMonth();
        if (d == 1) {
            return LocalDate.of(y, m, Math.min(7, last));
        }
        if (d == 8) {
            return LocalDate.of(y, m, Math.min(14, last));
        }
        if (d == 15) {
            return LocalDate.of(y, m, Math.min(21, last));
        }
        if (d >= 22) {
            return LocalDate.of(y, m, last);
        }
        return bucketStart;
    }

    /** 展示用：15~21 */
    public static String bucketRangeText(LocalDate bucketStart) {
        if (bucketStart == null) {
            return "";
        }
        LocalDate end = bucketEnd(bucketStart);
        if (end == null) {
            return "";
        }
        if (bucketStart.getDayOfMonth() == end.getDayOfMonth()) {
            return String.valueOf(bucketStart.getDayOfMonth());
        }
        return bucketStart.getDayOfMonth() + "~" + end.getDayOfMonth();
    }

    /** 月列 Jan-26 → 当月 1 日 */
    public static LocalDate parseMonthBucketFirstDay(String label) {
        if (label == null) {
            return null;
        }
        String t = label.trim();
        String[] months = {"Jan", "Feb", "Mar", "Apr", "May", "Jun",
                "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};
        for (int i = 0; i < months.length; i++) {
            if (t.regionMatches(true, 0, months[i], 0, 3) && t.length() >= 6 && t.charAt(3) == '-') {
                try {
                    int yy = Integer.parseInt(t.substring(4).trim());
                    int year = yy < 100 ? 2000 + yy : yy;
                    return LocalDate.of(year, i + 1, 1);
                } catch (Exception ignored) {
                    return null;
                }
            }
        }
        return null;
    }

  /**
     * 是否保留该时间列：整段未落在「今天」之前（含当前段）。
     * 例：今天 16 号仍保留 15~21 段与 22~月末 段。
     */
    /** 周列导入上界：避免 2028+ 空列撑爆行数（默认当前年起再 2 年）。 */
    public static boolean importWithinHorizon(String timeLabel, LocalDate today, int extraYears) {
        if (!importFromToday(timeLabel, today)) {
            return false;
        }
        if (extraYears < 0) {
            return true;
        }
        LocalDate start = parseBucketStart(timeLabel);
        if (start == null) {
            return true;
        }
        int maxYear = (today != null ? today : LocalDate.now()).getYear() + extraYears;
        return start.getYear() <= maxYear;
    }

    public static boolean importFromToday(String timeLabel, LocalDate today) {
        if (today == null) {
            today = LocalDate.now();
        }
        LocalDate start = parseBucketStart(timeLabel);
        if (start == null) {
            return false;
        }
        LocalDate end;
        if (parseMonthBucketFirstDay(timeLabel.trim()) != null && parseWeekLabel(timeLabel.trim()) == null) {
            end = YearMonth.from(start).atEndOfMonth();
        } else {
            end = bucketEnd(start);
        }
        return end != null && !end.isBefore(today);
    }

    public static int[] parseWeekLabel(String label) {
        String[] p = label.split("/");
        if (p.length < 3) {
            return null;
        }
        try {
            int yy = Integer.parseInt(p[0].trim());
            int month = Integer.parseInt(p[1].trim());
            int day = Integer.parseInt(p[2].trim());
            int year = yy < 100 ? 2000 + yy : yy;
            int weekIndex;
            if (day == 1) {
                weekIndex = 0;
            } else if (day == 8) {
                weekIndex = 1;
            } else if (day == 15) {
                weekIndex = 2;
            } else if (day == 22) {
                weekIndex = 3;
            } else {
                return null;
            }
            if (month < 1 || month > 12) {
                return null;
            }
            return new int[] {year, month, weekIndex};
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public static int weekDay(int weekIndex) {
        switch (weekIndex) {
            case 0:
                return 1;
            case 1:
                return 8;
            case 2:
                return 15;
            case 3:
                return 22;
            default:
                throw new IllegalArgumentException("非法周序号: " + weekIndex);
        }
    }

    /** 周列稳定键（排序、宽表列 id） */
    public static String weekColumnKey(String timeLabel, LocalDate bucketStart) {
        if (timeLabel != null && !timeLabel.isBlank()) {
            return "t:" + timeLabel.trim();
        }
        if (bucketStart != null) {
            return "d:" + bucketStart;
        }
        return "";
    }
}