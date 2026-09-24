package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 瓶颈汇总 Sheet：对齐「瓶颈汇总格式」——按料号分块，机种×分配前/后 + 总需求/到料/缺口行，周列带公式。
 */
public final class BnSummaryExporter {

    private static final int RAW_SHEET_COUNT = 9;

    private static final String[][] RISK_LEGEND = {
            {"类型", "规则", "划分原则"},
            {"紧急停线风险", "从今天起一个月内", "已影响或即将（未来一个月内）影响生产线停机/订单交付"},
            {"高风险预警", "拆周后有缺口", "芯片分配拆周期内存在停产风险，需立即干预"},
            {"潜在风险监控", "按L/T", "拆周以后供应紧张，需持续关注"},
            {"新物料/项目导入", "手动填", "新物料/项目打样、验证、首次量产爬坡等关键节点存在延迟"}
    };

    private int lastDataRow = BnSummaryLayout.ROW_DATA_START;

    public void export(SXSSFWorkbook wb, BnExportContext ctx, BnIntegrateValues values,
                       BnDemandSummaryValues demandSummary, BnPeriodQtyValues periodQty) {
        Sheet sheet = wb.createSheet(BnSummaryLayout.SHEET);
        BnSummarySheetTheme theme = BnSummarySheetTheme.create(wb);
        BnSummarySheetTheme.applyLayout(sheet, ctx.weekCount());
        BnSummaryOutlineHelper.applySheetDefaults(sheet);
        writeRiskLegend(sheet, theme);
        writeHeaders(sheet, ctx, theme);
        int row = BnSummaryLayout.ROW_DATA_START;
        for (BnExportContext.MaterialBlock mat : ctx.distinctMaterialsByAltGroupInModelOrder(values)) {
            BnSummaryModelPartition partition = BnSummaryModelPartition.partition(ctx, demandSummary, mat.materialNo);
            if (partition.isEmpty()) {
                continue;
            }
            writeMaterialBlock(sheet, ctx, values, demandSummary, periodQty, theme, mat, partition, row);
            row += BnSummaryLayout.blockSize(partition.planCount(), partition.otherCount(), 0);
        }
        lastDataRow = Math.max(lastDataRow, row - 1);
        BnSummarySheetTheme.fitModelColumn(sheet, BnSummaryLayout.ROW_DATA_START, lastDataRow);
        applyHeaderAutoFilter(sheet, ctx.weekCount(), lastDataRow);
        BnExportSession.summaryLastRow(lastDataRow);
        BnExportFreeze.summary(sheet);
    }

    private static void applyHeaderAutoFilter(Sheet sheet, int weekCount, int lastDataRow) {
        if (lastDataRow < BnSummaryLayout.ROW_HDR) {
            return;
        }
        int lastCol = weekCount > 0
                ? BnSummaryLayout.COL_WEEK_START + weekCount - 1
                : BnSummaryLayout.COL_ROW_TYPE;
        sheet.setAutoFilter(new CellRangeAddress(
                BnSummaryLayout.ROW_HDR - 1, lastDataRow - 1,
                BnSummaryLayout.COL_TYPE - 1, lastCol - 1));
    }

    private void writeRiskLegend(Sheet sheet, BnSummarySheetTheme theme) {
        CellStyle[] typeStyles = {theme.legend, theme.riskEmergency, theme.riskHigh, theme.riskPotential, theme.riskNew};
        for (int i = 0; i < RISK_LEGEND.length; i++) {
            int r = BnSummaryLayout.ROW_RISK_LEGEND_START + i;
            String[] cols = RISK_LEGEND[i];
            CellStyle typeStyle = i < typeStyles.length ? typeStyles[i] : theme.legend;
            if (cols.length > 0) {
                BnExportCells.header(sheet, r, BnSummaryLayout.COL_REMARK, cols[0], typeStyle);
            }
            if (cols.length > 1) {
                BnExportCells.header(sheet, r, BnSummaryLayout.COL_MODEL_TYPE, cols[1], theme.legend);
            }
            if (cols.length > 2) {
                BnExportCells.header(sheet, r, BnSummaryLayout.COL_MODEL, cols[2], theme.legend);
            }
        }
    }

