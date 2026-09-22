package com.pva.bottleneck;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 周/月表头对应的日历区间（供 L/T 窗口着色）。 */
final class BnPeriodRange {

    private static final Pattern RANGE_PART = Pattern.compile("^(\\d{1,2})/(\\d{1,2})$");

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
        String sep = hdr.contains("`") ? "`" : (hdr.contains("~") ? "~" : null);
        if (sep != null) {
            int p = hdr.indexOf(sep);
            if (p <= 0) {
                return null;
            }
            LocalDate start = parseMd(hdr.substring(0, p).trim(), today);
            LocalDate end = parseMd(hdr.substring(p + sep.length()).trim(), today);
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

    private static LocalDate parseMd(String token, LocalDate today) {
        Matcher m = RANGE_PART.matcher(token.trim());
        if (!m.matches()) {
            return null;
        }
        int month = Integer.parseInt(m.group(1));
        int day = Integer.parseInt(m.group(2));
        int year = today.getYear();
        try {
            LocalDate d = LocalDate.of(year, month, day);
            if (d.isBefore(today.minusMonths(6))) {
                d = LocalDate.of(year + 1, month, day);
            }
            return d;
        } catch (Exception ex) {
            return null;
        }
    }
}
