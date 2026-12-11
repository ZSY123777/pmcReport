package com.pva.arrivalplanbitable;

import com.pva.materialplan.MpPeriodGenerator;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 矩阵列：固定 12 个月 × 每月 4 周表头；同步按年份 + 飞书「归属时间」区间填入对应列，无数据也保留空列。
 *
 * <p>周列之后追加每个月的汇总列（如 {@code Dec-26}），值为该月 4 个周段的合计（直接写值，不写公式）。</p>
 */
public final class ArrivalPlanBitablePeriods {

    public static final int FIXED_MONTH_COUNT = 12;

    private static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    /** 月内第四段起始日（22～月末） */
    private static final int FOURTH_WEEK_START_DAY = 22;

    /** 兼容 12/15`12/21、12.15~12.21、12`1~12`7 等写法 */
    private static final Pattern PERIOD_PARTS = Pattern.compile(
            "^(\\d{1,2})[\\./`´'](\\d{1,2})[~`´](\\d{1,2})[\\./`´'](\\d{1,2})$");

    private static final Pattern CANONICAL = Pattern.compile(
            "^(\\d{1,2})/(\\d{1,2})`(\\d{1,2})/(\\d{1,2})$");

    private ArrivalPlanBitablePeriods() {
    }

    public static final class DataColumn implements Comparable<DataColumn> {
        /** 列类型：周段列 or 月汇总列 */
        public enum Kind { WEEK, MONTH }

        public final int year;
        public final String displayLabel;
        public final String key;
        public final Kind kind;
        /** 月汇总列：汇总的月份（1~12）；周列=0 */
        public final int month;
        /** 月汇总列：该月周列的 key；周列=空 */
        public final List<String> sourceKeys;

        DataColumn(int year, String displayLabel) {
            this(year, displayLabel, Kind.WEEK, 0, Collections.emptyList());
        }

        DataColumn(int year, String displayLabel, Kind kind, int month, List<String> sourceKeys) {
            this.year = year;
            this.displayLabel = displayLabel;
            this.kind = kind;
            this.month = month;
            this.sourceKeys = sourceKeys == null ? Collections.emptyList() : sourceKeys;
            this.key = kind == Kind.MONTH
                    ? monthSummaryKey(year, month)
                    : columnKey(year, displayLabel);
        }

        public boolean isMonthSummary() {
            return kind == Kind.MONTH;
        }

        @Override
        public int compareTo(DataColumn other) {
            int y = Integer.compare(this.year, other.year);
            if (y != 0) {
                return y;
            }
            return Integer.compare(sortKey(this.displayLabel), sortKey(other.displayLabel));
        }
    }

    public static String normalizePeriodLabel(String raw) {
        return normalizePeriodLabel(raw, null);
    }