    private void writeHeaders(Sheet sheet, BnExportContext ctx, BnSummarySheetTheme theme) {
        BnExportCells.header(sheet, BnSummaryLayout.ROW_DAYS, BnSummaryLayout.COL_REMARK, "天数", theme.header);
        String[] fixed = {
                "类型", "采购", "制程", "料号", "版本", "描述", "供应商", "L/T",
                "量产+RD库存", "量产+RD审核中PRPO", "量产+RD执行中PO",
                "备注\n（风险等级，原因）", "机种类型（量产/RD/智禾）", "机种", "用量", "超领",
                "外协品料号", "外协品库存", "类型"
        };
        for (int i = 0; i < fixed.length; i++) {
            BnExportCells.header(sheet, BnSummaryLayout.ROW_HDR, BnSummaryLayout.COL_TYPE + i, fixed[i], theme.header);
        }
        for (int w = 1; w <= ctx.weekCount(); w++) {
            int outCol = BnSummaryLayout.COL_WEEK_START + w - 1;
            String label = ctx.periodLabels().get(w - 1);
            if (BnPeriodUtil.isMonthLabel(label)) {
                BnExportCells.periodHeader(sheet, BnSummaryLayout.ROW_HDR, outCol, label, null,
                        theme.header, theme.monthHeader);
            } else {
                BnExportCells.header(sheet, BnSummaryLayout.ROW_HDR, outCol,
                        BnPeriodUtil.exportRangeLabel(label), theme.header);
            }
        }
        BnWeekDaysRowWriter.writeFormulas(sheet, BnSummaryLayout.COL_WEEK_START, BnSummaryLayout.ROW_HDR,
                BnSummaryLayout.ROW_DAYS, ctx.weekCount(), theme.bodyQty);
        BnSummarySheetTheme.setRowHeight(sheet, BnSummaryLayout.ROW_DAYS, 420);
        BnSummarySheetTheme.setRowHeight(sheet, BnSummaryLayout.ROW_HDR, 480);
    }

