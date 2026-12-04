package com.pva.arrivalplanbitable;

import com.pva.materialplan.MpPeriodGenerator;
import org.springframework.util.StringUtils;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 矩阵列：固定 12 个月 × 每月 4 周表头；同步按年份 + 到料日期填入对应列，无数据也保留空列。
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
        public final int year;
        public final String displayLabel;
        public final String key;

        DataColumn(int year, String displayLabel) {
            this.year = year;
            this.displayLabel = displayLabel;
            this.key = columnKey(year, displayLabel);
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
    public static List<DataColumn> buildFixedTwelveMonthColumns(LocalDate today) {
        LocalDate base = today == null ? LocalDate.now(ZONE) : today;
        YearMonth start = YearMonth.from(base);
        YearMonth end = start.plusMonths(FIXED_MONTH_COUNT - 1);
        List<DataColumn> cols = new ArrayList<>();
        for (MpPeriodGenerator.Period p : MpPeriodGenerator.allMonthSegments(start, end)) {
            cols.add(new DataColumn(p.year, p.label));
        }
        return cols;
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