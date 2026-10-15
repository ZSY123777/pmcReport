package com.pva.excel;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

/**
 * 导出 Excel 时日期只显示 yyyy-MM-dd，不带 00:00 时间尾。
 */
public final class PvaExportDates {

    private static final DateTimeFormatter OUT = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private PvaExportDates() {
    }

    public static String formatDisplay(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof java.sql.Date) {
            return ((java.sql.Date) value).toLocalDate().format(OUT);
        }
        if (value instanceof Timestamp) {
            return ((Timestamp) value).toLocalDateTime().toLocalDate().format(OUT);
        }
        if (value instanceof java.util.Date) {
            Instant instant = Instant.ofEpochMilli(((java.util.Date) value).getTime());
            return OUT.format(instant.atZone(ZoneId.systemDefault()).toLocalDate());
        }
        if (value instanceof LocalDate) {
            return ((LocalDate) value).format(OUT);
        }
        if (value instanceof LocalDateTime) {
            return ((LocalDateTime) value).toLocalDate().format(OUT);
        }
        if (value instanceof CharSequence) {
            return normalizeDateString(value.toString());
        }
        return null;
    }

    public static java.util.Date toExcelDate(Object value) {
        String text = formatDisplay(value);
        if (text == null || text.length() < 10) {
            return null;
        }
        try {
            LocalDate date = LocalDate.parse(text.substring(0, 10));
            return java.util.Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant());
        } catch (Exception ignored) {
            return null;
        }
    }

    /** 若形如 yyyy-MM-dd[ T/ ]00:00… 则只保留日期；已是 yyyy-MM-dd 则原样；否则 null。 */
    public static String normalizeDateString(String raw) {
        if (raw == null) {
            return null;
        }
        String s = raw.trim();
        if (s.isEmpty()) {
            return null;
        }
        if (s.length() == 10 && isIsoDatePrefix(s)) {
            return s;
        }
        if (s.length() >= 11 && isIsoDatePrefix(s)) {
            char sep = s.charAt(10);
            if (sep == ' ' || sep == 'T') {
                String time = s.substring(11).trim();
                if (time.isEmpty() || time.startsWith("00:00")) {
                    return s.substring(0, 10);
                }
                return s.substring(0, 10);
            }
        }
        return null;
    }

    private static boolean isIsoDatePrefix(String s) {
        return s.length() >= 10
                && s.charAt(4) == '-'
                && s.charAt(7) == '-'
                && Character.isDigit(s.charAt(0))
                && Character.isDigit(s.charAt(9));
    }
}
