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
 *   <li>订单：{@code SUM(O:P)+SUM(F)+SUM(E) − SUM(机型行:其他机种行周累加) + SUM(G)}（不含到料累加）</li>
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
        BigDecimal stock = orderStockBlock(values, stockModel, factory, pn, altMembers, altGroupSiblings, blockSize);
        BigDecimal demandCum = BigDecimal.ZERO;
        BigDecimal opr = orderOprBlock(values, sheetModels, pn, altMembers, altGroupSiblings, blockSize);
        for (String period : periodLabels) {
            String periodGroup = ctx == null ? "" : ctx.planDemandGroupForPeriod(period);
            BigDecimal main = BigDecimal.ZERO;
            for (ModelDemand md : modelDemands) {
                main = main.add(mainRowDemand(periodQty, md.model, pn, md.planProc, md.planExcelRow,
                        md.qtyFactor, period));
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
        BigDecimal stock = prodStockBlock(values, pn, altMembers, altGroupSiblings, blockSize);
        BigDecimal demandCum = BigDecimal.ZERO;
        for (String period : periodLabels) {
            String periodGroup = ctx == null ? "" : ctx.planDemandGroupForPeriod(period);
            BigDecimal main = BigDecimal.ZERO;
            for (ModelDemand md : modelDemands) {
                main = main.add(mainRowDemand(periodQty, md.model, pn, md.planProc, md.planExcelRow,
                        md.qtyFactor, period));
            }
            BigDecimal other = otherRowDemand(values, periodQty, demandSummary, sheetModels, pn, altMembers,
                    altGroupSiblings, period, periodGroup, blockSize);
            demandCum = demandCum.add(main).add(other);
            gaps.put(period, stock.subtract(demandCum));
        }
        return gaps;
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
                                              boolean altGroupSiblings, int blockSize) {
        if (altGroupSiblings && altMembers != null && !altMembers.isEmpty()) {
            BigDecimal sum = BigDecimal.ZERO;
            int rowsWithPn = Math.min(altMembers.size(), Math.max(1, blockSize));
            for (int i = 0; i < rowsWithPn; i++) {
                sum = sum.add(orderStockLine(values, model, factory, altMembers.get(i)));
            }
            return sum;
        }
        return orderStockCombined(values, model, factory, anchorPn);
    }

    private static BigDecimal orderStockCombined(BnIntegrateValues values, String model, String factory,
                                                 String pn) {
        BigDecimal sum = BigDecimal.ZERO;
        for (String member : values.altGroupMembers(pn)) {
            sum = sum.add(orderStockLine(values, model, factory, member));
        }
        return sum;
    }

    /** 对齐 {@link BnFormulaBuilder#gapOrdStockSum} 单行：O+P+F+E。 */
    private static BigDecimal orderStockLine(BnIntegrateValues values, String model, String factory, String pn) {
        return nz(values.stockRdStkLine(pn, BnOutLayout.STK_FAC_1000))
                .add(nz(values.stockRdStkLine(pn, BnOutLayout.STK_FAC_2000)))
                .add(nz(values.stockRdStkLine(pn, BnOutLayout.STK_FAC_5000)))
                .add(nz(values.stockOpoInventory(pn)));
    }

    private static BigDecimal orderOprBlock(BnIntegrateValues values, Collection<String> sheetModels,
                                            String anchorPn, List<String> altMembers, boolean altGroupSiblings,
                                            int blockSize) {
        List<String> models = sheetModels == null || sheetModels.isEmpty()
                ? List.of("")
                : new ArrayList<>(sheetModels);
        if (altGroupSiblings && altMembers != null && !altMembers.isEmpty()) {
            BigDecimal sum = BigDecimal.ZERO;
            int rowsWithPn = Math.min(altMembers.size(), Math.max(1, blockSize));
            for (int i = 0; i < rowsWithPn; i++) {
                String member = altMembers.get(i);
                for (String model : models) {
                    sum = sum.add(nz(values.stockRdOprLine(model, member)));
                }
            }
            return sum;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (String member : values.altGroupMembers(anchorPn)) {
            for (String model : models) {
                sum = sum.add(nz(values.stockRdOprLine(model, member)));
            }
        }
        return sum;
    }

    private static BigDecimal prodStockBlock(BnIntegrateValues values, String anchorPn,
                                             List<String> altMembers, boolean altGroupSiblings, int blockSize) {
        if (altGroupSiblings && altMembers != null && !altMembers.isEmpty()) {
            BigDecimal sum = BigDecimal.ZERO;
            int rowsWithPn = Math.min(altMembers.size(), Math.max(1, blockSize));
            for (int i = 0; i < rowsWithPn; i++) {
                sum = sum.add(prodStockLine(values, altMembers.get(i)));
            }
            return sum;
        }
        BigDecimal sum = BigDecimal.ZERO;
        for (String member : values.altGroupMembers(anchorPn)) {
            sum = sum.add(prodStockLine(values, member));
        }
        return sum;
    }

    private static BigDecimal prodStockLine(BnIntegrateValues values, String pn) {
        return nz(values.stockRdStkLine(pn, BnOutLayout.STK_FAC_1000))
                .add(nz(values.stockRdStkLine(pn, BnOutLayout.STK_FAC_2000)))
                .add(nz(values.stockRdStkLine(pn, BnOutLayout.STK_FAC_5000)));
    }

    private static BigDecimal nz(BigDecimal val) {
        return val == null ? BigDecimal.ZERO : val;
    }
}
