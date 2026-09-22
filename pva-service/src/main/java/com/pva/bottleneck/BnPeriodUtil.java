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
 * 瓶颈时间列：周区间原样保留（9/1`9/7 或 9/1~9/7 不互转）；月份入库为中文（12月-26），导出为 Excel 日期 + Dec-26 显示。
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

    /** 导入：写入数据库的 PeriodLabel（周区间读原始值，不用显示格式里的 ~）。 */
    public static String importLabel(Cell cell) {
        return importPeriodHeaderLabel(cell);
    }

    /** 期间列表头：月份走日期格；周区间用 rawCellText 保留 ` / ~ 原样。 */
    public static String importPeriodHeaderLabel(Cell cell) {
        if (cell == null) {
            return "";
        }
        LocalDate month = readMonthFromCell(cell);
        if (month != null) {
            return formatChineseMonth(month);
        }
        String text = CellValues.rawCellText(cell).trim();
        if (text.isEmpty()) {
            return "";
        }
        LocalDate parsed = parseStoredMonthLabel(text);
        if (parsed != null && !looksLikeRange(text)) {
            return formatChineseMonth(parsed);
        }
        return importRangeLabel(text);
    }

    /** 周区间：只去空白/全角数字，不改 ` ~ 等分隔符。 */
    public static String importRangeLabel(String text) {
        if (text == null) {
            return "";
        }
        return normalizeStoredLabel(text.replace('\u00A0', ' ').trim());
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

    /** @deprecated 使用 {@link #importRangeLabel}；保留兼容，不再转换分隔符。 */
    public static String normalizeRangeLabel(String text) {
        return importRangeLabel(text);
    }

    /** 导出周区间列：与库内 PeriodLabel 一致，不转换分隔符。 */
    public static String exportRangeLabel(String text) {
        return importRangeLabel(text);
    }

    /** 从库读出后的统一形式（各 BN_* 表 qty 映射、表头导出共用，不改编译符）。 */
    public static String canonicalPeriodLabel(String label) {
        return importRangeLabel(label);
    }

    /**
     * 跨表匹配用：周区间仅把 ~ ～ 视为与 ` 等价（不写库、不改导出）。
     * 瓶颈汇总公式 MATCH 亦用类似 SUBSTITUTE 兜底。
     */
    public static String rangeMatchKey(String label) {
        String t = canonicalPeriodLabel(label);
        if (!isWeekRangeLabel(t)) {
            return t;
        }
        return t.replace('~', '`').replace('～', '`');
    }

    public static boolean rangeLabelsMatch(String a, String b) {
        return rangeMatchKey(a).equals(rangeMatchKey(b));
    }

    public static int indexOfRangeSeparator(String text) {
        if (text == null) {
            return -1;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '`' || c == '~' || c == '～') {
                return i;
            }
        }
        return -1;
    }

    /**
     * 修复 sqlcmd/PowerShell 误删反引号导致的周标签，如 {@code 4/14/7} → {@code 4/1`4/7}。
     * 已有区间分隔符或非数字月份则原样返回。
     */
    public static String repairCorruptedWeekRangeLabel(String label) {
        String text = normalizeStoredLabel(label);
        if (text.isEmpty() || indexOfRangeSeparator(text) >= 0) {
            return text;
        }
        int slash1 = text.indexOf('/');
        if (slash1 <= 0) {
            return text;
        }
        String month = text.substring(0, slash1);
        if (!month.matches("\\d+")) {
            return text;
        }
        String rest = text.substring(slash1 + 1);
        int monthPos = rest.indexOf(month);
        if (monthPos <= 0) {
            return text;
        }
        String dayStart = rest.substring(0, monthPos);
        String dayEnd = rest.substring(monthPos + month.length() + 1);
        if (dayStart.isEmpty() || dayEnd.isEmpty()
                || !dayStart.matches("\\d+") || !dayEnd.matches("\\d+")) {
            return text;
        }
        return month + "/" + dayStart + '`' + month + "/" + dayEnd;
    }

    /** 拆月传入存储过程的周标签必须含区间分隔符。 */
    public static void requireWeekRangeLabels(Iterable<String> weekLabels) {
        if (weekLabels == null) {
            throw new IllegalStateException("周标签为空");
        }
        for (String week : weekLabels) {
            if (week == null || indexOfRangeSeparator(week) < 0) {
                throw new IllegalStateException("周标签缺少区间分隔符（`）：" + week);
            }
        }
    }

    public static boolean isMonthLabel(String label) {
        return parseStoredMonthLabel(label) != null;
    }

    /** 周区间列（9/1`9/7 等），非月份。 */
    public static boolean isWeekRangeLabel(String label) {
        if (label == null) {
            return false;
        }
        String text = normalizeStoredLabel(label);
        return !text.isEmpty() && looksLikeRange(text);
    }

    public static boolean isRecognizedPeriodLabel(String label) {
        return isMonthLabel(label) || isWeekRangeLabel(label);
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
