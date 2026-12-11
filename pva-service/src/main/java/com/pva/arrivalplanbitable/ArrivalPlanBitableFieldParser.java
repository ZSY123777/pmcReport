package com.pva.arrivalplanbitable;

import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 解析飞书多维表格字段（料号 / 年份 / 归属时间 / 数量）。 */
final class ArrivalPlanBitableFieldParser {

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");
    private static final Pattern YMD = Pattern.compile(
            "^(\\d{4})[./\\-年](\\d{1,2})[./\\-月](\\d{1,2})");
    private static final Pattern MDY = Pattern.compile(
            "^(\\d{1,2})[./\\-](\\d{1,2})[./\\-](\\d{2,4})");

    private ArrivalPlanBitableFieldParser() {
    }

    static String partNo(Map<String, Object> fields, String key) {
        return normalizeText(fields == null ? null : fields.get(key));
    }

    static Integer planYear(Map<String, Object> fields, String key) {
        if (fields == null || !fields.containsKey(key)) {
            return null;
        }
        return parseYear(fields.get(key));
    }

    static java.time.LocalDate arrivalDate(Map<String, Object> fields, String key) {
        if (fields == null || !fields.containsKey(key)) {
            return null;
        }
        return parseDate(fields.get(key));
    }

    /** 飞书「归属时间」区间（如 4/15~4/21），归一为 4/15`4/21。 */
    static String periodLabel(Map<String, Object> fields, String key, Integer planYear) {
        if (fields == null || !fields.containsKey(key) || planYear == null) {
            return "";
        }
        String raw = normalizeText(fields.get(key));
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        return ArrivalPlanBitablePeriods.normalizePeriodLabel(raw, planYear);
    }

    static Integer parseYear(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number) {
            int y = ((Number) raw).intValue();
            return y >= 1900 && y <= 2100 ? y : null;
        }
        String s = normalizeText(raw);
        if (!StringUtils.hasText(s)) {
            return null;
        }
        s = s.replaceAll("[^0-9]", "");
        if (s.length() >= 4) {
            try {
                int y = Integer.parseInt(s.substring(0, 4));
                return y >= 1900 && y <= 2100 ? y : null;
            } catch (Exception e) {
                return null;
            }
        }
        return null;
    }

    static BigDecimal quantity(Map<String, Object> fields, String key) {
        if (fields == null || !fields.containsKey(key)) {
            return BigDecimal.ZERO;
        }
        return parseDecimal(fields.get(key));
    }

    static String normalizeText(Object raw) {
        if (raw == null) {
            return "";
        }
        if (raw instanceof String) {
            return ((String) raw).trim();
        }
        if (raw instanceof Number || raw instanceof Boolean) {
            return String.valueOf(raw).trim();
        }
        if (raw instanceof List) {
            StringBuilder sb = new StringBuilder();
            for (Object o : (List<?>) raw) {
                String p = normalizeText(o);
                if (StringUtils.hasText(p)) {
                    if (sb.length() > 0) {
                        sb.append('、');
                    }
                    sb.append(p);
                }
            }
            return sb.toString();
        }
        if (raw instanceof Map) {
            Map<?, ?> m = (Map<?, ?>) raw;
            for (String k : new String[]{"text", "name", "value"}) {
                Object v = m.get(k);
                if (v != null) {
                    String s = normalizeText(v);
                    if (StringUtils.hasText(s)) {
                        return s;
                    }
                }
            }
        }
        return String.valueOf(raw).trim();
    }

    static LocalDate parseDate(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof Number) {
            long v = ((Number) raw).longValue();
            if (v > 0 && v < 50_000) {
                // 飞书 Excel 序列日（1900）
                return LocalDate.of(1899, 12, 30).plusDays(v);
            }
            if (v > 0 && v < 10_000_000_000L) {
                v *= 1000L;
            }
            return Instant.ofEpochMilli(v).atZone(ZONE).toLocalDate();
        }
        if (raw instanceof Map) {
            Map<?, ?> m = (Map<?, ?>) raw;
            Object ts = m.get("timestamp");
            if (ts instanceof Number) {
                return parseDate(ts);
            }
        }
        String s = normalizeText(raw);
        if (!StringUtils.hasText(s)) {
            return null;
        }
        Matcher ymd = YMD.matcher(s);
        if (ymd.find()) {
            try {
                return LocalDate.of(Integer.parseInt(ymd.group(1)),
                        Integer.parseInt(ymd.group(2)),
                        Integer.parseInt(ymd.group(3)));
            } catch (Exception ignored) {
                return null;
            }
        }
        Matcher mdy = MDY.matcher(s);
        if (mdy.find()) {
            int y = Integer.parseInt(mdy.group(3));
            if (y < 100) {
                y += 2000;
            }
            try {
                return LocalDate.of(y, Integer.parseInt(mdy.group(1)), Integer.parseInt(mdy.group(2)));
            } catch (Exception ignored) {
                return null;
            }
        }
        for (String fmt : new String[]{"yyyy-MM-dd", "yyyy/MM/dd", "yyyy.M.d"}) {
            try {
                return LocalDate.parse(s, DateTimeFormatter.ofPattern(fmt, Locale.ROOT));
            } catch (DateTimeParseException ignored) {
                // try next
            }
        }
        return null;
    }

    static BigDecimal parseDecimal(Object raw) {
        if (raw == null) {
            return BigDecimal.ZERO;
        }
        if (raw instanceof BigDecimal) {
            return (BigDecimal) raw;
        }
        if (raw instanceof Number) {
            return BigDecimal.valueOf(((Number) raw).doubleValue());
        }
        String s = normalizeText(raw).replace(",", "");
        if (!StringUtils.hasText(s) || "-".equals(s)) {
            return BigDecimal.ZERO;
        }
        try {
            return new BigDecimal(s);
        } catch (Exception e) {
            return BigDecimal.ZERO;
        }
    }
}