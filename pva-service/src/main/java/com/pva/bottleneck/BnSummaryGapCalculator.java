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
            demandCum = demandCum.add(totalDemandBefore(models, pn, proc, period, demandSummary, values));
            addCum = addCum.add(totalDemandAfter(models, pn, proc, period, demandSummary, values))
                    .add(periodQty.arrival(pn, period));
            gaps.put(period, stock.subtract(demandCum).add(addCum));
        }
        return gaps;
    }

    private static BigDecimal totalDemandBefore(List<String> models, String pn, String proc, String period,
                                                BnDemandSummaryValues demandSummary, BnIntegrateValues values) {
        BigDecimal usageSum = BigDecimal.ZERO;
        for (String model : models) {
            String ver = version(demandSummary, model, pn);
            BigDecimal week = demandSummary.qty(BnDemandSummaryValues.GROUP_OPTICAL_DP, model, pn, ver, period);
            BigDecimal usage = usageQty(values, demandSummary, model, proc, pn);
            usageSum = usageSum.add(week.multiply(usage));
        }
        return usageSum.multiply(BigDecimal.ONE.add(scrapFactor(values, models.get(0), proc, pn)));
    }

    private static BigDecimal totalDemandAfter(List<String> models, String pn, String proc, String period,
                                               BnDemandSummaryValues demandSummary, BnIntegrateValues values) {
        BigDecimal usageSum = BigDecimal.ZERO;
        for (String model : models) {
            String ver = version(demandSummary, model, pn);
            BigDecimal week = demandSummary.qty(BnDemandSummaryValues.GROUP_BN_ALLOC, model, pn, ver, period);
            BigDecimal usage = usageQty(values, demandSummary, model, proc, pn);
            usageSum = usageSum.add(week.multiply(usage));
        }
        return usageSum.multiply(BigDecimal.ONE.add(scrapFactor(values, models.get(0), proc, pn)));
    }

    private static BigDecimal usageQty(BnIntegrateValues values, BnDemandSummaryValues demandSummary,
                                       String model, String proc, String pn) {
        BigDecimal qty = values.bomQty(model, proc, pn);
        if (qty != null && qty.compareTo(BigDecimal.ZERO) != 0) {
            return qty;
        }
        BigDecimal dsQty = demandSummary.qtyBomFor(model, pn);
        return dsQty == null ? BigDecimal.ZERO : dsQty;
    }

    private static BigDecimal scrapFactor(BnIntegrateValues values, String model, String proc, String pn) {
        BigDecimal scrap = values.resolveScrapNumeric(model, proc, pn);
        return scrap == null ? BigDecimal.ZERO : scrap;
    }

    private static String version(BnDemandSummaryValues demandSummary, String model, String pn) {
        String ver = demandSummary.versionFor(model, pn);
        return ver == null ? "" : ver;
    }

    private static BigDecimal nz(BigDecimal val) {
        return val == null ? BigDecimal.ZERO : val;
    }
}
