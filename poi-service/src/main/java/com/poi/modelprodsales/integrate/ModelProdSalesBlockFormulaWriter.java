/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  com.poi.modelprodsales.ModelProdSalesExcelUtils
 *  com.poi.modelprodsales.integrate.ModelProdSalesBottleneckMaterialPeriod
 *  com.poi.modelprodsales.integrate.ModelProdSalesBundleAlignedLayout
 *  com.poi.modelprodsales.integrate.ModelProdSalesBundleAlignedLayout$DynCol
 *  com.poi.modelprodsales.integrate.ModelProdSalesBundleSheetIndex
 *  com.poi.modelprodsales.integrate.ModelProdSalesColumnMap
 *  com.poi.modelprodsales.integrate.ModelProdSalesExcelFormula
 *  com.poi.modelprodsales.integrate.ModelProdSalesLayout
 *  com.poi.modelprodsales.integrate.ModelProdSalesPlantMasterIndex
 *  com.poi.modelprodsales.integrate.ModelProdSalesPlantMasterLayout
 *  com.poi.modelprodsales.integrate.ModelProdSalesPlantMasterLinker
 *  com.poi.modelprodsales.integrate.ModelProdSalesRecord
 *  com.poi.modelprodsales.integrate.ModelProdSalesSalesForecastIndex
 *  com.poi.modelprodsales.integrate.ModelProdSalesSalesForecastLinker
 *  com.poi.modelprodsales.integrate.ModelProdSalesSheetLayout
 *  com.poi.modelprodsales.integrate.ModelProdSalesStyles
 *  com.poi.modelprodsales.integrate.ModelProdSalesWeekAxis
 *  com.poi.modelprodsales.integrate.ModelProdSalesYieldCycleIndex
 *  com.poi.modelprodsales.integrate.ModelProdSalesYieldCycleLayout
 *  com.poi.modelprodsales.integrate.ModelProdSalesYieldCycleLinker
 *  com.poi.modelprodsales.integrate.ModelProdSalesYieldCycleProcessIndex
 *  org.apache.poi.ss.usermodel.Cell
 *  org.apache.poi.ss.usermodel.CellType
 *  org.apache.poi.ss.usermodel.Row
 *  org.apache.poi.ss.usermodel.Sheet
 */
package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import com.poi.modelprodsales.integrate.ModelProdSalesBottleneckMaterialPeriod;
import com.poi.modelprodsales.integrate.ModelProdSalesBundleAlignedLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesBundleSheetIndex;
import com.poi.modelprodsales.integrate.ModelProdSalesColumnMap;
import com.poi.modelprodsales.integrate.ModelProdSalesExcelFormula;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesPlantMasterIndex;
import com.poi.modelprodsales.integrate.ModelProdSalesPlantMasterLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesPlantMasterLinker;
import com.poi.modelprodsales.integrate.ModelProdSalesRecord;
import com.poi.modelprodsales.integrate.ModelProdSalesSalesForecastIndex;
import com.poi.modelprodsales.integrate.ModelProdSalesSalesForecastLinker;
import com.poi.modelprodsales.integrate.ModelProdSalesSheetLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesStyles;
import com.poi.modelprodsales.integrate.ModelProdSalesWeekAxis;
import com.poi.modelprodsales.integrate.ModelProdSalesYieldCycleIndex;
import com.poi.modelprodsales.integrate.ModelProdSalesYieldCycleLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesYieldCycleLinker;
import com.poi.modelprodsales.integrate.ModelProdSalesYieldCycleProcessIndex;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

public final class ModelProdSalesBlockFormulaWriter {
    private ModelProdSalesBlockFormulaWriter() {
    }

    public static void writeBlock(Sheet sheet, ModelProdSalesColumnMap cols, int blockStartRow0, ModelProdSalesStyles styles, boolean formulaMode, ModelProdSalesRecord record, ModelProdSalesSheetLayout salesForecastLayout, Sheet salesForecastSheet, ModelProdSalesSalesForecastIndex salesForecastIndex) {
        ModelProdSalesBlockFormulaWriter.writeBlock(sheet, cols, blockStartRow0, styles, formulaMode, record, salesForecastLayout, salesForecastSheet, salesForecastIndex, null, null, null);
    }

    public static void writeBlock(Sheet sheet, ModelProdSalesColumnMap cols, int blockStartRow0, ModelProdSalesStyles styles, boolean formulaMode, ModelProdSalesRecord record, ModelProdSalesSheetLayout salesForecastLayout, Sheet salesForecastSheet, ModelProdSalesSalesForecastIndex salesForecastIndex, ModelProdSalesPlantMasterLayout plantMasterLayout, Sheet plantMasterSheet, ModelProdSalesPlantMasterIndex plantMasterIndex) {
        ModelProdSalesBlockFormulaWriter.writeBlock(sheet, cols, blockStartRow0, styles, formulaMode, record, salesForecastLayout, salesForecastSheet, salesForecastIndex, plantMasterLayout, plantMasterSheet, plantMasterIndex, null, null, null);
    }

    public static void writeBlock(Sheet sheet, ModelProdSalesColumnMap cols, int blockStartRow0, ModelProdSalesStyles styles, boolean formulaMode, ModelProdSalesRecord record, ModelProdSalesSheetLayout salesForecastLayout, Sheet salesForecastSheet, ModelProdSalesSalesForecastIndex salesForecastIndex, ModelProdSalesPlantMasterLayout plantMasterLayout, Sheet plantMasterSheet, ModelProdSalesPlantMasterIndex plantMasterIndex, ModelProdSalesYieldCycleLayout yieldCycleLayout, Sheet yieldCycleSheet, ModelProdSalesYieldCycleIndex yieldCycleIndex) {
        ModelProdSalesBlockFormulaWriter.writeBlock(sheet, cols, blockStartRow0, styles, formulaMode, record, salesForecastLayout, salesForecastSheet, salesForecastIndex, plantMasterLayout, plantMasterSheet, plantMasterIndex, yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, ModelProdSalesYieldCycleProcessIndex.empty());
    }

    public static void writeBlock(Sheet sheet, ModelProdSalesColumnMap cols, int blockStartRow0, ModelProdSalesStyles styles, boolean formulaMode, ModelProdSalesRecord record, ModelProdSalesSheetLayout salesForecastLayout, Sheet salesForecastSheet, ModelProdSalesSalesForecastIndex salesForecastIndex, ModelProdSalesPlantMasterLayout plantMasterLayout, Sheet plantMasterSheet, ModelProdSalesPlantMasterIndex plantMasterIndex, ModelProdSalesYieldCycleLayout yieldCycleLayout, Sheet yieldCycleSheet, ModelProdSalesYieldCycleIndex yieldCycleIndex, ModelProdSalesYieldCycleProcessIndex yieldProcessIndex) {
        ModelProdSalesBlockFormulaWriter.writeBlock(sheet, cols, blockStartRow0, styles, formulaMode, record, salesForecastLayout, salesForecastSheet, salesForecastIndex, plantMasterLayout, plantMasterSheet, plantMasterIndex, yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex, null, null);
    }

    public static void writeBlock(Sheet sheet, ModelProdSalesColumnMap cols, int blockStartRow0, ModelProdSalesStyles styles, boolean formulaMode, ModelProdSalesRecord record, ModelProdSalesSheetLayout salesForecastLayout, Sheet salesForecastSheet, ModelProdSalesSalesForecastIndex salesForecastIndex, ModelProdSalesPlantMasterLayout plantMasterLayout, Sheet plantMasterSheet, ModelProdSalesPlantMasterIndex plantMasterIndex, ModelProdSalesYieldCycleLayout yieldCycleLayout, Sheet yieldCycleSheet, ModelProdSalesYieldCycleIndex yieldCycleIndex, ModelProdSalesYieldCycleProcessIndex yieldProcessIndex, ModelProdSalesBundleSheetIndex bundleIndex, Sheet bundleSheet) {
        writeBlock(sheet, cols, blockStartRow0, styles, formulaMode, record,
                salesForecastLayout, salesForecastSheet, salesForecastIndex,
                plantMasterLayout, plantMasterSheet, plantMasterIndex,
                yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex,
                bundleIndex, bundleSheet, null);
    }

