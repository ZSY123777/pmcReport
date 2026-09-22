package com.pva.bottleneck;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 机种 Sheet：投产缺口按周累计算（与 gapProdCumulative 同结构）。 */
final class BnModelGapCalculator {

    private BnModelGapCalculator() {
    }

    static Map<String, BigDecimal> prodGapByPeriod(BnIntegrateValues values,
                                                    BnPeriodQtyValues periodQty,
                                                    String model,
                                                    String planProc,
                                                    String factory,
                                                    String pn,
                                                    BigDecimal bomQty,
                                                    BigDecimal overIssue,
                                                    List<String> periodLabels) {
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        if (periodLabels == null || periodLabels.isEmpty()) {
            return gaps;
        }
        BigDecimal stock = prodStock(values, model, planProc, pn, factory);
        BigDecimal demandCum = BigDecimal.ZERO;
        BigDecimal arriveCum = BigDecimal.ZERO;
        BigDecimal qtyFactor = nz(bomQty).multiply(BigDecimal.ONE.add(nz(overIssue)));
        for (String period : periodLabels) {
            BigDecimal planWeek = periodQty.planWeek(model, planProc, period);
            BigDecimal main = nz(planWeek).multiply(qtyFactor);
            String rdPn = values.bomMainMaterialNo(model, planProc, pn);
            BigDecimal other = periodQty.rdOther(rdPn.isEmpty() ? pn : rdPn, model, period);
            demandCum = demandCum.add(main).add(other);
            arriveCum = arriveCum.add(periodQty.arrival(pn, period));
            gaps.put(period, stock.subtract(demandCum).add(arriveCum));
        }
        return gaps;
    }

    private static BigDecimal prodStock(BnIntegrateValues values, String model, String planProc,
                                        String pn, String factory) {
        if (BnOutLayout.STK_FAC_5000.equalsIgnoreCase(factory)) {
            return nz(values.stockRdStk(model, pn, BnOutLayout.STK_FAC_5000));
        }
        return nz(values.stockRdStk(model, pn, BnOutLayout.STK_FAC_1000))
                .add(nz(values.stockRdStk(model, pn, BnOutLayout.STK_FAC_2000)));
    }

    private static BigDecimal nz(BigDecimal val) {
        return val == null ? BigDecimal.ZERO : val;
    }
}