    private void writeMaterialBlock(Sheet sheet, BnExportContext ctx, BnIntegrateValues values,
                                    BnDemandSummaryValues demandSummary, BnPeriodQtyValues periodQty,
                                    BnSummarySheetTheme theme, BnExportContext.MaterialBlock mat,
                                    BnSummaryModelPartition partition, int blockFirst) {
        int planCount = partition.planCount();
        int otherCount = partition.otherCount();
        List<String> altMembers = values.altGroupMembers(mat.materialNo);
        boolean altGroupSiblings = values.hasAltGroupSiblings(mat.materialNo);
        int modelStart = BnSummaryLayout.modelStartRow(blockFirst, 0, 0);
        int modelEnd = BnSummaryLayout.modelEndRow(blockFirst, 0, planCount, otherCount);
        int totalDemandEnd = BnSummaryLayout.totalDemandModelEndRow(
                blockFirst, 0, planCount, otherCount);
        int modelAfterFirst = BnSummaryLayout.firstAllocAfterRow(blockFirst, 0);
        int totalBefore = BnSummaryLayout.totalDemandBeforeRow(blockFirst, 0, planCount, otherCount);
        int totalAfter = BnSummaryLayout.totalDemandAfterRow(blockFirst, 0, planCount, otherCount);
        int arrival = BnSummaryLayout.arrivalRow(blockFirst, 0, planCount, otherCount);
        int gapBefore = BnSummaryLayout.totalGapBeforeRow(blockFirst, 0, planCount, otherCount);
        int gapAfter = BnSummaryLayout.totalGapAfterRow(blockFirst, 0, planCount, otherCount);
        int ordBefore = BnSummaryLayout.orderGapBeforeRow(blockFirst, 0, planCount, otherCount);
        int ordAfter = BnSummaryLayout.orderGapAfterRow(blockFirst, 0, planCount, otherCount);
        int blockEnd = blockFirst + BnSummaryLayout.blockSize(planCount, otherCount, 0) - 1;
        int lastWeekCol = BnSummaryLayout.COL_WEEK_START + ctx.weekCount() - 1;

        String proc = mat.processOrPcba;
        String pn = mat.materialNo;
        writeIdentityRow(sheet, values, theme, mat, blockFirst, mat.materialNo, altGroupSiblings);

        for (int i = 0; i < planCount; i++) {
            int beforeRow = BnSummaryLayout.modelStartRow(blockFirst, 0, i);
            writeModelPair(sheet, ctx, values, demandSummary, theme, mat, partition.planModels().get(i),
                    proc, pn, blockFirst, beforeRow);
        }

        if (partition.hasOtherGroup()) {
            int detailStart = BnSummaryLayout.otherDetailStartRow(blockFirst, 0, planCount, otherCount);
            for (int i = 0; i < otherCount; i++) {
                int beforeRow = detailStart + i * 2;
                writeModelPair(sheet, ctx, values, demandSummary, theme, mat, partition.otherModels().get(i),
                        proc, pn, blockFirst, beforeRow);
            }
            int otherBefore = BnSummaryLayout.otherSummaryBeforeRow(
                    blockFirst, 0, planCount, otherCount);
            int otherAfter = otherBefore + 1;
            writeOtherSummaryPair(sheet, ctx, theme, otherBefore, otherAfter, detailStart, otherCount);
            BnSummaryOutlineHelper.collapseOtherModelDetails(sheet, blockFirst, 0, planCount, otherCount);
        }

        writeAggregateLabelRows(sheet, theme, blockFirst, 0, planCount, otherCount, pn);

        int ltDays = BnMaterialLt.resolveDays(values, pn, altMembers);
        java.util.List<String> periodLabels = ctx.periodLabels();
        for (int w = 1; w <= ctx.weekCount(); w++) {
            int outCol = BnSummaryLayout.COL_WEEK_START + w - 1;
            BnExportCells.formula(sheet, totalBefore, outCol,
                    BnSummaryFormulaBuilder.totalDemandWeek(modelStart, totalDemandEnd, totalBefore, outCol),
                    theme.weekTotalDemand);
            BnExportCells.formula(sheet, totalAfter, outCol,
                    BnSummaryFormulaBuilder.totalDemandWeek(modelStart, totalDemandEnd, totalAfter, outCol),
                    theme.weekTotalDemand);
            String arrivalWeek = altMembers.size() <= 1
                    ? BnFormulaBuilder.arrivalWeekIndexed(blockFirst, outCol, ctx.weekCount(),
                    BnSummaryLayout.COL_PN, BnSummaryLayout.ROW_HDR)
                    : BnFormulaBuilder.arrivalWeekSumForMembers(altMembers, outCol, ctx.weekCount());
            BnExportCells.formula(sheet, arrival, outCol, arrivalWeek, theme.weekArrival);
            BnExportCells.formula(sheet, gapBefore, outCol,
                    BnSummaryFormulaBuilder.totalGapWeek(blockFirst, modelAfterFirst, totalBefore, totalAfter,
                            arrival, outCol, true), theme.weekGap);
            BnExportCells.formula(sheet, gapAfter, outCol,
                    BnSummaryFormulaBuilder.totalGapWeek(blockFirst, modelAfterFirst, totalBefore, totalAfter,
                            arrival, outCol, false), theme.weekGap);
            BnExportCells.formula(sheet, ordBefore, outCol,
                    BnSummaryFormulaBuilder.orderGapWeek(blockFirst, modelAfterFirst, totalBefore, totalAfter,
                            arrival, outCol, true),
                    theme.weekOrderGapWeekCell(w - 1, ltDays, periodLabels));
            BnExportCells.formula(sheet, ordAfter, outCol,
                    BnSummaryFormulaBuilder.orderGapWeek(blockFirst, modelAfterFirst, totalBefore, totalAfter,
                            arrival, outCol, false),
                    theme.weekOrderGapWeekCell(w - 1, ltDays, periodLabels));
        }

        Map<String, BigDecimal> gapByPeriod = BnSummaryOrderGapCalculator.orderGapBeforeByPeriod(
                values, demandSummary, periodQty, pn, proc, partition.allModels(), periodLabels);
        String risk = BnRiskEvaluator.evaluate(periodLabels, gapByPeriod, ltDays);

        // 合并列每行写同值，筛选时整块保留；大替代组跳过料号列，避免覆盖各替代料行
        repeatIdentityColumnsForMerge(sheet, values, blockFirst, blockEnd, altGroupSiblings, altMembers, theme,
                planCount, otherCount);
        // ① 再合并居上：仅 A~K，备注/机种类型列不合并
        mergeIdentityColumns(sheet, blockFirst, blockEnd, !altGroupSiblings);
        applyMergeTopAlign(sheet, blockFirst, theme);

        for (int r = totalBefore; r <= blockEnd; r++) {
            paintAggregateRow(sheet, theme, r, aggRowKind(r, totalBefore, totalAfter, arrival,
                    gapBefore, gapAfter, ordBefore, ordAfter));
            BnSummarySheetTheme.setRowHeight(sheet, r, 360);
        }
        paintAggregateWeekColumns(sheet, theme, ctx, ltDays, totalBefore, totalAfter, arrival,
                gapBefore, gapAfter, ordBefore, ordAfter);
        // ② 框线：A~K 块外框；L/M 组内无横线，备注风险仅首行填色
        BnSummaryBorderPainter.paintBlock(sheet, blockFirst, blockEnd, theme, risk);
        lastDataRow = Math.max(lastDataRow, blockEnd);
    }

