package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 机种分 sheet：投产计划机种 → 制程组 → BOM 料号块（值 + 公式登记）。
 * 瓶颈汇总：同一机种顺序扫 BOM 料号，按料号分块写值与公式。
 */
public final class BnIntegrateExporter {

    private final JdbcTemplate jdbcTemplate;

    public BnIntegrateExporter(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public int export(SXSSFWorkbook wb, BnExportStyles styles, String uploadUser) {
        return export(wb, styles, BnIntegrateExportData.load(jdbcTemplate, uploadUser));
    }

    public int export(SXSSFWorkbook wb, BnExportStyles styles, BnIntegrateExportData data) {
        BnExportContext ctx = data.ctx;
        BnIntegrateValues values = data.values;
        BnDemandSummaryValues demandSummary = data.demandSummary;
        BnPeriodQtyValues periodQty = data.periodQty;
        BnSheetExtraStore extras = data.extras;
        BnOutSheetTheme theme = BnOutSheetTheme.create(wb);

        Map<String, String> modelSheetNames = new LinkedHashMap<>();
        for (String model : ctx.models()) {
            String title = ctx.sheetTitleForModel(model);
            String base = title.isEmpty() ? BnExcelRef.sheetNameForModel(model) : BnExcelRef.sheetNameForModel(title);
            modelSheetNames.put(model, uniqueSheetName(wb, base));
        }

        new BnSummaryExporter().export(wb, ctx, values, demandSummary, periodQty);

        for (String model : ctx.models()) {
            String sheetName = modelSheetNames.get(model);
            writeModelSheet(wb, ctx, values, demandSummary, periodQty, extras, theme, model, sheetName);
        }
        return ctx.weekCount();
    }

    private void writeModelSheet(SXSSFWorkbook wb, BnExportContext ctx, BnIntegrateValues values,
                                 BnDemandSummaryValues demandSummary, BnPeriodQtyValues periodQty,
                                 BnSheetExtraStore extras, BnOutSheetTheme theme,
                                 String modelKey, String sheetName) {
        Sheet sheet = wb.createSheet(sheetName);
        BnExportSession.registerModelOutputSheet(sheetName);
        BnOutSheetTheme.applyLayout(sheet, ctx.weekCount());
        writeOutputHeaders(sheet, ctx, theme);
        BnModelSheetColumns userCols = BnModelSheetColumns.fromHeaderRow(sheet);
        stampModelSheet(sheet, modelKey, theme);
        int baseRow = BnOutLayout.ROW_DATA_START;
        List<BnExportContext.MaterialBlock> materials = ctx.materialsForModel(modelKey);
        if (materials.isEmpty()) {
            applyOutlines(sheet, extras.outlines(sheetName));
            BnExportAutoFilter.apply(sheet, BnOutLayout.ROW_HDR, BnOutLayout.ROW_HDR,
                    BnOutLayout.COL_RISK, BnOutLayout.periodEndCol(ctx.weekCount()));
            return;
        }
        Map<String, List<BnExportContext.MaterialBlock>> byProc = groupByPlanProc(materials);
        for (String planProc : fullProcOrder(ctx, modelKey, byProc)) {
            int groupHdrRow = baseRow;
            writeProcGroupHeader(sheet, ctx, theme, modelKey, planProc, groupHdrRow);
            baseRow += BnOutLayout.GROUP_HDR_ROWS;
            List<BnExportContext.MaterialBlock> blocks = byProc.get(planProc);
            if (blocks == null || blocks.isEmpty()) {
                continue;
            }
            BnExportContext.PlanRow plan = ctx.planRow(modelKey, planProc);
            String factory = plan == null ? "" : plan.factory;
            Set<String> seenAltGroup = new LinkedHashSet<>();
            for (BnExportContext.MaterialBlock mat : blocks) {
                if (!seenAltGroup.add(values.altGroupExportKey(mat.materialNo))) {
                    continue;
                }
                writeMaterialBlock(sheet, ctx, values, demandSummary, periodQty, extras, theme, sheetName, modelKey,
                        planProc, factory, groupHdrRow, baseRow, mat, userCols);
                baseRow += BnOutLayout.BLOCK_SIZE;
            }
        }
        applyOutlines(sheet, extras.outlines(sheetName));
        BnExportAutoFilter.apply(sheet, BnOutLayout.ROW_HDR, baseRow - 1,
                BnOutLayout.COL_RISK, BnOutLayout.periodEndCol(ctx.weekCount()));
    }

    private void writeProcGroupHeader(Sheet sheet, BnExportContext ctx, BnOutSheetTheme theme,
                                      String modelKey, String planProc, int targetRow) {
        String displayProc = displayPlanProc(ctx, modelKey, planProc);
        int tailEnd = BnOutLayout.tailEndCol(ctx.weekCount());
        clearProcGroupMetaColumns(sheet, targetRow);
        paintRowStyle(sheet, targetRow, BnOutLayout.COL_RISK, tailEnd, theme.pcbaRow);
        BnExportCells.value(sheet, targetRow, BnOutLayout.COL_ITEM, displayProc, theme.pcbaRow, theme.pcbaRow);

        BnExportContext.PlanRow plan = ctx.planRow(modelKey, planProc);
        int planExcelRow = plan == null ? BnSourceCols.PLAN_DATA_START : plan.excelRow;
        for (int w = 1; w <= ctx.weekCount(); w++) {
            int outCol = BnOutLayout.COL_WEEK_START + w - 1;
            BnExportCells.formula(sheet, targetRow, outCol,
                    BnFormulaBuilder.planWeekRef(ctx, planExcelRow, w), theme.pcbaRow);
        }
        BnOutSheetTheme.setBlockRowHeights(sheet, targetRow);
    }

    /** 组头制程名：以投产计划提取行为准（PCBA / COC / CB …）。 */
    private static String displayPlanProc(BnExportContext ctx, String modelKey, String planProc) {
        BnExportContext.PlanRow plan = ctx.planRow(modelKey, planProc);
        if (plan != null && !plan.processStage.isEmpty()) {
            return BnOutLayout.resolvePlanProc(plan.processStage);
        }
        return BnOutLayout.resolvePlanProc(planProc);
    }

    /** 制程组头仅保留「项目」制程名 + 周列公式，元数据列留空。 */
    private static void clearProcGroupMetaColumns(Sheet sheet, int targetRow) {
        for (int c = BnOutLayout.COL_SHARED; c <= BnOutLayout.COL_QTY; c++) {
            if (c == BnOutLayout.COL_ITEM) {
                continue;
            }
            ensureCell(sheet, targetRow, c).setBlank();
        }
    }

    private void writeMaterialBlock(Sheet sheet, BnExportContext ctx, BnIntegrateValues values,
                                    BnDemandSummaryValues demandSummary, BnPeriodQtyValues periodQty,
                                    BnSheetExtraStore extras, BnOutSheetTheme theme,
                                    String sheetName, String modelKey, String planProc, String factory,
                                    int groupHdrRow, int baseRow, BnExportContext.MaterialBlock mat,
                                    BnModelSheetColumns userCols) {
        int mainRow = baseRow;
        int otherRow = baseRow + 1;
        int arrRow = baseRow + 2;
        int prodRow = baseRow + 3;
        int ordRow = baseRow + 4;
        writeBlockLabels(sheet, theme, baseRow);
        paintMaterialBlock(sheet, theme, baseRow, ctx.weekCount());

        List<String> altMembers = values.altGroupMembers(mat.materialNo);
        boolean altGroupSiblings = values.hasAltGroupSiblings(mat.materialNo);
        if (!altGroupSiblings) {
            BnExportCells.value(sheet, mainRow, BnOutLayout.COL_PN, mat.materialNo,
                    theme.metaText, theme.metaQty);
        }
        BnExportCells.value(sheet, mainRow, BnOutLayout.COL_ITEM, modelKey, theme.metaText, theme.metaQty);
        writeMetaValuesForPn(sheet, ctx, values, theme, modelKey, planProc, mainRow, mat, mat.materialNo, true);
        if (!altGroupSiblings) {
            writeStockValues(sheet, values, theme, modelKey, mainRow, mat.materialNo, factory, true);
        }

        String pnAddr = BnExcelRef.addr(BnOutLayout.COL_PN, mainRow);
        String modelAddr = BnExcelRef.addr(BnOutLayout.COL_ITEM, mainRow);
        BnExportCells.value(sheet, mainRow, BnOutLayout.COL_SHARED,
                sharedUsageLabel(demandSummary, mat.materialNo, modelKey), theme.metaText, theme.metaQty);
        int tailStart = BnOutLayout.tailStartCol(ctx.weekCount());

        int ltDays = BnMaterialLt.resolveDays(values, mat.materialNo, altMembers);
        java.util.List<String> periodLabels = ctx.periodLabels();
        for (int w = 1; w <= ctx.weekCount(); w++) {
            int outCol = BnOutLayout.COL_WEEK_START + w - 1;
            BnExportCells.formula(sheet, mainRow, outCol,
                    BnFormulaBuilder.mainWeekQty(groupHdrRow, mainRow, outCol), theme.weekFormula);
            BnExportCells.formula(sheet, otherRow, outCol,
                    BnFormulaBuilder.rdOtherWeekForMaterial(ctx, outCol, mainRow, modelAddr, altGroupSiblings,
                            altMembers), theme.weekFormula);
            BnExportCells.formula(sheet, arrRow, outCol,
                    BnFormulaBuilder.arrivalWeekForModelBlock(mainRow, outCol, ctx.weekCount(), BnOutLayout.COL_PN,
                            BnOutLayout.ROW_HDR, altGroupSiblings, altMembers),
                    theme.weekFormula);
            BnExportCells.formula(sheet, prodRow, outCol,
                    BnFormulaBuilder.gapProdCumulative(mainRow, otherRow, arrRow, ordRow, outCol, factory),
                    theme.weekGap);
            BnExportCells.formula(sheet, ordRow, outCol,
                    BnFormulaBuilder.gapOrdCumulative(mainRow, otherRow, arrRow, ordRow, outCol, factory),
                    theme.weekOrdGapWeekCell(w - 1, ltDays, periodLabels));
        }
        writeBlockTailFormulas(sheet, ctx, theme, mainRow, otherRow, ordRow, pnAddr, tailStart);
        int blockEnd = baseRow + BnOutLayout.BLOCK_SIZE - 1;
        boolean mergePn = !altGroupSiblings;
        BigDecimal bomQty = values.bomQty(modelKey, planProc, mat.materialNo);
        BigDecimal overIssue = values.resolveScrapNumeric(modelKey, planProc, mat.materialNo);
        BnExportContext.PlanRow plan = ctx.planRow(modelKey, planProc);
        String planStage = plan == null ? planProc : plan.processStage;
        int planExcelRow = plan == null ? 0 : plan.excelRow;
        // A 列风险：Java 预计算（BnModelGapCalculator），与订单缺口公式同构，不 POI evaluate
        Map<String, BigDecimal> gapByPeriod = BnModelGapCalculator.orderGapByPeriod(
                values, periodQty, demandSummary, modelKey, planStage, planExcelRow, factory, mat.materialNo,
                bomQty, overIssue, periodLabels, altMembers, altGroupSiblings);
        String risk = BnRiskEvaluator.evaluate(periodLabels, gapByPeriod, ltDays);
        repeatMetaColumnsForMerge(sheet, baseRow, blockEnd, altGroupSiblings);
        BnFilterableMerge.repeatColumns(sheet, baseRow, blockEnd, tailStart, tailStart + 8);
        writeBlockUserExtras(sheet, extras, theme, sheetName, baseRow, mat.materialNo, userCols);
        if (altGroupSiblings) {
            writeAltGroupPns(sheet, baseRow, arrRow, altMembers, theme);
            writeAltGroupStocks(sheet, values, theme, modelKey, baseRow, arrRow, altMembers, factory);
        }
        BnModelBlockMerger.apply(sheet, baseRow, altGroupSiblings, ctx.weekCount());
        BnModelBlockBorderPainter.paintBlock(sheet, baseRow, blockEnd, theme, risk, mergePn, tailStart);
        if (risk != null && !risk.isEmpty()) {
            BnFilterableMerge.repeatColumns(sheet, baseRow, blockEnd, BnOutLayout.COL_RISK, BnOutLayout.COL_RISK);
        }
        reapplyTailFormulaStyles(sheet, mainRow, tailStart, theme);
        reapplyOrderGapWeekStyles(sheet, theme, ordRow, ctx.weekCount(), ltDays, periodLabels);
    }

    /** 料号块固定 5 行：备注/下单备注按 Sheet+料号+块内行 1~5 回写。 */
    private static void writeBlockUserExtras(Sheet sheet, BnSheetExtraStore extras, BnOutSheetTheme theme,
                                             String sheetName, int baseRow, String defaultPn,
                                             BnModelSheetColumns userCols) {
        int blockEnd = baseRow + BnOutLayout.BLOCK_SIZE - 1;
        for (int row = baseRow; row <= blockEnd; row++) {
            int blockLine = row - baseRow + 1;
            String remark = extras.remark(sheetName, defaultPn, blockLine, row);
            if (!remark.isEmpty() && userCols.remarkCol > 0) {
                BnExportCells.value(sheet, row, userCols.remarkCol, remark, theme.metaText, theme.metaQty);
            }
            String orderNote = extras.supplierRemark(sheetName, defaultPn, blockLine, row);
            if (!orderNote.isEmpty() && userCols.orderNoteCol > 0) {
                BnExportCells.value(sheet, row, userCols.orderNoteCol, orderNote, theme.metaText, theme.metaQty);
            }
        }
    }

    private static String extraLookupPn(int row, int baseRow, String defaultPn, boolean altGroupSiblings,
                                        List<String> altMembers) {
        if (!altGroupSiblings || altMembers == null || altMembers.isEmpty()) {
            return defaultPn;
        }
        int idx = row - baseRow;
        if (idx >= 0 && idx < altMembers.size()) {
            return altMembers.get(idx);
        }
        return defaultPn;
    }

    /** 边框绘制会覆盖尾部列样式，公式格再套回缺料天数/L/T 比例等专用格式。 */
    private static void reapplyOrderGapWeekStyles(Sheet sheet, BnOutSheetTheme theme, int ordRow, int weekCount,
                                                  int ltDays, java.util.List<String> periodLabels) {
        for (int w = 1; w <= weekCount; w++) {
            int outCol = BnOutLayout.COL_WEEK_START + w - 1;
            ensureCell(sheet, ordRow, outCol)
                    .setCellStyle(theme.weekOrdGapWeekCell(w - 1, ltDays, periodLabels));
        }
    }

    private static void reapplyTailFormulaStyles(Sheet sheet, int mainRow, int tailStart, BnOutSheetTheme theme) {
        BnExportCells.cellAt(sheet, mainRow, tailStart).setCellStyle(theme.metaMergeTopGapDays);
        BnExportCells.cellAt(sheet, mainRow, tailStart + 6).setCellStyle(theme.metaMergeTop);
        BnExportCells.cellAt(sheet, mainRow, tailStart + 8).setCellStyle(theme.metaMergeTopLtRatio);
    }

    private static void writeBlockTailFormulas(Sheet sheet, BnExportContext ctx, BnOutSheetTheme theme,
                                               int mainRow, int otherRow, int ordRow, String pnAddr, int tailStart) {
        int weekCount = ctx.weekCount();
        tailFormula(sheet, mainRow, tailStart,
                BnTailFormulaBuilder.gapDays(mainRow, ordRow, weekCount), theme.metaGapDays, 0);
        BnExportCells.formula(sheet, mainRow, tailStart + 1,
                BnFormulaBuilder.matLookup(ctx, BnSourceCols.MAT_MIN_PACK, pnAddr, "\"\""), theme.metaQty);
        tailFormula(sheet, mainRow, tailStart + 2,
                BnTailFormulaBuilder.projLtDemand(mainRow, otherRow, weekCount), theme.metaQty, 2);
        tailFormula(sheet, mainRow, tailStart + 3,
                BnTailFormulaBuilder.totalLtDemand(mainRow, otherRow, weekCount), theme.metaQty, 3);
        String projLtAddr = BnExcelRef.addr(tailStart + 2, mainRow);
        String totalLtAddr = BnExcelRef.addr(tailStart + 3, mainRow);
        tailFormula(sheet, mainRow, tailStart + 4,
                BnTailFormulaBuilder.replCalc(mainRow, ordRow, projLtAddr), theme.metaQty, 4);
        tailFormula(sheet, mainRow, tailStart + 5,
                BnTailFormulaBuilder.replCalc(mainRow, ordRow, totalLtAddr), theme.metaQty, 5);
        String projReplAddr = BnExcelRef.addr(tailStart + 4, mainRow);
        String totalReplAddr = BnExcelRef.addr(tailStart + 5, mainRow);
        String moqAddr = BnExcelRef.addr(tailStart + 1, mainRow);
        tailFormula(sheet, mainRow, tailStart + 6,
                BnTailFormulaBuilder.replenQty(projReplAddr, totalReplAddr, moqAddr, projLtAddr), theme.metaText, 6);
        BnExportCells.formula(sheet, mainRow, tailStart + 7,
                BnTailFormulaBuilder.stockKitQty(mainRow, ordRow), theme.metaQty);
        BnExportCells.formula(sheet, mainRow, tailStart + 8,
                BnTailFormulaBuilder.ltRatio(projLtAddr, totalLtAddr), theme.metaLtRatio);
    }

    private static void tailFormula(Sheet sheet, int mainRow, int col, String formula, CellStyle style, int tailOffset) {
        BnExportCells.formula(sheet, mainRow, col, formula, style, BnTailFormulaBuilder.isArrayTailColumn(tailOffset));
    }

    private void writeMetaValuesForPn(Sheet sheet, BnExportContext ctx, BnIntegrateValues values, BnOutSheetTheme theme,
                                      String modelKey, String planProc, int row,
                                      BnExportContext.MaterialBlock mat, String pn, boolean writeUsageQty) {
        String partType = pn.equals(mat.materialNo) ? mat.partType : values.bomPartType(modelKey, planProc, pn);
        String version = pn.equals(mat.materialNo) ? mat.versionRev : values.bomVersionRev(modelKey, planProc, pn);
        String desc = pn.equals(mat.materialNo) ? mat.description : values.bomDescription(modelKey, planProc, pn);
        BnExportCells.value(sheet, row, BnOutLayout.COL_CATEGORY,
                partType.isEmpty() ? null : partType, theme.metaText, theme.metaQty);
        BnExportCells.value(sheet, row, BnOutLayout.COL_BUY, values.matBuy(pn), theme.metaText, theme.metaQty);
        BnExportCells.value(sheet, row, BnOutLayout.COL_VER, version.isEmpty() ? null : version,
                theme.metaText, theme.metaQty);
        BnExportCells.value(sheet, row, BnOutLayout.COL_DESC, desc.isEmpty() ? null : desc,
                theme.metaText, theme.metaQty);
        String supp = values.bomSupplier(modelKey, planProc, pn);
        BnExportCells.value(sheet, row, BnOutLayout.COL_SUPP, supp.isEmpty() ? null : supp,
                theme.metaText, theme.metaQty);
        BnExportCells.formula(sheet, row, BnOutLayout.COL_LT,
                BnFormulaBuilder.matLt(ctx, BnExcelRef.addr(BnOutLayout.COL_PN, row)), theme.metaQty);
        BnExportCells.formula(sheet, row, BnOutLayout.COL_OVER_ISSUE,
                BnFormulaBuilder.matScrapFactor(ctx, BnExcelRef.addr(BnOutLayout.COL_PN, row)), theme.metaPct);
        if (writeUsageQty) {
            BnExportCells.value(sheet, row, BnOutLayout.COL_QTY,
                    values.bomQty(modelKey, planProc, pn), theme.metaText, theme.metaQty);
        }
    }

    private void writeStockValues(Sheet sheet, BnIntegrateValues values, BnOutSheetTheme theme,
                                  String modelKey, int row, String pn, String factory,
                                  boolean combineAltGroupInventory) {
        if (combineAltGroupInventory && values.hasAltGroupSiblings(pn)) {
            putStock(sheet, row, BnOutLayout.COL_RD_STK,
                    values.stockRdStk(modelKey, pn, BnOutLayout.STK_FAC_1000), theme);
            putStock(sheet, row, BnOutLayout.COL_RD_STK_M2000,
                    values.stockRdStk(modelKey, pn, BnOutLayout.STK_FAC_2000), theme);
            putStock(sheet, row, BnOutLayout.COL_RD_STK_M5000,
                    values.stockRdStk(modelKey, pn, BnOutLayout.STK_FAC_5000), theme);
            putStock(sheet, row, BnOutLayout.COL_RD_OPEN, values.stockOpoAll(modelKey, pn), theme);
            putStock(sheet, row, BnOutLayout.COL_RD_OPR, values.stockRdOprAll(modelKey, pn), theme);
            return;
        }
        putStock(sheet, row, BnOutLayout.COL_RD_STK,
                values.stockRdStkLine(pn, BnOutLayout.STK_FAC_1000), theme);
        putStock(sheet, row, BnOutLayout.COL_RD_STK_M2000,
                values.stockRdStkLine(pn, BnOutLayout.STK_FAC_2000), theme);
        putStock(sheet, row, BnOutLayout.COL_RD_STK_M5000,
                values.stockRdStkLine(pn, BnOutLayout.STK_FAC_5000), theme);
        putStock(sheet, row, BnOutLayout.COL_RD_OPEN, values.stockOpoLine(modelKey, pn), theme);
        putStock(sheet, row, BnOutLayout.COL_RD_OPR, values.stockRdOprLine(modelKey, pn), theme);
    }

    private static void putStock(Sheet sheet, int row, int col, BigDecimal val, BnOutSheetTheme theme) {
        BnExportCells.value(sheet, row, col, val, theme.metaText, theme.metaQty);
    }

    private void writeOutputHeaders(Sheet sheet, BnExportContext ctx, BnOutSheetTheme theme) {
        header(sheet, BnOutLayout.ROW_LT_DAYS, BnOutLayout.COL_RD_OPEN, "天数", theme);
        paintRowStyle(sheet, BnOutLayout.ROW_LT_DAYS, BnOutLayout.COL_RISK, BnOutLayout.COL_WEEK_START - 1, theme.header);

        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_RISK, "风险", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_REMARK, "备注", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_SHARED, "公用/专用", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_CATEGORY, "品类", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_RD_STK_M5000, "RD库存-5000", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_RD_STK_M2000, "RD库存-2000", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_RD_OPR, "RD OPR-总", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_BUY, "采购", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_PN, "BOM料号", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_VER, "版本", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_DESC, "描述", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_SUPP, "供应商", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_LT, "L/T", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_OVER_ISSUE, "超领", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_RD_STK, "RD库存-1000", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_RD_OPEN, "RD未清-总", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_ITEM, "项目", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_QTY, "用量", theme);

        String[] tailHeaders = {
                BnTailHeaders.GAP_DAYS,
                BnTailHeaders.MOQ,
                BnTailHeaders.PROJ_LT,
                BnTailHeaders.TOTAL_LT,
                BnTailHeaders.PROJ_REPL,
                BnTailHeaders.TOTAL_REPL,
                BnTailHeaders.REPLEN_QTY,
                BnTailHeaders.STOCK_KIT,
                BnTailHeaders.LT_RATIO,
                BnTailHeaders.ORDER_NOTE
        };
        int tailStart = BnOutLayout.tailStartCol(ctx.weekCount());
        for (int i = 0; i < tailHeaders.length; i++) {
            header(sheet, BnOutLayout.ROW_HDR, tailStart + i, tailHeaders[i], theme);
        }
        paintRowStyle(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_RISK,
                BnOutLayout.tailEndCol(ctx.weekCount()), theme.header);

        for (int w = 1; w <= ctx.weekCount(); w++) {
            int outCol = BnOutLayout.COL_WEEK_START + w - 1;
            String label = ctx.periodLabels().get(w - 1);
            if (BnPeriodUtil.isMonthLabel(label)) {
                BnExportCells.periodHeader(sheet, BnOutLayout.ROW_HDR, outCol, label, null,
                        theme.header, theme.monthHeader);
            } else {
                BnExportCells.header(sheet, BnOutLayout.ROW_HDR, outCol,
                        BnPeriodUtil.exportRangeLabel(label), theme.header);
            }
        }

        BnWeekDaysRowWriter.writeFormulas(sheet, BnOutLayout.COL_WEEK_START, BnOutLayout.ROW_HDR,
                BnOutLayout.ROW_LT_DAYS, ctx.weekCount(), theme.metaQty);
        BnOutSheetTheme.applyHeaderRowHeights(sheet);
        BnExportFreeze.modelOutput(sheet);
    }

