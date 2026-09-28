package com.pva.bottleneck;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 需求汇总 / 瓶颈汇总备注风险：与导出公式 {@link BnSummaryFormulaBuilder#orderGapWeek}（分配前）
 * + {@link BnRiskFormulaLogic} 一致，供应侧用汇总 I~K（库存表同料号全行合计，大替代组再合并）。
 */
final class BnSummaryRiskSupport {

    private BnSummaryRiskSupport() {
    }

    static String evaluateOrderGapRisk(BnIntegrateValues values,
                                       BnDemandSummaryValues demandSummary,
                                       BnPeriodQtyValues periodQty,
                                       String pn,
                                       String proc,
                                       List<String> models,
                                       List<String> periodLabels,
                                       int ltDays) {
        Map<String, BigDecimal> gapByPeriod = BnSummaryOrderGapCalculator.orderGapBeforeByPeriod(
                values, demandSummary, periodQty, pn, proc, models, periodLabels);
        return BnRiskEvaluator.evaluate(periodLabels, gapByPeriod, ltDays);
    }
}
