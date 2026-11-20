package com.pva.bottleneck;

import java.time.LocalDate;
import java.util.List;

/**
 * 订单缺口周列底色：与第 1 行累计「天数」及 L/T 列一致——
 * 自表头首列起，累计天数 ≤ L/T 的列为浅绿（含 today 之前已过去的周，如 9/1~9/7）。
 */
public final class BnOrdGapWeekStyle {

    /** 订单缺口（RGB 173,216,141 / #ADD88D） */
    public static final int LT_GREEN_R = 173;
    public static final int LT_GREEN_G = 216;
    public static final int LT_GREEN_B = 141;

    /** 投产缺口（RGB 252,228,211 / #FCE4D3） */
    public static final int PROD_GAP_LT_R = 252;
    public static final int PROD_GAP_LT_G = 228;
    public static final int PROD_GAP_LT_B = 211;

    /** RGB(217, 217, 217) */
    public static final int BEYOND_LT_GRAY = 217;

    /** 制程组头行（PCBA / COC / CB / OB …）淡黄 RGB 255,243,202 / #FFF3CA */
    public static final int PROC_GROUP_R = 255;
    public static final int PROC_GROUP_G = 243;
    public static final int PROC_GROUP_B = 202;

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
