package com.pva.util;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Date;

/** 统一按北京时间（东八区）格式化日期时间。 */
public final class PvaDateTimes {

    public static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");
    public static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    public static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    public static final DateTimeFormatter EXPORT_STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmm");

    private PvaDateTimes() {
    }

    public static String formatDateTime(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Timestamp) {
            return formatInstant(((Timestamp) value).toInstant());
        }
        if (value instanceof Date) {
            return formatInstant(((Date) value).toInstant());
        }
        if (value instanceof LocalDateTime) {
            return ((LocalDateTime) value).format(DATETIME);
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return "";
        }
        if (looksFormatted(text)) {
            return text;
        }
        try {
            return formatInstant(Instant.parse(text));
        } catch (DateTimeParseException ignored) {
            // fall through
        }
        try {
            return formatInstant(OffsetDateTime.parse(text).toInstant());
        } catch (DateTimeParseException ignored) {
            // fall through
        }
        return text;
    }

    public static String nowDateTime() {
        return formatInstant(Instant.now());
    }

    public static String nowExportStamp() {
        return EXPORT_STAMP.withZone(BEIJING).format(Instant.now());
    }

    private static String formatInstant(Instant instant) {
        return DATETIME.withZone(BEIJING).format(instant);
    }

    private static boolean looksFormatted(String text) {
        return text.length() >= 19
                && text.charAt(4) == '-'
                && text.charAt(7) == '-'
                && text.charAt(10) == ' '
                && text.charAt(13) == ':'
                && text.charAt(16) == ':';
    }
}
