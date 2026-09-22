package com.pva.bottleneck;

import java.util.ArrayList;
import java.util.List;

/**
 * 投产计划 / RD总需求 时间列分组：精准分配（周区间）→ 预分配（前3个月）→ DP（其余月份，前6月黄、之后蓝）。
 */
public final class BnPeriodLayout {

    public enum PeriodBand {
        RANGE,
        PRE_ALLOC,
        DP_EARLY,
        DP_LATE
    }

    public static final class ClassifiedPeriod {
        public final int col;
        public final String label;
        public final PeriodBand band;

        public ClassifiedPeriod(int col, String label, PeriodBand band) {
            this.col = col;
            this.label = label;
            this.band = band;
        }
    }

    private BnPeriodLayout() {
    }

    public static List<ClassifiedPeriod> classify(List<? extends ColLabel> periods) {
        List<ClassifiedPeriod> result = new ArrayList<ClassifiedPeriod>();
        int monthIndex = 0;
        int dpIndex = 0;
        for (ColLabel pc : periods) {
            PeriodBand band;
            if (BnPeriodUtil.isMonthLabel(pc.getLabel())) {
                monthIndex++;
                if (monthIndex <= 3) {
                    band = PeriodBand.PRE_ALLOC;
                } else {
                    dpIndex++;
                    band = dpIndex <= 6 ? PeriodBand.DP_EARLY : PeriodBand.DP_LATE;
                }
            } else {
                band = PeriodBand.RANGE;
            }
            result.add(new ClassifiedPeriod(pc.getCol(), pc.getLabel(), band));
        }
        return result;
    }

    public static String groupLabel(PeriodBand band) {
        switch (band) {
            case RANGE:
                return BnSheetHeaders.PROD_PLAN_GROUP;
            case PRE_ALLOC:
                return "预分配";
            case DP_EARLY:
            case DP_LATE:
                return "DP";
            default:
                return "";
        }
    }

    public interface ColLabel {
        int getCol();

        String getLabel();
    }
}
