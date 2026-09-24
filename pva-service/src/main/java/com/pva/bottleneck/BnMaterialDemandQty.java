package com.pva.bottleneck;

import java.math.BigDecimal;

/**
 * RD 总需求 / 需求汇总周列：上传值已含 BOM 用量，只再乘 (1+报废率)，不乘用量。
 * 投产计划等非上述两表的数据仍按原逻辑（产量×用量×(1+报废)）。
 */
public final class BnMaterialDemandQty {

    private BnMaterialDemandQty() {
    }

    public static BigDecimal onePlusScrap(BigDecimal scrapNumeric) {
        return BigDecimal.ONE.add(scrapNumeric == null ? BigDecimal.ZERO : scrapNumeric);
    }

    /** 需求汇总/RD 周量 × (1+报废率)。 */
    public static BigDecimal fromTableWeek(BigDecimal weekQty, BigDecimal scrapNumeric) {
        return nz(weekQty).multiply(onePlusScrap(scrapNumeric));
    }

    /** 投产计划等：周产量 × 用量 × (1+报废率)。 */
    public static BigDecimal fromPlanWeek(BigDecimal planWeek, BigDecimal bomQty, BigDecimal scrapNumeric) {
        BigDecimal factor = nz(bomQty).multiply(onePlusScrap(scrapNumeric));
        return nz(planWeek).multiply(factor);
    }

    private static BigDecimal nz(BigDecimal val) {
        return val == null ? BigDecimal.ZERO : val;
    }
}