    private void writeIdentityRow(Sheet sheet, BnIntegrateValues values, BnSummarySheetTheme theme,
                                  BnExportContext.MaterialBlock mat, int row, String pn, boolean combinedInventory) {
        BnExportCells.value(sheet, row, BnSummaryLayout.COL_TYPE,
                mat.partType.isEmpty() ? null : mat.partType, theme.bodyMergeTop, theme.bodyQty);
        BnExportCells.value(sheet, row, BnSummaryLayout.COL_BUY, values.matBuy(pn), theme.bodyMergeTop, theme.bodyQty);
        BnExportCells.value(sheet, row, BnSummaryLayout.COL_PROC,
                BnOutLayout.processDisplay(mat.processOrPcba), theme.bodyMergeTop, theme.bodyQty);
        BnExportCells.value(sheet, row, BnSummaryLayout.COL_PN, pn, theme.bodyMergeTop, theme.bodyQty);
        BnExportCells.value(sheet, row, BnSummaryLayout.COL_VER,
                mat.versionRev.isEmpty() ? null : mat.versionRev, theme.bodyMergeTop, theme.bodyQty);
        BnExportCells.value(sheet, row, BnSummaryLayout.COL_DESC,
                mat.description.isEmpty() ? null : mat.description, theme.bodyMergeTop, theme.bodyQty);
        String supp = values.bomSupplierForPn(pn);
        if (supp.isEmpty()) {
            supp = values.matManufacturer(pn);
        }
        BnExportCells.value(sheet, row, BnSummaryLayout.COL_SUPP, supp.isEmpty() ? null : supp,
                theme.bodyMergeTop, theme.bodyQty);
        BnExportCells.value(sheet, row, BnSummaryLayout.COL_LT, values.matLtDays(pn), theme.bodyMergeTop, theme.bodyQty);
        if (combinedInventory) {
            putQty(sheet, row, BnSummaryLayout.COL_STK, values.summaryStockQtyCombined(mat.materialNo), theme);
            putQty(sheet, row, BnSummaryLayout.COL_PRPO, values.summaryPrPoCombined(mat.materialNo), theme);
            putQty(sheet, row, BnSummaryLayout.COL_PO, values.summaryPoExecCombined(mat.materialNo), theme);
        } else {
            putQty(sheet, row, BnSummaryLayout.COL_STK, values.summaryStockQty(pn), theme);
            putQty(sheet, row, BnSummaryLayout.COL_PRPO, values.summaryPrPo(pn), theme);
            putQty(sheet, row, BnSummaryLayout.COL_PO, values.summaryPoExec(pn), theme);
        }
    }

    private static void writeModelParentCols(Sheet sheet, BnSummarySheetTheme theme, BnExportContext.MaterialBlock mat,
                                             BnIntegrateValues values, int row) {
        BnExportCells.value(sheet, row, BnSummaryLayout.COL_PARENT,
                mat.parentPn.isEmpty() ? null : mat.parentPn, theme.body, theme.bodyQty);
        BnExportCells.value(sheet, row, BnSummaryLayout.COL_PARENT_STK,
                values.parentStockQty(mat.parentPn), theme.body, theme.bodyQty);
    }