    private static void header(Sheet sheet, int row, int col, String text, BnOutSheetTheme theme) {
        BnExportCells.header(sheet, row, col, text, theme.header);
    }

    /**
     * 筛选合并前复制首行元数据（采购/描述/L/T 等）。
     * RD 库存与 OPR 列不参与复制：gapOrd/gapProd 对 main..ord 五行 SUM，复制会导致五倍。
     */
    private static void repeatMetaColumnsForMerge(Sheet sheet, int baseRow, int blockEnd, boolean altGroupSiblings) {
        BnFilterableMerge.repeatColumns(sheet, baseRow, blockEnd,
                BnOutLayout.COL_SHARED, BnOutLayout.COL_CATEGORY);
        BnFilterableMerge.repeatColumns(sheet, baseRow, blockEnd,
                BnOutLayout.COL_BUY, BnOutLayout.COL_OVER_ISSUE);
    }

    /** 机型/其他机种/到料行：各替代料一行库存（不合并成合计）。 */
    private void writeAltGroupStocks(Sheet sheet, BnIntegrateValues values, BnOutSheetTheme theme,
                                     String modelKey, int baseRow, int arrRow, List<String> altMembers,
                                     String factory) {
        for (int row = baseRow; row <= arrRow; row++) {
            int idx = row - baseRow;
            if (idx >= altMembers.size()) {
                break;
            }
            writeStockValues(sheet, values, theme, modelKey, row, altMembers.get(idx), factory, false);
        }
    }

