package com.pva.bottleneck;

import com.pva.excel.CellValues;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 瓶颈时间列：区间保留文本（9/1~9/7）；月份入库为中文（12月-26），导出为 Excel 日期 + Dec-26 显示。
 */
public final class BnPeriodUtil {

    private static final Pattern CHINESE_MONTH = Pattern.compile("^(\\d{1,2})\\s*月\\s*[-－—–]\\s*(\\d{2,4})$");
    private static final Pattern ENGLISH_MONTH = Pattern.compile(
            "^(Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Oct|Nov|Dec)-(\\d{2})$", Pattern.CASE_INSENSITIVE);
    private static final DateTimeFormatter[] LEGACY_DATE_PARSERS = {
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"),
            DateTimeFormatter.ofPattern("yyyy-MM-dd"),
            DateTimeFormatter.ofPattern("yyyy/M/d"),
            DateTimeFormatter.ofPattern("yyyy/M/dd"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd")
    };

    private BnPeriodUtil() {
    }

    /** 导入：写入数据库的 PeriodLabel。 */
    public static String importLabel(Cell cell) {
        if (cell == null) {
            return "";
        }
        LocalDate month = readMonthFromCell(cell);
        if (month != null) {
            return formatChineseMonth(month);
        }
        String text = CellValues.displayCellText(cell);
        if (text.isEmpty()) {
            return "";
        }
        LocalDate parsed = parseStoredMonthLabel(text);
        if (parsed != null && !looksLikeRange(text)) {
            return formatChineseMonth(parsed);
        }
        return normalizeRangeLabel(text);
    }

    /** 兼容旧调用：表头读取统一走 importLabel。 */
    public static String headerText(Cell cell) {
        return importLabel(cell);
    }

    /** 规范化库内 PeriodLabel（全角数字/连字符等）。 */
    public static String normalizeStoredLabel(String label) {
        if (label == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (char c : label.trim().toCharArray()) {
            if (c >= '０' && c <= '９') {
                sb.append((char) ('0' + (c - '０')));
            } else if (c == '－' || c == '—' || c == '–') {
                sb.append('-');
            } else if (c == '\u00A0') {
                sb.append(' ');
            } else {
                sb.append(c);
            }
        }
        return sb.toString().trim();
    }

    /** 解析库内月份标签为当月 1 号；区间标签返回 null。 */
    public static LocalDate parseStoredMonthLabel(String label) {
        if (label == null) {
            return null;
        }
        String text = normalizeStoredLabel(label);
        if (text.isEmpty() || looksLikeRange(text)) {
            return null;
        }
        Matcher cn = CHINESE_MONTH.matcher(text);
        if (cn.matches()) {
            int year = Integer.parseInt(cn.group(2));
            if (year < 100) {
                year += 2000;
            }
            return monthStart(year, Integer.parseInt(cn.group(1)));
        }
        Matcher en = ENGLISH_MONTH.matcher(text);
        if (en.matches()) {
            int month = englishMonth(en.group(1));
            if (month > 0) {
                return monthStart(Integer.parseInt(en.group(2)) + 2000, month);
            }
        }
        for (DateTimeFormatter parser : LEGACY_DATE_PARSERS) {
            try {
                LocalDate d = LocalDate.parse(text, parser);
                return d.withDayOfMonth(1);
            } catch (DateTimeParseException ignored) {
                // next
            }
        }
        return null;
    }

    public static String formatChineseMonth(LocalDate monthStart) {
        int yy = monthStart.getYear() % 100;
        return monthStart.getMonthValue() + "月-" + String.format(Locale.ROOT, "%02d", yy);
    }

    public static String normalizeRangeLabel(String text) {
        if (text == null) {
            return "";
        }
        return text.replace('\u00A0', ' ')
                .replace('`', '~')
                .replace('～', '~')
                .replace('－', '-')
                .replace('—', '-')
                .trim();
    }

    public static boolean isMonthLabel(String label) {
        return parseStoredMonthLabel(label) != null;
    }

    private static LocalDate readMonthFromCell(Cell cell) {
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        if (type != CellType.NUMERIC) {
            return null;
        }
        if (!DateUtil.isCellDateFormatted(cell)) {
            return null;
        }
        try {
            if (cell.getLocalDateTimeCellValue() != null) {
                return cell.getLocalDateTimeCellValue().toLocalDate().withDayOfMonth(1);
            }
        } catch (Exception ignored) {
            // fall through
        }
        Date date = cell.getDateCellValue();
        if (date == null) {
            return null;
        }
        return date.toInstant().atZone(ZoneId.systemDefault()).toLocalDate().withDayOfMonth(1);
    }

    private static boolean looksLikeRange(String text) {
        return text.contains("~") || text.contains("`") || text.contains("～")
                || (text.contains("/") && text.indexOf('/') != text.lastIndexOf('/'));
    }

    private static LocalDate monthStart(int year, int month) {
        if (month < 1 || month > 12) {
            return null;
        }
        return LocalDate.of(year, month, 1);
    }

    private static int englishMonth(String token) {
        String m = token.toLowerCase(Locale.ROOT);
        switch (m) {
            case "jan":
                return 1;
            case "feb":
                return 2;
            case "mar":
                return 3;
            case "apr":
                return 4;
            case "may":
                return 5;
            case "jun":
                return 6;
            case "jul":
                return 7;
            case "aug":
                return 8;
            case "sep":
                return 9;
            case "oct":
                return 10;
            case "nov":
                return 11;
            case "dec":
                return 12;
            default:
                return -1;
        }
    }
}