    private void writeModelPair(Sheet sheet, BnExportContext ctx, BnIntegrateValues values,
                                BnDemandSummaryValues demandSummary, BnSummarySheetTheme theme,
                                BnExportContext.MaterialBlock mat, String model, String proc, String pn,
                                int blockFirst, int beforeRow) {
        int afterRow = beforeRow + 1;
        BigDecimal usageQty = resolveUsageQty(values, demandSummary, model, proc, pn);
        String version = resolveVersion(demandSummary, ctx, model, pn);
        String pnAddr = BnExcelRef.addr(BnSummaryLayout.COL_PN, blockFirst);
        String modelBeforeAddr = BnExcelRef.addr(BnSummaryLayout.COL_MODEL, beforeRow);
        String modelAfterAddr = BnExcelRef.addr(BnSummaryLayout.COL_MODEL, afterRow);

        BnExportCells.value(sheet, beforeRow, BnSummaryLayout.COL_MODEL, model, theme.body, theme.bodyQty);
        BnExportCells.qty(sheet, beforeRow, BnSummaryLayout.COL_QTY, usageQty, theme.bodyQty);
        BnExportCells.value(sheet, beforeRow, BnSummaryLayout.COL_ROW_TYPE,
                BnSummaryLayout.ALLOC_BEFORE, theme.body, theme.bodyQty);
        BnExportCells.formula(sheet, beforeRow, BnSummaryLayout.COL_OVER,
                BnSummaryFormulaBuilder.modelScrapFactor(ctx, modelBeforeAddr, pnAddr), theme.bodyPct);
        writeModelParentCols(sheet, theme, mat, values, beforeRow);

        BnExportCells.value(sheet, afterRow, BnSummaryLayout.COL_MODEL, model, theme.body, theme.bodyQty);
        BnExportCells.formula(sheet, afterRow, BnSummaryLayout.COL_OVER,
                BnSummaryFormulaBuilder.modelScrapFactor(ctx, modelAfterAddr, pnAddr), theme.bodyPct);
        BnExportCells.qty(sheet, afterRow, BnSummaryLayout.COL_QTY, usageQty, theme.bodyQty);
        BnExportCells.value(sheet, afterRow, BnSummaryLayout.COL_ROW_TYPE,
                BnSummaryLayout.ALLOC_AFTER, theme.body, theme.bodyQty);
        writeModelParentCols(sheet, theme, mat, values, afterRow);

        for (int w = 1; w <= ctx.weekCount(); w++) {
            int outCol = BnSummaryLayout.COL_WEEK_START + w - 1;
            String periodLabel = ctx.periodLabels().get(w - 1);
            BigDecimal beforeQty = demandSummary.qty(
                    BnDemandSummaryValues.GROUP_OPTICAL_DP, model, pn, version, periodLabel);
            BigDecimal afterQty = demandSummary.qty(
                    BnDemandSummaryValues.GROUP_BN_ALLOC, model, pn, version, periodLabel);
            BnExportCells.qty(sheet, beforeRow, outCol, beforeQty, theme.weekPlain);
            BnExportCells.qty(sheet, afterRow, outCol, afterQty, theme.weekPlain);
        }
        paintModelDetailRow(sheet, theme, beforeRow);
        paintModelDetailRow(sheet, theme, afterRow);
    }

    private void writeOtherSummaryPair(Sheet sheet, BnExportContext ctx, BnSummarySheetTheme theme,
                                       int otherBefore, int otherAfter, int detailStart, int otherCount) {
        BnExportCells.value(sheet, otherBefore, BnSummaryLayout.COL_MODEL,
                BnSummaryFormulaBuilder.OTHER_MODEL_LABEL, theme.body, theme.bodyQty);
        BnExportCells.value(sheet, otherBefore, BnSummaryLayout.COL_ROW_TYPE,
                BnSummaryLayout.ALLOC_BEFORE, theme.body, theme.bodyQty);
        BnExportCells.value(sheet, otherAfter, BnSummaryLayout.COL_MODEL,
                BnSummaryFormulaBuilder.OTHER_MODEL_LABEL, theme.body, theme.bodyQty);
        BnExportCells.value(sheet, otherAfter, BnSummaryLayout.COL_ROW_TYPE,
                BnSummaryLayout.ALLOC_AFTER, theme.body, theme.bodyQty);
        for (int w = 1; w <= ctx.weekCount(); w++) {
            int outCol = BnSummaryLayout.COL_WEEK_START + w - 1;
            BnExportCells.formula(sheet, otherBefore, outCol,
                    BnSummaryFormulaBuilder.sumOtherModelWeeks(outCol, detailStart, otherCount, true),
                    theme.weekPlain);
            BnExportCells.formula(sheet, otherAfter, outCol,
                    BnSummaryFormulaBuilder.sumOtherModelWeeks(outCol, detailStart, otherCount, false),
                    theme.weekPlain);
        }
        paintModelDetailRow(sheet, theme, otherBefore);
        paintModelDetailRow(sheet, theme, otherAfter);
    }

