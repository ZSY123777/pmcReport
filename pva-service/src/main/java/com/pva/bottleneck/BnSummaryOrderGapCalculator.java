package com.pva.bottleneck;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 瓶颈汇总：分配前订单缺口（与 {@link BnSummaryFormulaBuilder#orderGapWeek} before=true 同结构）。
 * 供应 = 块首 I+J+K（量产+RD 库存 / PRPO / 执行中 PO，库存表同料号各行合计；大替代组为组内相加）。
 */
final class BnSummaryOrderGapCalculator {

    private BnSummaryOrderGapCalculator() {
    }

    static Map<String, BigDecimal> orderGapBeforeByPeriod(BnIntegrateValues values,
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
        BigDecimal supply = summarySupplyCombined(values, pn);
        List<String> altMembers = values.altGroupMembers(pn);
        BigDecimal demandCum = BigDecimal.ZERO;
        BigDecimal arriveCum = BigDecimal.ZERO;
        for (String period : periodLabels) {
            demandCum = demandCum.add(opticalDpPeriod(models, values.altGroupMembersForSummary(pn), period,
                    demandSummary));
            arriveCum = arriveCum.add(arrivalForMembers(periodQty, altMembers, period));
            gaps.put(period, supply.subtract(demandCum).add(arriveCum));
        }
        return gaps;
    }

    private static BigDecimal opticalDpPeriod(List<String> models, List<String> materialNos, String period,
                                              BnDemandSummaryValues demandSummary) {
        BigDecimal sum = BigDecimal.ZERO;
        for (String model : models) {
            for (String pn : materialNos) {
                if (pn == null || pn.isEmpty()) {
                    continue;
                }
                sum = sum.add(demandSummary.qtyAllVersions(BnDemandSummaryValues.GROUP_OPTICAL_DP, model, pn,
                        period));
            }
        }
        return sum;
    }

    /** 对齐汇总块首 {@code N(I)+N(J)+N(K)}（大替代组为组内各料合计）。 */
    static BigDecimal summarySupplyCombined(BnIntegrateValues values, String pn) {
        return nz(values.summaryStockQtyCombined(pn))
                .add(nz(values.summaryPrPoCombined(pn)))
                .add(nz(values.summaryPoExecCombined(pn)));
    }

    private static BigDecimal arrivalForMembers(BnPeriodQtyValues periodQty, List<String> members, String period) {
        BigDecimal sum = BigDecimal.ZERO;
        if (members == null) {
            return sum;
        }
        for (String member : members) {
            sum = sum.add(periodQty.arrival(member, period));
        }
        return sum;
    }

    private static BigDecimal nz(BigDecimal val) {
        return val == null ? BigDecimal.ZERO : val;
    }
}
