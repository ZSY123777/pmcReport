package com.pva.bottleneck;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * 需求汇总 / 瓶颈汇总备注风险：与导出公式 {@link BnSummaryFormulaBuilder#totalGapWeek}（分配后）
 * + {@link BnRiskFormulaLogic} 一致（投产缺口口径，非订单缺口）。
 */
final class BnSummaryRiskSupport {

    private BnSummaryRiskSupport() {
    }

    static String evaluateProdGapRisk(BnIntegrateValues values,
                                      BnDemandSummaryValues demandSummary,
                                      BnPeriodQtyValues periodQty,
                                      String pn,
                                      String proc,
                                      List<String> models,
                                      List<String> periodLabels,
                                      int ltDays) {
        Map<String, BigDecimal> gapByPeriod = BnSummaryGapCalculator.gapAfterByPeriod(
                values, demandSummary, periodQty, pn, proc, models, periodLabels,
                values == null ? null : values.altGroupMembersForSummary(pn));
        return BnRiskEvaluator.evaluate(periodLabels, gapByPeriod, ltDays);
    }
}
