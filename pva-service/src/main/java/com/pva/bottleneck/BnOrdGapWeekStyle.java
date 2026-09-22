package com.pva.bottleneck;

import java.time.LocalDate;
import java.util.List;

/**
 * 订单缺口周列底色：从今天所在区间起，至 today+L/T 覆盖到的区间标浅绿，其余灰。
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
     * 列区间与 [today, today+ltDays] 有交集则绿；不含表头起点之前的历史周/月。
     * 若 today 落在某列，该列及其之前已过期但仍在 L/T 终点之前的列不标绿（仅从 today 列起）。
     */
    public static boolean withinLt(int weekIndex, int ltDays, List<String> periodLabels, LocalDate today) {
        if (ltDays <= 0 || periodLabels == null || weekIndex < 0 || weekIndex >= periodLabels.size()) {
            return false;
        }
        if (today == null) {
            today = LocalDate.now();
        }
        LocalDate ltEnd = today.plusDays(ltDays);
        int todayCol = todayColumnIndex(periodLabels, today);
        if (todayCol < 0) {
            return false;
        }
        if (weekIndex < todayCol) {
            return false;
        }
        BnPeriodRange range = BnPeriodRange.ofLabel(periodLabels.get(weekIndex), today);
        if (range == null) {
            return false;
        }
        return range.overlaps(today, ltEnd);
    }

    /** 第一个包含 today 或结束日在 today 之后的区间列。 */
    static int todayColumnIndex(List<String> periodLabels, LocalDate today) {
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
