package com.pva.bottleneck;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 周/月表头对应的日历区间（供 L/T 窗口着色）。 */
final class BnPeriodRange {

    private static final Pattern RANGE_PART = Pattern.compile("^(\\d{1,2})/(\\d{1,2})$");
    private static final Pattern RANGE_PART_YMD = Pattern.compile("^(\\d{4})/(\\d{1,2})/(\\d{1,2})$");

    final LocalDate start;
    final LocalDate end;

    private BnPeriodRange(LocalDate start, LocalDate end) {
        this.start = start;
        this.end = end;
    }

    static BnPeriodRange ofLabel(String label, LocalDate today) {
        if (label == null || label.isEmpty()) {
            return null;
        }
        String hdr = BnPeriodUtil.exportRangeLabel(BnPeriodUtil.normalizeStoredLabel(label));
        if (hdr.isEmpty()) {
            return null;
        }
        int p = hdr.indexOf('`');
        if (p > 0) {
            LocalDate start = parseMd(hdr.substring(0, p).trim(), today);
            LocalDate end = parseMd(hdr.substring(p + 1).trim(), today);
            if (start == null || end == null) {
                return null;
            }
            if (end.isBefore(start)) {
                end = end.plusYears(1);
            }
            return new BnPeriodRange(start, end);
        }
        LocalDate month = BnPeriodUtil.parseStoredMonthLabel(hdr);
        if (month != null) {
            return new BnPeriodRange(month.withDayOfMonth(1), month.withDayOfMonth(month.lengthOfMonth()));
        }
        return null;
    }

    boolean overlaps(LocalDate winStart, LocalDate winEnd) {
        return !end.isBefore(winStart) && !start.isAfter(winEnd);
    }

    /** 区间结束日距 today 的天数（含首尾），用于定位 today 所在列。 */
    long endOffsetFrom(LocalDate today) {
        return ChronoUnit.DAYS.between(today, end);
    }

    static LocalDate parseMonthDayToken(String token, LocalDate today) {
        if (token == null || today == null) {
            return null;
        }
        String t = token.trim();
        Matcher ymd = RANGE_PART_YMD.matcher(t);
        if (ymd.matches()) {
            try {
                return LocalDate.of(Integer.parseInt(ymd.group(1)), Integer.parseInt(ymd.group(2)),
                        Integer.parseInt(ymd.group(3)));
            } catch (Exception ex) {
                return null;
            }
        }
        Matcher m = RANGE_PART.matcher(t);
        if (!m.matches()) {
            return null;
        }
        int month = Integer.parseInt(m.group(1));
        int day = Integer.parseInt(m.group(2));
        int year = today.getYear();
        try {
            LocalDate d = LocalDate.of(year, month, day);
            if (d.isAfter(today.plusMonths(6))) {
                d = d.minusYears(1);
            } else if (d.isBefore(today.minusMonths(6))) {
                d = d.plusYears(1);
            }
            return d;
        } catch (Exception ex) {
            return null;
        }
    }

    private static LocalDate parseMd(String token, LocalDate today) {
        return parseMonthDayToken(token, today);
    }
}
