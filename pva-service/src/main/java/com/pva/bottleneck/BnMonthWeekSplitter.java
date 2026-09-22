package com.pva.bottleneck;

import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** 将库内月份标签拆成 4 个周区间（7+7+7+余天），末周承接原月量。 */
public final class BnMonthWeekSplitter {

    public static final int WEEKS_PER_MONTH = 4;

    private BnMonthWeekSplitter() {
    }

    public static List<String> weekLabelsForMonth(String monthLabel) {
        LocalDate month = BnPeriodUtil.parseStoredMonthLabel(monthLabel);
        if (month == null) {
            throw new IllegalArgumentException("不是月份列：" + monthLabel);
        }
        YearMonth ym = YearMonth.from(month);
        int mo = ym.getMonthValue();
        int lastDay = ym.lengthOfMonth();
        List<String> out = new ArrayList<>(WEEKS_PER_MONTH);
        out.add(weekRange(mo, 1, Math.min(7, lastDay)));
        out.add(weekRange(mo, 8, Math.min(14, lastDay)));
        out.add(weekRange(mo, 15, Math.min(21, lastDay)));
        out.add(weekRange(mo, 22, lastDay));
        return out;
    }

    public static String weekRange(int month, int dayStart, int dayEnd) {
        if (dayStart > dayEnd) {
            return month + "/" + dayStart + "`" + month + "/" + dayStart;
        }
        return month + "/" + dayStart + "`" + month + "/" + dayEnd;
    }

    /** 导出显示：英文月缩写-年，与 Excel Dec-26 一致。 */
    public static String displayMonth(String monthLabel) {
        LocalDate month = BnPeriodUtil.parseStoredMonthLabel(monthLabel);
        if (month == null) {
            return monthLabel;
        }
        String abbr = month.getMonth().name().substring(0, 1).toUpperCase(Locale.ROOT)
                + month.getMonth().name().substring(1, 3).toLowerCase(Locale.ROOT);
        return abbr + "-" + String.format(Locale.ROOT, "%02d", month.getYear() % 100);
    }
}
