package com.pva.bottleneck;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 风险判定辅助行：按执行当日标记周/月列类型。
 * 1=一个月内周区间；2=其余周区间；3=月份列。
 */
public final class BnRiskPeriodFlags {

    static final int KIND_EMERGENCY_WEEK = 1;
    static final int KIND_HIGH_WEEK = 2;
    static final int KIND_MONTH = 3;

    private static final Pattern RANGE_PART = Pattern.compile("^(\\d{1,2})/(\\d{1,2})$");
    private static final int EMERGENCY_DAYS = 30;

    private BnRiskPeriodFlags() {
    }

    public interface SheetWriter {
        void write(int layoutCol, int kind);
    }

    public static void writeKindRow(List<String> periodLabels, int weekStartCol, SheetWriter writer) {
        if (periodLabels == null || periodLabels.isEmpty()) {
            return;
        }
        LocalDate today = LocalDate.now();
        LocalDate emergencyEnd = today.plusDays(EMERGENCY_DAYS);
        for (int i = 0; i < periodLabels.size(); i++) {
            String hdr = exportHdr(periodLabels.get(i));
            int kind = classify(hdr, today, emergencyEnd);
            writer.write(weekStartCol + i, kind);
        }
    }

    static int classify(String hdr, LocalDate today, LocalDate emergencyEnd) {
        if (hdr == null || hdr.isEmpty()) {
            return 0;
        }
        LocalDate weekStart = null;
        LocalDate weekEnd = null;
        String sep = hdr.contains("`") ? "`" : (hdr.contains("~") ? "~" : null);
        if (sep != null) {
            int p = hdr.indexOf(sep);
            if (p > 0) {
                weekStart = parseMd(hdr.substring(0, p).trim(), today);
                weekEnd = parseMd(hdr.substring(p + sep.length()).trim(), today);
            }
        }
        if (weekStart != null && weekEnd != null) {
            if (weekEnd.isBefore(weekStart)) {
                weekEnd = weekEnd.plusYears(1);
            }
            if (!weekStart.isAfter(emergencyEnd) && !weekEnd.isBefore(today)) {
                return KIND_EMERGENCY_WEEK;
            }
            return KIND_HIGH_WEEK;
        }
        if (BnPeriodUtil.isMonthLabel(hdr) || BnPeriodUtil.parseStoredMonthLabel(hdr) != null) {
            return KIND_MONTH;
        }
        return 0;
    }

    static long daysUntilRangeEnd(String hdr, LocalDate today) {
        LocalDate end = rangeEnd(hdr, today);
        if (end == null) {
            return Long.MAX_VALUE;
        }
        return ChronoUnit.DAYS.between(today, end);
    }

    private static LocalDate rangeEnd(String hdr, LocalDate today) {
        String sep = hdr.contains("`") ? "`" : (hdr.contains("~") ? "~" : null);
        if (sep == null) {
            LocalDate month = BnPeriodUtil.parseStoredMonthLabel(hdr);
            return month == null ? null : month.withDayOfMonth(month.lengthOfMonth());
        }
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
        return end;
    }

    private static String exportHdr(String label) {
        return BnPeriodUtil.exportRangeLabel(BnPeriodUtil.normalizeStoredLabel(label));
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