    private void writeAggregateLabelRows(Sheet sheet, BnSummarySheetTheme theme, int blockFirst, int pnHeaderRows,
                                         int planCount, int otherCount, String pn) {
        int totalBefore = BnSummaryLayout.totalDemandBeforeRow(blockFirst, pnHeaderRows, planCount, otherCount);
        int totalAfter = BnSummaryLayout.totalDemandAfterRow(blockFirst, pnHeaderRows, planCount, otherCount);
        int arrival = BnSummaryLayout.arrivalRow(blockFirst, pnHeaderRows, planCount, otherCount);
        int gapBefore = BnSummaryLayout.totalGapBeforeRow(blockFirst, pnHeaderRows, planCount, otherCount);
        int gapAfter = BnSummaryLayout.totalGapAfterRow(blockFirst, pnHeaderRows, planCount, otherCount);
        int ordBefore = BnSummaryLayout.orderGapBeforeRow(blockFirst, pnHeaderRows, planCount, otherCount);
        int ordAfter = BnSummaryLayout.orderGapAfterRow(blockFirst, pnHeaderRows, planCount, otherCount);

        BnExportCells.value(sheet, totalBefore, BnSummaryLayout.COL_MODEL, BnSummaryLayout.TOTAL_DEMAND,
                theme.body, theme.bodyQty);
        BnExportCells.value(sheet, totalBefore, BnSummaryLayout.COL_ROW_TYPE, BnSummaryLayout.ALLOC_BEFORE,
                theme.body, theme.bodyQty);
        BnExportCells.value(sheet, totalAfter, BnSummaryLayout.COL_MODEL, BnSummaryLayout.TOTAL_DEMAND,
                theme.body, theme.bodyQty);
        BnExportCells.value(sheet, totalAfter, BnSummaryLayout.COL_ROW_TYPE, BnSummaryLayout.ALLOC_AFTER,
                theme.body, theme.bodyQty);
        BnExportCells.value(sheet, arrival, BnSummaryLayout.COL_MODEL,
                BnSummaryLayout.ARRIVAL_PREFIX + pn, theme.body, theme.bodyQty);
        BnExportCells.value(sheet, gapBefore, BnSummaryLayout.COL_MODEL, BnSummaryLayout.TOTAL_GAP,
                theme.body, theme.bodyQty);
        BnExportCells.value(sheet, gapBefore, BnSummaryLayout.COL_ROW_TYPE, BnSummaryLayout.ALLOC_BEFORE,
                theme.body, theme.bodyQty);
        BnExportCells.value(sheet, gapAfter, BnSummaryLayout.COL_MODEL, BnSummaryLayout.TOTAL_GAP,
                theme.body, theme.bodyQty);
        BnExportCells.value(sheet, gapAfter, BnSummaryLayout.COL_ROW_TYPE, BnSummaryLayout.ALLOC_AFTER,
                theme.body, theme.bodyQty);
        BnExportCells.value(sheet, ordBefore, BnSummaryLayout.COL_MODEL, BnSummaryLayout.ORDER_GAP,
                theme.body, theme.bodyQty);
        BnExportCells.value(sheet, ordBefore, BnSummaryLayout.COL_ROW_TYPE, BnSummaryLayout.ALLOC_BEFORE,
                theme.body, theme.bodyQty);
        BnExportCells.value(sheet, ordAfter, BnSummaryLayout.COL_MODEL, BnSummaryLayout.ORDER_GAP,
                theme.body, theme.bodyQty);
        BnExportCells.value(sheet, ordAfter, BnSummaryLayout.COL_ROW_TYPE, BnSummaryLayout.ALLOC_AFTER,
                theme.body, theme.bodyQty);
    }

    private static BigDecimal resolveUsageQty(BnIntegrateValues values, BnDemandSummaryValues demandSummary,
                                              String model, String proc, String pn) {
        BigDecimal qty = values.bomQty(model, proc, pn);
        if (qty != null && qty.compareTo(BigDecimal.ZERO) != 0) {
            return qty;
        }
        BigDecimal dsQty = demandSummary.qtyBomFor(model, pn);
        return dsQty == null ? BigDecimal.ZERO : dsQty;
    }