    /** 机型/其他机种/到料三行各占一个料号；投产缺口、订单缺口行留空。 */
    private static void writeAltGroupPns(Sheet sheet, int baseRow, int arrRow, List<String> altMembers,
                                         BnOutSheetTheme theme) {
        int blockEnd = baseRow + BnOutLayout.BLOCK_SIZE - 1;
        for (int row = baseRow; row <= arrRow; row++) {
            int idx = row - baseRow;
            String pn = idx < altMembers.size() ? altMembers.get(idx) : null;
            BnExportCells.value(sheet, row, BnOutLayout.COL_PN, pn, theme.metaText, theme.metaQty);
        }
        for (int row = arrRow + 1; row <= blockEnd; row++) {
            BnExportCells.value(sheet, row, BnOutLayout.COL_PN, null, theme.metaText, theme.metaQty);
        }
    }

    private static void writeBlockLabels(Sheet sheet, BnOutSheetTheme theme, int baseRow) {
        String[] labels = {"机型", "其他机种", "到料计划", "投产缺口", "订单缺口"};
        BnExportCells.value(sheet, baseRow, BnOutLayout.COL_ITEM, labels[0], theme.label, theme.metaQty);
        for (int i = 1; i < labels.length; i++) {
            BnExportCells.value(sheet, baseRow + i, BnOutLayout.COL_ITEM, labels[i], theme.label, theme.metaQty);
        }
    }

