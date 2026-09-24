package com.pva.bottleneck;

import java.math.BigDecimal;
import java.util.List;

/** 瓶颈汇总 Java 侧周需求：需求汇总/RD 周列已含用量，按机种乘 (1+报废率)，不再乘 BOM。 */
final class BnSummaryPeriodDemand {

    private BnSummaryPeriodDemand() {
    }

    static BigDecimal opticalDpPeriod(List<String> models, String pn, String proc, String period,
                                      BnDemandSummaryValues demandSummary, BnIntegrateValues values) {
        return sumWithScrap(models, pn, proc, period, demandSummary, values, BnDemandSummaryValues.GROUP_OPTICAL_DP);
    }

    static BigDecimal bnAllocPeriod(List<String> models, String pn, String proc, String period,
                                    BnDemandSummaryValues demandSummary, BnIntegrateValues values) {
        return sumWithScrap(models, pn, proc, period, demandSummary, values, BnDemandSummaryValues.GROUP_BN_ALLOC);
    }

    private static BigDecimal sumWithScrap(List<String> models, String pn, String proc, String period,
                                           BnDemandSummaryValues demandSummary, BnIntegrateValues values,
                                           String periodGroup) {
        BigDecimal sum = BigDecimal.ZERO;
        for (String model : models) {
            String ver = demandSummary.versionFor(model, pn);
            BigDecimal week = demandSummary.qty(periodGroup, model, pn, ver, period);
            BigDecimal scrap = values.resolveScrapNumeric(model, proc, pn);
            sum = sum.add(BnMaterialDemandQty.fromTableWeek(week, scrap));
        }
        return sum;
    }
}
