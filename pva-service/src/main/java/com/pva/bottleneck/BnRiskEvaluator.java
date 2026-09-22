package com.pva.bottleneck;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 导出时按分配前总缺口（或机种投产缺口）先算后写备注/风险等级。 */
public final class BnRiskEvaluator {

    private BnRiskEvaluator() {
    }

    public static String evaluate(List<String> periodLabels, Map<String, BigDecimal> gapByPeriod, Integer ltDays) {
        if (periodLabels == null || periodLabels.isEmpty() || gapByPeriod == null || gapByPeriod.isEmpty()) {
            return "";
        }
        LocalDate today = LocalDate.now();
        LocalDate emergencyEnd = today.plusDays(30);
        int lt = ltDays == null ? 0 : Math.max(0, ltDays);
        LocalDate ltDate = today.plusDays(lt);

        boolean emergency = false;
        boolean high = false;
        boolean potential = false;

        for (String period : periodLabels) {
            BigDecimal gap = gapByPeriod.get(period);
            if (gap == null || gap.compareTo(BigDecimal.ZERO) >= 0) {
                continue;
            }
            String hdr = exportHdr(period);
            int kind = BnRiskPeriodFlags.classify(hdr, today, emergencyEnd);
            if (kind == BnRiskPeriodFlags.KIND_EMERGENCY_WEEK) {
                emergency = true;
            } else if (kind == BnRiskPeriodFlags.KIND_HIGH_WEEK) {
                high = true;
            } else if (kind == BnRiskPeriodFlags.KIND_MONTH) {
                LocalDate month = BnPeriodUtil.parseStoredMonthLabel(hdr);
                if (month != null) {
                    LocalDate monthStart = month.withDayOfMonth(1);
                    LocalDate monthEnd = month.withDayOfMonth(month.lengthOfMonth());
                    if (!ltDate.isBefore(monthStart) && !ltDate.isAfter(monthEnd)) {
                        potential = true;
                    }
                }
            }
        }
        if (emergency) {
            return "紧急停线风险";
        }
        if (high) {
            return "高风险预警";
        }
        if (potential) {
            return "潜在风险监控";
        }
        return "";
    }

    private static String exportHdr(String label) {
        return BnPeriodUtil.exportRangeLabel(BnPeriodUtil.normalizeStoredLabel(label));
    }
}