    private static void paintMaterialBlock(Sheet sheet, BnOutSheetTheme theme, int baseRow, int weekCount) {
        int blockEnd = baseRow + BnOutLayout.BLOCK_SIZE - 1;
        int tailEnd = BnOutLayout.tailEndCol(weekCount);
        for (int r = baseRow; r <= blockEnd; r++) {
            CellStyle rowStyle = r == blockEnd ? theme.weekOrdGapBeyondLt : theme.data;
            paintRowStyle(sheet, r, BnOutLayout.COL_RISK, BnOutLayout.COL_ITEM - 1, rowStyle);
            paintRowStyle(sheet, r, BnOutLayout.COL_QTY + 1, tailEnd, rowStyle);
            if (r == blockEnd) {
                ensureCell(sheet, r, BnOutLayout.COL_ITEM).setCellStyle(theme.weekOrdGap);
            }
        }
        paintStockCols(sheet, theme, baseRow, blockEnd);
        BnOutSheetTheme.setBlockRowHeights(sheet, baseRow);
    }

    private static void paintStockCols(Sheet sheet, BnOutSheetTheme theme, int row1, int row2) {
        int[] cols = {
                BnOutLayout.COL_RD_STK_M5000,
                BnOutLayout.COL_RD_STK_M2000,
                BnOutLayout.COL_RD_OPR,
                BnOutLayout.COL_RD_STK,
                BnOutLayout.COL_RD_OPEN
        };
        for (int r = row1; r <= row2; r++) {
            for (int c : cols) {
                ensureCell(sheet, r, c).setCellStyle(theme.metaQty);
            }
        }
    }

