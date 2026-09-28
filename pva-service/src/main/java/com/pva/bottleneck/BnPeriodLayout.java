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

    /** 投产计划第 1 行表头（与需求汇总 PeriodGroup 一致）。 */
    public static String groupLabel(PeriodBand band) {
        return demandSummaryGroup(band);
    }

    public static String demandSummaryGroup(PeriodBand band) {
        switch (band) {
            case DP_EARLY:
            case DP_LATE:
                return BnDemandSummaryValues.GROUP_OPTICAL_DP;
            case RANGE:
            case PRE_ALLOC:
            default:
                return BnDemandSummaryValues.GROUP_BN_ALLOC;
        }
    }

    /** 导入第 1 行文案 → 需求汇总 PeriodGroup。 */
    public static String normalizePeriodGroupCaption(String raw) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        String s = raw.trim();
        if (s.contains(BnDemandSummaryValues.GROUP_OPTICAL_DP) || "DP".equalsIgnoreCase(s)) {
            return BnDemandSummaryValues.GROUP_OPTICAL_DP;
        }
        if (s.contains(BnDemandSummaryValues.GROUP_BN_ALLOC)
                || s.contains("精准分配") || s.contains("预分配") || s.contains("瓶颈分配")) {
            return BnDemandSummaryValues.GROUP_BN_ALLOC;
        }
        return "";
    }

    public interface ColLabel {
        int getCol();

        String getLabel();
    }
}