    private static String resolveVersion(BnDemandSummaryValues demandSummary, BnExportContext ctx,
                                         String model, String pn) {
        String version = demandSummary.versionFor(model, pn);
        if (!version.isEmpty()) {
            return version;
        }
        return ctx.versionForModelMaterial(model, pn);
    }

    private static void putQty(Sheet sheet, int row, int col, BigDecimal val, BnSummarySheetTheme theme) {
        BnExportCells.value(sheet, row, col, val, theme.colBorderOnlyTop, theme.colBorderOnlyQtyTop);
    }

    /**
     * 筛选合并前复制首行身份列；大替代组跳过料号列合并，并在业务行竖排各替代料号。
     */
    private static void repeatIdentityColumnsForMerge(Sheet sheet, BnIntegrateValues values, int blockFirst,
                                                    int blockEnd, boolean altGroupSiblings, List<String> altMembers,
                                                    BnSummarySheetTheme theme, int planCount, int otherCount) {
        if (altGroupSiblings) {
            BnFilterableMerge.repeatColumns(sheet, blockFirst, blockEnd,
                    BnSummaryLayout.COL_TYPE, BnSummaryLayout.COL_PROC);
            BnFilterableMerge.repeatColumns(sheet, blockFirst, blockEnd,
                    BnSummaryLayout.COL_VER, BnSummaryLayout.COL_LT);
            placeAltGroupPns(sheet, values, blockFirst, planCount, otherCount, altMembers, theme);
            return;
        }
        BnFilterableMerge.repeatColumns(sheet, blockFirst, blockEnd,
                BnSummaryLayout.COL_TYPE, BnSummaryLayout.COL_PO);
    }

    /** 料号与库存/PRPO/PO 写在 slot 行，与分机种 Sheet 对齐。 */
    private static void placeAltGroupPns(Sheet sheet, BnIntegrateValues values, int blockFirst, int planCount,
                                         int otherDetailCount, List<String> altMembers, BnSummarySheetTheme theme) {
        if (altMembers == null || altMembers.isEmpty()) {
            return;
        }
        List<Integer> slots = BnSummaryLayout.altPnRowSlots(blockFirst, planCount, otherDetailCount);
        for (int i = 0; i < altMembers.size() && i < slots.size(); i++) {
            String pn = altMembers.get(i);
            int row = slots.get(i);
            BnExportCells.value(sheet, row, BnSummaryLayout.COL_PN, pn, theme.bodyMergeTop, theme.bodyQty);
            putQty(sheet, row, BnSummaryLayout.COL_STK, values.summaryStockQty(pn), theme);
            putQty(sheet, row, BnSummaryLayout.COL_PRPO, values.summaryPrPo(pn), theme);
            putQty(sheet, row, BnSummaryLayout.COL_PO, values.summaryPoExec(pn), theme);
        }
    }

    /** 合并机种列之前的料号/库存列（A~K）；备注/机种类型不参与合并。大替代组不合并料号列。 */
    private static void mergeIdentityColumns(Sheet sheet, int blockFirst, int blockEnd, boolean mergePn) {
        int first0 = blockFirst - 1;
        int last0 = blockEnd - 1;
        mergeIdentityColumnRange(sheet, first0, last0, BnSummaryLayout.COL_TYPE,
                mergePn ? BnSummaryLayout.COL_PO : BnSummaryLayout.COL_PROC);
        if (!mergePn) {
            mergeIdentityColumnRange(sheet, first0, last0, BnSummaryLayout.COL_VER, BnSummaryLayout.COL_LT);
        }
    }

    private static void mergeIdentityColumnRange(Sheet sheet, int first0, int last0, int colFrom, int colTo) {
        for (int c = colFrom; c <= colTo; c++) {
            sheet.addMergedRegion(new CellRangeAddress(first0, last0, c - 1, c - 1));
        }
    }

    /** 合并后重刷 A~K 首行：靠上、左对齐（内容只在首行）。 */
    private static void applyMergeTopAlign(Sheet sheet, int blockFirst, BnSummarySheetTheme theme) {
        for (int c = BnSummaryLayout.COL_TYPE; c <= BnSummaryLayout.COL_PO; c++) {
            Cell cell = ensureCell(sheet, blockFirst, c);
            cell.setCellStyle(c >= BnSummaryLayout.COL_STK ? theme.colBorderOnlyQtyTop : theme.bodyMergeTop);
        }
    }

