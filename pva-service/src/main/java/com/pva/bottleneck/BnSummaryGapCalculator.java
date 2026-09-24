package com.pva.bottleneck;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 瓶颈汇总：分配前总缺口（与 totalGapWeek before=true 同结构，导出期 Java 先算）。 */
final class BnSummaryGapCalculator {

    private BnSummaryGapCalculator() {
    }

    static Map<String, BigDecimal> gapBeforeByPeriod(BnIntegrateValues values,
                                                     BnDemandSummaryValues demandSummary,
                                                     BnPeriodQtyValues periodQty,
                                                     String pn,
                                                     String proc,
                                                     List<String> models,
                                                     List<String> periodLabels) {
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        if (models == null || models.isEmpty() || periodLabels == null) {
            return gaps;
        }
        BigDecimal stock = nz(values.summaryStockQtyCombined(pn));
        BigDecimal demandCum = BigDecimal.ZERO;
        BigDecimal addCum = BigDecimal.ZERO;
        for (String period : periodLabels) {
            demandCum = demandCum.add(
                    BnSummaryPeriodDemand.opticalDpPeriod(models, pn, proc, period, demandSummary, values));
            addCum = addCum.add(arrivalForAltGroup(periodQty, values, pn, period));
            gaps.put(period, stock.subtract(demandCum).add(addCum));
        }
        return gaps;
    }

    private static BigDecimal arrivalForAltGroup(BnPeriodQtyValues periodQty, BnIntegrateValues values,
                                               String anchorPn, String period) {
        BigDecimal sum = BigDecimal.ZERO;
        for (String member : values.altGroupMembers(anchorPn)) {
            sum = sum.add(periodQty.arrival(member, period));
        }
        return sum;
    }

    private static BigDecimal nz(BigDecimal val) {
        return val == null ? BigDecimal.ZERO : val;
    }
}
