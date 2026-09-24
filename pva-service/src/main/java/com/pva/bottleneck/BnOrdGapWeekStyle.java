package com.pva.bottleneck;

import java.time.LocalDate;
import java.util.List;

/**
 * 订单缺口周列底色：与第 1 行累计「天数」及 L/T 列一致——
 * 自表头首列起，累计天数 ≤ L/T 的列为浅绿（含 today 之前已过去的周，如 9/1~9/7）。
 */
public final class BnOrdGapWeekStyle {

    /** RGB(198, 239, 206) */
    public static final int LT_GREEN_R = 198;
    public static final int LT_GREEN_G = 239;
    public static final int LT_GREEN_B = 206;

    /** RGB(217, 217, 217) */
    public static final int BEYOND_LT_GRAY = 217;

    private BnOrdGapWeekStyle() {
    }

    /**
     * 是否与导出表第 1 行累计天数 + L/T 窗口一致（LT 内浅绿列）。
     * 仅看累计天数，不因列结束日早于 today 而改灰。
     */
    public static boolean withinLt(int weekIndex, int ltDays, List<String> periodLabels, LocalDate today) {
        if (ltDays <= 0 || periodLabels == null || weekIndex < 0 || weekIndex >= periodLabels.size()) {
            return false;
        }
        double[] cum = BnWeekLtDays.cumulativeDays(periodLabels);
        if (weekIndex >= cum.length) {
            return false;
        }
        return cum[weekIndex] <= ltDays;
    }

    /** 第一个结束日不在 today 之前的区间列（辅助/测试用，不参与底色）。 */
    static int todayColumnIndex(List<String> periodLabels, LocalDate today) {
        if (today == null) {
            today = LocalDate.now();
        }
        for (int i = 0; i < periodLabels.size(); i++) {
            BnPeriodRange range = BnPeriodRange.ofLabel(periodLabels.get(i), today);
            if (range == null) {
                continue;
            }
            if (!range.end.isBefore(today)) {
                return i;
            }
        }
        return -1;
    }
}
