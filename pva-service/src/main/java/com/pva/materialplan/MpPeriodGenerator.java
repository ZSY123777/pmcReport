package com.pva.materialplan;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * 缺料管理在线表：动态周区间列生成（与前端 mpPeriods.js 规则一致）。
 *
 * <p>每月均分 4 段：1~7、8~14、15~21、22~月末；从「今天所在的那一段」开始，
 * 铺到「今天起第 13 个月」的最后一段。区间文案用反引号分隔，如 {@code 11/15`11/21}。</p>
 */
public final class MpPeriodGenerator {

    /** 结束月偏移：今天起第 13 个月（含）的最后一周。 */
    public static final int END_OFFSET_MONTH = 13;

    private static final int[] SEG_START_DAY = {1, 8, 15, 22};

    private MpPeriodGenerator() {
    }

    /** 一个期间列。 */
    public static final class Period {
        /** 区间起始日所属年份（横向第 1 行）。 */
        public final int year;
        /** 区间文案，如 11/15`11/21。 */
        public final String label;
        /** 列序号，从 1 开始。 */
        public final int colNo;
        public final LocalDate start;
        public final LocalDate end;

        Period(int year, String label, int colNo, LocalDate start, LocalDate end) {
            this.year = year;
            this.label = label;
            this.colNo = colNo;
            this.start = start;
            this.end = end;
        }
    }

    /** 指定起止日的区间（与 {@link #build} 文案格式一致）。 */
    public static Period periodForRange(LocalDate start, LocalDate end) {
        if (start == null || end == null) {
            throw new IllegalArgumentException("start/end required");
        }
        return new Period(start.getYear(),
                start.getMonthValue() + "/" + start.getDayOfMonth() + "`"
                        + end.getMonthValue() + "/" + end.getDayOfMonth(),
                0, start, end);
    }

    /** 列出某月起止月之间每个月的 4 个自然周区间。 */
    public static List<Period> allMonthSegments(YearMonth from, YearMonth to) {
        List<Period> out = new ArrayList<>();
        if (from == null || to == null || from.isAfter(to)) {
            return out;
        }
        for (YearMonth ym = from; !ym.isAfter(to); ym = ym.plusMonths(1)) {
            int lastDay = ym.lengthOfMonth();
            for (int seg = 0; seg < 4; seg++) {
                int s = SEG_START_DAY[seg];
                int e = seg == 3 ? lastDay : SEG_START_DAY[seg + 1] - 1;
                out.add(periodForRange(ym.atDay(s), ym.atDay(e)));
            }
        }
        return out;
    }

    /** 今天所在月是第几段（0~3）。 */
    public static int segmentIndex(LocalDate date) {
        int day = date.getDayOfMonth();
        if (day <= 7) {
            return 0;
        }
        if (day <= 14) {
            return 1;
        }
        if (day <= 21) {
            return 2;
        }
        return 3;
    }

    /** 以今天为基准生成默认区间列。 */
    public static List<Period> buildDefault() {
        return build(LocalDate.now());
    }

    /** @param today 执行时间基准 */
    public static List<Period> build(LocalDate today) {
        List<Period> out = new ArrayList<Period>();
        int startSeg = segmentIndex(today);
        YearMonth base = YearMonth.from(today);
        int colNo = 1;
        for (int offset = 0; offset <= END_OFFSET_MONTH; offset++) {
            YearMonth ym = base.plusMonths(offset);
            int lastDay = ym.lengthOfMonth();
            for (int seg = 0; seg < 4; seg++) {
                if (offset == 0 && seg < startSeg) {
                    continue;
                }
                int s = SEG_START_DAY[seg];
                int e = seg == 3 ? lastDay : SEG_START_DAY[seg + 1] - 1;
                LocalDate sd = ym.atDay(s);
                LocalDate ed = ym.atDay(e);
                out.add(new Period(sd.getYear(), sd.getMonthValue() + "/" + sd.getDayOfMonth()
                        + "`" + ed.getMonthValue() + "/" + ed.getDayOfMonth(),
                        colNo++, sd, ed));
            }
        }
        return out;
    }
}