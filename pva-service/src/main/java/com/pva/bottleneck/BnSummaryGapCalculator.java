package com.pva.bottleneck;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 瓶颈汇总：分配前/后总缺口（与 {@link BnSummaryFormulaBuilder#totalGapWeek} 同结构，导出期 Java 先算）。 */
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
        return gapByPeriod(values, demandSummary, periodQty, pn, proc, models, periodLabels, false,
                values == null ? null : values.altGroupMembersForSummary(pn));
    }

    /** 分配后总缺口：周需求取需求汇总「瓶颈分配-物料」。 */
    static Map<String, BigDecimal> gapAfterByPeriod(BnIntegrateValues values,
                                                    BnDemandSummaryValues demandSummary,
                                                    BnPeriodQtyValues periodQty,
                                                    String pn,
                                                    String proc,
                                                    List<String> models,
                                                    List<String> periodLabels) {
        return gapAfterByPeriod(values, demandSummary, periodQty, pn, proc, models, periodLabels,
                values == null ? null : values.altGroupMembersForSummary(pn));
    }

    /**
     * @param materialNos 块内料号（大替代组为整组）：表内周列按 D8:D11 整组 SUMIFS，风险必须同口径
     */
    static Map<String, BigDecimal> gapAfterByPeriod(BnIntegrateValues values,
                                                    BnDemandSummaryValues demandSummary,
                                                    BnPeriodQtyValues periodQty,
                                                    String pn,
                                                    String proc,
                                                    List<String> models,
                                                    List<String> periodLabels,
                                                    List<String> materialNos) {
        return gapByPeriod(values, demandSummary, periodQty, pn, proc, models, periodLabels, true, materialNos);
    }

    private static Map<String, BigDecimal> gapByPeriod(BnIntegrateValues values,
                                                       BnDemandSummaryValues demandSummary,
                                                       BnPeriodQtyValues periodQty,
                                                       String pn,
                                                       String proc,
                                                       List<String> models,
                                                       List<String> periodLabels,
                                                       boolean allocAfter) {
        return gapByPeriod(values, demandSummary, periodQty, pn, proc, models, periodLabels, allocAfter, null);
    }

    private static Map<String, BigDecimal> gapByPeriod(BnIntegrateValues values,
                                                       BnDemandSummaryValues demandSummary,
                                                       BnPeriodQtyValues periodQty,
                                                       String pn,
                                                       String proc,
                                                       List<String> models,
                                                       List<String> periodLabels,
                                                       boolean allocAfter,
                                                       List<String> materialNos) {
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        if (models == null || models.isEmpty() || periodLabels == null) {
            return gaps;
        }
        List<String> pns = (materialNos == null || materialNos.isEmpty()) ? List.of(pn) : materialNos;
        BigDecimal stock = nz(values.summaryStockQtyCombined(pn));
        BigDecimal demandCum = BigDecimal.ZERO;
        BigDecimal addCum = BigDecimal.ZERO;
        for (String period : periodLabels) {
            demandCum = demandCum.add(allocAfter
                    ? BnSummaryPeriodDemand.bnAllocPeriod(pns, models, proc, period, demandSummary, values)
                    : BnSummaryPeriodDemand.opticalDpPeriod(pns, models, proc, period, demandSummary, values));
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
