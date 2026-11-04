package com.pva.bottleneck;

import java.math.BigDecimal;
import java.util.ArrayList;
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
        // 报废率与机种绑定、与周无关：先算一遍，避免「机种×周」重复 resolveScrap
        List<BigDecimal> scraps = new ArrayList<>(models.size());
        List<String> versions = new ArrayList<>(models.size());
        for (String model : models) {
            scraps.add(values.resolveScrapNumeric(model, proc, pn));
            versions.add(demandSummary.versionFor(model, pn));
        }
        List<String> altMembers = values.altGroupMembers(pn);
        BigDecimal demandCum = BigDecimal.ZERO;
        BigDecimal arriveCum = BigDecimal.ZERO;
        for (String period : periodLabels) {
            demandCum = demandCum.add(opticalDpPeriodCached(models, versions, scraps, pn, period, demandSummary));
            arriveCum = arriveCum.add(arrivalForMembers(periodQty, altMembers, period));
            gaps.put(period, supply.subtract(demandCum).add(arriveCum));
        }
        return gaps;
    }

    private static BigDecimal opticalDpPeriodCached(List<String> models, List<String> versions,
                                                    List<BigDecimal> scraps, String pn, String period,
                                                    BnDemandSummaryValues demandSummary) {
        BigDecimal sum = BigDecimal.ZERO;
        for (int i = 0; i < models.size(); i++) {
            BigDecimal week = demandSummary.qty(BnDemandSummaryValues.GROUP_OPTICAL_DP, models.get(i), pn,
                    versions.get(i), period);
            sum = sum.add(BnMaterialDemandQty.fromTableWeek(week, scraps.get(i)));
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