    private static void paintModelDetailRow(Sheet sheet, BnSummarySheetTheme theme, int row) {
        for (int c = BnSummaryLayout.COL_MODEL; c <= BnSummaryLayout.COL_ROW_TYPE; c++) {
            Cell cell = ensureCell(sheet, row, c);
            if (c == BnSummaryLayout.COL_QTY || c == BnSummaryLayout.COL_PARENT_STK) {
                cell.setCellStyle(theme.bodyQty);
            } else if (c == BnSummaryLayout.COL_OVER) {
                cell.setCellStyle(theme.bodyPct);
            } else {
                cell.setCellStyle(theme.body);
            }
        }
    }

    private enum AggRowKind {
        TOTAL_DEMAND, ARRIVAL, TOTAL_GAP, ORDER_GAP
    }

    private static AggRowKind aggRowKind(int row, int totalBefore, int totalAfter, int arrival,
                                         int gapBefore, int gapAfter, int ordBefore, int ordAfter) {
        if (row == totalBefore || row == totalAfter) {
            return AggRowKind.TOTAL_DEMAND;
        }
        if (row == arrival) {
            return AggRowKind.ARRIVAL;
        }
        if (row == gapBefore || row == gapAfter) {
            return AggRowKind.TOTAL_GAP;
        }
        return AggRowKind.ORDER_GAP;
    }

    /** 汇总块周列底色（合并/注入公式后重刷，避免到料行被染成订单缺口绿等）。 */
    private static void paintAggregateWeekColumns(Sheet sheet, BnSummarySheetTheme theme, BnExportContext ctx,
                                                  int ltDays, int totalBefore, int totalAfter, int arrival,
                                                  int gapBefore, int gapAfter, int ordBefore, int ordAfter) {
        java.util.List<String> periodLabels = ctx.periodLabels();
        for (int w = 1; w <= ctx.weekCount(); w++) {
            int col = BnSummaryLayout.COL_WEEK_START + w - 1;
            applyWeekCellStyle(sheet, totalBefore, col, theme.weekTotalDemand);
            applyWeekCellStyle(sheet, totalAfter, col, theme.weekTotalDemand);
            applyWeekCellStyle(sheet, arrival, col, theme.weekArrival);
            applyWeekCellStyle(sheet, gapBefore, col, theme.weekGap);
            applyWeekCellStyle(sheet, gapAfter, col, theme.weekGap);
            CellStyle ordWeek = theme.weekOrderGapWeekCell(w - 1, ltDays, periodLabels);
            applyWeekCellStyle(sheet, ordBefore, col, ordWeek);
            applyWeekCellStyle(sheet, ordAfter, col, ordWeek);
        }
    }

    private static void applyWeekCellStyle(Sheet sheet, int row, int col, CellStyle style) {
        ensureCell(sheet, row, col).setCellStyle(style);
    }

    /** 汇总行底色从机种列起；用量~外协品不合并，仅留空+同色底。 */
    private static void paintAggregateRow(Sheet sheet, BnSummarySheetTheme theme, int row, AggRowKind kind) {
        CellStyle rowStyle = aggRowStyle(theme, kind);
        for (int c = BnSummaryLayout.COL_MODEL; c <= BnSummaryLayout.COL_ROW_TYPE; c++) {
            Cell cell = ensureCell(sheet, row, c);
            if (c >= BnSummaryLayout.COL_QTY && c <= BnSummaryLayout.COL_PARENT_STK) {
                cell.setBlank();
            }
            cell.setCellStyle(rowStyle);
        }
    }

    private static CellStyle aggRowStyle(BnSummarySheetTheme theme, AggRowKind kind) {
        switch (kind) {
            case TOTAL_DEMAND:
                return theme.aggTotalDemand;
            case ARRIVAL:
                return theme.aggArrival;
            case TOTAL_GAP:
                return theme.aggGap;
            case ORDER_GAP:
            default:
                return theme.aggOrderGap;
        }
    }

    private static Cell ensureCell(Sheet sheet, int layoutRow, int layoutCol) {
        Row row = sheet.getRow(layoutRow - 1);
        if (row == null) {
            row = sheet.createRow(layoutRow - 1);
        }
        Cell cell = row.getCell(layoutCol - 1);
        if (cell == null) {
            cell = row.createCell(layoutCol - 1);
        }
        return cell;
    }
}
