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

import com.poi.modelprodsales.ModelProdSalesConstants;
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
    /** 投产-DP 写入：W 为公式版/数据版；A/B/C 为旧测试入口。 */
    public enum DpTestVariant {
        OFF, A, B, C, W
    }

    private static final ThreadLocal<DpTestVariant> DP_TEST_VARIANT = new ThreadLocal<DpTestVariant>();

    private ModelProdSalesBlockFormulaWriter() {
    }

    public static void setDpTestVariant(DpTestVariant variant) {
        if (variant == null || variant == DpTestVariant.OFF) {
            DP_TEST_VARIANT.remove();
        } else {
            DP_TEST_VARIANT.set(variant);
        }
    }

    /** @deprecated 请用 {@link #setDpTestVariant(DpTestVariant)}；true=A */
    @Deprecated
    public static void setDpTestVariant(boolean on) {
        setDpTestVariant(on ? DpTestVariant.A : DpTestVariant.OFF);
    }

    public static void clearDpTestVariant() {
        DP_TEST_VARIANT.remove();
    }

    public static DpTestVariant getDpTestVariant() {
        DpTestVariant v = DP_TEST_VARIANT.get();
        return v == null ? DpTestVariant.OFF : v;
    }

    public static boolean isDpTestVariant() {
        return getDpTestVariant() != DpTestVariant.OFF;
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
        PEN_RECORD.set(null);
        PEN_CACHE.set(null);
        int blockEndRow0 = blockStartRow0 + ModelProdSalesLayout.ROWS_PER_BLOCK - 1;
        ModelProdSalesWeekAxis weekAxis = ModelProdSalesWeekAxis.of((ModelProdSalesColumnMap)cols);
        boolean useBundle = bundleIndex != null && !bundleIndex.isEmpty();
        List sfMatchRows = null;
        List pmcMatchRows = null;
        if (!useBundle && record != null && salesForecastLayout != null && salesForecastSheet != null) {
            sfMatchRows = ModelProdSalesSalesForecastLinker.resolveSalesForecastMatchRows((Sheet)salesForecastSheet, (ModelProdSalesSheetLayout)salesForecastLayout, (ModelProdSalesRecord)record, (ModelProdSalesSalesForecastIndex)salesForecastIndex);
            pmcMatchRows = ModelProdSalesSalesForecastLinker.resolvePmcMatchRows((Sheet)salesForecastSheet, (ModelProdSalesSheetLayout)salesForecastLayout, (ModelProdSalesRecord)record, (ModelProdSalesSalesForecastIndex)salesForecastIndex);
        }
        for (int itemIdx = 0; itemIdx < ModelProdSalesLayout.ROWS_PER_BLOCK; ++itemIdx) {
            int excelRow = blockStartRow0 + itemIdx + 1;
            boolean accent = ModelProdSalesLayout.suiteRowAccent(itemIdx);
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
        // 各项一律 SUM(月列)；公式版/数据版都不得写成常数
        String first = ModelProdSalesExcelUtils.colLetterFromIndex((int) cols.monthStart());
        String last = ModelProdSalesExcelUtils.colLetterFromIndex((int) cols.monthEnd());
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                cell, ModelProdSalesExcelFormula.sumMonthRangeCoerced(first, last, excelRow));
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
        if (ModelProdSalesLayout.isSuiteDiffItem(itemIdx)) {
            writeSuiteDiffMonthWeeks(sheet, cols, blockStartRow0, itemIdx, styles, accent);
            return;
        }
        if (ModelProdSalesBlockFormulaWriter.isEmptyItem(itemIdx)) {
            ModelProdSalesBlockFormulaWriter.writeEmptyMonthWeeks(sheet, cols, excelRow, styles, accent, formulaMode);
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
                    java.time.YearMonth anchor = ModelProdSalesLayout.periodAnchor();
                    boolean beforeAnchor = anchor != null
                            && java.time.YearMonth.of(year, month).isBefore(anchor);
                    if (beforeAnchor) {
                        ModelProdSalesBlockFormulaWriter.writeItemMonthFromWeeks(
                                sheet, excelRow, monthCol, weekColFirst, weekColLast,
                                styles, formulaMode, accent);
                    } else {
                        ModelProdSalesPmcPlantCells.writeSpan(
                                sheet, excelRow - 1, weekColFirst, weekColLast, monthCol,
                                styles.periodNumeric(accent));
                    }
                    continue;
                }
                if (itemIdx == 2) {
                    DpTestVariant dpVar = getDpTestVariant();
                    if (dpVar == DpTestVariant.W) {
                        ModelProdSalesDpWeekLandingWriter.writeMonthWeek(sheet, weekAxis, excelRow, blockStartRow0, year, month, monthCol, weekColFirst, weekColLast, styles, formulaMode, accent, record, yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, (ModelProdSalesBundleSheetIndex)(useBundle ? bundleIndex : null), bundleSheet, summarySalesIndex);
                    } else if (dpVar == DpTestVariant.B || dpVar == DpTestVariant.C) {
                        ModelProdSalesBlockFormulaWriter.writeDpPlanMonthWeekTestBC(sheet, weekAxis, excelRow, blockStartRow0, year, month, monthCol, weekColFirst, weekColLast, styles, formulaMode, accent, record, yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, (ModelProdSalesBundleSheetIndex)(useBundle ? bundleIndex : null), bundleSheet, summarySalesIndex, dpVar == DpTestVariant.C);
                    } else if (dpVar == DpTestVariant.A) {
                        ModelProdSalesBlockFormulaWriter.writeDpPlanMonthWeekTest(sheet, weekAxis, excelRow, blockStartRow0, year, month, monthCol, weekColFirst, weekColLast, styles, formulaMode, accent, record, yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, (ModelProdSalesBundleSheetIndex)(useBundle ? bundleIndex : null), bundleSheet, summarySalesIndex);
                    } else {
                        ModelProdSalesBlockFormulaWriter.writeDpPlanMonthWeek(sheet, weekAxis, excelRow, blockStartRow0, year, month, monthCol, weekColFirst, weekColLast, styles, formulaMode, accent, record, yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, (ModelProdSalesBundleSheetIndex)(useBundle ? bundleIndex : null), bundleSheet, summarySalesIndex);
                    }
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
                if (itemIdx == ModelProdSalesLayout.ITEM_MODULE_INPUT) {
                    if (useBundle) {
                        // ROUND(源周瓶颈 × 源周光良率, 0) × 落点周 min/max 拆分比例
                        ModelProdSalesBlockFormulaWriter.writeModuleInputFromBundle(
                                sheet, weekAxis, excelRow, monthCol, weekColFirst, weekColLast,
                                styles, formulaMode, accent, record, bundleIndex, bundleSheet);
                        continue;
                    }
                    ModelProdSalesBlockFormulaWriter.writeModuleFlowMonthWeek(sheet, cols, weekAxis, excelRow, blockStartRow0, monthCol, weekColFirst, weekColLast, styles, formulaMode, accent, record, yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex, "\u5149\u5b66", ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL, true, null, null, "Optics\u826f\u7387", "Optics \u5468\u671f");
                    continue;
                }
                if (itemIdx == ModelProdSalesLayout.ITEM_MODULE_OUTPUT) {
                    // this-sheet module input * Module yield + Module cycle
                    ModelProdSalesBlockFormulaWriter.writeModuleFlowMonthWeek(sheet, cols, weekAxis, excelRow, blockStartRow0, monthCol, weekColFirst, weekColLast, styles, formulaMode, accent, record, yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, yieldProcessIndex, "Module", ModelProdSalesLayout.ITEM_MODULE_INPUT, false, (ModelProdSalesBundleSheetIndex)(useBundle ? bundleIndex : null), bundleSheet, "Module \u826f\u7387", "Module \u5468\u671f");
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
        }
        // 月合计是本行四周之和，含锚点之前的月。周格是数，月格用 SUM，避免和周互相引用。
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                monthCell, ModelProdSalesExcelFormula.sumMonthWeeks(weekColFirst, weekColLast, excelRow));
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
            for (int w = 0; w < 4; w++) {
                Cell weekCell = getOrCreateCell(sheet, excelRow - 1, weekColFirst + w);
                weekCell.setCellStyle(styles.periodNumeric(accent));
                writeDashZero(weekCell);
            }
            // 数据版周可落 0，月格仍必须 SUM(四周)，禁止常数
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                    monthCell, ModelProdSalesExcelFormula.sumMonthWeeks(weekColFirst, weekColLast, excelRow));
            return;
        }

        for (int w = 0; w < 4; w++) {
            Cell weekCell = getOrCreateCell(sheet, excelRow - 1, weekColFirst + w);
            weekCell.setCellStyle(styles.periodNumeric(accent));
            String weekLabel = ModelProdSalesLayout.weekHeaderText(year, month, w);
            String weekCore = facts.weekFact(record, biz, weekLabel,
                    ModelProdSalesBundleWeekFactIndex.Kind.QUANTITY);
            if (weekCore == null) {
                // 无源周：数值 0，格式显示「-」
                weekCore = "0";
            } else if (applyOpticsRatio) {
                weekCore = applyOpticsPlantRatioFromWeekFact(record, facts, weekLabel, weekCore);
            }
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, resolvePlantSalesOrDpFilter(
                    record, excelRow, weekCore, applyOpticsRatio, filterBySalesPlant));
        }

        // 月格始终 SUM(本行四周)，不因厂别不匹配写成常数 0。周格为 0 时合计自然是 0。
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                monthCell, ModelProdSalesExcelFormula.sumMonthWeeks(weekColFirst, weekColLast, excelRow));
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

    /** 套内差异行：同一列上，产能格减投入格。相对引用，不写 $。 */
    private static void writeSuiteDiffMonthWeeks(Sheet sheet, ModelProdSalesColumnMap cols,
                                                 int blockStartRow0, int itemIdx,
                                                 ModelProdSalesStyles styles, boolean accent) {
        int minuend = ModelProdSalesLayout.suiteDiffMinuend(itemIdx);
        int sub = ModelProdSalesLayout.suiteDiffSubtrahend(itemIdx);
        if (minuend < 0 || sub < 0) {
            return;
        }
        int diffRow0 = blockStartRow0 + itemIdx;
        int minuendRow0 = blockStartRow0 + minuend;
        int subRow0 = blockStartRow0 + sub;
        List years = cols.getYears();
        for (int yearIdx = 0; yearIdx < years.size(); yearIdx++) {
            for (int month = 1; month <= 12; month++) {
                int monthCol = cols.monthCol(yearIdx, month);
                writeSuiteDiffCell(sheet, diffRow0, minuendRow0, subRow0, monthCol, styles, accent);
                int weekFirst = cols.weekCol(yearIdx, month, 0);
                int weekLast = cols.weekColEnd(yearIdx, month);
                for (int wc = weekFirst; wc <= weekLast; wc++) {
                    writeSuiteDiffCell(sheet, diffRow0, minuendRow0, subRow0, wc, styles, accent);
                }
            }
        }
    }

    private static void writeSuiteDiffCell(Sheet sheet, int diffRow0, int minuendRow0, int subRow0,
                                          int col, ModelProdSalesStyles styles, boolean accent) {
        Cell cell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, diffRow0, col);
        cell.setCellStyle(styles.periodNumeric(accent));
        String formula = ModelProdSalesExcelFormula.subtractRefsCoerced(
                ModelProdSalesExcelUtils.cellRef(col, minuendRow0 + 1),
                ModelProdSalesExcelUtils.cellRef(col, subRow0 + 1));
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, formula);
    }

    private static boolean isEmptyItem(int itemIdx) {
        return itemIdx == ModelProdSalesLayout.ITEM_MODULE_CAPACITY
                || itemIdx == ModelProdSalesLayout.ITEM_BOTTLENECK_OPTICAL_CAPACITY;
    }

    /**
     * 模块-产能等手填项：周格先落 0（显示「-」），月列 = SUM(四周)。
     */
    private static void writeEmptyMonthWeeks(Sheet sheet, ModelProdSalesColumnMap cols, int excelRow, ModelProdSalesStyles styles, boolean accent, boolean formulaMode) {
        List years = cols.getYears();
        for (int yearIdx = 0; yearIdx < years.size(); ++yearIdx) {
            for (int month = 1; month <= 12; ++month) {
                int monthCol = cols.monthCol(yearIdx, month);
                int weekColFirst = cols.weekCol(yearIdx, month, 0);
                int weekColLast = cols.weekColEnd(yearIdx, month);
                for (int wc = weekColFirst; wc <= weekColLast; ++wc) {
                    Cell weekCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, wc);
                    weekCell.setCellStyle(styles.periodNumeric(accent));
                    ModelProdSalesBlockFormulaWriter.writePlaceholderWeek(weekCell, formulaMode);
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
     * 模块投入。瓶颈与 Optics 良率取源周。
     * 不跨周 = 源周 + |Optics 周期|，比例 = min(该周光%, 该周模%)。
     * 跨厂周 = 不跨周的下一格，比例 = max(0, 该周模% − 该周光%)。
     * 两笔都写在本厂。比例为 0 不写。模投产厂别整行没有时，不跨厂，按 0% 写在光制程周期。
     * 月 = SUM(四周)。不读本表「瓶颈投产-物料」行。
     */
    private static void writeModuleInputFromBundle(
            Sheet sheet, ModelProdSalesWeekAxis weekAxis, int excelRow,
            int monthCol, int weekColFirst, int weekColLast,
            ModelProdSalesStyles styles, boolean formulaMode, boolean accent,
            ModelProdSalesRecord record, ModelProdSalesBundleSheetIndex bundle, Sheet bundleSheet) {
        List<ModuleInputPen> pens = moduleInputPens(weekAxis, record, bundle, bundleSheet);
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
            String formula = moduleInputFormulaAt(weekAxis, idx, pens, record, bundle);
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, formula);
            Double cached = moduleInputCachedValue(idx, pens, weekAxis, record, bundle);
            if (cached != null) {
                ModelProdSalesExcelFormula.rememberNumeric(weekCell, cached.doubleValue());
            }
        }
        Cell monthCell = getOrCreateCell(sheet, excelRow - 1, monthCol);
        monthCell.setCellStyle(styles.periodNumeric(accent));
        // 月格始终 SUM(四周)；数据版也不许写常数
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                monthCell, ModelProdSalesExcelFormula.sumMonthWeeks(weekColFirst, weekColLast, excelRow));
    }

    /** 一笔模块投入：源周数量落到某一周，乘不跨或跨出的那一截。 */
    private static final class ModuleInputPen {
        final int srcIdx;
        final int targetIdx;
        /** true = max(0, 模%−光%)；false = min(光%, 模%)。forceZero 时忽略。 */
        final boolean excess;
        /** 模投产厂别整行没有：公式按 0%，只落光制程周期。 */
        final boolean forceZero;
        /** ROUND(瓶颈 × 光良率, 0) × 这一截。forceZero 为 0。 */
        final double value;

        ModuleInputPen(int srcIdx, int targetIdx, boolean excess, boolean forceZero, double value) {
            this.srcIdx = srcIdx;
            this.targetIdx = targetIdx;
            this.excess = excess;
            this.forceZero = forceZero;
            this.value = value;
        }
    }

    /**
     * 每个源周最多两笔。比例读落点周自己的光%和模%。
     * 模整行没有时不按销售预测厂补 100%。
     */
    private static final ThreadLocal<ModelProdSalesRecord> PEN_RECORD =
            new ThreadLocal<ModelProdSalesRecord>();
    private static final ThreadLocal<List<ModuleInputPen>> PEN_CACHE =
            new ThreadLocal<List<ModuleInputPen>>();

    private static List<ModuleInputPen> moduleInputPens(
            ModelProdSalesWeekAxis weekAxis, ModelProdSalesRecord record,
            ModelProdSalesBundleSheetIndex bundle, Sheet bundleSheet) {
        if (PEN_RECORD.get() == record && PEN_CACHE.get() != null) {
            return PEN_CACHE.get();
        }
        List<ModuleInputPen> pens = new ArrayList<ModuleInputPen>();
        int n = weekAxis == null ? 0 : weekAxis.size();
        if (n == 0 || record == null || bundle == null || record.getRatio() == null
                || record.getRatio().trim().isEmpty()) {
            PEN_RECORD.set(record);
            PEN_CACHE.set(pens);
            return pens;
        }
        String plant = record.getRatio().trim();
        ModelProdSalesBundleWeekNumericFacts nums =
                ModelProdSalesBundleWeekNumericFacts.of(bundle, bundleSheet);
        boolean moduleAbsent = moduleInputRatiosAbsent(nums, record, weekAxis);
        String opticsBiz = ModelProdSalesConstants.opticsPlantRatioBiz(plant);
        String moduleBiz = ModelProdSalesConstants.modulePlantRatioBiz(plant);
        for (int src = 0; src < n; src++) {
            String srcLabel = weekAxis.weekLabelAt(src);
            if (srcLabel == null) {
                continue;
            }
            int cycle = Math.abs(bundle.processCycleWeeksForLabel(
                    bundleSheet, record, ModelProdSalesBundleSheetIndex.BIZ_OPTICS_CYCLE, srcLabel));
            int nonCross = src + cycle;
            if (nonCross < 0 || nonCross >= n) {
                continue;
            }
            int cross = nonCross + 1;
            double base = moduleInputBase(nums, record, srcLabel);
            if (moduleAbsent) {
                double optics = moduleInputFraction(nums, record, opticsBiz, weekAxis.weekLabelAt(nonCross));
                if (optics > 1e-9) {
                    pens.add(new ModuleInputPen(src, nonCross, false, true, 0.0));
                }
                continue;
            }
            double covered = Math.min(
                    moduleInputFraction(nums, record, opticsBiz, weekAxis.weekLabelAt(nonCross)),
                    moduleInputFraction(nums, record, moduleBiz, weekAxis.weekLabelAt(nonCross)));
            if (covered > 1e-9) {
                pens.add(new ModuleInputPen(src, nonCross, false, false, base * covered));
            }
            if (cross >= 0 && cross < n) {
                double excess = Math.max(0.0,
                        moduleInputFraction(nums, record, moduleBiz, weekAxis.weekLabelAt(cross))
                                - moduleInputFraction(nums, record, opticsBiz, weekAxis.weekLabelAt(cross)));
                if (excess > 1e-9) {
                    pens.add(new ModuleInputPen(src, cross, true, false, base * excess));
                }
            }
        }
        PEN_RECORD.set(record);
        PEN_CACHE.set(pens);
        return pens;
    }

    /** 配置厂的模投产厂别在周轴上全无有效值时，视为整行没有。 */
    private static boolean moduleInputRatiosAbsent(ModelProdSalesBundleWeekNumericFacts nums,
                                                   ModelProdSalesRecord record,
                                                   ModelProdSalesWeekAxis weekAxis) {
        if (nums == null || record == null || weekAxis == null) {
            return true;
        }
        for (String plant : ModelProdSalesConstants.activeSalesForecastPlantIds()) {
            if (plant == null || plant.isEmpty()) {
                continue;
            }
            String modBiz = ModelProdSalesConstants.modulePlantRatioBiz(plant);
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

    private static double moduleInputFraction(ModelProdSalesBundleWeekNumericFacts nums,
                                              ModelProdSalesRecord record, String biz, String week) {
        if (nums == null || week == null || week.isEmpty()) {
            return 0.0;
        }
        Double v = nums.ratioIfPresent(record, biz, week);
        return v == null ? 0.0 : v.doubleValue();
    }

    /** ROUND(瓶颈(S) × 光良率(S), 0)。良率空按 1，显式 0 仍是 0。 */
    private static double moduleInputBase(ModelProdSalesBundleWeekNumericFacts nums,
                                          ModelProdSalesRecord record, String srcLabel) {
        double bottleneck = nums.quantity(record, "\u74f6\u9888\u7269\u6599", srcLabel);
        double yield = nums.ratio(record, "Optics\u826f\u7387", srcLabel, 1.0);
        double snapped = Math.round(bottleneck * yield * 100000000d) / 100000000d;
        return Math.round(snapped);
    }

    private static String moduleInputFormulaAt(
            ModelProdSalesWeekAxis weekAxis, int idx, List<ModuleInputPen> pens,
            ModelProdSalesRecord record, ModelProdSalesBundleSheetIndex bundle) {
        if (weekAxis == null || idx < 0 || pens == null) {
            return ModelProdSalesExcelFormula.unlinkedDashFormula();
        }
        String combined = null;
        for (int i = 0; i < pens.size(); i++) {
            ModuleInputPen pen = pens.get(i);
            if (pen.targetIdx != idx) {
                continue;
            }
            String part = moduleInputPenFormula(weekAxis, pen, record, bundle);
            if (part == null) {
                continue;
            }
            combined = combined == null ? part : ModelProdSalesExcelFormula.sumTwoExprs(combined, part);
        }
        return combined == null ? ModelProdSalesExcelFormula.unlinkedDashFormula() : combined;
    }

    /** 与公式同一批笔的数量，供数据版固化。没有可写的笔则返回 null。 */
    private static Double moduleInputCachedValue(
            int idx, List<ModuleInputPen> pens, ModelProdSalesWeekAxis weekAxis,
            ModelProdSalesRecord record, ModelProdSalesBundleSheetIndex bundle) {
        if (idx < 0 || pens == null || weekAxis == null) {
            return null;
        }
        double total = 0.0;
        boolean any = false;
        for (int i = 0; i < pens.size(); i++) {
            ModuleInputPen pen = pens.get(i);
            if (pen.targetIdx != idx) {
                continue;
            }
            if (moduleInputPenFormula(weekAxis, pen, record, bundle) == null) {
                continue;
            }
            total += pen.value;
            any = true;
        }
        return any ? Double.valueOf(total) : null;
    }

    /**
     * ROUND(源周瓶颈 × 源周光良率, 0) × 落点周那一截。
     * 模整行没有时乘字面 0，不读模%格。
     */
    private static String moduleInputPenFormula(
            ModelProdSalesWeekAxis weekAxis, ModuleInputPen pen,
            ModelProdSalesRecord record, ModelProdSalesBundleSheetIndex bundle) {
        if (weekAxis == null || pen == null || record == null || bundle == null
                || record.getRatio() == null || record.getRatio().trim().isEmpty()) {
            return null;
        }
        String srcWeekLabel = weekAxis.weekLabelAt(pen.srcIdx);
        String ratioWeekLabel = weekAxis.weekLabelAt(pen.targetIdx);
        if (srcWeekLabel == null) {
            return null;
        }
        ModelProdSalesBundleWeekFactIndex facts = ModelProdSalesBundleWeekFactIndex.of(bundle);
        String bottleneckExpr = facts.weekFact(
                record, "\u74f6\u9888\u7269\u6599", srcWeekLabel,
                ModelProdSalesBundleWeekFactIndex.Kind.QUANTITY);
        if (bottleneckExpr == null) {
            return null;
        }
        String yieldRef = facts.weekFactOr(
                record, "Optics\u826f\u7387", srcWeekLabel,
                ModelProdSalesBundleWeekFactIndex.Kind.RATIO, "1");
        String mid = ModelProdSalesExcelFormula.safeMultiplyByYield(
                "(" + bottleneckExpr + ")", yieldRef);
        if (pen.forceZero) {
            return ModelProdSalesExcelFormula.multiplyByFactorExpr(mid, "0");
        }
        if (ratioWeekLabel == null) {
            return null;
        }
        String plant = record.getRatio().trim();
        String opticsRef = facts.weekFact(
                record, ModelProdSalesConstants.opticsPlantRatioBiz(plant), ratioWeekLabel,
                ModelProdSalesBundleWeekFactIndex.Kind.RATIO);
        String moduleRef = facts.weekFact(
                record, ModelProdSalesConstants.modulePlantRatioBiz(plant), ratioWeekLabel,
                ModelProdSalesBundleWeekFactIndex.Kind.RATIO);
        String optics = opticsRef == null ? "0" : opticsRef;
        String module = moduleRef == null ? "0" : moduleRef;
        String factor = pen.excess
                ? ModelProdSalesExcelFormula.moduleExcessExpr(module, optics)
                : ModelProdSalesExcelFormula.coveredShareExpr(optics, module);
        return ModelProdSalesExcelFormula.multiplyByFactorExpr(mid, factor);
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
            double combinedValue = 0.0;
            boolean valueKnown = true;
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
                Double part = dpContributionValue(
                        record, nums, bundleIndex, bundleSheet,
                        dpResultWeekLabel, srcWeekLabel, useSummarySales);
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

        Cell monthCell = getOrCreateCell(sheet, excelRow - 1, monthCol);
        monthCell.setCellStyle(styles.periodNumeric(accent));
        // 月格始终 SUM(四周)；数据版也不许写常数
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                monthCell, ModelProdSalesExcelFormula.sumMonthWeeks(weekColFirst, weekColLast, excelRow));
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

    /**
     * 与 {@link #buildDpPlanWeekContribution} 同一套周：各源先 ROUND 再相加。
     * 销量为项目表「销售预测」（公式链到产销汇总后仍是这个数）。
     * 良率显式为 0 时 Excel 会 #DIV/0!，返回 null，不把缓存写成 0。
     */
    private static Double dpContributionValue(
            ModelProdSalesRecord record,
            ModelProdSalesBundleWeekNumericFacts nums,
            ModelProdSalesBundleSheetIndex bundle,
            Sheet bundleSheet,
            String dpResultWeekLabel,
            String srcWeekLabel,
            boolean useSummarySales) {
        if (nums == null || srcWeekLabel == null) {
            return null;
        }
        // useSummarySales：公式引用产销汇总，写出时汇总格往往还未算出。
        // 汇总销售预测直链项目表，比对用项目表「销售预测」原数。
        double sales = nums.quantity(record, "\u9500\u552e\u9884\u6d4b", srcWeekLabel);
        String opticsWeek = (dpResultWeekLabel == null || dpResultWeekLabel.isEmpty())
                ? srcWeekLabel : dpResultWeekLabel;
        double opticsYield = nums.ratio(record, "Optics\u826f\u7387", opticsWeek, 1.0);
        if (opticsYield == 0.0) {
            return null;
        }
        String moduleYieldWeek = srcWeekLabel;
        if (bundle != null) {
            int moduleCycle = bundle.processCycleWeeksForLabel(
                    bundleSheet, record, "Module \u5468\u671f", srcWeekLabel);
            String shifted = shiftWeekLabel(
                    srcWeekLabel, ModelProdSalesLayout.moduleSourceWeekShift(moduleCycle));
            if (shifted != null) {
                moduleYieldWeek = shifted;
            }
        }
        double moduleYield = nums.ratio(record, "Module \u826f\u7387", moduleYieldWeek, 1.0);
        if (moduleYield == 0.0) {
            return null;
        }
        double factor = 1.0;
        if (record != null && record.hasPlantRatio() && record.getRatio() != null
                && !record.getRatio().trim().isEmpty()) {
            factor = opticsPlantFactor(nums, bundle, record, record.getRatio().trim(), srcWeekLabel);
        }
        return Double.valueOf(Math.round(sales / (opticsYield * moduleYield) * factor));
    }

    /** 比例取 {@code ratioWeek}（测试 A 取落周，正式算法取销售源周）。 */
    private static Double dpContributionValue(
            ModelProdSalesRecord record,
            ModelProdSalesBundleWeekNumericFacts nums,
            ModelProdSalesBundleSheetIndex bundle,
            Sheet bundleSheet,
            String dpResultWeekLabel,
            String srcWeekLabel,
            boolean useSummarySales,
            String ratioWeek) {
        if (nums == null || srcWeekLabel == null) {
            return null;
        }
        double sales = nums.quantity(record, "\u9500\u552e\u9884\u6d4b", srcWeekLabel);
        String opticsWeek = (dpResultWeekLabel == null || dpResultWeekLabel.isEmpty())
                ? srcWeekLabel : dpResultWeekLabel;
        Double opticsYield = yieldOrZeroDiv(nums, record, "Optics\u826f\u7387", opticsWeek);
        if (opticsYield == null) {
            return null;
        }
        String moduleYieldWeek = srcWeekLabel;
        if (bundle != null) {
            int moduleCycle = bundle.processCycleWeeksForLabel(
                    bundleSheet, record, "Module \u5468\u671f", srcWeekLabel);
            String shifted = shiftWeekLabel(
                    srcWeekLabel, ModelProdSalesLayout.moduleSourceWeekShift(moduleCycle));
            if (shifted != null) {
                moduleYieldWeek = shifted;
            }
        }
        Double moduleYield = yieldOrZeroDiv(nums, record, "Module \u826f\u7387", moduleYieldWeek);
        if (moduleYield == null) {
            return null;
        }
        String ratioAt = (ratioWeek == null || ratioWeek.isEmpty()) ? srcWeekLabel : ratioWeek;
        double factor = 1.0;
        if (record != null && record.hasPlantRatio() && record.getRatio() != null
                && !record.getRatio().trim().isEmpty()) {
            factor = opticsPlantFactor(nums, bundle, record, record.getRatio().trim(), ratioAt);
        }
        return Double.valueOf(Math.round(sales / (opticsYield.doubleValue() * moduleYield.doubleValue()) * factor));
    }

    /**
     * DP 测试版：先按 W_cross 比例判跨厂再定落点；数量式同 {@link ModelProdSalesExcelFormula#safeDpPlanWeek}；
     * 光学良率/光学厂别取<strong>落周</strong>；模块良率取销售周往前 |模周期|；销售取销售源周。
     */
    static void writeDpPlanMonthWeekTest(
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
                String fallbackSf = ModelProdSalesExcelUtils.cellRef(wc, localSfExcelRow);
                String yieldRef = "1";
                if (yieldCycleLayout != null && yieldCycleSheet != null && record != null) {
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
            int[] srcIndices = bundleIndex.resolveAllDpPlanSourceWeekIndicesTest(
                    bundleSheet, record, weekAxis, idx);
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
                if (record != null && record.hasPlantRatio()
                        && nums.quantity(record, "\u9500\u552e\u9884\u6d4b", srcWeekLabel) == 0.0) {
                    continue;
                }
                String one = buildDpPlanWeekContributionTest(
                        record, facts, summarySalesIndex, useSummarySales,
                        localSfExcelRow, landWeekLabel, srcWeekLabel, srcCol,
                        bundleIndex, bundleSheet);
                if (one == null) {
                    continue;
                }
                combined = combined == null ? one : ModelProdSalesExcelFormula.sumTwoExprs(combined, one);
                Double part = dpContributionValue(
                        record, nums, bundleIndex, bundleSheet,
                        landWeekLabel, srcWeekLabel, useSummarySales, landWeekLabel);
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

        Cell monthCell = getOrCreateCell(sheet, excelRow - 1, monthCol);
        monthCell.setCellStyle(styles.periodNumeric(accent));
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                monthCell, ModelProdSalesExcelFormula.sumMonthWeeks(weekColFirst, weekColLast, excelRow));
    }

    /**
     * 测试版贡献：销售取源周；光学良率/光学厂别取落周；
     * 模块良率取销售周往前 |Module 周期|（不跟光学落周）。
     */
    private static String buildDpPlanWeekContributionTest(
            ModelProdSalesRecord record,
            ModelProdSalesBundleWeekFactIndex facts,
            ModelProdSalesSummarySalesIndex summarySalesIndex,
            boolean useSummarySales,
            int localSfExcelRow,
            String landWeekLabel,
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
            salesRef = facts.weekFact(record, "\u9500\u552e\u9884\u6d4b", srcWeekLabel,
                    ModelProdSalesBundleWeekFactIndex.Kind.QUANTITY);
            if (salesRef == null) {
                return null;
            }
        } else {
            salesRef = ModelProdSalesExcelUtils.cellRef(srcCol, localSfExcelRow);
        }
        String land = (landWeekLabel == null || landWeekLabel.isEmpty()) ? srcWeekLabel : landWeekLabel;
        String opticsYield = facts.weekFactOr(record, "Optics\u826f\u7387", land,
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
                plantRatioRef = facts.weekFact(record, opticsPlantBiz, land,
                        ModelProdSalesBundleWeekFactIndex.Kind.RATIO);
            }
        }
        return ModelProdSalesExcelFormula.safeDpPlanWeek(
                salesRef, opticsYield, moduleYield, plantRatioRef);
    }

    /**
     * DP 测试 B/C：两段式写格。跨份额落 W_cross；剩余 R 落 W_normal。
     * B：R×光%(W_normal)；C：跨段同 B；R×100% 且仅销售预测厂。
     */
    private static void writeDpPlanMonthWeekTestBC(
            Sheet sheet, ModelProdSalesWeekAxis weekAxis, int excelRow, int blockStartRow0,
            int year, int month, int monthCol, int weekColFirst, int weekColLast,
            ModelProdSalesStyles styles, boolean formulaMode, boolean accent,
            ModelProdSalesRecord record,
            ModelProdSalesYieldCycleLayout yieldCycleLayout, Sheet yieldCycleSheet,
            ModelProdSalesYieldCycleIndex yieldCycleIndex,
            ModelProdSalesBundleSheetIndex bundleIndex, Sheet bundleSheet,
            ModelProdSalesSummarySalesIndex summarySalesIndex,
            boolean salesPlantOnlyNormal) {
        // 无厂别：回退 A
        if (record == null || !record.hasPlantRatio()) {
            writeDpPlanMonthWeekTest(sheet, weekAxis, excelRow, blockStartRow0, year, month,
                    monthCol, weekColFirst, weekColLast, styles, formulaMode, accent, record,
                    yieldCycleLayout, yieldCycleSheet, yieldCycleIndex, bundleIndex, bundleSheet,
                    summarySalesIndex);
            return;
        }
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
                String fallbackSf = ModelProdSalesExcelUtils.cellRef(wc, localSfExcelRow);
                String yieldRef = "1";
                if (yieldCycleLayout != null && yieldCycleSheet != null && record != null) {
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
            int[] srcIndices = bundleIndex.resolveAllDpPlanSourceWeekIndicesTestBC(
                    bundleSheet, record, weekAxis, idx, salesPlantOnlyNormal);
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
                if (nums.quantity(record, "\u9500\u552e\u9884\u6d4b", srcWeekLabel) == 0.0) {
                    continue;
                }
                int base = bundleIndex.dpPlanBaseLeadWeeksForLabel(bundleSheet, record, srcWeekLabel);
                if (base < 0) {
                    continue;
                }
                boolean crossLand = idx == srcIdx - (base + 1);
                boolean normalLand = idx == srcIdx - base;
                String one = buildDpPlanWeekContributionTestBC(
                        record, facts, summarySalesIndex, useSummarySales,
                        localSfExcelRow, landWeekLabel, srcWeekLabel, srcCol,
                        bundleIndex, bundleSheet, weekAxis, srcIdx, base,
                        crossLand, normalLand, salesPlantOnlyNormal);
                if (one == null) {
                    continue;
                }
                combined = combined == null ? one : ModelProdSalesExcelFormula.sumTwoExprs(combined, one);
                Double part = dpContributionValueTestBC(
                        record, nums, bundleIndex, bundleSheet, weekAxis,
                        landWeekLabel, srcWeekLabel, srcIdx, base,
                        crossLand, normalLand, salesPlantOnlyNormal);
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

        Cell monthCell = getOrCreateCell(sheet, excelRow - 1, monthCol);
        monthCell.setCellStyle(styles.periodNumeric(accent));
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                monthCell, ModelProdSalesExcelFormula.sumMonthWeeks(weekColFirst, weekColLast, excelRow));
    }

    private static String buildDpPlanWeekContributionTestBC(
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
            boolean normalLand,
            boolean salesPlantOnlyNormal) {
        if (!crossLand && !normalLand) {
            return null;
        }
        String salesRef;
        if (useSummarySales) {
            salesRef = summarySalesIndex.salesWeekAbsRef(record, srcCol);
            if (salesRef == null) {
                return null;
            }
        } else if (record != null && record.hasPlantRatio()) {
            salesRef = facts.weekFact(record, "\u9500\u552e\u9884\u6d4b", srcWeekLabel,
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
                    bundleSheet, record, "Module \u5468\u671f", srcWeekLabel);
            String shifted = shiftWeekLabel(
                    srcWeekLabel, ModelProdSalesLayout.moduleSourceWeekShift(moduleCycle));
            if (shifted != null) {
                moduleYieldWeek = shifted;
            }
        }
        String moduleYield = facts.weekFactOr(record, "Module \u826f\u7387", moduleYieldWeek,
                ModelProdSalesBundleWeekFactIndex.Kind.RATIO, "1");

        int wCrossIdx = srcIdx - (base + 1);
        String wCrossLabel = weekAxis != null ? weekAxis.weekLabelAt(wCrossIdx) : null;
        String plant = record.getRatio() == null ? "" : record.getRatio().trim();

        // 同一销售源对同一落格可能同时贡献跨段 + 非跨段；多源同格在外层 sumTwoExprs。
        // 各段先 ROUND，再相加。
        String crossPart = null;
        if (crossLand && wCrossLabel != null && !wCrossLabel.isEmpty()) {
            String opticsYield = facts.weekFactOr(record, "Optics\u826f\u7387", wCrossLabel,
                    ModelProdSalesBundleWeekFactIndex.Kind.RATIO, "1");
            String optBiz = "Optics \u6295\u4ea7\u5382\u522b (" + plant + ")";
            String modBiz = "Module \u6295\u4ea7\u5382\u522b (" + plant + ")";
            String optRef = facts.weekFact(record, optBiz, wCrossLabel,
                    ModelProdSalesBundleWeekFactIndex.Kind.RATIO);
            String modRef = facts.weekFact(record, modBiz, wCrossLabel,
                    ModelProdSalesBundleWeekFactIndex.Kind.RATIO);
            String shareExpr = ModelProdSalesExcelFormula.crossShareExpr(
                    optRef == null ? "0" : optRef, modRef == null ? "0" : modRef);
            crossPart = ModelProdSalesExcelFormula.safeDpPlanWeekWithFactorExpr(
                    salesRef, opticsYield, moduleYield, shareExpr);
        }

        String normalPart = null;
        if (normalLand) {
            if (!(salesPlantOnlyNormal && !record.salesPlantMatchesRatio())) {
                String land = (landWeekLabel == null || landWeekLabel.isEmpty())
                        ? srcWeekLabel : landWeekLabel;
                String opticsYield = facts.weekFactOr(record, "Optics\u826f\u7387", land,
                        ModelProdSalesBundleWeekFactIndex.Kind.RATIO, "1");
                String sigma = buildSigmaCrossShareExpr(record, facts, wCrossLabel);
                if (salesPlantOnlyNormal) {
                    // C：剩余销×100%，无光%
                    normalPart = ModelProdSalesExcelFormula.safeDpPlanWeekRemaining(
                            salesRef, sigma, opticsYield, moduleYield, null);
                } else {
                    // B：剩余销×本厂光%(W_normal)
                    String optBiz = "Optics \u6295\u4ea7\u5382\u522b (" + plant + ")";
                    String plantRatioRef = facts.weekFact(record, optBiz, land,
                            ModelProdSalesBundleWeekFactIndex.Kind.RATIO);
                    normalPart = ModelProdSalesExcelFormula.safeDpPlanWeekRemaining(
                            salesRef, sigma, opticsYield, moduleYield, plantRatioRef);
                }
            }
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

    /**
     * 与 {@link #buildDpPlanWeekContributionTestBC} 同一套：跨段、剩余段各自 ROUND 再相加。
     * 良率显式为 0 时返回 null。
     */
    private static Double dpContributionValueTestBC(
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
            boolean normalLand,
            boolean salesPlantOnlyNormal) {
        if (nums == null || record == null || (!crossLand && !normalLand)) {
            return null;
        }
        double sales = nums.quantity(record, "\u9500\u552e\u9884\u6d4b", srcWeekLabel);
        String moduleYieldWeek = srcWeekLabel;
        if (bundle != null) {
            int moduleCycle = bundle.processCycleWeeksForLabel(
                    bundleSheet, record, "Module \u5468\u671f", srcWeekLabel);
            String shifted = shiftWeekLabel(
                    srcWeekLabel, ModelProdSalesLayout.moduleSourceWeekShift(moduleCycle));
            if (shifted != null) {
                moduleYieldWeek = shifted;
            }
        }
        Double moduleYield = yieldOrZeroDiv(nums, record, "Module \u826f\u7387", moduleYieldWeek);
        if (moduleYield == null) {
            return null;
        }
        int wCrossIdx = srcIdx - (base + 1);
        String wCrossLabel = weekAxis != null ? weekAxis.weekLabelAt(wCrossIdx) : null;
        String plant = record.getRatio() == null ? "" : record.getRatio().trim();
        double total = 0.0;
        boolean any = false;
        if (crossLand && wCrossLabel != null && !wCrossLabel.isEmpty()) {
            Double opticsYield = yieldOrZeroDiv(nums, record, "Optics\u826f\u7387", wCrossLabel);
            if (opticsYield == null) {
                return null;
            }
            double share = crossShare(nums, record, plant, wCrossLabel);
            total += Math.round(sales / (opticsYield.doubleValue() * moduleYield.doubleValue()) * share);
            any = true;
        }
        if (normalLand && !(salesPlantOnlyNormal && !record.salesPlantMatchesRatio())) {
            String land = (landWeekLabel == null || landWeekLabel.isEmpty()) ? srcWeekLabel : landWeekLabel;
            Double opticsYield = yieldOrZeroDiv(nums, record, "Optics\u826f\u7387", land);
            if (opticsYield == null) {
                return null;
            }
            double sigma = sigmaCrossShare(nums, record, wCrossLabel);
            double remain = sales * (1.0 - sigma);
            double factor = 1.0;
            if (!salesPlantOnlyNormal) {
                factor = opticsPlantFactor(nums, bundle, record, plant, land);
            }
            total += Math.round(remain / (opticsYield.doubleValue() * moduleYield.doubleValue()) * factor);
            any = true;
        }
        return any ? Double.valueOf(total) : null;
    }

    /** 空白/"-" 当 1；显式 0 无法做除数，返回 null。 */
    private static Double yieldOrZeroDiv(ModelProdSalesBundleWeekNumericFacts nums,
                                         ModelProdSalesRecord record, String biz, String week) {
        double y = nums.ratio(record, biz, week, 1.0);
        if (y == 0.0) {
            return null;
        }
        return Double.valueOf(y);
    }

    /** 跨份额 MAX(0, 光% − 模%)。缺行或空按 0。 */
    private static double crossShare(ModelProdSalesBundleWeekNumericFacts nums,
                                     ModelProdSalesRecord record, String plant, String week) {
        if (plant == null || plant.isEmpty() || week == null || week.isEmpty()) {
            return 0.0;
        }
        String optBiz = "Optics \u6295\u4ea7\u5382\u522b (" + plant + ")";
        String modBiz = "Module \u6295\u4ea7\u5382\u522b (" + plant + ")";
        Double opt = nums.ratioIfPresent(record, optBiz, week);
        Double mod = nums.ratioIfPresent(record, modBiz, week);
        double o = opt == null ? 0.0 : opt.doubleValue();
        double m = mod == null ? 0.0 : mod.doubleValue();
        return Math.max(0.0, o - m);
    }

    private static double sigmaCrossShare(ModelProdSalesBundleWeekNumericFacts nums,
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

    /** 无比例行按 1（公式不乘）；有行但空/- 按 0。 */
    private static double opticsPlantFactor(ModelProdSalesBundleWeekNumericFacts nums,
                                            ModelProdSalesBundleSheetIndex bundle,
                                            ModelProdSalesRecord record, String plant, String week) {
        if (plant == null || plant.isEmpty()) {
            return 1.0;
        }
        String optBiz = "Optics \u6295\u4ea7\u5382\u522b (" + plant + ")";
        if (bundle != null && bundle.row0(record, optBiz) == null) {
            return 1.0;
        }
        Double present = nums.ratioIfPresent(record, optBiz, week);
        return present == null ? 0.0 : present.doubleValue();
    }

    /**
     * 各厂在 W_cross 的跨份额之和（Excel）。
     * <p>按已知厂别号扫项目表「投产厂别」行拼公式，不依赖
     * {@code installDpMultiPlantProducts} ThreadLocal（旁路/单测漏装也不会把 Σ跨 缩成只算本厂）。</p>
     */
    private static String buildSigmaCrossShareExpr(
            ModelProdSalesRecord record,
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
            String optBiz = "Optics \u6295\u4ea7\u5382\u522b (" + plant + ")";
            String modBiz = "Module \u6295\u4ea7\u5382\u522b (" + plant + ")";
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
        // 月格始终 SUM(四周)；数据版也不许写常数
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                monthCell, ModelProdSalesExcelFormula.sumMonthWeeks(weekColFirst, weekColLast, excelRow));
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
        Cell monthCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, monthCol);
        monthCell.setCellStyle(styles.periodNumeric(accent));
        // 月格始终 SUM(四周)，含已过去的月；不得写成常数、不得因厂别不匹配写成 0
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                monthCell, ModelProdSalesExcelFormula.sumMonthWeeks(weekColFirst, weekColLast, excelRow));
        for (int w = 0; w < 4; ++w) {
            int wc = weekColFirst + w;
            String weekLabel = ModelProdSalesLayout.weekHeaderText((int)year, (int)month, (int)w);
            Cell weekCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, wc);
            weekCell.setCellStyle(styles.periodNumeric(accent));
            if (linked && formulaMode) {
                String plantWeek = ModelProdSalesPlantMasterLinker.weekFormula((ModelProdSalesPlantMasterLayout)plantLayout, (String)weekLabel, (ModelProdSalesRecord)record, (Sheet)plantSheet, (ModelProdSalesPlantMasterIndex)plantIndex);
                String weekFromPlant = plantWeek != null ? plantWeek : ModelProdSalesExcelFormula.unlinkedDashFormula();
                String plantMonth = ModelProdSalesPlantMasterLinker.monthFormula((ModelProdSalesPlantMasterLayout)plantLayout, (String)monthLabel, (ModelProdSalesRecord)record, (Sheet)plantSheet, (ModelProdSalesPlantMasterIndex)plantIndex);
                // 锚点之前的月：周取源月÷4，月格仍是 SUM(四周)，不要回引本表月格。
                String weekFromMonth = plantMonth != null
                        ? ModelProdSalesExcelFormula.divideExprByFour(plantMonth)
                        : ModelProdSalesExcelFormula.unlinkedDashFormula();
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell, ModelProdSalesBlockFormulaWriter.filterByPlantDpMatch(record, excelRow, ModelProdSalesExcelFormula.ifExpr((String)weekSourceCond, (String)weekFromPlant, (String)weekFromMonth)));
                continue;
            }
            if (formulaMode) {
                // 无厂别源时周写 0，月仍是 SUM(四周)；禁止回引本表月格造成环引用
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell,
                        ModelProdSalesBlockFormulaWriter.filterByPlantDpMatch(
                                record, excelRow, "0"));
                continue;
            }
            if (linked && weekSource) {
                double v = ModelProdSalesPlantMasterLinker.weekValue((ModelProdSalesPlantMasterLayout)plantLayout, (String)weekLabel, (ModelProdSalesRecord)record, (Sheet)plantSheet, (ModelProdSalesPlantMasterIndex)plantIndex);
                ModelProdSalesBlockFormulaWriter.writeNumericOrDash(weekCell, v);
                continue;
            }
            if (linked) {
                double monthVal = ModelProdSalesPlantMasterLinker.monthValue(
                        plantLayout, monthLabel, record, plantSheet, plantIndex);
                if (Double.isNaN(monthVal) || monthVal == 0.0) {
                    ModelProdSalesBlockFormulaWriter.writeDashZero(weekCell);
                    continue;
                }
                weekCell.setCellValue(monthVal / 4.0);
                continue;
            }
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
        boolean linked = salesForecastLayout != null && record != null && salesForecastSheet != null;
        // 先写周（引源月÷4），再月 = SUM(四周)；禁止月格写成常数 / 按周是否有数改 0
        String sourceMonthFormula = null;
        if (formulaMode && linked) {
            sourceMonthFormula = ModelProdSalesSalesForecastLinker.monthFormula(
                    salesForecastLayout, monthLabel, record, salesForecastSheet,
                    salesForecastIndex, matchRows, bizCategoryRequired);
        }
        for (int w = 0; w < 4; ++w) {
            int wc = weekColFirst + w;
            Cell weekCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, wc);
            weekCell.setCellStyle(styles.periodNumeric(accent));
            if (formulaMode) {
                String weekCore = sourceMonthFormula != null
                        ? ModelProdSalesExcelFormula.divideExprByFour(sourceMonthFormula)
                        : ModelProdSalesExcelFormula.unlinkedDashFormula();
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(weekCell,
                        ModelProdSalesBlockFormulaWriter.filterByPlantDpMatch(record, excelRow, weekCore));
                continue;
            }
            if (linked) {
                double monthVal = ModelProdSalesSalesForecastLinker.monthValue(
                        salesForecastSheet, salesForecastLayout, record, monthLabel,
                        salesForecastIndex, matchRows, bizCategoryRequired);
                if (Double.isNaN(monthVal) || monthVal == 0.0) {
                    ModelProdSalesBlockFormulaWriter.writeDashZero(weekCell);
                } else {
                    weekCell.setCellValue(monthVal / 4.0);
                }
                continue;
            }
            ModelProdSalesBlockFormulaWriter.writeDashZero(weekCell);
        }
        Cell monthCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, monthCol);
        monthCell.setCellStyle(styles.periodNumeric(accent));
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                monthCell, ModelProdSalesExcelFormula.sumMonthWeeks(weekColFirst, weekColLast, excelRow));
    }

    private static void writeItemMonthFromWeeks(Sheet sheet, int excelRow, int monthCol, int weekColFirst, int weekColLast, ModelProdSalesStyles styles, boolean formulaMode, boolean accent) {
        for (int wc = weekColFirst; wc <= weekColLast; ++wc) {
            Cell weekCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, wc);
            weekCell.setCellStyle(styles.periodNumeric(accent));
            ModelProdSalesBlockFormulaWriter.writePlaceholderWeek(weekCell, formulaMode);
        }
        Cell monthCell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, monthCol);
        monthCell.setCellStyle(styles.periodNumeric(accent));
        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(monthCell,
                ModelProdSalesExcelFormula.sumMonthWeeks(weekColFirst, weekColLast, excelRow));
    }

    public static void writeBlockAligned(Sheet sheet, ModelProdSalesBundleAlignedLayout aligned, int blockStartRow0, ModelProdSalesStyles styles, boolean formulaMode, ModelProdSalesRecord record, ModelProdSalesBundleSheetIndex bundleIndex, Sheet bundleSheet) {
        if (aligned == null || aligned.isEmpty() || bundleIndex == null || bundleIndex.isEmpty()) {
            return;
        }
        int blockEndRow0 = blockStartRow0 + ModelProdSalesLayout.ROWS_PER_BLOCK - 1;
        ModelProdSalesWeekAxis weekAxis = aligned.weekAxis();
        for (int itemIdx = 0; itemIdx < ModelProdSalesLayout.ROWS_PER_BLOCK; ++itemIdx) {
            Cell cell;
            boolean accent;
            int excelRow = blockStartRow0 + itemIdx + 1;
            boolean bl = accent = ModelProdSalesLayout.suiteRowAccent(itemIdx);
            if (ModelProdSalesLayout.isSuiteDiffItem(itemIdx)) {
                int minuend = ModelProdSalesLayout.suiteDiffMinuend(itemIdx);
                int sub = ModelProdSalesLayout.suiteDiffSubtrahend(itemIdx);
                for (ModelProdSalesBundleAlignedLayout.DynCol dc : aligned.dynCols()) {
                    cell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, dc.col0());
                    cell.setCellStyle(styles.periodNumeric(accent));
                    String formula = ModelProdSalesExcelFormula.subtractRefsCoerced(
                            ModelProdSalesExcelUtils.cellRef(dc.col0(), blockStartRow0 + minuend + 1),
                            ModelProdSalesExcelUtils.cellRef(dc.col0(), blockStartRow0 + sub + 1));
                    ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, formula);
                }
                continue;
            }
            if (ModelProdSalesBlockFormulaWriter.isEmptyItem(itemIdx)) {
                // 模块-产能：周=0，月在下方按月块写 SUM；对齐布局先落周 0
                for (ModelProdSalesBundleAlignedLayout.DynCol dc : aligned.dynCols()) {
                    cell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, dc.col0());
                    cell.setCellStyle(styles.periodNumeric(accent));
                    if (dc.isMonth()) {
                        continue;
                    }
                    ModelProdSalesBlockFormulaWriter.writePlaceholderWeek(cell, formulaMode);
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
                        ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, "0");
                    }
                }
                continue;
            }
            if (itemIdx == 1) {
                java.time.YearMonth anchor = ModelProdSalesLayout.periodAnchor();
                for (ModelProdSalesBundleAlignedLayout.DynCol dc : aligned.dynCols()) {
                    cell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, dc.col0());
                    boolean beforeAnchor = anchor != null && dc.month() >= 1
                            && java.time.YearMonth.of(dc.year(), dc.month()).isBefore(anchor);
                    if (!beforeAnchor) {
                        if (dc.isMonth()) {
                            ModelProdSalesPmcPlantCells.openMonth(cell, styles.periodNumeric(accent));
                        } else {
                            ModelProdSalesPmcPlantCells.lockWeek(cell, styles.periodNumeric(accent));
                        }
                        continue;
                    }
                    if (dc.isMonth()) {
                        cell.setCellStyle(styles.periodNumeric(accent));
                        int[] weekRange = aligned.weekColsForMonth(dc);
                        if (weekRange != null && weekRange.length == 2) {
                            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                                    cell, ModelProdSalesExcelFormula.sumMonthWeeks(weekRange[0], weekRange[1], excelRow));
                        } else {
                            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, "0");
                        }
                        continue;
                    }
                    cell.setCellStyle(styles.periodNumeric(accent));
                    if (!formulaMode) {
                        ModelProdSalesBlockFormulaWriter.writeDashZero(cell);
                        continue;
                    }
                    String formula = ModelProdSalesBlockFormulaWriter.alignedFormulaForItem(
                            sheet, weekAxis, excelRow, blockStartRow0, itemIdx, dc, record, bundleIndex, bundleSheet);
                    ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                            cell, formula != null ? formula : ModelProdSalesExcelFormula.unlinkedDashFormula());
                }
                continue;
            }
            // 先写周，再月 = SUM(四周)
            for (ModelProdSalesBundleAlignedLayout.DynCol dc : aligned.dynCols()) {
                if (dc.isMonth()) {
                    continue;
                }
                cell = ModelProdSalesBlockFormulaWriter.getOrCreateCell(sheet, excelRow - 1, dc.col0());
                cell.setCellStyle(styles.periodNumeric(accent));
                if (!formulaMode) {
                    ModelProdSalesBlockFormulaWriter.writeDashZero(cell);
                    continue;
                }
                String formula = ModelProdSalesBlockFormulaWriter.alignedFormulaForItem(sheet, weekAxis, excelRow, blockStartRow0, itemIdx, dc, record, bundleIndex, bundleSheet);
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, formula != null ? formula : ModelProdSalesExcelFormula.unlinkedDashFormula());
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
                            cell, ModelProdSalesExcelFormula.sumMonthWeeks(weekRange[0], weekRange[1], excelRow));
                } else {
                    // 找不到四周时也写 0 公式，禁止落常数空月
                    ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, "0");
                }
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
        if (itemIdx == ModelProdSalesLayout.ITEM_SALES_FORECAST) {
            String formula = bundle.weekFormula(record, "\u9500\u552e\u9884\u6d4b", label);
            return ModelProdSalesBlockFormulaWriter.filterByPlantDpMatch(record, excelRow, formula != null ? formula : ModelProdSalesExcelFormula.unlinkedDashFormula());
        }
        if (itemIdx == ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL) {
            String formula = bundle.weekFormula(record, "\u74f6\u9888\u7269\u6599", label);
            String base = formula != null ? formula : ModelProdSalesExcelFormula.unlinkedDashFormula();
            return ModelProdSalesBlockFormulaWriter.applyOpticsPlantRatio(record, bundle, label, base);
        }
        if (itemIdx == ModelProdSalesLayout.ITEM_DP_PLAN) {
            DpTestVariant dpVar = getDpTestVariant();
            String formula;
            if (dpVar == DpTestVariant.W) {
                formula = ModelProdSalesDpWeekLandingWriter.alignedFormula(
                        weekAxis, blockStartRow0, dc, record, bundle, bundleSheet);
            } else if (dpVar == DpTestVariant.B || dpVar == DpTestVariant.C) {
                formula = ModelProdSalesBlockFormulaWriter.alignedDpPlanFormulaTestBC(
                        weekAxis, blockStartRow0, dc, record, bundle, bundleSheet,
                        dpVar == DpTestVariant.C);
            } else if (dpVar == DpTestVariant.A) {
                formula = ModelProdSalesBlockFormulaWriter.alignedDpPlanFormulaTest(
                        weekAxis, blockStartRow0, dc, record, bundle, bundleSheet);
            } else {
                formula = ModelProdSalesBlockFormulaWriter.alignedDpPlanFormula(
                        weekAxis, blockStartRow0, dc, record, bundle, bundleSheet);
            }
            return formula != null ? formula : ModelProdSalesExcelFormula.unlinkedDashFormula();
        }
        if (itemIdx == ModelProdSalesLayout.ITEM_MODULE_INPUT) {
            return alignedModuleInputFromBundle(weekAxis, dc, record, bundle, bundleSheet);
        }
        if (itemIdx == ModelProdSalesLayout.ITEM_MODULE_OUTPUT) {
            String formula = ModelProdSalesBlockFormulaWriter.alignedModuleFormula(
                    weekAxis, excelRow, blockStartRow0, dc, record, bundle, bundleSheet,
                    ModelProdSalesLayout.ITEM_MODULE_INPUT, "Module \u826f\u7387", "Module \u5468\u671f");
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

    /** 对齐布局下的 DP 测试版（定周/取周同 writeDpPlanMonthWeekTest）。 */
    static String alignedDpPlanFormulaTest(ModelProdSalesWeekAxis weekAxis, int blockStartRow0,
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
            String landWeekLabel = weekAxis.weekLabelAt(wIdx);
            int[] srcIndices = bundle.resolveAllDpPlanSourceWeekIndicesTest(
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
                String one = buildDpPlanWeekContributionTest(
                        record, facts, null, false,
                        sfExcelRow, landWeekLabel, srcLabel, srcCol,
                        bundle, bundleSheet);
                if (one == null) {
                    continue;
                }
                combined = combined == null ? one : ModelProdSalesExcelFormula.sumTwoExprs(combined, one);
            }
            return combined != null ? combined : ModelProdSalesExcelFormula.unlinkedDashFormula();
        }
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

    /** 对齐布局下的 DP 测试 B/C。 */
    private static String alignedDpPlanFormulaTestBC(ModelProdSalesWeekAxis weekAxis, int blockStartRow0,
                                                    ModelProdSalesBundleAlignedLayout.DynCol dc,
                                                    ModelProdSalesRecord record,
                                                    ModelProdSalesBundleSheetIndex bundle,
                                                    Sheet bundleSheet,
                                                    boolean salesPlantOnlyNormal) {
        if (record == null || !record.hasPlantRatio()) {
            return alignedDpPlanFormulaTest(weekAxis, blockStartRow0, dc, record, bundle, bundleSheet);
        }
        int sfExcelRow = blockStartRow0 + ModelProdSalesLayout.ITEM_SALES_FORECAST + 1;
        ModelProdSalesBundleWeekFactIndex facts = ModelProdSalesBundleWeekFactIndex.of(bundle);
        if (!(dc.isWeek() && weekAxis != null)) {
            return ModelProdSalesExcelFormula.unlinkedDashFormula();
        }
        int wIdx = weekAxis.indexOfCol(dc.col0());
        String landWeekLabel = weekAxis.weekLabelAt(wIdx);
        int[] srcIndices = bundle.resolveAllDpPlanSourceWeekIndicesTestBC(
                bundleSheet, record, weekAxis, wIdx, salesPlantOnlyNormal);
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
            if (nums.quantity(record, "\u9500\u552e\u9884\u6d4b", srcLabel) == 0.0) {
                continue;
            }
            int base = bundle.dpPlanBaseLeadWeeksForLabel(bundleSheet, record, srcLabel);
            if (base < 0) {
                continue;
            }
            boolean crossLand = wIdx == srcIdx - (base + 1);
            boolean normalLand = wIdx == srcIdx - base;
            String one = buildDpPlanWeekContributionTestBC(
                    record, facts, null, false,
                    sfExcelRow, landWeekLabel, srcLabel, srcCol,
                    bundle, bundleSheet, weekAxis, srcIdx, base,
                    crossLand, normalLand, salesPlantOnlyNormal);
            if (one == null) {
                continue;
            }
            combined = combined == null ? one : ModelProdSalesExcelFormula.sumTwoExprs(combined, one);
        }
        return combined != null ? combined : ModelProdSalesExcelFormula.unlinkedDashFormula();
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

    /** 公式版占位周：写成公式 0，显示仍是「-」。瓶颈物料周不走这里。 */
    private static void writePlaceholderWeek(Cell cell, boolean formulaMode) {
        if (formulaMode) {
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, "0");
            return;
        }
        writeDashZero(cell);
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
