package com.pva.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 季度报告版本号：库内按 YYYYMM 存快照；选版规则见 {@link #snapshotMonth}。
 */
final class QuarterlyReportVersionLogic {

    private QuarterlyReportVersionLogic() {}

    static int quarterEndMonth(String quarterKey) {
        if (quarterKey == null) {
            return 12;
        }
        switch (quarterKey.toLowerCase(Locale.ROOT)) {
            case "q1":
                return 3;
            case "q2":
                return 6;
            case "q3":
                return 9;
            case "q4":
            default:
                return 12;
        }
    }

    /**
     * 该季度页使用的快照月份：不超过季度末的、库内已有的最大月；若还没有则取当年库内最大月。
     */
    static int snapshotMonth(List<Integer> monthsInYear, String quarterKey) {
        int end = quarterEndMonth(quarterKey);
        if (monthsInYear == null || monthsInYear.isEmpty()) {
            return end;
        }
        List<Integer> sorted = new ArrayList<>(monthsInYear);
        Collections.sort(sorted);
        int snap = 0;
        for (int m : sorted) {
            if (m >= 1 && m <= 12 && m <= end) {
                snap = Math.max(snap, m);
            }
        }
        if (snap > 0) {
            return snap;
        }
        /* 库内尚无 ≤ 季度末 的快照：文案与版本上限仍按季度末（Q1 → 1~3 月 / 202603） */
        return end;
    }

    static String monthRangeLabel(int snapshotMonth) {
        int m = Math.max(1, Math.min(12, snapshotMonth));
        return "1~" + m + "月";
    }

    /** 标准值 = 已发生月份 / 12（四舍五入），如 3 月→25%，8 月→67%。 */
    static int standardRatePercent(int month) {
        int m = Math.max(1, Math.min(12, month));
        return (int) Math.round(m * 100.0 / 12.0);
    }

    static String versionNo(int year, int month) {
        int m = Math.max(1, Math.min(12, month));
        return String.format(Locale.ROOT, "%04d%02d", year, m);
    }

    static int parseMonthFromVersionNo(String versionNo) {
        if (versionNo == null || versionNo.length() != 6) {
            return 0;
        }
        try {
            return Integer.parseInt(versionNo.substring(4, 6), 10);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