    public static void writeBlock(Sheet sheet, ModelProdSalesColumnMap cols, int blockStartRow0, ModelProdSalesStyles styles, boolean formulaMode, ModelProdSalesRecord record, ModelProdSalesSheetLayout salesForecastLayout, Sheet salesForecastSheet, ModelProdSalesSalesForecastIndex salesForecastIndex, ModelProdSalesPlantMasterLayout plantMasterLayout, Sheet plantMasterSheet, ModelProdSalesPlantMasterIndex plantMasterIndex, ModelProdSalesYieldCycleLayout yieldCycleLayout, Sheet yieldCycleSheet, ModelProdSalesYieldCycleIndex yieldCycleIndex, ModelProdSalesYieldCycleProcessIndex yieldProcessIndex, ModelProdSalesBundleSheetIndex bundleIndex, Sheet bundleSheet, ModelProdSalesSummarySalesIndex summarySalesIndex) {
        int blockEndRow0 = blockStartRow0 + 8 - 1;
        ModelProdSalesWeekAxis weekAxis = ModelProdSalesWeekAxis.of((ModelProdSalesColumnMap)cols);
        boolean useBundle = bundleIndex != null && !bundleIndex.isEmpty();
        List sfMatchRows = null;
        List pmcMatchRows = null;
        if (!useBundle && record != null && salesForecastLayout != null && salesForecastSheet != null) {
            sfMatchRows = ModelProdSalesSalesForecastLinker.resolveSalesForecastMatchRows((Sheet)salesForecastSheet, (ModelProdSalesSheetLayout)salesForecastLayout, (ModelProdSalesRecord)record, (ModelProdSalesSalesForecastIndex)salesForecastIndex);
            pmcMatchRows = ModelProdSalesSalesForecastLinker.resolvePmcMatchRows((Sheet)salesForecastSheet, (ModelProdSalesSheetLayout)salesForecastLayout, (ModelProdSalesRecord)record, (ModelProdSalesSalesForecastIndex)salesForecastIndex);
        }
        for (int itemIdx = 0; itemIdx < 8; ++itemIdx) {
            int excelRow = blockStartRow0 + itemIdx + 1;
            boolean accent = itemIdx >= 5;
            ModelProdSalesBlockFormulaWriter.writeSpacerColumns(sheet, cols, excelRow, styles, accent);
            ModelProdSalesBlockFormulaWriter.writeTotalColumn(sheet, cols, excelRow, styles, formulaMode, accent, itemIdx);
            ModelProdSalesBlockFormulaWriter.writeBridgeOtherColumns(sheet, cols, excelRow, styles, accent);
            ModelProdSalesBlockFormulaWriter.writeMonthAndWeekColumns(sheet, cols, weekAxis, excelRow, itemIdx, styles, formulaMode, accent, blockStartRow0, record, salesForecastLayout, salesForecastSheet, salesForecastIndex, sfMatchRows, pmcMatchRows, plantMasterLayout, plantMasterSheet, plantMasterIndex, yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex, bundleIndex, bundleSheet, useBundle, summarySalesIndex);
        }
        for (int r = blockStartRow0; r <= blockEndRow0; ++r) {
            Row row = sheet.getRow(r);
            if (row == null) continue;
            row.setHeightInPoints(18.0f);
        }
    }

