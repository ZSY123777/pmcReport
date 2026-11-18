package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 公式版 / 数据版的投产-DP 写入。数据版写出同一套公式后再把厂别周格固化成数值。
 * 旧测试 C 不走这里。
 * <p>周次与公式版相同：跨厂 = |光|+|模|+1，不跨 = |光|+|模|；光良读落点周，模良读 S−|模|。
 * 跨比例与公式版跨段相同：{@code max(0, 光%−模%)} × 整笔销，写光厂。
 * 不跨比例不同：{@code min(光%, 模%)} × 整笔销，写光厂。不写剩余销，不写销售预测厂。
 * 模投产厂别整行没有时，销售预测括号厂的模%=100%。</p>
 */
final class ModelProdSalesDpWeekLandingWriter {

    private ModelProdSalesDpWeekLandingWriter() {
    }

    /**
     * 从销售源周 S 往前几周。
     * {@code [0]} 跨厂段，{@code [1]} 不跨段。
     * 现在与公式版相同：跨厂 = |光|+|模|+1，不跨 = |光|+|模|。
     */
    static int[] landingBackWeeks(int baseLead) {
        int base = Math.max(baseLead, 0);
        return new int[] { base + 1, base };
    }

    static void writeMonthWeek(
            Sheet sheet, ModelProdSalesWeekAxis weekAxis, int excelRow, int blockStartRow0,
            int year, int month, int monthCol, int weekColFirst, int weekColLast,
            ModelProdSalesStyles styles, boolean formulaMode, boolean accent,
            ModelProdSalesRecord record,
            ModelProdSalesYieldCycleLayout yieldCycleLayout, Sheet yieldCycleSheet,
            ModelProdSalesYieldCycleIndex yieldCycleIndex,
            ModelProdSalesBundleSheetIndex bundleIndex, Sheet bundleSheet,
            ModelProdSalesSummarySalesIndex summarySalesIndex) {
        if (record == null || !record.hasPlantRatio()) {
            ModelProdSalesBlockFormulaWriter.writeDpPlanMonthWeekTest(sheet, weekAxis, excelRow, blockStartRow0,
                    year, month, monthCol, weekColFirst, weekColLast, styles, formulaMode, accent, record,
                    yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, bundleIndex, bundleSheet, summarySalesIndex);
            return;
        }
        int localSfExcelRow = blockStartRow0 + ModelProdSalesLayout.ITEM_SALES_FORECAST + 1;
        boolean useBundle = bundleIndex != null && !bundleIndex.isEmpty();
        ModelProdSalesBundleWeekFactIndex facts = ModelProdSalesBundleWeekFactIndex.of(bundleIndex);
        boolean useSummarySales = summarySalesIndex != null && !summarySalesIndex.isEmpty()
                && record.hasPlantRatio();

        for (int w = 0; w < 4; w++) {
            int wc = weekColFirst + w;
            Cell weekCell = cell(sheet, excelRow - 1, wc);
            weekCell.setCellStyle(styles.periodNumeric(accent));
            if (!formulaMode) {
                weekCell.setCellValue(0);
                continue;
            }
            if (!useBundle || weekAxis == null) {
                String fallbackSf = ModelProdSalesExcelUtils.cellRef(wc, localSfExcelRow);
                String yieldRef = "1";
                if (yieldCycleLayout != null && yieldCycleSheet != null) {
                    String weekLabel = ModelProdSalesLayout.weekHeaderText(year, month, w);
                    yieldRef = ModelProdSalesYieldCycleLinker.divisorCellRefOrDefault(
                            yieldCycleLayout, weekLabel, record, yieldCycleSheet, yieldCycleIndex);
                }
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell,
                        ModelProdSalesExcelFormula.safeDivideByYield(fallbackSf, yieldRef));
                continue;
            }

            int idx = weekAxis.indexOfCol(wc);
            String landWeekLabel = weekAxis.weekLabelAt(idx);
            int[] srcIndices = sourceWeeks(bundleIndex, bundleSheet, record, weekAxis, idx);
            if (srcIndices.length == 0) {
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell,
                        ModelProdSalesExcelFormula.unlinkedDashFormula());
                continue;
            }
            ModelProdSalesBundleWeekNumericFacts nums =
                    ModelProdSalesBundleWeekNumericFacts.of(bundleIndex, bundleSheet);
            String combined = null;
            double combinedValue = 0.0;
            boolean valueKnown = true;
            for (int srcIdx : srcIndices) {
                String srcWeekLabel = weekAxis.weekLabelAt(srcIdx);
                int srcCol = weekAxis.colAt(srcIdx);
                if (srcWeekLabel == null || srcCol < 0) {
                    continue;
                }
                if (nums.quantity(record, "销售预测", srcWeekLabel) == 0.0) {
                    continue;
                }
                int base = bundleIndex.dpPlanBaseLeadWeeksForLabel(bundleSheet, record, srcWeekLabel);
                if (base < 0) {
                    continue;
                }
                int[] back = landingBackWeeks(base);
                boolean crossLand = idx == srcIdx - back[0];
                boolean normalLand = idx == srcIdx - back[1];
                String one = contribution(
                        record, facts, summarySalesIndex, useSummarySales,
                        localSfExcelRow, landWeekLabel, srcWeekLabel, srcCol,
                        bundleIndex, bundleSheet, weekAxis, srcIdx, base, crossLand, normalLand);
                if (one == null) {
                    continue;
                }
                combined = combined == null ? one : ModelProdSalesExcelFormula.sumTwoExprs(combined, one);
                Double part = contributionValue(
                        record, nums, bundleIndex, bundleSheet, weekAxis,
                        landWeekLabel, srcWeekLabel, srcIdx, base, crossLand, normalLand);
                if (part == null) {
                    valueKnown = false;
                } else {
                    combinedValue += part.doubleValue();
                }
            }
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, combined != null
                    ? combined
                    : ModelProdSalesExcelFormula.unlinkedDashFormula());
            if (combined != null && valueKnown) {
                ModelProdSalesExcelFormula.rememberNumeric(weekCell, combinedValue);
            }
        }

        Cell monthCell = cell(sheet, excelRow - 1, monthCol);
        monthCell.setCellStyle(styles.periodNumeric(accent));
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                monthCell, ModelProdSalesExcelFormula.sumMonthWeeks(weekColFirst, weekColLast, excelRow));
    }

    static String alignedFormula(ModelProdSalesWeekAxis weekAxis, int blockStartRow0,
                                 ModelProdSalesBundleAlignedLayout.DynCol dc,
                                 ModelProdSalesRecord record,
                                 ModelProdSalesBundleSheetIndex bundle,
                                 Sheet bundleSheet) {
        if (record == null || !record.hasPlantRatio()) {
            return ModelProdSalesBlockFormulaWriter.alignedDpPlanFormulaTest(
                    weekAxis, blockStartRow0, dc, record, bundle, bundleSheet);
        }
        int sfExcelRow = blockStartRow0 + ModelProdSalesLayout.ITEM_SALES_FORECAST + 1;
        ModelProdSalesBundleWeekFactIndex facts = ModelProdSalesBundleWeekFactIndex.of(bundle);
        if (!(dc.isWeek() && weekAxis != null)) {
            return ModelProdSalesExcelFormula.unlinkedDashFormula();
        }
        int wIdx = weekAxis.indexOfCol(dc.col0());
        String landWeekLabel = weekAxis.weekLabelAt(wIdx);
        int[] srcIndices = sourceWeeks(bundle, bundleSheet, record, weekAxis, wIdx);
        if (srcIndices.length == 0) {
            return ModelProdSalesExcelFormula.unlinkedDashFormula();
        }
        ModelProdSalesBundleWeekNumericFacts nums =
                ModelProdSalesBundleWeekNumericFacts.of(bundle, bundleSheet);
        String combined = null;
        for (int srcIdx : srcIndices) {
            String srcLabel = weekAxis.weekLabelAt(srcIdx);
            int srcCol = weekAxis.colAt(srcIdx);
            if (srcLabel == null || srcCol < 0) {
                continue;
            }
            if (nums.quantity(record, "销售预测", srcLabel) == 0.0) {
                continue;
            }
            int base = bundle.dpPlanBaseLeadWeeksForLabel(bundleSheet, record, srcLabel);
            if (base < 0) {
                continue;
            }
            int[] back = landingBackWeeks(base);
            boolean crossLand = wIdx == srcIdx - back[0];
            boolean normalLand = wIdx == srcIdx - back[1];
            String one = contribution(
                    record, facts, null, false,
                    sfExcelRow, landWeekLabel, srcLabel, srcCol,
                    bundle, bundleSheet, weekAxis, srcIdx, base, crossLand, normalLand);
            if (one == null) {
                continue;
            }
            combined = combined == null ? one : ModelProdSalesExcelFormula.sumTwoExprs(combined, one);
        }
        return combined != null ? combined : ModelProdSalesExcelFormula.unlinkedDashFormula();
    }

    /** 本光厂跨比例或 covered 比例 &gt; 0 才接该销售源。往前周数只读 {@link #landingBackWeeks}。 */
    private static int[] sourceWeeks(ModelProdSalesBundleSheetIndex bundle, Sheet sheet,
                                     ModelProdSalesRecord record, ModelProdSalesWeekAxis weekAxis,
                                     int targetIdx) {
        if (weekAxis == null || targetIdx < 0 || targetIdx >= weekAxis.size() || bundle == null) {
            return new int[0];
        }
        if (record == null || !record.hasPlantRatio()) {
            return bundle.resolveAllDpPlanSourceWeekIndicesTest(sheet, record, weekAxis, targetIdx);
        }
        int limit = Math.min(weekAxis.size() - 1, targetIdx + 60);
        java.util.LinkedHashSet<Integer> hitSet = new java.util.LinkedHashSet<Integer>();
        ModelProdSalesBundleWeekNumericFacts nums = ModelProdSalesBundleWeekNumericFacts.of(bundle, sheet);
        boolean moduleAbsent = moduleRatiosAbsent(nums, record, weekAxis);
        String plant = record.getRatio() == null ? "" : record.getRatio().trim();
        String salesPlant = record.getSalesPlantId() == null ? "" : record.getSalesPlantId().trim();
        for (int src = targetIdx; src <= limit; src++) {
            String srcLabel = weekAxis.weekLabelAt(src);
            if (srcLabel == null || srcLabel.isEmpty()) {
                continue;
            }
            int base = bundle.dpPlanBaseLeadWeeksForLabel(sheet, record, srcLabel);
            if (base < 0) {
                continue;
            }
            int[] back = landingBackWeeks(base);
            int wCross = src - back[0];
            int wNormal = src - back[1];
            if (targetIdx == wCross && wCross >= 0) {
                String wCrossLabel = weekAxis.weekLabelAt(wCross);
                if (wCrossLabel != null && !wCrossLabel.isEmpty()
                        && crossSlice(nums, record, plant, salesPlant, wCrossLabel, moduleAbsent) > 0.0) {
                    hitSet.add(Integer.valueOf(src));
                }
            }
            if (targetIdx == wNormal && wNormal >= 0) {
                String wNormalLabel = weekAxis.weekLabelAt(wNormal);
                if (wNormalLabel != null && !wNormalLabel.isEmpty()
                        && coveredSlice(nums, record, plant, salesPlant, wNormalLabel, moduleAbsent) > 0.0) {
                    hitSet.add(Integer.valueOf(src));
                }
            }
        }
        int[] out = new int[hitSet.size()];
        int i = 0;
        for (Integer v : hitSet) {
            out[i++] = v.intValue();
        }
        return out;
    }

    private static String contribution(
            ModelProdSalesRecord record,
            ModelProdSalesBundleWeekFactIndex facts,
            ModelProdSalesSummarySalesIndex summarySalesIndex,
            boolean useSummarySales,
            int localSfExcelRow,
            String landWeekLabel,
            String srcWeekLabel,
            int srcCol,
            ModelProdSalesBundleSheetIndex bundle,
            Sheet bundleSheet,
            ModelProdSalesWeekAxis weekAxis,
            int srcIdx,
            int base,
            boolean crossLand,
            boolean normalLand) {
        if (!crossLand && !normalLand) {
            return null;
        }
        String salesRef;
        if (useSummarySales) {
            salesRef = summarySalesIndex.salesWeekAbsRef(record, srcCol);
            if (salesRef == null) {
                return null;
            }
        } else if (record.hasPlantRatio()) {
            salesRef = facts.weekFact(record, "销售预测", srcWeekLabel,
                    ModelProdSalesBundleWeekFactIndex.Kind.QUANTITY);
            if (salesRef == null) {
                return null;
            }
        } else {
            salesRef = ModelProdSalesExcelUtils.cellRef(srcCol, localSfExcelRow);
        }

        String moduleYieldWeek = srcWeekLabel;
        if (bundle != null && srcWeekLabel != null) {
            int moduleCycle = bundle.processCycleWeeksForLabel(
                    bundleSheet, record, "Module 周期", srcWeekLabel);
            String shifted = shiftWeekLabel(srcWeekLabel, ModelProdSalesLayout.moduleSourceWeekShift(moduleCycle));
            if (shifted != null) {
                moduleYieldWeek = shifted;
            }
        }
        String moduleYield = facts.weekFactOr(record, "Module 良率", moduleYieldWeek,
                ModelProdSalesBundleWeekFactIndex.Kind.RATIO, "1");

        int[] back = landingBackWeeks(base);
        int wCrossIdx = srcIdx - back[0];
        String wCrossLabel = weekAxis != null ? weekAxis.weekLabelAt(wCrossIdx) : null;
        String plant = record.getRatio() == null ? "" : record.getRatio().trim();
        String salesPlant = record.getSalesPlantId() == null ? "" : record.getSalesPlantId().trim();
        boolean moduleAbsent = moduleRatiosAbsent(
                ModelProdSalesBundleWeekNumericFacts.of(bundle, bundleSheet), record, weekAxis);

        String crossPart = null;
        if (crossLand && wCrossLabel != null && !wCrossLabel.isEmpty()) {
            String opticsYield = facts.weekFactOr(record, "Optics良率", wCrossLabel,
                    ModelProdSalesBundleWeekFactIndex.Kind.RATIO, "1");
            String shareExpr = ModelProdSalesExcelFormula.crossShareExpr(
                    opticsFactorExpr(facts, record, plant, wCrossLabel),
                    moduleFactorExpr(facts, record, plant, salesPlant, wCrossLabel, moduleAbsent));
            crossPart = ModelProdSalesExcelFormula.safeDpPlanWeekWithFactorExpr(
                    salesRef, opticsYield, moduleYield, shareExpr);
        }

        String normalPart = null;
        if (normalLand) {
            String land = (landWeekLabel == null || landWeekLabel.isEmpty()) ? srcWeekLabel : landWeekLabel;
            String opticsYield = facts.weekFactOr(record, "Optics良率", land,
                    ModelProdSalesBundleWeekFactIndex.Kind.RATIO, "1");
            String coveredExpr = ModelProdSalesExcelFormula.coveredShareExpr(
                    opticsFactorExpr(facts, record, plant, land),
                    moduleFactorExpr(facts, record, plant, salesPlant, land, moduleAbsent));
            normalPart = ModelProdSalesExcelFormula.safeDpPlanWeekWithFactorExpr(
                    salesRef, opticsYield, moduleYield, coveredExpr);
        }

        if (crossPart == null && normalPart == null) {
            return null;
        }
        if (crossPart == null) {
            return normalPart;
        }
        if (normalPart == null) {
            return crossPart;
        }
        return ModelProdSalesExcelFormula.sumTwoExprs(crossPart, normalPart);
    }

    private static Double contributionValue(
            ModelProdSalesRecord record,
            ModelProdSalesBundleWeekNumericFacts nums,
            ModelProdSalesBundleSheetIndex bundle,
            Sheet bundleSheet,
            ModelProdSalesWeekAxis weekAxis,
            String landWeekLabel,
            String srcWeekLabel,
            int srcIdx,
            int base,
            boolean crossLand,
            boolean normalLand) {
        if (nums == null || record == null || (!crossLand && !normalLand)) {
            return null;
        }
        double sales = nums.quantity(record, "销售预测", srcWeekLabel);
        String moduleYieldWeek = srcWeekLabel;
        if (bundle != null) {
            int moduleCycle = bundle.processCycleWeeksForLabel(
                    bundleSheet, record, "Module 周期", srcWeekLabel);
            String shifted = shiftWeekLabel(srcWeekLabel, ModelProdSalesLayout.moduleSourceWeekShift(moduleCycle));
            if (shifted != null) {
                moduleYieldWeek = shifted;
            }
        }
        Double moduleYield = yieldOrSkip(nums, record, "Module 良率", moduleYieldWeek);
        if (moduleYield == null) {
            return null;
        }
        int[] back = landingBackWeeks(base);
        int wCrossIdx = srcIdx - back[0];
        String wCrossLabel = weekAxis != null ? weekAxis.weekLabelAt(wCrossIdx) : null;
        String plant = record.getRatio() == null ? "" : record.getRatio().trim();
        String salesPlant = record.getSalesPlantId() == null ? "" : record.getSalesPlantId().trim();
        boolean moduleAbsent = moduleRatiosAbsent(nums, record, weekAxis);
        double total = 0.0;
        boolean any = false;
        if (crossLand && wCrossLabel != null && !wCrossLabel.isEmpty()) {
            Double opticsYield = yieldOrSkip(nums, record, "Optics良率", wCrossLabel);
            if (opticsYield == null) {
                return null;
            }
            double share = crossSlice(nums, record, plant, salesPlant, wCrossLabel, moduleAbsent);
            if (share > 0.0) {
                total += excelRound(sales / (opticsYield.doubleValue() * moduleYield.doubleValue()) * share);
                any = true;
            }
        }
        if (normalLand) {
            String land = (landWeekLabel == null || landWeekLabel.isEmpty()) ? srcWeekLabel : landWeekLabel;
            Double opticsYield = yieldOrSkip(nums, record, "Optics良率", land);
            if (opticsYield == null) {
                return null;
            }
            double covered = coveredSlice(nums, record, plant, salesPlant, land, moduleAbsent);
            if (covered > 0.0) {
                total += excelRound(sales / (opticsYield.doubleValue() * moduleYield.doubleValue()) * covered);
                any = true;
            }
        }
        return any ? Double.valueOf(total) : null;
    }

    /** 先抹掉二进制误差，再按 Excel ROUND 四舍五入。0.5 必须进位，不能被写成 312。 */
    private static long excelRound(double value) {
        double snapped = Math.round(value * 100000000d) / 100000000d;
        return Math.round(snapped);
    }

    /** 配置厂的模投产厂别在周轴上全无有效值（整行没有或整行空）时，按销售预测括号厂补 100%。 */
    private static boolean moduleRatiosAbsent(ModelProdSalesBundleWeekNumericFacts nums,
                                              ModelProdSalesRecord record,
                                              ModelProdSalesWeekAxis weekAxis) {
        if (nums == null || record == null || weekAxis == null) {
            return true;
        }
        for (String plant : ModelProdSalesConstants.activeSalesForecastPlantIds()) {
            if (plant == null || plant.isEmpty()) {
                continue;
            }
            String modBiz = "Module 投产厂别 (" + plant.trim() + ")";
            for (int i = 0; i < weekAxis.size(); i++) {
                String label = weekAxis.weekLabelAt(i);
                if (label == null || label.isEmpty()) {
                    continue;
                }
                if (nums.ratioIfPresent(record, modBiz, label) != null) {
                    return false;
                }
            }
        }
        return true;
    }

    private static double crossSlice(ModelProdSalesBundleWeekNumericFacts nums,
                                     ModelProdSalesRecord record, String plant, String salesPlant,
                                     String week, boolean moduleAbsent) {
        double optics = opticsFraction(nums, record, plant, week);
        double module = moduleFraction(nums, record, plant, salesPlant, week, moduleAbsent);
        return Math.max(0.0, optics - module);
    }

    private static double coveredSlice(ModelProdSalesBundleWeekNumericFacts nums,
                                       ModelProdSalesRecord record, String plant, String salesPlant,
                                       String week, boolean moduleAbsent) {
        double optics = opticsFraction(nums, record, plant, week);
        double module = moduleFraction(nums, record, plant, salesPlant, week, moduleAbsent);
        return Math.min(optics, module);
    }

    private static double opticsFraction(ModelProdSalesBundleWeekNumericFacts nums,
                                         ModelProdSalesRecord record, String plant, String week) {
        if (plant == null || plant.isEmpty() || week == null || week.isEmpty()) {
            return 0.0;
        }
        Double v = nums.ratioIfPresent(record, "Optics 投产厂别 (" + plant + ")", week);
        return v == null ? 0.0 : v.doubleValue();
    }

    private static double moduleFraction(ModelProdSalesBundleWeekNumericFacts nums,
                                         ModelProdSalesRecord record, String plant, String salesPlant,
                                         String week, boolean moduleAbsent) {
        if (moduleAbsent) {
            return plant != null && !plant.isEmpty() && plant.equals(salesPlant) ? 1.0 : 0.0;
        }
        if (plant == null || plant.isEmpty() || week == null || week.isEmpty()) {
            return 0.0;
        }
        Double v = nums.ratioIfPresent(record, "Module 投产厂别 (" + plant + ")", week);
        return v == null ? 0.0 : v.doubleValue();
    }

    private static String opticsFactorExpr(ModelProdSalesBundleWeekFactIndex facts,
                                           ModelProdSalesRecord record, String plant, String week) {
        if (facts == null || plant == null || plant.isEmpty()) {
            return "0";
        }
        String ref = facts.weekFact(record, "Optics 投产厂别 (" + plant + ")", week,
                ModelProdSalesBundleWeekFactIndex.Kind.RATIO);
        return ref == null ? "0" : ref;
    }

    private static String moduleFactorExpr(ModelProdSalesBundleWeekFactIndex facts,
                                           ModelProdSalesRecord record, String plant, String salesPlant,
                                           String week, boolean moduleAbsent) {
        if (moduleAbsent) {
            return plant != null && !plant.isEmpty() && plant.equals(salesPlant) ? "1" : "0";
        }
        if (facts == null || plant == null || plant.isEmpty()) {
            return "0";
        }
        String ref = facts.weekFact(record, "Module 投产厂别 (" + plant + ")", week,
                ModelProdSalesBundleWeekFactIndex.Kind.RATIO);
        return ref == null ? "0" : ref;
    }

    private static Double yieldOrSkip(ModelProdSalesBundleWeekNumericFacts nums,
                                      ModelProdSalesRecord record, String biz, String week) {
        double y = nums.ratio(record, biz, week, 1.0);
        if (y == 0.0) {
            return null;
        }
        return Double.valueOf(y);
    }

    /*
     * 公式版 C 留在 ModelProdSalesBlockFormulaWriter。
     * 下面是落点周测试原先照抄的剩余销路径：Σ跨、剩余销×100%、只写销售预测厂。现已不用。
    private static double crossShare(ModelProdSalesBundleWeekNumericFacts nums,
                                     ModelProdSalesRecord record, String plant, String week) {
        if (plant == null || plant.isEmpty() || week == null || week.isEmpty()) {
            return 0.0;
        }
        String optBiz = "Optics 投产厂别 (" + plant + ")";
        String modBiz = "Module 投产厂别 (" + plant + ")";
        Double opt = nums.ratioIfPresent(record, optBiz, week);
        Double mod = nums.ratioIfPresent(record, modBiz, week);
        double o = opt == null ? 0.0 : opt.doubleValue();
        double m = mod == null ? 0.0 : mod.doubleValue();
        return Math.max(0.0, o - m);
    }

    private static double sigmaShare(ModelProdSalesBundleWeekNumericFacts nums,
                                     ModelProdSalesRecord record, String wCrossLabel) {
        if (wCrossLabel == null || wCrossLabel.isEmpty()) {
            return 0.0;
        }
        double sum = 0.0;
        for (String plant : ModelProdSalesConstants.activeSalesForecastPlantIds()) {
            if (plant == null || plant.isEmpty()) {
                continue;
            }
            sum += crossShare(nums, record, plant, wCrossLabel);
        }
        return sum;
    }

    private static String sigmaExpr(ModelProdSalesRecord record,
                                    ModelProdSalesBundleWeekFactIndex facts,
                                    String wCrossLabel) {
        if (wCrossLabel == null || wCrossLabel.isEmpty() || facts == null) {
            return "0";
        }
        String sum = null;
        for (String plant : ModelProdSalesConstants.activeSalesForecastPlantIds()) {
            if (plant == null || plant.isEmpty()) {
                continue;
            }
            String optBiz = "Optics 投产厂别 (" + plant + ")";
            String modBiz = "Module 投产厂别 (" + plant + ")";
            String optRef = facts.weekFact(record, optBiz, wCrossLabel,
                    ModelProdSalesBundleWeekFactIndex.Kind.RATIO);
            String modRef = facts.weekFact(record, modBiz, wCrossLabel,
                    ModelProdSalesBundleWeekFactIndex.Kind.RATIO);
            if (optRef == null && modRef == null) {
                continue;
            }
            String one = ModelProdSalesExcelFormula.crossShareExpr(
                    optRef == null ? "0" : optRef, modRef == null ? "0" : modRef);
            sum = sum == null ? one : "(" + sum + ")+(" + one + ")";
        }
        return sum == null ? "0" : sum;
    }
    */

    private static String shiftWeekLabel(String weekLabel, int shiftWeeks) {
        if (weekLabel == null || weekLabel.trim().isEmpty()) {
            return null;
        }
        String[] p = weekLabel.trim().split("/");
        if (p.length < 3) {
            return null;
        }
        try {
            int yy = Integer.parseInt(p[0].trim());
            int month = Integer.parseInt(p[1].trim());
            int day = Integer.parseInt(p[2].trim());
            int weekIndex;
            if (day == 1) {
                weekIndex = 0;
            } else if (day == 8) {
                weekIndex = 1;
            } else if (day == 15) {
                weekIndex = 2;
            } else if (day == 22) {
                weekIndex = 3;
            } else {
                return null;
            }
            int year = yy < 100 ? 2000 + yy : yy;
            int absolute = year * (ModelProdSalesLayout.MONTHS_PER_YEAR * ModelProdSalesLayout.WEEKS_PER_MONTH)
                    + (month - 1) * ModelProdSalesLayout.WEEKS_PER_MONTH
                    + weekIndex
                    + shiftWeeks;
            if (absolute < 0) {
                return null;
            }
            int weeksPerYear = ModelProdSalesLayout.MONTHS_PER_YEAR * ModelProdSalesLayout.WEEKS_PER_MONTH;
            int shiftedYear = absolute / weeksPerYear;
            int rem = absolute % weeksPerYear;
            int shiftedMonth = rem / ModelProdSalesLayout.WEEKS_PER_MONTH + 1;
            int shiftedWeekIndex = rem % ModelProdSalesLayout.WEEKS_PER_MONTH;
            return ModelProdSalesLayout.weekHeaderText(shiftedYear, shiftedMonth, shiftedWeekIndex);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static Cell cell(Sheet sheet, int rowIdx, int col) {
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            row = sheet.createRow(rowIdx);
        }
        Cell c = row.getCell(col);
        if (c == null) {
            c = row.createCell(col);
        }
        return c;
    }
}
