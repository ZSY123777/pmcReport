package com.pva.proddemand;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 投产明细 / 良率周期列写死：当年 Total、baseYear 与 baseYear+1 按 1/8/15/22 拆周、次年月汇总 JAN-yy~DEC-yy。
 * 1 月版本可前置上一自然年 12/22 一周（跨年展示 / 202701W1 导出）。
 */
final class PpFixedPeriodLayout {

    static final int FIRST_PERIOD_COL_NO = 14;
    static final int FIRST_WEEK_COL_NO = 15;
    private static final int[] WEEK_DAYS = {1, 8, 15, 22};
    private static final String[] MON_TAGS = {"JAN", "FEB", "MAR", "APR", "MAY", "JUN",
            "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"};

    private PpFixedPeriodLayout() {
    }

    static List<Map<String, Object>> detailPeriodColumns(int baseYear, boolean prependPriorDec22) {
        List<Map<String, Object>> cols = new ArrayList<>();
        int colNo = FIRST_PERIOD_COL_NO;
        cols.add(periodMap(colNo++, baseYear + " Total", baseYear + " Total", PpPeriodHeader.KIND_YEAR_TOTAL, null,
                false));

        colNo = appendTwoYearWeeks(cols, colNo, baseYear, prependPriorDec22);

        String yyBase = String.format(Locale.ROOT, "%02d", baseYear % 100);
        for (int m = 1; m <= 12; m++) {
            String label = MON_TAGS[m - 1] + "-" + yyBase;
            cols.add(periodMap(colNo++, label, label, PpPeriodHeader.KIND_MONTH, null, false));
        }
        cols.add(periodMap(colNo++, baseYear + " Total", baseYear + " Total", PpPeriodHeader.KIND_YEAR_TOTAL, null,
                false));

        int nextYear = baseYear + 1;
        String yyNext = String.format(Locale.ROOT, "%02d", nextYear % 100);
        for (int m = 1; m <= 12; m++) {
            String label = MON_TAGS[m - 1] + "-" + yyNext;
            cols.add(periodMap(colNo++, label, label, PpPeriodHeader.KIND_MONTH, null, false));
        }
        cols.add(periodMap(colNo++, nextYear + " Total", nextYear + " Total", PpPeriodHeader.KIND_YEAR_TOTAL, null,
                false));
        return cols;
    }

    static List<Map<String, Object>> yieldPeriodColumns(int baseYear, boolean prependPriorDec22) {
        List<Map<String, Object>> cols = new ArrayList<>();
        appendTwoYearWeeks(cols, FIRST_PERIOD_COL_NO, baseYear, prependPriorDec22);
        return cols;
    }

    private static int appendTwoYearWeeks(List<Map<String, Object>> cols, int colNo, int baseYear,
                                          boolean prependPriorDec22) {
        if (prependPriorDec22) {
            LocalDate prior = priorDec22(baseYear);
            String full = PpPeriodHeader.formatWeekLabel(prior);
            cols.add(periodMap(colNo++, full, full, PpPeriodHeader.KIND_WEEK, prior, false));
        }
        for (int y = baseYear; y <= baseYear + 1; y++) {
            boolean shortHeader = y > baseYear;
            for (int m = 1; m <= 12; m++) {
                for (int day : WEEK_DAYS) {
                    LocalDate d = weekDate(y, m, day);
                    String full = PpPeriodHeader.formatWeekLabel(d);
                    String label = shortHeader ? shortWeekLabel(d) : full;
                    cols.add(periodMap(colNo++, label, full, PpPeriodHeader.KIND_WEEK, d, shortHeader));
                }
            }
        }
        return colNo;
    }

    static LocalDate priorDec22(int baseYear) {
        return LocalDate.of(baseYear - 1, 12, 22);
    }

    static int colNoForWeekDate(LocalDate date, int baseYear, boolean prependPriorDec22) {
        return colNoForWeekDate(date, baseYear, prependPriorDec22, false);
    }

  /** @param yieldSheet 良率无「年度 Total」占位列，周列从 {@link #FIRST_PERIOD_COL_NO} 起。 */
    static int colNoForWeekDate(LocalDate date, int baseYear, boolean prependPriorDec22, boolean yieldSheet) {
        if (date == null) {
            return -1;
        }
        int startCol = yieldSheet ? FIRST_PERIOD_COL_NO : FIRST_WEEK_COL_NO;
        if (prependPriorDec22) {
            if (date.equals(priorDec22(baseYear))) {
                return startCol;
            }
            startCol++;
        }
        int y = date.getYear();
        if (y < baseYear || y > baseYear + 1) {
            return -1;
        }
        int dayIdx = dayIndex(date.getDayOfMonth());
        if (dayIdx < 0) {
            return -1;
        }
        int weekInYear = (date.getMonthValue() - 1) * 4 + dayIdx;
        int yearBlock = y - baseYear;
        return startCol + yearBlock * 48 + weekInYear;
    }

    static int colNoForYearTotal(int year, int baseYear) {
        return colNoForYearTotal(year, baseYear, false);
    }

    static int colNoForYearTotal(int year, int baseYear, boolean prependPriorDec22) {
        if (year == baseYear) {
            return FIRST_PERIOD_COL_NO;
        }
        if (year == baseYear + 1) {
            return detailRollupStartColNo(prependPriorDec22) + 25;
        }
        return -1;
    }