    private static void stampModelSheet(Sheet sheet, String modelKey, BnOutSheetTheme theme) {
        BnExportCells.value(sheet, 1, BnOutLayout.COL_MODEL_KEY, modelKey, theme.metaText, theme.metaQty);
        BnExportCells.value(sheet, 1, BnOutLayout.COL_MARKER, BnOutLayout.OUTPUT_MARKER, theme.metaText, theme.metaQty);
    }

    private static void paintRowStyle(Sheet sheet, int layoutRow, int col1, int col2, CellStyle style) {
        for (int c = col1; c <= col2; c++) {
            ensureCell(sheet, layoutRow, c).setCellStyle(style);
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

    private static Map<String, List<BnExportContext.MaterialBlock>> groupByPlanProc(
            List<BnExportContext.MaterialBlock> materials) {
        Map<String, List<BnExportContext.MaterialBlock>> map = new LinkedHashMap<>();
        for (BnExportContext.MaterialBlock m : materials) {
            String planProc = BnOutLayout.resolvePlanProc(m.processOrPcba);
            map.computeIfAbsent(planProc, k -> new ArrayList<>()).add(m);
        }
        return map;
    }

    /**
     * 制程顺序：先按投产计划提取顺序输出全部组头（PCBA/COC…），再补 BOM 中有、计划未列的制程。
     */
    private static List<String> fullProcOrder(BnExportContext ctx, String modelKey,
                                              Map<String, List<BnExportContext.MaterialBlock>> procItems) {
        List<String> out = new ArrayList<>();
        Set<String> added = new LinkedHashSet<>();
        for (String proc : ctx.planProcsInOrder(modelKey)) {
            if (added.add(proc)) {
                out.add(proc);
            }
        }
        for (String canon : BnOutLayout.canonPlanProcs()) {
            if (procItems.containsKey(canon) && added.add(canon)) {
                out.add(canon);
            }
        }
        for (String key : procItems.keySet()) {
            if (added.add(key)) {
                out.add(key);
            }
        }
        return out;
    }

    private static void applyOutlines(Sheet sheet, List<BnSheetExtraStore.OutlineGroup> groups) {
        for (BnSheetExtraStore.OutlineGroup g : groups) {
            if (g.endRow > g.startRow) {
                sheet.groupRow(g.startRow - 1, g.endRow - 1);
            }
        }
    }

    private static String sharedUsageLabel(BnDemandSummaryValues demandSummary, String pn, String modelKey) {
        for (String model : demandSummary.modelsForBomPn(pn)) {
            if (!modelKey.equals(model)) {
                return "公用";
            }
        }
        return "专用";
    }

    private static String uniqueSheetName(SXSSFWorkbook wb, String base) {
        Set<String> used = new LinkedHashSet<>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            used.add(wb.getSheetName(i));
        }
        return BnModelOutputSheetNames.uniqueAmong(used, base);
    }
}