    private static void writeSpacerColumns(Sheet sheet, ModelProdSalesColumnMap cols, int excelRow, ModelProdSalesStyles styles, boolean accent) {
        if (cols.spacerLeft() >= 0) {
            ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, cols.spacerLeft()).setCellStyle(styles.blockPlain());
        }
        if (cols.spacerRight() >= 0) {
            ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, cols.spacerRight()).setCellStyle(styles.blockPlain());
        }
    }

    private static void writeTotalColumn(Sheet sheet, ModelProdSalesColumnMap cols, int excelRow, ModelProdSalesStyles styles, boolean formulaMode, boolean accent, int itemIdx) {
        Cell cell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, cols.bridgeTotalCol());
        cell.setCellStyle(styles.blockNumeric(accent));
        // 八项一律 SUM(月列)；空内容也是公式（结果为 0/-），不得因 emptyItem 跳过
        if (formulaMode) {
            String first = ModelProdSalesExcelUtils.colLetterFromIndex((int) cols.monthStart());
            String last = ModelProdSalesExcelUtils.colLetterFromIndex((int) cols.monthEnd());
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                    cell, ModelProdSalesExcelFormula.sumMonthRangeCoerced(first, last, excelRow));
        } else {
            ModelProdSalesBlockFormulaWriter.writeDashZero(cell);
        }
    }

    private static void writeBridgeOtherColumns(Sheet sheet, ModelProdSalesColumnMap cols, int excelRow, ModelProdSalesStyles styles, boolean accent) {
        for (int c = cols.bridgeStart() + 1; c <= cols.bridgeEnd(); ++c) {
            Cell cell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, c);
            // 当前桥接仅 Total + 备注：备注列用纯文本样式留空
            if (c == cols.bridgeEnd()) {
                cell.setCellStyle(styles.blockPlain());
                continue;
            }
            cell.setCellStyle(styles.blockNumeric(accent));
            ModelProdSalesBlockFormulaWriter.writeDashZero(cell);
        }
    }

    private static void writeMonthAndWeekColumns(Sheet sheet, ModelProdSalesColumnMap cols, ModelProdSalesWeekAxis weekAxis, int excelRow, int itemIdx, ModelProdSalesStyles styles, boolean formulaMode, boolean accent, int blockStartRow0, ModelProdSalesRecord record, ModelProdSalesSheetLayout salesForecastLayout, Sheet salesForecastSheet, ModelProdSalesSalesForecastIndex salesForecastIndex, List<Integer> sfMatchRows, List<Integer> pmcMatchRows, ModelProdSalesPlantMasterLayout plantMasterLayout, Sheet plantMasterSheet, ModelProdSalesPlantMasterIndex plantMasterIndex, ModelProdSalesYieldCycleLayout yieldCycleLayout, Sheet yieldCycleSheet, ModelProdSalesYieldCycleIndex yieldCycleIndex, ModelProdSalesYieldCycleProcessIndex yieldProcessIndex, ModelProdSalesBundleSheetIndex bundleIndex, Sheet bundleSheet, boolean useBundle) {
        writeMonthAndWeekColumns(sheet, cols, weekAxis, excelRow, itemIdx, styles, formulaMode, accent,
                blockStartRow0, record, salesForecastLayout, salesForecastSheet, salesForecastIndex,
                sfMatchRows, pmcMatchRows, plantMasterLayout, plantMasterSheet, plantMasterIndex,
                yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex,
                bundleIndex, bundleSheet, useBundle, null);
    }

    private static void writeMonthAndWeekColumns(Sheet sheet, ModelProdSalesColumnMap cols, ModelProdSalesWeekAxis weekAxis, int excelRow, int itemIdx, ModelProdSalesStyles styles, boolean formulaMode, boolean accent, int blockStartRow0, ModelProdSalesRecord record, ModelProdSalesSheetLayout salesForecastLayout, Sheet salesForecastSheet, ModelProdSalesSalesForecastIndex salesForecastIndex, List<Integer> sfMatchRows, List<Integer> pmcMatchRows, ModelProdSalesPlantMasterLayout plantMasterLayout, Sheet plantMasterSheet, ModelProdSalesPlantMasterIndex plantMasterIndex, ModelProdSalesYieldCycleLayout yieldCycleLayout, Sheet yieldCycleSheet, ModelProdSalesYieldCycleIndex yieldCycleIndex, ModelProdSalesYieldCycleProcessIndex yieldProcessIndex, ModelProdSalesBundleSheetIndex bundleIndex, Sheet bundleSheet, boolean useBundle, ModelProdSalesSummarySalesIndex summarySalesIndex) {
        if (ModelProdSalesBlockFormulaWriter.isEmptyItem(itemIdx)) {
            ModelProdSalesBlockFormulaWriter.writeEmptyMonthWeeks(sheet, cols, excelRow, styles, accent);
            return;
        }
        List years = cols.getYears();
        for (int yearIdx = 0; yearIdx < years.size(); ++yearIdx) {
            int year = (Integer)years.get(yearIdx);
            for (int month = 1; month <= 12; ++month) {
                int monthCol = cols.monthCol(yearIdx, month);
                int weekColFirst = cols.weekCol(yearIdx, month, 0);
                int weekColLast = cols.weekColEnd(yearIdx, month);
                String monthLabel = ModelProdSalesLayout.monthHeaderText((int)year, (int)month);
                if (itemIdx == 0) {
                    if (useBundle) {
                        ModelProdSalesBlockFormulaWriter.writeBundleLinkedMonthWeek(sheet, excelRow, year, month, monthCol, weekColFirst, weekColLast, styles, formulaMode, accent, record, bundleIndex, "\u9500\u552e\u9884\u6d4b");
                        continue;
                    }
                    ModelProdSalesBlockFormulaWriter.writeSalesForecastMonthWeek(sheet, excelRow, monthCol, weekColFirst, weekColLast, monthLabel, styles, formulaMode, accent, record, salesForecastLayout, salesForecastSheet, salesForecastIndex, sfMatchRows, null);
                    continue;
                }
                if (itemIdx == 1) {
                    // PMC回复出货：周先落 0（可手填），月 = SUM(四周)（避免 month↔week 环引用）
                    for (int wc = weekColFirst; wc <= weekColLast; ++wc) {
                        Cell weekCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, wc);
                        weekCell.setCellStyle(styles.periodNumeric(accent));
                        ModelProdSalesBlockFormulaWriter.writeDashZero(weekCell);
                    }
                    Cell monthCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, monthCol);
                    monthCell.setCellStyle(styles.periodNumeric(accent));
                    ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                            monthCell,
                            ModelProdSalesExcelFormula.sumMonthWeeks(weekColFirst, weekColLast, excelRow));
                    continue;
                }
                if (itemIdx == 2) {
                    ModelProdSalesBlockFormulaWriter.writeDpPlanMonthWeek(sheet, weekAxis, excelRow, blockStartRow0, year, month, monthCol, weekColFirst, weekColLast, styles, formulaMode, accent, record, yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, (ModelProdSalesBundleSheetIndex)(useBundle ? bundleIndex : null), bundleSheet, summarySalesIndex);
                    continue;
                }
                if (itemIdx == 3) {
                    if (useBundle) {
                        ModelProdSalesBlockFormulaWriter.writeBundleBottleneckMonthWeek(sheet, excelRow, year, month, monthCol, weekColFirst, weekColLast, styles, formulaMode, accent, record, bundleIndex, bundleSheet);
                        continue;
                    }
                    ModelProdSalesBlockFormulaWriter.writeBottleneckMaterialFromPlant(sheet, excelRow, year, month, monthCol, weekColFirst, weekColLast, styles, formulaMode, accent, record, plantMasterLayout, plantMasterSheet, plantMasterIndex);
                    continue;
                }
                if (itemIdx == 5) {
                    if (useBundle) {
                        // summary bottleneck * Optics yield * Module plant ratio + Optics cycle
                        ModelProdSalesBlockFormulaWriter.writeModuleInputFromBundle(
                                sheet, weekAxis, excelRow, monthCol, weekColFirst, weekColLast,
                                styles, formulaMode, accent, record, bundleIndex, bundleSheet);
                        continue;
                    }
                    ModelProdSalesBlockFormulaWriter.writeModuleFlowMonthWeek(sheet, cols, weekAxis, excelRow, blockStartRow0, monthCol, weekColFirst, weekColLast, styles, formulaMode, accent, record, yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex, "\u5149\u5b66", 3, true, null, null, "Optics\u826f\u7387", "Optics \u5468\u671f");
                    continue;
                }
                if (itemIdx == 7) {
                    // this-sheet module input * Module yield + Module cycle
                    ModelProdSalesBlockFormulaWriter.writeModuleFlowMonthWeek(sheet, cols, weekAxis, excelRow, blockStartRow0, monthCol, weekColFirst, weekColLast, styles, formulaMode, accent, record, yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex, "Module", 5, false, (ModelProdSalesBundleSheetIndex)(useBundle ? bundleIndex : null), bundleSheet, "Module \u826f\u7387", "Module \u5468\u671f");
                    continue;
                }
                ModelProdSalesBlockFormulaWriter.writeItemMonthFromWeeks(sheet, excelRow, monthCol, weekColFirst, weekColLast, styles, formulaMode, accent);
            }
        }
    }

        /**
         * ???? ? ???? / ???? ?????
         * <ul>
         *   <li>???????????????????????/"-"??? SUM(?)/4 ? ?/4 ??</li>
         *   <li>???????????=???????? = ?/4</li>
         *   <li>???????= SUM(????)</li>
         * </ul>
         */
    private static void writeBundleLinkedMonthWeek(Sheet sheet, int excelRow, int year, int month, int monthCol, int weekColFirst, int weekColLast, ModelProdSalesStyles styles, boolean formulaMode, boolean accent, ModelProdSalesRecord record, ModelProdSalesBundleSheetIndex bundle, String biz) {
        // 厂别销售预测：按业务分类括号厂别整额落位（不再 × 光学投产厂别比例）
        writeSyncedBundleMonthWeeks(sheet, excelRow, year, month, monthCol, weekColFirst, weekColLast,
                styles, formulaMode, accent, record, bundle, biz, false, true);
    }

    /**
     * 分厂「瓶颈投产-物料」：按项目原瓶颈 × 本厂光学比例落成数值，不再写跨表公式。
     * 月 = SUM(本行四周)。
     */
    private static void writeBundleBottleneckMonthWeek(Sheet sheet, int excelRow, int year, int month,
                                                       int monthCol, int weekColFirst, int weekColLast,
                                                       ModelProdSalesStyles styles, boolean formulaMode,
                                                       boolean accent, ModelProdSalesRecord record,
                                                       ModelProdSalesBundleSheetIndex bundle, Sheet bundleSheet) {
        Cell monthCell = getOrCreateCell(sheet, excelRow - 1, monthCol);
        monthCell.setCellStyle(styles.periodNumeric(accent));
        ModelProdSalesBundleWeekNumericFacts facts =
                ModelProdSalesBundleWeekNumericFacts.of(bundle, bundleSheet);
        String ratioBiz = null;
        if (record != null && record.hasPlantRatio() && record.getRatio() != null
                && !record.getRatio().trim().isEmpty()) {
            ratioBiz = "Optics \u6295\u4ea7\u5382\u522b (" + record.getRatio().trim() + ")";
        }
        double monthSum = 0;
        for (int w = 0; w < 4; w++) {
            Cell weekCell = getOrCreateCell(sheet, excelRow - 1, weekColFirst + w);
            weekCell.setCellStyle(styles.periodNumeric(accent));
            if (bundle == null || bundleSheet == null || record == null) {
                writeDashZero(weekCell);
                continue;
            }
            String weekLabel = ModelProdSalesLayout.weekHeaderText(year, month, w);
            double qty = facts.quantity(record, "\u74f6\u9888\u7269\u6599", weekLabel);
            double ratio = ratioBiz == null ? 1.0 : facts.ratio(record, ratioBiz, weekLabel, 0);
            double value = qty * ratio;
            writeNumericOrDash(weekCell, value);
            monthSum += value;
        }
        writeNumericOrDash(monthCell, monthSum);
    }

    /**
     * 同步月周列；月 = SUM(周)
     * @param applyOpticsRatio true=再乘 Optics 投产厂别比例
     * @param filterBySalesPlant true=仅销售预测目标厂落值，其它厂写 0
     */
    private static void writeSyncedBundleMonthWeeks(
            Sheet sheet, int excelRow, int year, int month, int monthCol, int weekColFirst, int weekColLast,
            ModelProdSalesStyles styles, boolean formulaMode, boolean accent,
            ModelProdSalesRecord record, ModelProdSalesBundleSheetIndex bundle, String biz,
            boolean applyOpticsRatio, boolean filterBySalesPlant) {
        Cell monthCell = getOrCreateCell(sheet, excelRow - 1, monthCol);
        monthCell.setCellStyle(styles.periodNumeric(accent));
        ModelProdSalesBundleWeekFactIndex facts = ModelProdSalesBundleWeekFactIndex.of(bundle);

        if (!formulaMode) {
            writeDashZero(monthCell);
            for (int w = 0; w < 4; w++) {
                Cell weekCell = getOrCreateCell(sheet, excelRow - 1, weekColFirst + w);
                weekCell.setCellStyle(styles.periodNumeric(accent));
                writeDashZero(weekCell);
            }
            return;
        }

        boolean anyWeek = false;
        for (int w = 0; w < 4; w++) {
            Cell weekCell = getOrCreateCell(sheet, excelRow - 1, weekColFirst + w);
            weekCell.setCellStyle(styles.periodNumeric(accent));
            String weekLabel = ModelProdSalesLayout.weekHeaderText(year, month, w);
            String weekCore = facts.weekFact(record, biz, weekLabel,
                    ModelProdSalesBundleWeekFactIndex.Kind.QUANTITY);
            if (weekCore == null) {
                weekCore = ModelProdSalesExcelFormula.literalDash();
            } else {
                anyWeek = true;
                if (applyOpticsRatio) {
                    weekCore = applyOpticsPlantRatioFromWeekFact(record, facts, weekLabel, weekCore);
                }
            }
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, resolvePlantSalesOrDpFilter(
                    record, excelRow, weekCore, applyOpticsRatio, filterBySalesPlant));
        }

        if (!anyWeek) {
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(monthCell, ModelProdSalesExcelFormula.unlinkedDashFormula());
            return;
        }
        String monthCore = ModelProdSalesExcelFormula.ifSumZero(
                ModelProdSalesExcelFormula.sumMonthWeeks(weekColFirst, weekColLast, excelRow));
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(monthCell, resolvePlantSalesOrDpFilter(
                record, excelRow, monthCore, applyOpticsRatio, filterBySalesPlant));
    }

    private static String resolvePlantSalesOrDpFilter(
            ModelProdSalesRecord record, int excelRow, String valueFormula,
            boolean applyOpticsRatio, boolean filterBySalesPlant) {
        if (filterBySalesPlant) {
            if (record == null || !record.hasPlantRatio()) {
                return valueFormula;
            }
            return record.salesPlantMatchesRatio() ? valueFormula : "0";
        }
        return applyOpticsRatio || record == null || !record.hasPlantRatio()
                ? valueFormula
                : filterByPlantDpMatch(record, excelRow, valueFormula);
    }

    private static String applyOpticsPlantRatioFromWeekFact(
            ModelProdSalesRecord record, ModelProdSalesBundleWeekFactIndex facts,
            String weekLabel, String valueFormula) {
        if (record == null || !record.hasPlantRatio() || facts == null || valueFormula == null) {
            return valueFormula;
        }
        String ratio = record.getRatio();
        if (ratio == null || ratio.trim().isEmpty()) {
            return valueFormula;
        }
        String plantRatioBiz = "Optics \u6295\u4ea7\u5382\u522b (" + ratio.trim() + ")";
        String ratioExpr = facts.weekFact(record, plantRatioBiz, weekLabel,
                ModelProdSalesBundleWeekFactIndex.Kind.RATIO);
        if (ratioExpr == null) {
            return valueFormula;
        }
        return ModelProdSalesExcelFormula.safeMultiplyWithZero(valueFormula, ratioExpr);
    }

    private static String applyOpticsPlantRatio(ModelProdSalesRecord record, ModelProdSalesBundleSheetIndex bundle, String label, String valueFormula) {
        return applyOpticsPlantRatioFromWeekFact(record, ModelProdSalesBundleWeekFactIndex.of(bundle),
                label, valueFormula);
    }

    private static String filterByPlantDpMatch(ModelProdSalesRecord record, int excelRow, String valueFormula) {
        if (record == null || !record.hasPlantRatio()) {
            return valueFormula;
        }
        // 厂别表已按厂拆套：默认落值。
        // 跨厂且「量产PC」标明厂区却不含本厂号 → 置 0，避免各厂重复计入全量销售。
        // （量产PC 纵向合并在套首行，不宜再写 Excel SEARCH 指本行）
        if (record.isCrossPlant() && record.hasFixedFields() && !record.plantDpFuzzyMatchesRatio()) {
            return "0";
        }
        return valueFormula;
    }

    private static boolean isEmptyItem(int itemIdx) {
        return itemIdx == 4 || itemIdx == 6;
    }

    /**
     * 光学产能 / 模块-产能等手填项：周格先落 0（显示「-」），月列 = SUM(四周)。
     */
    private static void writeEmptyMonthWeeks(Sheet sheet, ModelProdSalesColumnMap cols, int excelRow, ModelProdSalesStyles styles, boolean accent) {
        List years = cols.getYears();
        for (int yearIdx = 0; yearIdx < years.size(); ++yearIdx) {
            for (int month = 1; month <= 12; ++month) {
                int monthCol = cols.monthCol(yearIdx, month);
                int weekColFirst = cols.weekCol(yearIdx, month, 0);
                int weekColLast = cols.weekColEnd(yearIdx, month);
                for (int wc = weekColFirst; wc <= weekColLast; ++wc) {
                    Cell weekCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, wc);
                    weekCell.setCellStyle(styles.periodNumeric(accent));
                    ModelProdSalesBlockFormulaWriter.writeDashZero(weekCell);
                }
                Cell monthCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, monthCol);
                monthCell.setCellStyle(styles.periodNumeric(accent));
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                        monthCell,
                        ModelProdSalesExcelFormula.sumMonthWeeks(weekColFirst, weekColLast, excelRow));
            }
        }
    }

    /**
     * 模块投入：周 = 源周瓶颈 × 源周 Optics良率 × 源周 Module 投产厂别比例。
     * 源周由目标周按 |Optics 周期| 往前取；不读本表「瓶颈投产-物料」行。月 = SUM(四周)。
     * <p>跨厂：有够有缺时，缺厂名义量从 T 挪到 T+1（同格可与次周名义量相加）；只判一次。</p>
     */
    private static void writeModuleInputFromBundle(
            Sheet sheet, ModelProdSalesWeekAxis weekAxis, int excelRow,
            int monthCol, int weekColFirst, int weekColLast,
            ModelProdSalesStyles styles, boolean formulaMode, boolean accent,
            ModelProdSalesRecord record, ModelProdSalesBundleSheetIndex bundle, Sheet bundleSheet) {
        String moduleRatioBiz = null;
        if (record != null && record.hasPlantRatio()) {
            String ratio = record.getRatio();
            if (ratio != null && !ratio.trim().isEmpty()) {
                moduleRatioBiz = "Module \u6295\u4ea7\u5382\u522b (" + ratio.trim() + ")";
            }
        }
        ModelProdSalesCrossPlantModuleInputPlan delayPlan = ModelProdSalesCrossPlantModuleInputPlan.current();
        boolean applyCrossPlantDelay = moduleRatioBiz != null && !delayPlan.isEmpty();
        for (int wc = weekColFirst; wc <= weekColLast; ++wc) {
            Cell weekCell = getOrCreateCell(sheet, excelRow - 1, wc);
            weekCell.setCellStyle(styles.periodNumeric(accent));
            if (!formulaMode) {
                writeDashZero(weekCell);
                continue;
            }
            if (bundle == null || record == null || weekAxis == null) {
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, ModelProdSalesExcelFormula.unlinkedDashFormula());
                continue;
            }
            int idx = weekAxis.indexOfCol(wc);
            if (!applyCrossPlantDelay) {
                String formula = moduleInputNominalWeekFormula(
                        weekAxis, idx, record, bundle, bundleSheet, moduleRatioBiz);
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, formula);
                continue;
            }
            boolean delayedHere = delayPlan.shouldDelay(record, idx);
            boolean receivePrev = idx > 0 && delayPlan.shouldDelay(record, idx - 1);
            String here = delayedHere
                    ? "0"
                    : moduleInputNominalWeekFormula(weekAxis, idx, record, bundle, bundleSheet, moduleRatioBiz);
            String fromPrev = receivePrev
                    ? moduleInputNominalWeekFormula(weekAxis, idx - 1, record, bundle, bundleSheet, moduleRatioBiz)
                    : null;
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, ModelProdSalesExcelFormula.sumTwoExprs(here, fromPrev));
        }
        Cell monthCell = getOrCreateCell(sheet, excelRow - 1, monthCol);
        monthCell.setCellStyle(styles.periodNumeric(accent));
        if (formulaMode) {
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(monthCell, ModelProdSalesExcelFormula.sumMonthWeeks(weekColFirst, weekColLast, excelRow));
        } else {
            writeDashZero(monthCell);
        }
    }

    /**
     * 目标周 idx 上的名义模块投入（不含跨厂延周）：
     * 源周瓶颈 × 源周光良率 × 源周模块厂别比例。
     * 模块比例空 /「-」/ 缺行按 0（与光学厂别比例一致）。
     */
    private static String moduleInputNominalWeekFormula(
            ModelProdSalesWeekAxis weekAxis, int idx,
            ModelProdSalesRecord record, ModelProdSalesBundleSheetIndex bundle, Sheet bundleSheet,
            String moduleRatioBiz) {
        if (weekAxis == null || idx < 0 || record == null || bundle == null) {
            return ModelProdSalesExcelFormula.unlinkedDashFormula();
        }
        ModelProdSalesBundleWeekFactIndex facts = ModelProdSalesBundleWeekFactIndex.of(bundle);
        String targetWeekLabel = weekAxis.weekLabelAt(idx);
        int processCycle = bundle.processCycleWeeksForLabel(
                bundleSheet, record, "Optics \u5468\u671f", targetWeekLabel);
        int srcIdx = idx + ModelProdSalesLayout.moduleSourceWeekShift(processCycle);
        String srcWeekLabel = weekAxis.weekLabelAt(srcIdx);
        if (srcWeekLabel == null) {
            return ModelProdSalesExcelFormula.unlinkedDashFormula();
        }
        // 瓶颈 / 光良率 / 模块厂别比例一律取源周
        String bottleneckExpr = facts.weekFact(
                record, "\u74f6\u9888\u7269\u6599", srcWeekLabel,
                ModelProdSalesBundleWeekFactIndex.Kind.QUANTITY);
        if (bottleneckExpr == null) {
            return ModelProdSalesExcelFormula.unlinkedDashFormula();
        }
        String yieldRef = facts.weekFactOr(
                record, "Optics\u826f\u7387", srcWeekLabel,
                ModelProdSalesBundleWeekFactIndex.Kind.RATIO, "1");
        String mid = ModelProdSalesExcelFormula.safeMultiplyByYield(
                "(" + bottleneckExpr + ")", yieldRef);
        if (moduleRatioBiz == null) {
            // 无厂别套 / 无比例行：不乘比例（项目级汇总路径）
            return mid;
        }
        String ratioRef = facts.weekFact(
                record, moduleRatioBiz, srcWeekLabel,
                ModelProdSalesBundleWeekFactIndex.Kind.RATIO);
        // 缺行或空格：按 0（空 ≡ 0%）
        if (ratioRef == null) {
            return "0";
        }
        return ModelProdSalesExcelFormula.safeMultiplyCoercingDash(mid, ratioRef, false);
    }

    /**
     * 投产计划-DP：先写周，再月 = SUM(四周)。
     * <ul>
     *   <li>销售：从销售源周往前 lead 落入本格（lead = |光|+|模| [+跨厂1]）</li>
     *   <li>光学良率：取本格（DP 结果周），不是销售周</li>
     *   <li>模块良率：取销售周往前 |模周期| 周</li>
     *   <li>光学投产厂别比例：仍取销售源周</li>
     *   <li>多源周落入同格则相加；销量为 0 不占格；算不出为「-」</li>
     * </ul>
     */
    private static void writeDpPlanMonthWeek(
            Sheet sheet, ModelProdSalesWeekAxis weekAxis, int excelRow, int blockStartRow0,
            int year, int month, int monthCol, int weekColFirst, int weekColLast,
            ModelProdSalesStyles styles, boolean formulaMode, boolean accent,
            ModelProdSalesRecord record,
            ModelProdSalesYieldCycleLayout yieldCycleLayout, Sheet yieldCycleSheet,
            ModelProdSalesYieldCycleIndex yieldCycleIndex,
            ModelProdSalesBundleSheetIndex bundleIndex, Sheet bundleSheet,
            ModelProdSalesSummarySalesIndex summarySalesIndex) {
        int localSfExcelRow = blockStartRow0 + ModelProdSalesLayout.ITEM_SALES_FORECAST + 1;
        boolean useBundle = bundleIndex != null && !bundleIndex.isEmpty() && record != null;
        ModelProdSalesBundleWeekFactIndex facts = ModelProdSalesBundleWeekFactIndex.of(bundleIndex);
        boolean useSummarySales = summarySalesIndex != null && !summarySalesIndex.isEmpty()
                && record != null && record.hasPlantRatio();

        for (int w = 0; w < 4; w++) {
            int wc = weekColFirst + w;
            Cell weekCell = getOrCreateCell(sheet, excelRow - 1, wc);
            weekCell.setCellStyle(styles.periodNumeric(accent));
            if (!formulaMode) {
                writeDashZero(weekCell);
                continue;
            }
            if (!useBundle || weekAxis == null) {
                // ???????????????? / Optics??
                String fallbackSf = ModelProdSalesExcelUtils.cellRef(wc, localSfExcelRow);
                String yieldRef = "1";
                if (yieldCycleLayout != null && yieldCycleSheet != null && record != null) {
                    String weekLabel = ModelProdSalesLayout.weekHeaderText(year, month, w);
                    yieldRef = ModelProdSalesYieldCycleLinker.divisorCellRefOrDefault(
                            yieldCycleLayout, weekLabel, record, yieldCycleSheet, yieldCycleIndex);
                }
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, ModelProdSalesExcelFormula.safeDivideByYield(fallbackSf, yieldRef));
                continue;
            }

            int idx = weekAxis.indexOfCol(wc);
            String dpResultWeekLabel = weekAxis.weekLabelAt(idx);
            // 同一 DP 格可能对应多个销售源周（不同 lead），有销量的贡献相加
            int[] srcIndices = bundleIndex.resolveAllDpPlanSourceWeekIndices(
                    bundleSheet, record, weekAxis, idx);
            if (srcIndices.length == 0) {
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, ModelProdSalesExcelFormula.unlinkedDashFormula());
                continue;
            }
            ModelProdSalesBundleWeekNumericFacts nums =
                    ModelProdSalesBundleWeekNumericFacts.of(bundleIndex, bundleSheet);
            String combined = null;
            for (int srcIdx : srcIndices) {
                String srcWeekLabel = weekAxis.weekLabelAt(srcIdx);
                int srcCol = weekAxis.colAt(srcIdx);
                if (srcWeekLabel == null || srcCol < 0) {
                    continue;
                }
                // 跳过无销量源周，避免空周高 lead 挤占、以及 "-" 与数值相加报错
                if (record != null && record.hasPlantRatio()
                        && nums.quantity(record, "\u9500\u552e\u9884\u6d4b", srcWeekLabel) == 0.0) {
                    continue;
                }
                String one = buildDpPlanWeekContribution(
                        record, facts, summarySalesIndex, useSummarySales,
                        localSfExcelRow, dpResultWeekLabel, srcWeekLabel, srcCol,
                        bundleIndex, bundleSheet);
                if (one == null) {
                    continue;
                }
                combined = combined == null ? one : ModelProdSalesExcelFormula.sumTwoExprs(combined, one);
            }
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, combined != null
                    ? combined
                    : ModelProdSalesExcelFormula.unlinkedDashFormula());
        }

        Cell monthCell = getOrCreateCell(sheet, excelRow - 1, monthCol);
        monthCell.setCellStyle(styles.periodNumeric(accent));
        if (formulaMode) {
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(monthCell, ModelProdSalesExcelFormula.sumMonthWeeks(
                    weekColFirst, weekColLast, excelRow));
        } else {
            writeDashZero(monthCell);
        }
    }

    /**
     * 单个销售源周对 DP 的贡献；无销售引用时返回 null（不占格）。
     * <ul>
     *   <li>销售、光学投产厂别比例 → 销售源周</li>
     *   <li>光学良率 → DP 结果周（本格）</li>
     *   <li>模块良率 → 销售周往前 |Module 周期|</li>
     * </ul>
     */
    private static String buildDpPlanWeekContribution(
            ModelProdSalesRecord record,
            ModelProdSalesBundleWeekFactIndex facts,
            ModelProdSalesSummarySalesIndex summarySalesIndex,
            boolean useSummarySales,
            int localSfExcelRow,
            String dpResultWeekLabel,
            String srcWeekLabel,
            int srcCol,
            ModelProdSalesBundleSheetIndex bundle,
            Sheet bundleSheet) {
        String salesRef;
        if (useSummarySales) {
            salesRef = summarySalesIndex.salesWeekAbsRef(record, srcCol);
            if (salesRef == null) {
                return null;
            }
        } else if (record != null && record.hasPlantRatio()) {
            // 厂别表：销售取项目汇总完整销量，再 × 光学厂别比例
            salesRef = facts.weekFact(record, "\u9500\u552e\u9884\u6d4b", srcWeekLabel,
                    ModelProdSalesBundleWeekFactIndex.Kind.QUANTITY);
            if (salesRef == null) {
                return null;
            }
        } else {
            salesRef = ModelProdSalesExcelUtils.cellRef(srcCol, localSfExcelRow);
        }
        String opticsWeek = (dpResultWeekLabel == null || dpResultWeekLabel.isEmpty())
                ? srcWeekLabel
                : dpResultWeekLabel;
        String opticsYield = facts.weekFactOr(record, "Optics\u826f\u7387", opticsWeek,
                ModelProdSalesBundleWeekFactIndex.Kind.RATIO, "1");
        String moduleYieldWeek = srcWeekLabel;
        if (bundle != null && srcWeekLabel != null) {
            int moduleCycle = bundle.processCycleWeeksForLabel(
                    bundleSheet, record, "Module \u5468\u671f", srcWeekLabel);
            String shifted = shiftWeekLabel(
                    srcWeekLabel, ModelProdSalesLayout.moduleSourceWeekShift(moduleCycle));
            if (shifted != null) {
                moduleYieldWeek = shifted;
            }
        }
        String moduleYield = facts.weekFactOr(record, "Module \u826f\u7387", moduleYieldWeek,
                ModelProdSalesBundleWeekFactIndex.Kind.RATIO, "1");
        String plantRatioRef = null;
        if (record != null && record.hasPlantRatio()) {
            String ratio = record.getRatio();
            if (ratio != null && !ratio.trim().isEmpty()) {
                String opticsPlantBiz = "Optics \u6295\u4ea7\u5382\u522b (" + ratio.trim() + ")";
                plantRatioRef = facts.weekFact(record, opticsPlantBiz, srcWeekLabel,
                        ModelProdSalesBundleWeekFactIndex.Kind.RATIO);
            }
        }
        return ModelProdSalesExcelFormula.safeDpPlanWeek(
                salesRef, opticsYield, moduleYield, plantRatioRef);
    }

    private static double readSameSheetNumeric(Sheet sheet, int col0, int excelRow) {
        Row row = sheet.getRow(excelRow - 1);
        if (row == null) {
            return Double.NaN;
        }
        Cell cell = row.getCell(col0);
        if (cell == null || cell.getCellType() != CellType.NUMERIC) {
            return Double.NaN;
        }
        return cell.getNumericCellValue();
    }

    private static void writeModuleFlowMonthWeek(Sheet sheet, ModelProdSalesColumnMap cols, ModelProdSalesWeekAxis weekAxis, int excelRow, int blockStartRow0, int monthCol, int weekColFirst, int weekColLast, ModelProdSalesStyles styles, boolean formulaMode, boolean accent, ModelProdSalesRecord record, ModelProdSalesYieldCycleLayout yieldLayout, Sheet yieldSheet, ModelProdSalesYieldCycleIndex yieldIndex, ModelProdSalesYieldCycleProcessIndex processIndex, String processType, int srcItemIdx, boolean allowYieldItemFallback) {
        ModelProdSalesBlockFormulaWriter.writeModuleFlowMonthWeek(sheet, cols, weekAxis, excelRow, blockStartRow0, monthCol, weekColFirst, weekColLast, styles, formulaMode, accent, record, yieldLayout, yieldSheet, yieldIndex, processIndex, processType, srcItemIdx, allowYieldItemFallback, null, null, null, null);
    }

    /**
     * 模块产出（及旧路径模块流）：周 = 源周物料 × 源周良率；源周由目标周按 |周期| 往前取。
     * 模块产出：物料 = 本表「模块投入」，良率 = Module 良率，周期 = Module 周期。月 = SUM(四周)。
     */
    private static void writeModuleFlowMonthWeek(Sheet sheet, ModelProdSalesColumnMap cols, ModelProdSalesWeekAxis weekAxis, int excelRow, int blockStartRow0, int monthCol, int weekColFirst, int weekColLast, ModelProdSalesStyles styles, boolean formulaMode, boolean accent, ModelProdSalesRecord record, ModelProdSalesYieldCycleLayout yieldLayout, Sheet yieldSheet, ModelProdSalesYieldCycleIndex yieldIndex, ModelProdSalesYieldCycleProcessIndex processIndex, String processType, int srcItemIdx, boolean allowYieldItemFallback, ModelProdSalesBundleSheetIndex bundleIndex, Sheet bundleSheet, String yieldBiz, String cycleBiz) {
        int materialExcelRow = blockStartRow0 + srcItemIdx + 1;
        boolean useBundle = bundleIndex != null && !bundleIndex.isEmpty() && record != null;
        boolean linked = useBundle || yieldLayout != null && yieldSheet != null && record != null;
        // ??????????????????????????????????/4
        boolean directMaterialWeek = srcItemIdx == ModelProdSalesLayout.ITEM_MODULE_INPUT;
        for (int wc = weekColFirst; wc <= weekColLast; ++wc) {
            Cell weekCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, wc);
            weekCell.setCellStyle(styles.periodNumeric(accent));
            if (!formulaMode) {
                ModelProdSalesBlockFormulaWriter.writeDashZero(weekCell);
                continue;
            }
            if (weekAxis == null) {
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, ModelProdSalesExcelFormula.unlinkedDashFormula());
                continue;
            }
            int idx = weekAxis.indexOfCol(wc);
            String targetWeekLabel = weekAxis.weekLabelAt(idx);
            int processCycle = 0;
            if (useBundle) {
                processCycle = bundleIndex.processCycleWeeksForLabel(
                        bundleSheet, record, cycleBiz, targetWeekLabel);
            } else if (linked) {
                processCycle = ModelProdSalesYieldCycleLinker.resolveProcessCycleWeeks(
                        yieldLayout, processType, record, yieldSheet, processIndex);
            }
            int srcIdx = idx + ModelProdSalesLayout.moduleSourceWeekShift(processCycle);
            String srcWeekLabel = weekAxis.weekLabelAt(srcIdx);
            int srcCol = weekAxis.colAt(srcIdx);
            if (srcWeekLabel == null || srcCol < 0) {
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, ModelProdSalesExcelFormula.unlinkedDashFormula());
                continue;
            }
            String yieldRef = useBundle
                    ? bundleIndex.yieldWeekRefOrDefault(record, yieldBiz, srcWeekLabel)
                    : (linked
                    ? ModelProdSalesYieldCycleLinker.moduleYieldWeekRefOrDefault(
                            yieldLayout, srcWeekLabel, processType, record, yieldSheet,
                            processIndex, yieldIndex, allowYieldItemFallback)
                    : "1");
            if (directMaterialWeek) {
                String materialRef = ModelProdSalesExcelUtils.cellRef(srcCol, materialExcelRow);
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, ModelProdSalesExcelFormula.safeMultiplyByYield(materialRef, yieldRef));
            } else {
                String materialExpr = shiftedWeekMaterialExpr(cols, weekAxis, materialExcelRow, srcIdx);
                if (materialExpr == null) {
                    ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, ModelProdSalesExcelFormula.unlinkedDashFormula());
                } else {
                    ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, ModelProdSalesExcelFormula.safeMultiplyByYield(
                            "(" + materialExpr + ")", yieldRef));
                }
            }
        }
        Cell monthCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, monthCol);
        monthCell.setCellStyle(styles.periodNumeric(accent));
        if (formulaMode) {
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(monthCell, ModelProdSalesExcelFormula.sumMonthWeeks(weekColFirst, weekColLast, excelRow));
        } else {
            ModelProdSalesBlockFormulaWriter.writeDashZero(monthCell);
        }
    }

    /**
     * Module input/output source week fallback: if source week is empty, use source month / 4.
     * This keeps remote-window weekly formulas populated when bottleneck data exists only at month level.
     */
    private static String shiftedWeekMaterialExpr(ModelProdSalesColumnMap cols, ModelProdSalesWeekAxis axis, int materialExcelRow, int srcWeekIndex) {
        if (axis == null) {
            return null;
        }
        int srcWeekCol = axis.colAt(srcWeekIndex);
        if (srcWeekCol < 0) {
            return null;
        }
        return ModelProdSalesExcelFormula.ifEmptyOrZero(
                ModelProdSalesExcelUtils.cellRef(srcWeekCol, materialExcelRow));
    }

    private static int monthColByWeekLabel(ModelProdSalesColumnMap cols, String weekLabel) {
        if (cols == null || weekLabel == null || weekLabel.isEmpty()) {
            return -1;
        }
        List<Integer> years = cols.getYears();
        for (int yearIdx = 0; yearIdx < years.size(); yearIdx++) {
            int year = years.get(yearIdx);
            for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                    if (weekLabel.equals(ModelProdSalesLayout.weekHeaderText(year, month, w))) {
                        return cols.monthCol(yearIdx, month);
                    }
                }
            }
        }
        return -1;
    }

    private static void writeBottleneckMaterialFromPlant(Sheet sheet, int excelRow, int year, int month, int monthCol, int weekColFirst, int weekColLast, ModelProdSalesStyles styles, boolean formulaMode, boolean accent, ModelProdSalesRecord record, ModelProdSalesPlantMasterLayout plantLayout, Sheet plantSheet, ModelProdSalesPlantMasterIndex plantIndex) {
        String monthLabel = ModelProdSalesLayout.monthHeaderText((int)year, (int)month);
        boolean linked = plantLayout != null && plantSheet != null && record != null && record.hasPlantRatio();
        boolean weekSource = ModelProdSalesBottleneckMaterialPeriod.usesWeekSource((int)year, (int)month);
        String weekSourceCond = ModelProdSalesBottleneckMaterialPeriod.excelWeekSourceCondition((int)year, (int)month);
        String monthRef = ModelProdSalesExcelUtils.cellRef((int)monthCol, (int)excelRow);
        Cell monthCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, monthCol);
        monthCell.setCellStyle(styles.periodNumeric(accent));
        if (formulaMode && linked) {
            String sumWeeks = ModelProdSalesExcelFormula.ifSumZero((String)ModelProdSalesExcelFormula.sumMonthWeeks((int)weekColFirst, (int)weekColLast, (int)excelRow));
            String plantMonth = ModelProdSalesPlantMasterLinker.monthFormula((ModelProdSalesPlantMasterLayout)plantLayout, (String)monthLabel, (ModelProdSalesRecord)record, (Sheet)plantSheet, (ModelProdSalesPlantMasterIndex)plantIndex);
            String monthFromPlant = plantMonth != null ? plantMonth : ModelProdSalesExcelFormula.unlinkedDashFormula();
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(monthCell, ModelProdSalesBlockFormulaWriter.filterByPlantDpMatch(record, excelRow, ModelProdSalesExcelFormula.ifExpr((String)weekSourceCond, (String)sumWeeks, (String)monthFromPlant)));
        } else if (formulaMode) {
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(monthCell, ModelProdSalesBlockFormulaWriter.filterByPlantDpMatch(record, excelRow, ModelProdSalesExcelFormula.sumMonthWeeks((int)weekColFirst, (int)weekColLast, (int)excelRow)));
        } else if (linked && weekSource) {
            ModelProdSalesBlockFormulaWriter.writeNumericOrDash(monthCell, ModelProdSalesBlockFormulaWriter.sumPlantWeekValues(plantLayout, year, month, record, plantSheet, plantIndex));
        } else if (linked) {
            double v = ModelProdSalesPlantMasterLinker.monthValue((ModelProdSalesPlantMasterLayout)plantLayout, (String)monthLabel, (ModelProdSalesRecord)record, (Sheet)plantSheet, (ModelProdSalesPlantMasterIndex)plantIndex);
            ModelProdSalesBlockFormulaWriter.writeNumericOrDash(monthCell, v);
        } else if (!formulaMode) {
            ModelProdSalesBlockFormulaWriter.writeDashZero(monthCell);
        }
        for (int w = 0; w < 4; ++w) {
            int wc = weekColFirst + w;
            String weekLabel = ModelProdSalesLayout.weekHeaderText((int)year, (int)month, (int)w);
            Cell weekCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, wc);
            weekCell.setCellStyle(styles.periodNumeric(accent));
            if (linked && formulaMode) {
                String plantWeek = ModelProdSalesPlantMasterLinker.weekFormula((ModelProdSalesPlantMasterLayout)plantLayout, (String)weekLabel, (ModelProdSalesRecord)record, (Sheet)plantSheet, (ModelProdSalesPlantMasterIndex)plantIndex);
                String weekFromPlant = plantWeek != null ? plantWeek : ModelProdSalesExcelFormula.unlinkedDashFormula();
                String weekFromMonth = ModelProdSalesExcelFormula.divideMonthToWeek((String)monthRef);
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, ModelProdSalesBlockFormulaWriter.filterByPlantDpMatch(record, excelRow, ModelProdSalesExcelFormula.ifExpr((String)weekSourceCond, (String)weekFromPlant, (String)weekFromMonth)));
                continue;
            }
            if (formulaMode) {
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, ModelProdSalesBlockFormulaWriter.filterByPlantDpMatch(record, excelRow, ModelProdSalesExcelFormula.divideMonthToWeek((String)monthRef)));
                continue;
            }
            if (linked && weekSource) {
                double v = ModelProdSalesPlantMasterLinker.weekValue((ModelProdSalesPlantMasterLayout)plantLayout, (String)weekLabel, (ModelProdSalesRecord)record, (Sheet)plantSheet, (ModelProdSalesPlantMasterIndex)plantIndex);
                ModelProdSalesBlockFormulaWriter.writeNumericOrDash(weekCell, v);
                continue;
            }
            if (linked) {
                double monthVal = ModelProdSalesBlockFormulaWriter.readSameSheetNumeric(sheet, monthCol, excelRow);
                if (Double.isNaN(monthVal) || monthVal == 0.0) {
                    ModelProdSalesBlockFormulaWriter.writeDashZero(weekCell);
                    continue;
                }
                weekCell.setCellValue(monthVal / 4.0);
                continue;
            }
            if (formulaMode) continue;
            ModelProdSalesBlockFormulaWriter.writeDashZero(weekCell);
        }
    }

    private static double sumPlantWeekValues(ModelProdSalesPlantMasterLayout plantLayout, int year, int month, ModelProdSalesRecord record, Sheet plantSheet, ModelProdSalesPlantMasterIndex plantIndex) {
        double sum = 0.0;
        boolean any = false;
        for (int w = 0; w < 4; ++w) {
            String weekLabel = ModelProdSalesLayout.weekHeaderText((int)year, (int)month, (int)w);
            double v = ModelProdSalesPlantMasterLinker.weekValue((ModelProdSalesPlantMasterLayout)plantLayout, (String)weekLabel, (ModelProdSalesRecord)record, (Sheet)plantSheet, (ModelProdSalesPlantMasterIndex)plantIndex);
            if (Double.isNaN(v)) continue;
            sum += v;
            any = true;
        }
        return any ? sum : Double.NaN;
    }

    private static void writeSalesForecastMonthWeek(Sheet sheet, int excelRow, int monthCol, int weekColFirst, int weekColLast, String monthLabel, ModelProdSalesStyles styles, boolean formulaMode, boolean accent, ModelProdSalesRecord record, ModelProdSalesSheetLayout salesForecastLayout, Sheet salesForecastSheet, ModelProdSalesSalesForecastIndex salesForecastIndex, List<Integer> matchRows, String bizCategoryRequired) {
        boolean linked;
        Cell monthCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, monthCol);
        monthCell.setCellStyle(styles.periodNumeric(accent));
        boolean bl = linked = salesForecastLayout != null && record != null;
        if (formulaMode) {
            String formula = null;
            if (linked && salesForecastSheet != null) {
                formula = ModelProdSalesSalesForecastLinker.monthFormula((ModelProdSalesSheetLayout)salesForecastLayout, (String)monthLabel, (ModelProdSalesRecord)record, (Sheet)salesForecastSheet, (ModelProdSalesSalesForecastIndex)salesForecastIndex, matchRows, (String)bizCategoryRequired);
            }
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(monthCell, ModelProdSalesBlockFormulaWriter.filterByPlantDpMatch(record, excelRow, formula != null ? formula : ModelProdSalesExcelFormula.unlinkedDashFormula()));
        } else if (linked && salesForecastSheet != null) {
            double v = ModelProdSalesSalesForecastLinker.monthValue((Sheet)salesForecastSheet, (ModelProdSalesSheetLayout)salesForecastLayout, (ModelProdSalesRecord)record, (String)monthLabel, (ModelProdSalesSalesForecastIndex)salesForecastIndex, matchRows, (String)bizCategoryRequired);
            ModelProdSalesBlockFormulaWriter.writeNumericOrDash(monthCell, v);
        } else if (!formulaMode) {
            ModelProdSalesBlockFormulaWriter.writeDashZero(monthCell);
        }
        String monthRef = ModelProdSalesExcelUtils.cellRef((int)monthCol, (int)excelRow);
        for (int wc = weekColFirst; wc <= weekColLast; ++wc) {
            Cell weekCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, wc);
            weekCell.setCellStyle(styles.periodNumeric(accent));
            if (formulaMode) {
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, ModelProdSalesBlockFormulaWriter.filterByPlantDpMatch(record, excelRow, ModelProdSalesExcelFormula.divideMonthToWeek((String)monthRef)));
                continue;
            }
            if (!linked) {
                ModelProdSalesBlockFormulaWriter.writeDashZero(weekCell);
                continue;
            }
            if (monthCell.getCellType() == CellType.NUMERIC) {
                double monthVal = monthCell.getNumericCellValue();
                if (monthVal == 0.0) {
                    ModelProdSalesBlockFormulaWriter.writeDashZero(weekCell);
                    continue;
                }
                weekCell.setCellValue(monthVal / 4.0);
                continue;
            }
            ModelProdSalesBlockFormulaWriter.writeDashZero(weekCell);
        }
    }

    private static void writeItemMonthFromWeeks(Sheet sheet, int excelRow, int monthCol, int weekColFirst, int weekColLast, ModelProdSalesStyles styles, boolean formulaMode, boolean accent) {
        String monthRef = ModelProdSalesExcelUtils.cellRef((int)monthCol, (int)excelRow);
        for (int wc = weekColFirst; wc <= weekColLast; ++wc) {
            Cell weekCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, wc);
            weekCell.setCellStyle(styles.periodNumeric(accent));
            if (formulaMode) {
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, ModelProdSalesExcelFormula.divideMonthToWeek((String)monthRef));
                continue;
            }
            ModelProdSalesBlockFormulaWriter.writeDashZero(weekCell);
        }
        Cell monthCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, monthCol);
        monthCell.setCellStyle(styles.periodNumeric(accent));
        if (formulaMode) {
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(monthCell, ModelProdSalesExcelFormula.sumMonthWeeks((int)weekColFirst, (int)weekColLast, (int)excelRow));
        } else {
            ModelProdSalesBlockFormulaWriter.writeDashZero(monthCell);
        }
    }

    public static void writeBlockAligned(Sheet sheet, ModelProdSalesBundleAlignedLayout aligned, int blockStartRow0, ModelProdSalesStyles styles, boolean formulaMode, ModelProdSalesRecord record, ModelProdSalesBundleSheetIndex bundleIndex, Sheet bundleSheet) {
        if (aligned == null || aligned.isEmpty() || bundleIndex == null || bundleIndex.isEmpty()) {
            return;
        }
        int blockEndRow0 = blockStartRow0 + 8 - 1;
        ModelProdSalesWeekAxis weekAxis = aligned.weekAxis();
        for (int itemIdx = 0; itemIdx < 8; ++itemIdx) {
            Cell cell;
            boolean accent;
            int excelRow = blockStartRow0 + itemIdx + 1;
            boolean bl = accent = itemIdx >= 5;
            if (ModelProdSalesBlockFormulaWriter.isEmptyItem(itemIdx)) {
                // 光学产能 / 模块-产能：周=0，月在下方按月块写 SUM；对齐布局先落周 0
                for (ModelProdSalesBundleAlignedLayout.DynCol dc : aligned.dynCols()) {
                    cell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, dc.col0());
                    cell.setCellStyle(styles.periodNumeric(accent));
                    if (dc.isMonth()) {
                        continue;
                    }
                    ModelProdSalesBlockFormulaWriter.writeDashZero(cell);
                }
                for (ModelProdSalesBundleAlignedLayout.DynCol dc : aligned.dynCols()) {
                    if (!dc.isMonth()) {
                        continue;
                    }
                    cell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, dc.col0());
                    cell.setCellStyle(styles.periodNumeric(accent));
                    int[] weekRange = aligned.weekColsForMonth(dc);
                    if (weekRange != null && weekRange.length == 2) {
                        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                                cell,
                                ModelProdSalesExcelFormula.sumMonthWeeks(weekRange[0], weekRange[1], excelRow));
                    } else {
                        ModelProdSalesBlockFormulaWriter.writeDashZero(cell);
                    }
                }
                continue;
            }
            if (itemIdx == 1) {
                // PMC：周先 0，月 = SUM(四周)
                for (ModelProdSalesBundleAlignedLayout.DynCol dc : aligned.dynCols()) {
                    cell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, dc.col0());
                    cell.setCellStyle(styles.periodNumeric(accent));
                    if (dc.isMonth()) {
                        continue;
                    }
                    ModelProdSalesBlockFormulaWriter.writeDashZero(cell);
                }
                for (ModelProdSalesBundleAlignedLayout.DynCol dc : aligned.dynCols()) {
                    if (!dc.isMonth()) {
                        continue;
                    }
                    cell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, dc.col0());
                    cell.setCellStyle(styles.periodNumeric(accent));
                    int[] weekRange = aligned.weekColsForMonth(dc);
                    if (weekRange != null && weekRange.length == 2) {
                        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                                cell,
                                ModelProdSalesExcelFormula.sumMonthWeeks(weekRange[0], weekRange[1], excelRow));
                    } else {
                        ModelProdSalesBlockFormulaWriter.writeDashZero(cell);
                    }
                }
                continue;
            }
            for (ModelProdSalesBundleAlignedLayout.DynCol dc : aligned.dynCols()) {
                cell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, dc.col0());
                cell.setCellStyle(styles.periodNumeric(accent));
                if (!formulaMode) {
                    ModelProdSalesBlockFormulaWriter.writeDashZero(cell);
                    continue;
                }
                String formula = ModelProdSalesBlockFormulaWriter.alignedFormulaForItem(sheet, weekAxis, excelRow, blockStartRow0, itemIdx, dc, record, bundleIndex, bundleSheet);
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, formula != null ? formula : ModelProdSalesExcelFormula.unlinkedDashFormula());
            }
        }
        for (int r = blockStartRow0; r <= blockEndRow0; ++r) {
            Row row = sheet.getRow(r);
            if (row == null) continue;
            row.setHeightInPoints(18.0f);
        }
    }

    private static String alignedFormulaForItem(Sheet sheet, ModelProdSalesWeekAxis weekAxis, int excelRow, int blockStartRow0, int itemIdx, ModelProdSalesBundleAlignedLayout.DynCol dc, ModelProdSalesRecord record, ModelProdSalesBundleSheetIndex bundle, Sheet bundleSheet) {
        if (record == null) {
            return null;
        }
        String label = dc.label();
        if (itemIdx == 0) {
            String formula = dc.isWeek() ? bundle.weekFormula(record, "\u9500\u552e\u9884\u6d4b", label) : bundle.monthFormula(record, "\u9500\u552e\u9884\u6d4b", label);
            return ModelProdSalesBlockFormulaWriter.filterByPlantDpMatch(record, excelRow, formula != null ? formula : ModelProdSalesExcelFormula.unlinkedDashFormula());
        }
        if (itemIdx == 3) {
            String formula = dc.isWeek() ? bundle.weekFormula(record, "\u74f6\u9888\u7269\u6599", label) : bundle.monthFormula(record, "\u74f6\u9888\u7269\u6599", label);
            String base = formula != null ? formula : ModelProdSalesExcelFormula.unlinkedDashFormula();
            return ModelProdSalesBlockFormulaWriter.applyOpticsPlantRatio(record, bundle, label, base);
        }
        if (itemIdx == 2) {
            String formula = ModelProdSalesBlockFormulaWriter.alignedDpPlanFormula(weekAxis, blockStartRow0, dc, record, bundle, bundleSheet);
            return formula != null ? formula : ModelProdSalesExcelFormula.unlinkedDashFormula();
        }
        if (itemIdx == 5) {
            return alignedModuleInputFromBundle(weekAxis, dc, record, bundle, bundleSheet);
        }
        if (itemIdx == 7) {
            // 模块产出 = 源周模块投入 × 源周 Module 良率（源周按 |Module 周期| 往前）
            String formula = ModelProdSalesBlockFormulaWriter.alignedModuleFormula(weekAxis, excelRow, blockStartRow0, dc, record, bundle, bundleSheet, 5, "Module \u826f\u7387", "Module \u5468\u671f");
            return formula != null ? formula : ModelProdSalesExcelFormula.unlinkedDashFormula();
        }
        return null;
    }

    /** 源周瓶颈 × 源周光良率 × 源周模块厂别比例（|Optics 周期| 定源周）。 */
    private static String alignedModuleInputFromBundle(
            ModelProdSalesWeekAxis weekAxis,
            ModelProdSalesBundleAlignedLayout.DynCol dc,
            ModelProdSalesRecord record,
            ModelProdSalesBundleSheetIndex bundle,
            Sheet bundleSheet) {
        if (record == null || bundle == null) {
            return null;
        }
        String moduleRatioBiz = null;
        if (record.hasPlantRatio()) {
            String ratio = record.getRatio();
            if (ratio != null && !ratio.trim().isEmpty()) {
                moduleRatioBiz = "Module \u6295\u4ea7\u5382\u522b (" + ratio.trim() + ")";
            }
        }
        String label = dc.label();
        int processCycle = bundle.processCycleWeeks(bundleSheet, record, "Optics \u5468\u671f");
        if (dc.isWeek()) {
            return alignedModuleInputWeekExpr(label, processCycle, record, bundle, moduleRatioBiz);
        }
        List<String> weekExprs = new ArrayList<String>();
        for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
            String weekLabel = ModelProdSalesLayout.weekHeaderText(dc.year(), dc.month(), w);
            String expr = alignedModuleInputWeekExpr(weekLabel, processCycle, record, bundle, moduleRatioBiz);
            if (expr != null) {
                weekExprs.add(expr);
            }
        }
        if (weekExprs.isEmpty()) {
            return ModelProdSalesExcelFormula.unlinkedDashFormula();
        }
        return ModelProdSalesExcelFormula.ifSumZero(
                ModelProdSalesExcelFormula.sumRefs(weekExprs.toArray(new String[0])));
    }

    private static String alignedModuleInputWeekExpr(String targetWeekLabel,
                                                     int processCycle,
                                                     ModelProdSalesRecord record,
                                                     ModelProdSalesBundleSheetIndex bundle,
                                                     String moduleRatioBiz) {
        String srcLabel = shiftWeekLabel(targetWeekLabel,
                ModelProdSalesLayout.moduleSourceWeekShift(processCycle));
        if (srcLabel == null) {
            return null;
        }
        String bottleneckExpr = bundle.weekFormula(record, "\u74f6\u9888\u7269\u6599", srcLabel);
        if (bottleneckExpr == null) {
            return null;
        }
        String yieldRef = bundle.yieldLabelRefOrDefault(record, "Optics\u826f\u7387", srcLabel);
        String mid = ModelProdSalesExcelFormula.safeMultiplyByYield("(" + bottleneckExpr + ")", yieldRef);
        if (moduleRatioBiz == null || moduleRatioBiz.isEmpty()) {
            // 项目级汇总：无厂别比例行，不乘
            return mid;
        }
        String ratioRef = bundle.valueExprOrMonthFallback(record, moduleRatioBiz, srcLabel);
        // 缺行或空格：按 0（空 ≡ 0%）
        if (ratioRef == null) {
            return "0";
        }
        return ModelProdSalesExcelFormula.safeMultiplyCoercingDash(mid, ratioRef, false);
    }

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

    /**
     * DP：销售按 lead 取源周；光良率取 DP 结果周；模良率取销售周往前 |模周期|；
     * 光学厂别比例取销售源周。
     */
    private static String alignedDpPlanFormula(ModelProdSalesWeekAxis weekAxis, int blockStartRow0,
                                               ModelProdSalesBundleAlignedLayout.DynCol dc,
                                               ModelProdSalesRecord record,
                                               ModelProdSalesBundleSheetIndex bundle,
                                               Sheet bundleSheet) {
        int sfExcelRow = blockStartRow0 + ModelProdSalesLayout.ITEM_SALES_FORECAST + 1;
        String label = dc.label();
        int salesCol = dc.col0();
        ModelProdSalesBundleWeekFactIndex facts = ModelProdSalesBundleWeekFactIndex.of(bundle);
        if (dc.isWeek() && weekAxis != null) {
            int wIdx = weekAxis.indexOfCol(dc.col0());
            String dpResultWeekLabel = weekAxis.weekLabelAt(wIdx);
            int[] srcIndices = bundle.resolveAllDpPlanSourceWeekIndices(
                    bundleSheet, record, weekAxis, wIdx);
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
                if (record != null && record.hasPlantRatio()
                        && nums.quantity(record, "\u9500\u552e\u9884\u6d4b", srcLabel) == 0.0) {
                    continue;
                }
                String one = buildDpPlanWeekContribution(
                        record, facts, null, false,
                        sfExcelRow, dpResultWeekLabel, srcLabel, srcCol,
                        bundle, bundleSheet);
                if (one == null) {
                    continue;
                }
                combined = combined == null ? one : ModelProdSalesExcelFormula.sumTwoExprs(combined, one);
            }
            return combined != null ? combined : ModelProdSalesExcelFormula.unlinkedDashFormula();
        }
        // 月列：光良率用本月标签；模良率用本月往前 |模周期|；销售/比例用本月标签
        String salesRef;
        if (record != null && record.hasPlantRatio()) {
            salesRef = facts.weekFact(record, "\u9500\u552e\u9884\u6d4b", label,
                    ModelProdSalesBundleWeekFactIndex.Kind.QUANTITY);
            if (salesRef == null) {
                return ModelProdSalesExcelFormula.unlinkedDashFormula();
            }
        } else {
            salesRef = ModelProdSalesExcelUtils.cellRef(salesCol, sfExcelRow);
        }
        String opticsYield = facts.weekFactOr(record, "Optics\u826f\u7387", label,
                ModelProdSalesBundleWeekFactIndex.Kind.RATIO, "1");
        String moduleYieldWeek = label;
        if (bundle != null && label != null) {
            int moduleCycle = bundle.processCycleWeeksForLabel(
                    bundleSheet, record, "Module \u5468\u671f", label);
            String shifted = shiftWeekLabel(
                    label, ModelProdSalesLayout.moduleSourceWeekShift(moduleCycle));
            if (shifted != null) {
                moduleYieldWeek = shifted;
            }
        }
        String moduleYield = facts.weekFactOr(record, "Module \u826f\u7387", moduleYieldWeek,
                ModelProdSalesBundleWeekFactIndex.Kind.RATIO, "1");
        String plantRatioRef = null;
        if (record != null && record.hasPlantRatio()) {
            String ratio = record.getRatio();
            if (ratio != null && !ratio.trim().isEmpty()) {
                String opticsPlantBiz = "Optics \u6295\u4ea7\u5382\u522b (" + ratio.trim() + ")";
                plantRatioRef = facts.weekFact(record, opticsPlantBiz, label,
                        ModelProdSalesBundleWeekFactIndex.Kind.RATIO);
            }
        }
        return ModelProdSalesExcelFormula.safeDpPlanWeek(
                salesRef, opticsYield, moduleYield, plantRatioRef);
    }

    /** 模块产出等：源周物料 × 源周良率。 */
    private static String alignedModuleFormula(ModelProdSalesWeekAxis weekAxis, int excelRow, int blockStartRow0, ModelProdSalesBundleAlignedLayout.DynCol dc, ModelProdSalesRecord record, ModelProdSalesBundleSheetIndex bundle, Sheet bundleSheet, int srcItemIdx, String yieldBiz, String cycleBiz) {
        int materialExcelRow = blockStartRow0 + srcItemIdx + 1;
        if (dc.isWeek()) {
            int idx = weekAxis.indexOfCol(dc.col0());
            String targetWeekLabel = weekAxis.weekLabelAt(idx);
            int processCycle = bundle.processCycleWeeksForLabel(
                    bundleSheet, record, cycleBiz, targetWeekLabel);
            int shift = ModelProdSalesLayout.moduleSourceWeekShift(processCycle);
            int srcIdx = idx + shift;
            String srcWeekLabel = weekAxis.weekLabelAt(srcIdx);
            if (srcWeekLabel == null) {
                return ModelProdSalesExcelFormula.unlinkedDashFormula();
            }
            // 良率必须与物料同一源周
            String yieldRef = bundle.yieldWeekRefOrDefault(record, yieldBiz, srcWeekLabel);
            return ModelProdSalesExcelFormula.shiftedWeekMultiply(
                    weekAxis, dc.col0(), materialExcelRow, shift, yieldRef);
        }
        String srcRef = ModelProdSalesExcelUtils.cellRef(dc.col0(), materialExcelRow);
        String yieldRef = bundle.yieldLabelRefOrDefault(record, yieldBiz, dc.label());
        return ModelProdSalesExcelFormula.safeMultiplyByYield(srcRef, yieldRef);
    }

    private static void writeNumericOrDash(Cell cell, double v) {
        if (Double.isNaN(v) || v == 0.0) {
            ModelProdSalesBlockFormulaWriter.writeDashZero(cell);
        } else {
            cell.setCellValue(v);
        }
    }

    private static void writeDashZero(Cell cell) {
        // 数值 0 + 千分格式 #,##0;-#,##0;"-" → 显示「-」；避免文本「-」被汇总公式相加成 #VALUE!
        cell.setCellValue(0);
    }

    private static Cell getOrCreateCell(Sheet sheet, int rowIdx, int col) {
        Cell cell;
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            row = sheet.createRow(rowIdx);
        }
        if ((cell = row.getCell(col)) == null) {
            cell = row.createCell(col);
        }
        return cell;
    }
}