    /**
     * 将飞书多种写法归一为 12/15`12/21；有年份时把「22 日～非月末」的第四段结束日改为当月最后一天。
     */
    public static String normalizePeriodLabel(String raw, Integer planYear) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim().replace('´', '`').replace('\'', '`').replace(" ", "");
        Matcher m = PERIOD_PARTS.matcher(s);
        if (!m.matches()) {
            m = CANONICAL.matcher(s);
        }
        if (!m.matches()) {
            return s;
        }
        int m1 = Integer.parseInt(m.group(1));
        int d1 = Integer.parseInt(m.group(2));
        int m2 = Integer.parseInt(m.group(3));
        int d2 = Integer.parseInt(m.group(4));
        d2 = adjustFourthWeekEnd(m1, d1, m2, d2, planYear);
        return formatCanonical(m1, d1, m2, d2);
    }

    /**
     * 飞书公式若把第四段算到 12/28（按自然周），业务要求 22 日起至当月最后一天。
     */
    private static int adjustFourthWeekEnd(int month1, int day1, int month2, int day2, Integer planYear) {
        if (planYear == null || planYear < 1900 || planYear > 2100) {
            return day2;
        }
        if (day1 != FOURTH_WEEK_START_DAY || month1 != month2) {
            return day2;
        }
        int last = YearMonth.of(planYear, month1).lengthOfMonth();
        if (day2 < last) {
            return last;
        }
        return day2;
    }

    private static String formatCanonical(int month1, int day1, int month2, int day2) {
        return month1 + "/" + day1 + "`" + month2 + "/" + day2;
    }

    public static String columnKey(int year, String periodLabel) {
        return year + "|" + normalizePeriodLabel(periodLabel, year);
    }

    /** 月汇总列的 key，如 {@code 2026|M12}。 */
    public static String monthSummaryKey(int year, int month) {
        return year + "|M" + month;
    }

    /** 月汇总列表头文案，如 {@code Dec-26}。 */
    public static String monthSummaryLabel(int year, int month) {
        String mon = java.time.Month.of(month).getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
        return mon + "-" + String.format(Locale.ENGLISH, "%02d", Math.floorMod(year, 100));
    }

    /** 按到料日落入月内四周，写入矩阵用（与飞书表头「归属时间」展示格式一致）。 */
    public static String periodLabelForArrivalDate(LocalDate arrivalDate, int planYear) {
        if (arrivalDate == null || planYear < 1900) {
            return "";
        }
        int month = arrivalDate.getMonthValue();
        int day = arrivalDate.getDayOfMonth();
        int start;
        int end;
        if (day <= 7) {
            start = 1;
            end = 7;
        } else if (day <= 14) {
            start = 8;
            end = 14;
        } else if (day <= 21) {
            start = 15;
            end = 21;
        } else {
            start = FOURTH_WEEK_START_DAY;
            end = YearMonth.of(planYear, month).lengthOfMonth();
        }
        return formatCanonical(month, start, month, end);
    }

    /** 从今天所在月起连续 {@link #FIXED_MONTH_COUNT} 个月，每月 4 段（含空列）。 */
    public static List<DataColumn> buildFixedTwelveMonthWeekColumns(LocalDate today) {
        LocalDate base = today == null ? LocalDate.now(ZONE) : today;
        YearMonth start = YearMonth.from(base);
        YearMonth end = start.plusMonths(FIXED_MONTH_COUNT - 1);
        List<DataColumn> cols = new ArrayList<>();
        for (MpPeriodGenerator.Period p : MpPeriodGenerator.allMonthSegments(start, end)) {
            cols.add(new DataColumn(p.year, p.label));
        }
        return cols;
    }

    /**
     * 周列 + 每月汇总列：周列铺满 12 个月后，按月顺序追加 {@code Dec-26} 这类月合计列。
     * 月合计列为「值」列，直接由该月各周列相加，不写 Excel 公式。
     */
    public static List<DataColumn> buildFixedTwelveMonthColumns(LocalDate today) {
        List<DataColumn> weekCols = buildFixedTwelveMonthWeekColumns(today);
        List<DataColumn> cols = new ArrayList<>(weekCols);

        Map<String, List<String>> keysByMonth = new LinkedHashMap<>();
        for (DataColumn c : weekCols) {
            keysByMonth.computeIfAbsent(c.year + "|" + monthOf(c), k -> new ArrayList<>()).add(c.key);
        }
        for (Map.Entry<String, List<String>> e : keysByMonth.entrySet()) {
            String[] parts = e.getKey().split("\\|");
            int y = Integer.parseInt(parts[0]);
            int m = Integer.parseInt(parts[1]);
            cols.add(new DataColumn(y, monthSummaryLabel(y, m), DataColumn.Kind.MONTH, m, e.getValue()));
        }
        return cols;
    }

    private static int monthOf(DataColumn c) {
        Matcher m = CANONICAL.matcher(normalizePeriodLabel(c.displayLabel));
        return m.matches() ? Integer.parseInt(m.group(1)) : 0;
    }

    public static List<DataColumn> buildFixedTwelveMonthColumns() {
        return buildFixedTwelveMonthColumns(LocalDate.now(ZONE));
    }

    /** 将入库行汇总到固定表头列 key（年份 + 周段文案须与表头一致）。 */
    public static String columnKeyForStoredRow(ArrivalPlanBitableStore.ArrivalPlanBitableRow row) {
        if (row == null || row.planYear <= 0 || !StringUtils.hasText(row.periodLabel)) {
            return "";
        }
        return columnKey(row.planYear, normalizePeriodLabel(row.periodLabel, row.planYear));
    }

    public static List<Map<String, Object>> toJsonPeriods(List<DataColumn> columns) {
        List<Map<String, Object>> out = new ArrayList<>();
        int colNo = 1;
        for (DataColumn c : columns) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("year", c.year);
            m.put("label", c.displayLabel);
            m.put("displayLabel", c.displayLabel);
            m.put("colNo", colNo++);
            m.put("key", c.key);
            m.put("kind", c.isMonthSummary() ? "month" : "week");
            if (c.isMonthSummary()) {
                m.put("month", c.month);
                m.put("monthLabel", c.displayLabel);
                m.put("sourceKeys", new ArrayList<>(c.sourceKeys));
            }
            out.add(m);
        }
        return out;
    }

    static int sortKey(String periodLabel) {
        String s = normalizePeriodLabel(periodLabel);
        Matcher m = CANONICAL.matcher(s);
        if (m.matches()) {
            int month = Integer.parseInt(m.group(1));
            int day = Integer.parseInt(m.group(2));
            return month * 100 + day;
        }
        return Integer.MAX_VALUE;
    }
}