    /** 周列结束后第一个 rollup 列号（当年 JAN-yy）。 */
    static int detailRollupStartColNo(boolean prependPriorDec22) {
        int weekCols = 96 + (prependPriorDec22 ? 1 : 0);
        return FIRST_WEEK_COL_NO + weekCols;
    }

    static int resolveStoredCol(PpPeriodHeader ph, int baseYear, boolean prependPriorDec22) {
        if (ph == null) {
            return -1;
        }
        if (ph.periodDate != null) {
            int week = colNoForWeekDate(ph.periodDate, baseYear, prependPriorDec22);
            if (week > 0) {
                return week;
            }
        }
        if (PpPeriodHeader.KIND_YEAR_TOTAL.equals(ph.kind)) {
            int y = yearFromTotalLabel(ph.label);
            int total = colNoForYearTotal(y, baseYear, prependPriorDec22);
            if (total > 0 && (y != baseYear || ph.colNo <= 0 || ph.colNo == total)) {
                return total;
            }
            if (y == baseYear && ph.colNo > 0) {
                return ph.colNo;
            }
        }
        if (PpPeriodHeader.KIND_MONTH.equals(ph.kind)) {
            int monthCol = colNoForMonthBand(ph.label, baseYear, prependPriorDec22);
            if (monthCol > 0) {
                return monthCol;
            }
        }
        return ph.colNo;
    }

    private static int yearFromTotalLabel(String label) {
        if (label == null) {
            return 0;
        }
        java.util.regex.Matcher full = java.util.regex.Pattern.compile("(20\\d{2})").matcher(label);
        return full.find() ? Integer.parseInt(full.group(1)) : 0;
    }

    static int colNoForMonthBand(String label, int baseYear, boolean prependPriorDec22) {
        if (label == null) {
            return -1;
        }
        int month = monthIndexFromBandLabel(label.trim());
        if (month <= 0) {
            return -1;
        }
        int year = yearFromBandLabel(label.trim());
        int rollupStart = detailRollupStartColNo(prependPriorDec22);
        if (year == baseYear) {
            return rollupStart + (month - 1);
        }
        if (year == baseYear + 1) {
            return rollupStart + 13 + (month - 1);
        }
        return -1;
    }

    static int monthIndexFromBandLabel(String label) {
        for (int i = 0; i < MON_TAGS.length; i++) {
            if (label.toUpperCase(Locale.ROOT).startsWith(MON_TAGS[i] + "-")) {
                return i + 1;
            }
        }
        java.util.regex.Matcher cn = java.util.regex.Pattern.compile("^(\\d{1,2})\\s*月").matcher(label);
        return cn.find() ? Integer.parseInt(cn.group(1)) : 0;
    }

    static int yearFromBandLabel(String label) {
        java.util.regex.Matcher yy = java.util.regex.Pattern.compile("-(\\d{2})\\s*$").matcher(label);
        if (yy.find()) {
            return 2000 + Integer.parseInt(yy.group(1));
        }
        java.util.regex.Matcher full = java.util.regex.Pattern.compile("(20\\d{2})").matcher(label);
        return full.find() ? Integer.parseInt(full.group(1)) : 0;
    }

    static LocalDate weekDate(int year, int month, int dayOfMonth) {
        int dom = Math.min(dayOfMonth, YearMonth.of(year, month).lengthOfMonth());
        return LocalDate.of(year, month, dom);
    }

    private static int dayIndex(int dom) {
        if (dom == 1) {
            return 0;
        }
        if (dom == 8) {
            return 1;
        }
        if (dom == 15) {
            return 2;
        }
        if (dom == 22) {
            return 3;
        }
        return -1;
    }

    private static String shortWeekLabel(LocalDate d) {
        return d.getMonthValue() + "/" + d.getDayOfMonth();
    }

    /** 表头第 2 行月份带：DEC-27 */
    static String monthBandLabel(LocalDate dayInMonth) {
        if (dayInMonth == null) {
            return "";
        }
        return monthRollupLabel(dayInMonth.getMonthValue(), dayInMonth.getYear());
    }

    /** 与主页 grid 一致：JAN-27 … DEC-27 */
    static String monthRollupLabel(int month1to12, int year) {
        if (month1to12 < 1 || month1to12 > 12) {
            return "";
        }
        return MON_TAGS[month1to12 - 1] + "-" + String.format(Locale.ROOT, "%02d", year % 100);
    }

    /** 与主页一致：2027 Total */
    static String yearTotalLabel(int year) {
        return year + " Total";
    }

    private static Map<String, Object> periodMap(int colNo, String label, String labelFull, String kind,
                                                 LocalDate periodDate, boolean shortHeader) {
        Map<String, Object> col = new LinkedHashMap<>();
        col.put("key", "p" + colNo);
        col.put("label", label);
        col.put("labelFull", labelFull);
        col.put("kind", kind);
        if (periodDate != null) {
            col.put("periodDate", periodDate.toString());
        }
        if (shortHeader) {
            col.put("shortHeader", Boolean.TRUE);
        }
        return col;
    }
}
