package com.pva.bottleneck;

import java.math.BigDecimal;
import java.util.List;

/** 瓶颈汇总 Java 侧周需求：需求汇总/RD 周列已含用量与超领，直接累加，不再乘 BOM 或报废率。 */
final class BnSummaryPeriodDemand {

    private BnSummaryPeriodDemand() {
    }

    static BigDecimal opticalDpPeriod(List<String> materialNos, List<String> models, String proc, String period,
                                      BnDemandSummaryValues demandSummary, BnIntegrateValues values) {
        return sumModels(materialNos, models, period, demandSummary, BnDemandSummaryValues.GROUP_OPTICAL_DP);
    }

    static BigDecimal bnAllocPeriod(List<String> materialNos, List<String> models, String proc, String period,
                                    BnDemandSummaryValues demandSummary, BnIntegrateValues values) {
        return sumModels(materialNos, models, period, demandSummary, BnDemandSummaryValues.GROUP_BN_ALLOC);
    }

    /**
     * 与表内周列 SUMIFS 同口径：按<b>整组料号</b>（D8:D11）× 机种匹配，不筛版本。
     */
    private static BigDecimal sumModels(List<String> materialNos, List<String> models, String period,
                                        BnDemandSummaryValues demandSummary, String periodGroup) {
        if (materialNos == null || materialNos.isEmpty()) {
            return BigDecimal.ZERO;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (String model : models) {
            for (String pn : materialNos) {
                if (pn == null || pn.isEmpty()) {
                    continue;
                }
                sum = sum.add(demandSummary.qtyAllVersions(periodGroup, model, pn, period));
            }
        }
        return sum;
    }
}
