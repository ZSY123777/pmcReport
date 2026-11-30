package com.pva.bottleneck;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 分机种订单/投产缺口：PVA 原生算法，与导出 Excel 公式 {@link BnFormulaBuilder#gapOrdCumulative} /
 * {@link BnFormulaBuilder#gapProdCumulative} 同构（读库表算数，不用 POI 重算公式）。
 * <ul>
 *   <li>订单缺口：按投产计划生产工厂，1000/2000/2002 为 Q+F+H+I+R+S，3000/5000/5001/6000/7000 再加 E+G，减累计需求</li>
 *   <li>投产缺口（风险用这套数）：同上但不加 RD未清、OPR；MFG 仍按 DO=是 计入</li>
 *   <li>机型周需求：组头 {@link BnPeriodQtyValues#planWeekAtRow} × 用量 × (1+超领)</li>
 *   <li>其他机种：{@link BnFormulaBuilder#rdOtherWeekForMaterial} → {@link BnPeriodQtyValues#rdOther}</li>
 *   <li>同 Sheet 多机种：机型需求相加，其他机种排除本组全部机种；替代料并集一并计入</li>
 * </ul>
 */
final class BnModelGapCalculator {

    /** 合并 Sheet 内某一机种的投产行与用量因子。 */
    static final class ModelDemand {
        final String model;
        final String planProc;
        final int planExcelRow;
        final BigDecimal qtyFactor;

        ModelDemand(String model, String planProc, int planExcelRow, BigDecimal bomQty, BigDecimal overIssue) {
            this.model = model == null ? "" : model;
            this.planProc = planProc == null ? "" : planProc;
            this.planExcelRow = planExcelRow;
            this.qtyFactor = nz(bomQty).multiply(BigDecimal.ONE.add(nz(overIssue)));
        }
    }

    private BnModelGapCalculator() {
    }

    /** 订单缺口行：库存+未清+OPR − 累计需求 + 块内 G 列 OPR 合计。 */
    static Map<String, BigDecimal> orderGapByPeriod(BnExportContext ctx,
                                                   BnIntegrateValues values,
                                                   BnPeriodQtyValues periodQty,
                                                   BnDemandSummaryValues demandSummary,
                                                   String model,
                                                   String planProcessStage,
                                                   int planExcelRow,
                                                   String factory,
                                                   String pn,
                                                   BigDecimal bomQty,
                                                   BigDecimal overIssue,
                                                   List<String> periodLabels,
                                                   List<String> altMembers,
                                                   boolean altGroupSiblings) {
        return orderGapByPeriod(ctx, values, periodQty, demandSummary,
                List.of(new ModelDemand(model, planProcessStage, planExcelRow, bomQty, overIssue)),
                factory, pn, periodLabels, altMembers, altGroupSiblings, BnOutLayout.BLOCK_SIZE);
    }

    static Map<String, BigDecimal> orderGapByPeriod(BnExportContext ctx,
                                                   BnIntegrateValues values,
                                                   BnPeriodQtyValues periodQty,
                                                   BnDemandSummaryValues demandSummary,
                                                   List<ModelDemand> modelDemands,
                                                   String factory,
                                                   String pn,
                                                   List<String> periodLabels,
                                                   List<String> altMembers,
                                                   boolean altGroupSiblings,
                                                   int blockSize) {
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        if (periodLabels == null || periodLabels.isEmpty() || modelDemands == null || modelDemands.isEmpty()) {
            return gaps;
        }
        Set<String> sheetModels = sheetModelsOf(modelDemands);
        String stockModel = modelDemands.get(0).model;
        java.util.Set<String> blockModels = sheetModelsOf(modelDemands);
        BigDecimal stock = orderStockBlock(values, stockModel, factory, pn, altMembers, altGroupSiblings, blockSize,
                blockModels);
        BigDecimal demandCum = BigDecimal.ZERO;
        BigDecimal opr = orderOprBlock(values, stockModel, pn, altMembers, altGroupSiblings, blockSize, factory);
        boolean useBnAlloc = demandSummary != null && demandSummary.hasData();
        for (String period : periodLabels) {
            String periodGroup = useBnAlloc ? BnDemandSummaryValues.GROUP_BN_ALLOC
                    : (ctx == null ? "" : ctx.planDemandGroupForPeriod(period));
            BigDecimal main = BigDecimal.ZERO;
            for (ModelDemand md : modelDemands) {
                main = main.add(useBnAlloc
                        ? mainRowDemandBnAlloc(demandSummary, values, md.model, md.planProc, pn, period)
                        : mainRowDemand(periodQty, md.model, pn, md.planProc, md.planExcelRow, md.qtyFactor, period));
            }
            BigDecimal other = otherRowDemand(values, periodQty, demandSummary, sheetModels, pn, altMembers,
                    altGroupSiblings, period, periodGroup, blockSize);
            demandCum = demandCum.add(main).add(other);
            gaps.put(period, stock.subtract(demandCum).add(opr));
        }
        return gaps;
    }

    static Map<String, BigDecimal> prodGapByPeriod(BnExportContext ctx,
                                                    BnIntegrateValues values,
                                                    BnPeriodQtyValues periodQty,
                                                    BnDemandSummaryValues demandSummary,
                                                    String model,
                                                    String planProc,
                                                    int planExcelRow,
                                                    String factory,
                                                    String pn,
                                                    BigDecimal bomQty,
                                                    BigDecimal overIssue,
                                                    List<String> periodLabels,
                                                    List<String> altMembers,
                                                    boolean altGroupSiblings) {
        return prodGapByPeriod(ctx, values, periodQty, demandSummary,
                List.of(new ModelDemand(model, planProc, planExcelRow, bomQty, overIssue)),
                factory, pn, periodLabels, altMembers, altGroupSiblings, BnOutLayout.BLOCK_SIZE);
    }

    static Map<String, BigDecimal> prodGapByPeriod(BnExportContext ctx,
                                                    BnIntegrateValues values,
                                                    BnPeriodQtyValues periodQty,
                                                    BnDemandSummaryValues demandSummary,
                                                    List<ModelDemand> modelDemands,
                                                    String factory,
                                                    String pn,
                                                    List<String> periodLabels,
                                                    List<String> altMembers,
                                                    boolean altGroupSiblings,
                                                    int blockSize) {
        Map<String, BigDecimal> gaps = new LinkedHashMap<>();
        if (periodLabels == null || periodLabels.isEmpty() || modelDemands == null || modelDemands.isEmpty()) {
            return gaps;
        }
        Set<String> sheetModels = sheetModelsOf(modelDemands);
        String stockModel = modelDemands.get(0).model;
        java.util.Set<String> blockModels = sheetModelsOf(modelDemands);
        BigDecimal stock = prodStockBlock(values, factory, stockModel, pn, altMembers, altGroupSiblings, blockSize,
                blockModels);
        BigDecimal demandCum = BigDecimal.ZERO;
        BigDecimal arriveCum = BigDecimal.ZERO;
        boolean useBnAlloc = demandSummary != null && demandSummary.hasData();
        for (String period : periodLabels) {
            String periodGroup = useBnAlloc ? BnDemandSummaryValues.GROUP_BN_ALLOC
                    : (ctx == null ? "" : ctx.planDemandGroupForPeriod(period));
            BigDecimal main = BigDecimal.ZERO;
            for (ModelDemand md : modelDemands) {
                main = main.add(useBnAlloc
                        ? mainRowDemandBnAlloc(demandSummary, values, md.model, md.planProc, pn, period)
                        : mainRowDemand(periodQty, md.model, pn, md.planProc, md.planExcelRow, md.qtyFactor, period));
            }
            BigDecimal other = otherRowDemand(values, periodQty, demandSummary, sheetModels, pn, altMembers,
                    altGroupSiblings, period, periodGroup, blockSize);
            demandCum = demandCum.add(main).add(other);
            // 投产缺口要加「累计到料计划」（订单缺口不加）
            arriveCum = arriveCum.add(arrivalForBlock(periodQty, pn, altMembers, altGroupSiblings, period));
            gaps.put(period, stock.add(arriveCum).subtract(demandCum));
        }
        return gaps;
    }

    private static BigDecimal mainRowDemandBnAlloc(BnDemandSummaryValues demandSummary, BnIntegrateValues values,
                                                   String model, String planProc, String pn, String period) {
        // 与导出周列 SUMIFS（机种+料号）一致：不筛版本；周量已含用量与超领
        return demandSummary.qtyAllVersions(BnDemandSummaryValues.GROUP_BN_ALLOC, model, pn, period);
    }

    /**
     * 块内当周到料量：与 Excel 侧 {@code arrivalWeekForModelBlock} 同口径 ——
     * 替代组各成员分别按「料号×周期」取到料计划，再相加；单料号就只取自身。
     */
    private static BigDecimal arrivalForBlock(BnPeriodQtyValues periodQty, String anchorPn,
                                              List<String> altMembers, boolean altGroupSiblings, String period) {
        if (periodQty == null) {
            return BigDecimal.ZERO;
        }
        if (!altGroupSiblings || altMembers == null || altMembers.size() <= 1) {
            return nz(periodQty.arrival(anchorPn, period));
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (String member : altMembers) {
            if (member == null || member.isEmpty()) {
                continue;
            }
            sum = sum.add(nz(periodQty.arrival(member, period)));
        }
        return sum;
    }

    private static Set<String> sheetModelsOf(List<ModelDemand> modelDemands) {
        Set<String> models = new LinkedHashSet<>();
        for (ModelDemand md : modelDemands) {
            if (md.model != null && !md.model.isEmpty()) {
                models.add(md.model);
            }
        }
        return models;
    }

    private static BigDecimal mainRowDemand(BnPeriodQtyValues periodQty,
                                            String model, String pn, String planProc, int planExcelRow,
                                            BigDecimal qtyFactor, String period) {
        BigDecimal planWeek = resolvePlanWeek(periodQty, model, planProc, planExcelRow, period);
        return nz(planWeek).multiply(qtyFactor);
    }

    private static BigDecimal resolvePlanWeek(BnPeriodQtyValues periodQty, String model, String planProc,
                                              int planExcelRow, String period) {
        if (planExcelRow > 0) {
            BigDecimal atRow = periodQty.planWeekAtRow(planExcelRow, period);
            return atRow != null ? atRow : BigDecimal.ZERO;
        }
        return periodQty.planWeek(model, planProc, period);
    }

    static String otherRowPn(List<String> altMembers, boolean altGroupSiblings, String anchorPn) {
        if (altGroupSiblings && altMembers != null && altMembers.size() > 1) {
            return altMembers.get(1);
        }
        return anchorPn;
    }

    /** 其他机种行当周：大替代竖排 = 块内可写料号行 RD SUMIFS 相加。 */
    private static BigDecimal otherRowDemand(BnIntegrateValues values, BnPeriodQtyValues periodQty,
                                             BnDemandSummaryValues demandSummary, Collection<String> excludeModels,
                                             String anchorPn, List<String> altMembers, boolean altGroupSiblings,
                                             String period, String periodGroup, int blockSize) {
        if (demandSummary != null && demandSummary.hasData() && periodGroup != null && !periodGroup.isEmpty()) {
            List<String> pns = new ArrayList<>();
            if (altMembers != null && !altMembers.isEmpty()) {
                pns.addAll(altMembers);
            } else if (anchorPn != null && !anchorPn.isEmpty()) {
                pns.add(anchorPn);
            }
            return demandSummary.otherModelsQty(periodGroup, excludeModels, pns, period);
        }
        if (altGroupSiblings && altMembers != null && altMembers.size() > 1) {
            int rowsInBlock = Math.min(altMembers.size(), Math.max(1, blockSize));
            BigDecimal sum = BigDecimal.ZERO;
            for (int i = 0; i < rowsInBlock; i++) {
                sum = sum.add(periodQty.rdOther(altMembers.get(i), excludeModels, period));
            }
            return sum;
        }
        if (altMembers != null && altMembers.size() > 1) {
            BigDecimal sum = BigDecimal.ZERO;
            for (String member : altMembers) {
                sum = sum.add(periodQty.rdOther(member, excludeModels, period));
            }
            return sum;
        }
        return periodQty.rdOther(otherRowPn(altMembers, altGroupSiblings, anchorPn), excludeModels, period);
    }

    /** 对齐 gapOrdStockSum：大替代组竖排时按块内各行库存相加；单料号块用组内合计写首行。 */
    private static BigDecimal orderStockBlock(BnIntegrateValues values, String model, String factory,
                                              String anchorPn, List<String> altMembers,
                                              boolean altGroupSiblings, int blockSize,
                                              java.util.Collection<String> blockModels) {
        if (altGroupSiblings && altMembers != null && !altMembers.isEmpty()) {
            int rowsWithPn = Math.min(altMembers.size(), Math.max(1, blockSize));
            List<String> shown = altMembers.subList(0, rowsWithPn);
            return stockLines(values, model, factory, shown, blockModels, true);
        }
        return orderStockCombined(values, model, factory, anchorPn, blockModels);
    }

    private static BigDecimal orderStockCombined(BnIntegrateValues values, String model, String factory,
                                                 String pn, java.util.Collection<String> blockModels) {
        BigDecimal sum = BigDecimal.ZERO;
        for (String member : values.altGroupMembers(pn)) {
            sum = sum.add(orderStockLine(values, model, factory, member, blockModels));
        }
        return sum;
    }

    /**
     * 替代组：RD（及未清）逐料相加；组内任一料号 DO=是 则整组 MFG 计入，否则 MFG 为 0。
     */
    private static BigDecimal stockLines(BnIntegrateValues values, String model, String factory,
                                         List<String> pns, java.util.Collection<String> blockModels,
                                         boolean withOpen) {
        boolean anyDo = false;
        BigDecimal rd = BigDecimal.ZERO;
        BigDecimal mfg = BigDecimal.ZERO;
        BigDecimal open = BigDecimal.ZERO;
        for (String pn : pns) {
            rd = rd.add(rdPlants(values, pn, factory));
            mfg = mfg.add(mfgPlants(values, pn, factory));
            if (withOpen) {
                open = open.add(nz(values.stockOpoLine(model, pn, factory)));
            }
            boolean doOk = blockModels != null && !blockModels.isEmpty()
                    ? values.isDoForStockBlock(blockModels, "", pn)
                    : values.isDoForStockBlock(java.util.List.of(model), "", pn);
            if (doOk) {
                anyDo = true;
            }
        }
        BigDecimal sum = rd.add(anyDo ? mfg : BigDecimal.ZERO);
        return withOpen ? sum.add(open) : sum;
    }

    private static BigDecimal rdPlants(BnIntegrateValues values, String pn, String factory) {
        BigDecimal sum = nz(values.stockRdStkPlantsLine(pn, factory, BnOutLayout.RD_STK_PLANTS_1000))
                .add(nz(values.stockRdStkPlantsLine(pn, factory, BnOutLayout.RD_STK_PLANTS_2000)));
        if (!BnOutLayout.isNarrowPlanFactory(factory)) {
            sum = sum.add(nz(values.stockRdStkPlantsLine(pn, factory, BnOutLayout.RD_STK_PLANTS_5000)));
        }
        return sum;
    }

    private static BigDecimal mfgPlants(BnIntegrateValues values, String pn, String factory) {
        BigDecimal sum = mfgQty(values, pn, BnOutLayout.MFG_STK_PLANTS_1000)
                .add(mfgQty(values, pn, BnOutLayout.MFG_STK_PLANTS_2000));
        if (!BnOutLayout.isNarrowPlanFactory(factory)) {
            sum = sum.add(mfgQty(values, pn, BnOutLayout.MFG_STK_PLANTS_5000));
        }
        return sum;
    }

    private static BigDecimal mfgQty(BnIntegrateValues values, String pn, java.util.List<String> plants) {
        BigDecimal sum = BigDecimal.ZERO;
        if (plants == null) {
            return sum;
        }
        for (String fac : plants) {
            sum = sum.add(nz(values.stockMfgQty(pn, fac)));
        }
        return sum;
    }

    /** 对齐 gapOrdStockSum：RD+MFG 库存列 + RD未清（按生产工厂过滤）。 */
    private static BigDecimal orderStockLine(BnIntegrateValues values, String model, String factory, String pn,
                                             java.util.Collection<String> blockModels) {
        return prodStockLine(values, model, factory, pn, blockModels)
                .add(nz(values.stockOpoLine(model, pn, factory)));
    }

    /** 列 S：每个料号只加一次，厂区与 DO 跟导出的 RD OPO 公式一致，不按机种行数重复加。 */
    private static BigDecimal orderOprBlock(BnIntegrateValues values, String model,
                                            String anchorPn, List<String> altMembers, boolean altGroupSiblings,
                                            int blockSize, String factory) {
        if (altGroupSiblings && altMembers != null && !altMembers.isEmpty()) {
            BigDecimal sum = BigDecimal.ZERO;
            int rowsWithPn = Math.min(altMembers.size(), Math.max(1, blockSize));
            for (int i = 0; i < rowsWithPn; i++) {
                sum = sum.add(nz(values.stockRdOprLine(model, altMembers.get(i), factory)));
            }
            return sum;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (String member : values.altGroupMembers(anchorPn)) {
            sum = sum.add(nz(values.stockRdOprLine(model, member, factory)));
        }
        return sum;
    }

    private static BigDecimal prodStockBlock(BnIntegrateValues values, String factory, String model,
                                             String anchorPn, List<String> altMembers, boolean altGroupSiblings,
                                             int blockSize, java.util.Collection<String> blockModels) {
        if (altGroupSiblings && altMembers != null && !altMembers.isEmpty()) {
            int rowsWithPn = Math.min(altMembers.size(), Math.max(1, blockSize));
            List<String> shown = altMembers.subList(0, rowsWithPn);
            return stockLines(values, model, factory, shown, blockModels, false);
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (String member : values.altGroupMembers(anchorPn)) {
            sum = sum.add(prodStockLine(values, model, factory, member, blockModels));
        }
        return sum;
    }

    private static BigDecimal prodStockLine(BnIntegrateValues values, String model, String factory, String pn,
                                            java.util.Collection<String> blockModels) {
        BigDecimal sum = nz(values.stockRdStkPlantsLine(pn, factory, BnOutLayout.RD_STK_PLANTS_1000))
                .add(nz(values.stockRdStkPlantsLine(pn, factory, BnOutLayout.RD_STK_PLANTS_2000)))
                .add(mfgLine(values, model, pn, factory, BnOutLayout.MFG_STK_PLANTS_1000, blockModels))
                .add(mfgLine(values, model, pn, factory, BnOutLayout.MFG_STK_PLANTS_2000, blockModels));
        if (!BnOutLayout.isNarrowPlanFactory(factory)) {
            sum = sum.add(nz(values.stockRdStkPlantsLine(pn, factory, BnOutLayout.RD_STK_PLANTS_5000)))
                    .add(mfgLine(values, model, pn, factory, BnOutLayout.MFG_STK_PLANTS_5000, blockModels));
        }
        return sum;
    }

    /** 与 H/I/G 列一致：仅本料号，DO 看块内机种，不把替代组再乘一遍。 */
    private static BigDecimal mfgLine(BnIntegrateValues values, String model, String pn, String factory,
                                      java.util.List<String> columnPlants,
                                      java.util.Collection<String> blockModels) {
        boolean doOk = blockModels != null && !blockModels.isEmpty()
                ? values.isDoForStockBlock(blockModels, "", pn)
                : values.isDoForStockBlock(java.util.List.of(model), "", pn);
        if (!doOk || columnPlants == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (String fac : columnPlants) {
            sum = sum.add(nz(values.stockMfgQty(pn, fac)));
        }
        return sum;
    }

    private static BigDecimal nz(BigDecimal val) {
        return val == null ? BigDecimal.ZERO : val;
    }
}
