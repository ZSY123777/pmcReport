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
import java.util.function.Predicate;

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

    private static final Set<String> RISK_SUMMARY_LEVELS = Set.of(
            "紧急停线风险", "高风险预警", "潜在风险监控");

    public void export(SXSSFWorkbook wb, BnExportContext ctx, BnIntegrateValues values,
                       BnDemandSummaryValues demandSummary, BnPeriodQtyValues periodQty) {
        BnSummarySheetTheme theme = BnSummarySheetTheme.create(wb);
        Sheet detailSheet = wb.createSheet(BnSummaryLayout.SHEET);
        Sheet riskSheet = wb.createSheet(BnSummaryLayout.SHEET_RISK);
        initSummarySheet(detailSheet, ctx, theme);
        writeDemandScopeLabel(detailSheet, theme);
        initSummarySheet(riskSheet, ctx, theme);
        int rowDetail = BnSummaryLayout.ROW_DATA_START;
        int rowRisk = BnSummaryLayout.ROW_DATA_START;
        int lastDetailRow = BnSummaryLayout.ROW_DATA_START - 1;
        int lastRiskRow = BnSummaryLayout.ROW_DATA_START - 1;
        for (BnExportContext.MaterialBlock mat : ctx.distinctMaterialsByAltGroupInModelOrder(values)) {
            BnSummaryModelPartition partition = BnSummaryModelPartition.partition(ctx, demandSummary, mat.materialNo);
            if (partition.isEmpty()) {
                continue;
            }
            int pnHeaderRows = pnHeaderRowsForBlock(values, mat.materialNo, partition);
            int blockSize = BnSummaryLayout.blockSize(partition.planCount(), partition.otherCount(), pnHeaderRows);
            // 风险只算一次：原先 includeInRisk + 明细块 + 风险块各算一遍，大表极慢
            String risk = resolveBlockRisk(ctx, values, demandSummary, periodQty, mat, partition);
            writeMaterialBlock(detailSheet, ctx, values, demandSummary, periodQty, theme, mat, partition,
                    rowDetail, risk);
            lastDetailRow = rowDetail + blockSize - 1;
            rowDetail += blockSize;
            if (risk != null && RISK_SUMMARY_LEVELS.contains(risk)) {
                writeMaterialBlock(riskSheet, ctx, values, demandSummary, periodQty, theme, mat, partition,
                        rowRisk, risk);
                lastRiskRow = rowRisk + blockSize - 1;
                rowRisk += blockSize;
            }
        }
        finalizeSummarySheet(detailSheet, ctx, lastDetailRow);
        finalizeSummarySheet(riskSheet, ctx, lastRiskRow);
        BnExportSession.summaryLastRow(lastRiskRow);
    }

    private void initSummarySheet(Sheet sheet, BnExportContext ctx, BnSummarySheetTheme theme) {
        BnSummarySheetTheme.applyLayout(sheet, ctx.weekCount());
        BnSummaryOutlineHelper.applySheetDefaults(sheet);
        writeRiskLegend(sheet, theme);
        writeHeaders(sheet, ctx, theme);
    }

    private static void finalizeSummarySheet(Sheet sheet, BnExportContext ctx, int lastDataRow) {
        int last = Math.max(lastDataRow, BnSummaryLayout.ROW_DATA_START - 1);
        BnSummarySheetTheme.fitModelColumn(sheet, BnSummaryLayout.ROW_DATA_START, last);
        applyHeaderAutoFilter(sheet, ctx.weekCount(), last);
        BnExportFreeze.summary(sheet);
        // 备注列底色由「同一格文字」驱动（与分机种 A/B 风险列一致）：公式算出什么等级，就涂什么色。
        // 必须作用在底层 XSSFSheet 上，SXSSF 的 getSheetConditionalFormatting 写不出 <dxfs>。
        BnSummaryRemarkFormatter.apply(unwrapSummaryXssf(sheet), last);
    }

    private static org.apache.poi.xssf.usermodel.XSSFSheet unwrapSummaryXssf(Sheet sheet) {
        if (sheet instanceof org.apache.poi.xssf.streaming.SXSSFSheet) {
            org.apache.poi.xssf.streaming.SXSSFSheet sx = (org.apache.poi.xssf.streaming.SXSSFSheet) sheet;
            return sx.getWorkbook().getXSSFWorkbook().getSheet(sx.getSheetName());
        }
        return sheet instanceof org.apache.poi.xssf.usermodel.XSSFSheet
                ? (org.apache.poi.xssf.usermodel.XSSFSheet) sheet : null;
    }

    private static String resolveBlockRisk(BnExportContext ctx, BnIntegrateValues values,
                                           BnDemandSummaryValues demandSummary, BnPeriodQtyValues periodQty,
                                           BnExportContext.MaterialBlock mat,
                                           BnSummaryModelPartition partition) {
        String pn = mat.materialNo;
        List<String> altMembers = values.altGroupMembersForSummary(pn);
        // 块首行 D 列的料号：大替代组时是竖排第一颗（altMembers.get(0)），否则是主料。
        // Sheet 上备注公式引用 $H$<块首行>，就是这一行写下的 L/T，必须取同一个料号，
        // 否则 Java 与公式口径分叉 → 「有底色没文字」或「进了汇总但备注空」。
        boolean altGroupSiblings = values.hasAltGroupSiblings(pn);
        String blockFirstPn = altGroupSiblings && !altMembers.isEmpty() ? altMembers.get(0) : pn;
        // H 列公式 = N(主数据交期)+N(来料检验)，与 BnMaterialLt.mainDays 同源；
        // 不能用 resolveDays（它会退而取其它替代料的 L/T，与公式不一致）。
        int ltDays = BnMaterialLt.mainDays(values, blockFirstPn);
        Map<String, BigDecimal> gapByPeriod = BnSummaryGapCalculator.gapAfterByPeriod(
                values, demandSummary, periodQty, pn, mat.processOrPcba, partition.allModels(),
                ctx.periodLabels(), altMembers);
        // 与备注列公式（BnRiskFormulaLogic）同口径：算出空串 = 没瓶颈 = 不进瓶颈汇总表
        return BnRiskEvaluator.evaluateLikeSheetFormula(ctx.periodLabels(), gapByPeriod, ltDays);
    }

    public void export(SXSSFWorkbook wb, BnExportContext ctx, BnIntegrateValues values,
                       BnDemandSummaryValues demandSummary, BnPeriodQtyValues periodQty,
                       String sheetName, Predicate<BnExportContext.MaterialBlock> materialFilter) {
        lastDataRow = BnSummaryLayout.ROW_DATA_START;
        Sheet sheet = wb.createSheet(sheetName);
        BnSummarySheetTheme theme = BnSummarySheetTheme.create(wb);
        initSummarySheet(sheet, ctx, theme);
        int row = BnSummaryLayout.ROW_DATA_START;
        for (BnExportContext.MaterialBlock mat : ctx.distinctMaterialsByAltGroupInModelOrder(values)) {
            if (!materialFilter.test(mat)) {
                continue;
            }
            BnSummaryModelPartition partition = BnSummaryModelPartition.partition(ctx, demandSummary, mat.materialNo);
            if (partition.isEmpty()) {
                continue;
            }
            String risk = resolveBlockRisk(ctx, values, demandSummary, periodQty, mat, partition);
            writeMaterialBlock(sheet, ctx, values, demandSummary, periodQty, theme, mat, partition, row, risk);
            row += BnSummaryLayout.blockSize(partition.planCount(), partition.otherCount(), 0);
        }
        lastDataRow = Math.max(lastDataRow, row - 1);
        finalizeSummarySheet(sheet, ctx, lastDataRow);
        if (BnSummaryLayout.SHEET_RISK.equals(sheetName)) {
            BnExportSession.summaryLastRow(lastDataRow);
        }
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

    private static void writeDemandScopeLabel(Sheet sheet, BnSummarySheetTheme theme) {
        BnExportCells.header(sheet, BnSummaryLayout.ROW_DEMAND_SCOPE_LABEL, BnSummaryLayout.COL_MODEL,
                BnSummaryLayout.DEMAND_SCOPE_LABEL, theme.legend);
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
        BnExportCells.header(sheet, BnSummaryLayout.ROW_DAYS, BnSummaryLayout.COL_REMARK, "天数",
                theme.daysPlain());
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
                                    BnSummaryModelPartition partition, int blockFirst, String riskLevel) {
        int planCount = partition.planCount();
        int otherCount = partition.otherCount();
        List<String> altMembers = values.altGroupMembersForSummary(mat.materialNo);
        boolean altGroupSiblings = values.hasAltGroupSiblings(mat.materialNo);
        int pnHeaderRows = pnHeaderRowsForBlock(values, mat.materialNo, partition);
        int modelStart = BnSummaryLayout.modelStartRow(blockFirst, pnHeaderRows, 0);
        int modelEnd = BnSummaryLayout.modelEndRow(blockFirst, pnHeaderRows, planCount, otherCount);
        int totalDemandEnd = BnSummaryLayout.totalDemandModelEndRow(
                blockFirst, pnHeaderRows, planCount, otherCount);
        int modelAfterFirst = BnSummaryLayout.firstAllocAfterRow(blockFirst, pnHeaderRows);
        int totalBefore = BnSummaryLayout.totalDemandBeforeRow(blockFirst, pnHeaderRows, planCount, otherCount);
        int totalAfter = BnSummaryLayout.totalDemandAfterRow(blockFirst, pnHeaderRows, planCount, otherCount);
        int arrival = BnSummaryLayout.arrivalRow(blockFirst, pnHeaderRows, planCount, otherCount);
        int gapBefore = BnSummaryLayout.totalGapBeforeRow(blockFirst, pnHeaderRows, planCount, otherCount);
        int gapAfter = BnSummaryLayout.totalGapAfterRow(blockFirst, pnHeaderRows, planCount, otherCount);
        int ordBefore = BnSummaryLayout.orderGapBeforeRow(blockFirst, pnHeaderRows, planCount, otherCount);
        int ordAfter = BnSummaryLayout.orderGapAfterRow(blockFirst, pnHeaderRows, planCount, otherCount);
        int blockEnd = blockFirst + BnSummaryLayout.blockSize(planCount, otherCount, pnHeaderRows) - 1;

        String proc = mat.processOrPcba;
        String pn = mat.materialNo;
        if (!altGroupSiblings) {
            writeIdentityRow(sheet, ctx, values, theme, mat, blockFirst, mat.materialNo);
        }

        for (int i = 0; i < planCount; i++) {
            int beforeRow = BnSummaryLayout.modelStartRow(blockFirst, pnHeaderRows, i);
            writeModelPair(sheet, ctx, values, demandSummary, theme, mat, partition.planModels().get(i),
                    proc, pn, blockFirst, beforeRow, blockEnd, altMembers.size());
        }

        if (partition.hasOtherGroup()) {
            int detailStart = BnSummaryLayout.otherDetailStartRow(blockFirst, pnHeaderRows, planCount, otherCount);
            for (int i = 0; i < otherCount; i++) {
                int beforeRow = detailStart + i * 2;
                writeModelPair(sheet, ctx, values, demandSummary, theme, mat, partition.otherModels().get(i),
                        proc, pn, blockFirst, beforeRow, blockEnd, altMembers.size());
            }
            int otherBefore = BnSummaryLayout.otherSummaryBeforeRow(
                    blockFirst, pnHeaderRows, planCount, otherCount);
            int otherAfter = otherBefore + 1;
            writeOtherSummaryPair(sheet, ctx, theme, otherBefore, otherAfter, detailStart, otherCount);
            BnSummaryOutlineHelper.collapseOtherModelDetails(sheet, blockFirst, pnHeaderRows, planCount, otherCount);
        }

        writeAggregateLabelRows(sheet, theme, blockFirst, pnHeaderRows, planCount, otherCount, pn);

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
                    : BnFormulaBuilder.arrivalWeekSumForMembers(altMembers, outCol, ctx.weekCount(),
                    BnSummaryLayout.ROW_HDR);
            BnExportCells.formula(sheet, arrival, outCol, arrivalWeek, theme.weekArrival);
            int inventorySumEndRow = blockEnd;
            BnExportCells.formula(sheet, gapBefore, outCol,
                    BnSummaryFormulaBuilder.totalGapWeek(blockFirst, modelAfterFirst, totalBefore, totalAfter,
                            arrival, outCol, true, altGroupSiblings, inventorySumEndRow), theme.weekGap);
            BnExportCells.formula(sheet, gapAfter, outCol,
                    BnSummaryFormulaBuilder.totalGapWeek(blockFirst, modelAfterFirst, totalBefore, totalAfter,
                            arrival, outCol, false, altGroupSiblings, inventorySumEndRow), theme.weekGap);
            CellStyle ordWeek = theme.weekOrderGapWeekCell(w - 1, ltDays, periodLabels);
            BnExportCells.formula(sheet, ordBefore, outCol,
                    BnSummaryFormulaBuilder.orderGapWeek(blockFirst, modelAfterFirst, totalBefore, totalAfter,
                            arrival, outCol, true, altGroupSiblings, inventorySumEndRow),
                    ordWeek);
            BnExportCells.formula(sheet, ordAfter, outCol,
                    BnSummaryFormulaBuilder.orderGapWeek(blockFirst, modelAfterFirst, totalBefore, totalAfter,
                            arrival, outCol, false, altGroupSiblings, inventorySumEndRow),
                    ordWeek);
        }

        // 合并列每行写同值，筛选时整块保留；大替代组跳过料号列，避免覆盖各替代料行
        repeatIdentityColumnsForMerge(sheet, ctx, values, blockFirst, blockEnd, altGroupSiblings, altMembers, mat,
                theme, planCount, otherCount, pnHeaderRows);
        // ① 再合并居上：仅 A~K，备注/机种类型列不合并
        mergeIdentityColumns(sheet, blockFirst, blockEnd, !altGroupSiblings);
        applyMergeTopAlign(sheet, blockFirst, theme);
        preserveFilterValuesAfterIdentityMerge(sheet, blockFirst, blockEnd, altGroupSiblings);
        if (altGroupSiblings) {
            java.util.Set<Integer> keepInv = new java.util.LinkedHashSet<>(
                    BnSummaryLayout.altOverflowAggregateRowSlots(blockFirst, pnHeaderRows, planCount, otherCount));
            clearInventoryColumns(sheet, totalBefore, ordAfter, theme, keepInv);
        }

        for (int r = totalBefore; r <= blockEnd; r++) {
            paintAggregateRow(sheet, theme, r, aggRowKind(r, totalBefore, totalAfter, arrival,
                    gapBefore, gapAfter, ordBefore, ordAfter));
            BnSummarySheetTheme.setRowHeight(sheet, r, 360);
        }
        paintAggregateWeekColumns(sheet, theme, ctx, ltDays, totalBefore, totalAfter, arrival,
                gapBefore, gapAfter, ordBefore, ordAfter);
        // 备注风险写成公式：与分机种表同一套判定，改周量/缺口后自动重算
        boolean riskFormula = writeRemarkRiskFormula(sheet, theme, ctx, blockFirst, gapAfter);
        // ② 框线：A~K 块外框；L/M 组内无横线。
        // 备注列不在这里涂色 —— 底色由 BnSummaryRemarkFormatter 按同一格文字上色（与分机种一致）。
        BnSummaryBorderPainter.paintBlock(sheet, blockFirst, blockEnd, theme, !altGroupSiblings);
        lastDataRow = Math.max(lastDataRow, blockEnd);
    }

    /**
     * 备注首格写风险公式（与分机种表同一套 {@link BnRiskFormulaLogic}，按分配后投产缺口判定）。
     *
     * @return 是否写入了公式（供框线上色时避免覆盖公式值）
     */
    private static boolean writeRemarkRiskFormula(Sheet sheet, BnSummarySheetTheme theme, BnExportContext ctx,
                                                  int blockFirst, int prodGapAfterRow) {
        int lastWeekCol = BnOutLayout.periodEndCol(ctx.weekCount());
        if (lastWeekCol < BnSummaryLayout.COL_WEEK_START) {
            return false;
        }
        String formula = BnSummaryFormulaBuilder.riskRemarkFormula(blockFirst, prodGapAfterRow, lastWeekCol);
        if (formula == null || formula.isEmpty()) {
            return false;
        }
        // 占位样式；风险底色/框线随后由 BnSummaryBorderPainter 统一套
        BnExportCells.formula(sheet, blockFirst, BnSummaryLayout.COL_REMARK, formula, theme.remarkBorder(0));
        return true;
    }

    private static int pnHeaderRowsForBlock(BnIntegrateValues values, String anchorPn,
                                            BnSummaryModelPartition partition) {
        if (!values.hasAltGroupSiblings(anchorPn)) {
            return 0;
        }
        int n = values.altGroupMembers(anchorPn).size();
        return BnSummaryLayout.altExtraPnHeaderRows(n, partition.planCount(), partition.otherCount());
    }

    /** 块首 I~K：仅当前行料号（大替代组不在此合并组内合计）。 */
    private void writeIdentityRow(Sheet sheet, BnExportContext ctx, BnIntegrateValues values, BnSummarySheetTheme theme,
                                  BnExportContext.MaterialBlock mat, int row, String pn) {
        String pnAddr = BnExcelRef.addr(BnSummaryLayout.COL_PN, row);
        // 料号必须先写值：下面类型/版本/描述/供应商等公式都以它为锚点
        BnExportCells.value(sheet, row, BnSummaryLayout.COL_PN, pn, theme.bodyMergeTop, theme.bodyQty);
        // 类型/版本/描述 改成公式按料号带出（与分机种表一致），改 BOM 或物料主数据后重算即更新
        BnExportCells.formula(sheet, row, BnSummaryLayout.COL_TYPE,
                BnFormulaBuilder.bomPartTypeVlookup(ctx, pnAddr), theme.bodyMergeTop);
        BnExportCells.formula(sheet, row, BnSummaryLayout.COL_BUY,
                BnFormulaBuilder.matVlookup(ctx, BnSourceCols.MAT_BUY, pnAddr, "\"\""), theme.bodyMergeTop);
        BnExportCells.value(sheet, row, BnSummaryLayout.COL_PROC,
                BnOutLayout.processDisplay(mat.processOrPcba), theme.bodyMergeTop, theme.bodyQty);
        BnExportCells.formula(sheet, row, BnSummaryLayout.COL_VER,
                BnFormulaBuilder.bomRevVlookup(ctx, pnAddr), theme.bodyMergeTop);
        BnExportCells.formula(sheet, row, BnSummaryLayout.COL_DESC,
                BnFormulaBuilder.bomDescVlookup(ctx, pnAddr), theme.bodyMergeTop);
        String bomSupp = BnFormulaBuilder.bomSupplierVlookup(ctx, pnAddr);
        String matMfg = BnFormulaBuilder.matVlookup(ctx, BnSourceCols.MAT_MFG, pnAddr, "\"\"");
        BnExportCells.formula(sheet, row, BnSummaryLayout.COL_SUPP,
                "IF(" + bomSupp + "=\"\"," + matMfg + "," + bomSupp + ")", theme.bodyMergeTop);
        BnExportCells.formula(sheet, row, BnSummaryLayout.COL_LT,
                BnFormulaBuilder.matLtVlookup(ctx, pnAddr), theme.bodyQty);
        putInventoryFormula(sheet, row, BnSummaryLayout.COL_STK,
                BnFormulaBuilder.summaryStockQty(ctx, pnAddr), theme);
        putInventoryFormula(sheet, row, BnSummaryLayout.COL_PRPO,
                BnFormulaBuilder.summaryPrPo(ctx, pnAddr), theme);
        putInventoryFormula(sheet, row, BnSummaryLayout.COL_PO,
                BnFormulaBuilder.summaryPoExec(ctx, pnAddr), theme);
    }

    private static void putInventoryFormula(Sheet sheet, int row, int col, String formula, BnSummarySheetTheme theme) {
        BnExportCells.formula(sheet, row, col, formula, theme.colBorderOnlyQtyTop);
    }

    /**
     * 块内料号区域（D 列）：只取真正写着料号的那几行。
     * <p>大替代组替代料竖排在块首起连续行，4 颗料就是 D8:D11，不再是整个块 D8:D100；
     * 单料号块 D 列是合并格，只引用块首一格。</p>
     */
    private static String pnCellRange(int blockFirst, int altMemberCount) {
        String col = BnExcelRef.colLetter(BnSummaryLayout.COL_PN);
        int last = altMemberCount > 1 ? blockFirst + altMemberCount - 1 : blockFirst;
        return "$" + col + "$" + blockFirst + ":$" + col + "$" + last;
    }

    private static void writeModelParentCols(Sheet sheet, BnExportContext ctx, BnSummarySheetTheme theme,
                                             BnExportContext.MaterialBlock mat, int row) {
        BnExportCells.value(sheet, row, BnSummaryLayout.COL_PARENT,
                mat.parentPn.isEmpty() ? null : mat.parentPn, theme.body, theme.bodyQty);
        String parentAddr = BnExcelRef.addr(BnSummaryLayout.COL_PARENT, row);
        BnExportCells.formula(sheet, row, BnSummaryLayout.COL_PARENT_STK,
                "IF(" + parentAddr + "=\"\",\"\"," + BnFormulaBuilder.parentStockQty(ctx, parentAddr) + ")",
                theme.bodyQty);
    }

    private static void writeDemandWeekCell(Sheet sheet, BnExportContext ctx, BnDemandSummaryValues demandSummary,
                                            BnSummarySheetTheme theme, int row, int outCol, String modelAddr,
                                            String pnRange, String periodGroup, String periodLabel) {
        // 用本列的日期表头做动态匹配（列号不写死，RD 表删列后仍能定位）
        String hdrAddr = BnExcelRef.addrAbs(outCol, BnSummaryLayout.ROW_HDR);
        String formula = BnFormulaBuilder.summaryDemandWeekForPnRange(ctx, modelAddr, pnRange,
                periodGroup, hdrAddr);
        if (formula == null || formula.isEmpty()) {
            BnExportCells.value(sheet, row, outCol, "-", theme.weekPlain, theme.weekPlain);
            return;
        }
        BnExportCells.formula(sheet, row, outCol, formula, theme.weekPlain);
    }

    private void writeModelPair(Sheet sheet, BnExportContext ctx, BnIntegrateValues values,
                                BnDemandSummaryValues demandSummary, BnSummarySheetTheme theme,
                                BnExportContext.MaterialBlock mat, String model, String proc, String pn,
                                int blockFirst, int beforeRow, int blockEnd, int altMemberCount) {
        int afterRow = beforeRow + 1;
        String version = resolveVersion(demandSummary, ctx, model, pn);
        String pnAddr = BnExcelRef.addr(BnSummaryLayout.COL_PN, blockFirst);
        String pnRange = pnCellRange(blockFirst, altMemberCount);
        String modelBeforeAddr = BnExcelRef.addr(BnSummaryLayout.COL_MODEL, beforeRow);
        String modelAfterAddr = BnExcelRef.addr(BnSummaryLayout.COL_MODEL, afterRow);

        BnExportCells.value(sheet, beforeRow, BnSummaryLayout.COL_MODEL, model, theme.body, theme.bodyQty);
        BnExportCells.formula(sheet, beforeRow, BnSummaryLayout.COL_QTY,
                BnFormulaBuilder.rdDemandUsageForPnRange(ctx, modelBeforeAddr, pnRange), theme.bodyQty);
        BnExportCells.value(sheet, beforeRow, BnSummaryLayout.COL_ROW_TYPE,
                BnSummaryLayout.ALLOC_BEFORE, theme.body, theme.bodyQty);
        BnExportCells.formula(sheet, beforeRow, BnSummaryLayout.COL_OVER,
                BnSummaryFormulaBuilder.modelScrapFactor(ctx, modelBeforeAddr, pnAddr), theme.bodyPct);
        writeModelParentCols(sheet, ctx, theme, mat, beforeRow);

        BnExportCells.value(sheet, afterRow, BnSummaryLayout.COL_MODEL, model, theme.body, theme.bodyQty);
        BnExportCells.formula(sheet, afterRow, BnSummaryLayout.COL_OVER,
                BnSummaryFormulaBuilder.modelScrapFactor(ctx, modelAfterAddr, pnAddr), theme.bodyPct);
        BnExportCells.formula(sheet, afterRow, BnSummaryLayout.COL_QTY,
                BnFormulaBuilder.rdDemandUsageForPnRange(ctx, modelAfterAddr, pnRange), theme.bodyQty);
        BnExportCells.value(sheet, afterRow, BnSummaryLayout.COL_ROW_TYPE,
                BnSummaryLayout.ALLOC_AFTER, theme.body, theme.bodyQty);
        writeModelParentCols(sheet, ctx, theme, mat, afterRow);

        boolean rdFormulas = demandSummary.hasData() && ctx.rdSheetLayout().demandSummaryFormat;
        for (int w = 1; w <= ctx.weekCount(); w++) {
            int outCol = BnSummaryLayout.COL_WEEK_START + w - 1;
            String periodLabel = ctx.periodLabels().get(w - 1);
            if (rdFormulas) {
                writeDemandWeekCell(sheet, ctx, demandSummary, theme, beforeRow, outCol, modelBeforeAddr, pnRange,
                        BnDemandSummaryValues.GROUP_OPTICAL_DP, periodLabel);
                writeDemandWeekCell(sheet, ctx, demandSummary, theme, afterRow, outCol, modelAfterAddr, pnRange,
                        BnDemandSummaryValues.GROUP_BN_ALLOC, periodLabel);
            } else {
                BnExportCells.formula(sheet, beforeRow, outCol,
                        BnSummaryFormulaBuilder.modelAllocBeforeWeek(ctx, w, modelBeforeAddr, blockFirst),
                        theme.weekPlain);
                BnExportCells.formula(sheet, afterRow, outCol,
                        BnSummaryFormulaBuilder.modelAllocAfterWeek(ctx, w, modelAfterAddr, pnAddr),
                        theme.weekPlain);
            }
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
    private void repeatIdentityColumnsForMerge(Sheet sheet, BnExportContext ctx, BnIntegrateValues values, int blockFirst,
                                             int blockEnd, boolean altGroupSiblings, List<String> altMembers,
                                             BnExportContext.MaterialBlock mat, BnSummarySheetTheme theme,
                                             int planCount, int otherCount, int pnHeaderRows) {
        if (altGroupSiblings) {
            writeAltGroupInventoryOneToOne(sheet, ctx, values, theme, mat, blockFirst, pnHeaderRows, planCount,
                    otherCount, altMembers);
            BnFilterableMerge.repeatColumns(sheet, blockFirst, blockEnd,
                    BnSummaryLayout.COL_TYPE, BnSummaryLayout.COL_TYPE);
            BnFilterableMerge.repeatColumns(sheet, blockFirst, blockEnd,
                    BnSummaryLayout.COL_PROC, BnSummaryLayout.COL_PROC);
            BnFilterableMerge.repeatColumns(sheet, blockFirst, blockEnd,
                    BnSummaryLayout.COL_VER, BnSummaryLayout.COL_LT);
            BnFilterableMerge.repeatColumns(sheet, blockFirst, blockEnd,
                    BnSummaryLayout.COL_BUY, BnSummaryLayout.COL_BUY);
            return;
        }
        BnFilterableMerge.repeatColumns(sheet, blockFirst, blockEnd,
                BnSummaryLayout.COL_TYPE, BnSummaryLayout.COL_LT);
    }

    /** 合并后写回身份列（至 L/T），便于筛采购；不写 I~K 库存/PRPO/PO。 */
    private static void preserveFilterValuesAfterIdentityMerge(Sheet sheet, int blockFirst, int blockEnd,
                                                               boolean altGroupSiblings) {
        BnFilterableMergePreserver.preserveIdentityAfterMerge(sheet, blockFirst, blockEnd,
                BnSummaryLayout.COL_TYPE, BnSummaryLayout.COL_LT, altGroupSiblings);
    }

    /**
     * 大替代组：替代料表顺序与库存槽位行一一对应（第 i 颗料 → 第 i 个槽位行），
     * 不再按 BOM 锚点料号与块首强行对齐。
     */
    private void writeAltGroupInventoryOneToOne(Sheet sheet, BnExportContext ctx, BnIntegrateValues values,
                                                BnSummarySheetTheme theme, BnExportContext.MaterialBlock mat,
                                                int blockFirst, int pnHeaderRows, int planCount, int otherDetailCount,
                                                List<String> altMembers) {
        if (altMembers == null || altMembers.isEmpty()) {
            return;
        }
        List<Integer> invSlots = BnSummaryLayout.altInventoryRowSlots(blockFirst, pnHeaderRows, planCount,
                otherDetailCount);
        for (int i = 0; i < altMembers.size() && i < invSlots.size(); i++) {
            String memberPn = altMembers.get(i);
            int row = invSlots.get(i);
            boolean fullIdentity = i == 0;
            if (fullIdentity) {
                writeIdentityRow(sheet, ctx, values, theme, mat, row, memberPn);
            } else {
                BnExportCells.value(sheet, row, BnSummaryLayout.COL_PN, memberPn, theme.bodyMergeTop, theme.bodyQty);
                String pnAddr = BnExcelRef.addr(BnSummaryLayout.COL_PN, row);
                // 大替代组各料号不合并，每行都要各自带出类型/版本/描述（与分机种表同口径）
                BnExportCells.formula(sheet, row, BnSummaryLayout.COL_TYPE,
                        BnFormulaBuilder.bomPartTypeVlookup(ctx, pnAddr), theme.bodyMergeTop);
                BnExportCells.formula(sheet, row, BnSummaryLayout.COL_VER,
                        BnFormulaBuilder.bomRevVlookup(ctx, pnAddr), theme.bodyMergeTop);
                BnExportCells.formula(sheet, row, BnSummaryLayout.COL_DESC,
                        BnFormulaBuilder.bomDescVlookup(ctx, pnAddr), theme.bodyMergeTop);
                putInventoryFormula(sheet, row, BnSummaryLayout.COL_STK,
                        BnFormulaBuilder.summaryStockQty(ctx, pnAddr), theme);
                putInventoryFormula(sheet, row, BnSummaryLayout.COL_PRPO,
                        BnFormulaBuilder.summaryPrPo(ctx, pnAddr), theme);
                putInventoryFormula(sheet, row, BnSummaryLayout.COL_PO,
                        BnFormulaBuilder.summaryPoExec(ctx, pnAddr), theme);
            }
        }
    }

    /** 到料/总需求/缺口行默认不写库存；溢出替代料占用行保留 I~K。 */
    private static void clearInventoryColumns(Sheet sheet, int fromRow, int toRow, BnSummarySheetTheme theme,
                                              java.util.Set<Integer> keepInventoryRows) {
        for (int r = fromRow; r <= toRow; r++) {
            if (keepInventoryRows != null && keepInventoryRows.contains(r)) {
                continue;
            }
            BnExportCells.value(sheet, r, BnSummaryLayout.COL_STK, null, theme.colBorderOnlyTop, theme.colBorderOnlyQtyTop);
            BnExportCells.value(sheet, r, BnSummaryLayout.COL_PRPO, null, theme.colBorderOnlyTop, theme.colBorderOnlyQtyTop);
            BnExportCells.value(sheet, r, BnSummaryLayout.COL_PO, null, theme.colBorderOnlyTop, theme.colBorderOnlyQtyTop);
        }
    }

    /** 合并机种列之前的料号/库存列（A~K）；备注/机种类型不参与合并。大替代组不合并料号列。 */
    private static void mergeIdentityColumns(Sheet sheet, int blockFirst, int blockEnd, boolean mergePn) {
        int first0 = blockFirst - 1;
        int last0 = blockEnd - 1;
        if (mergePn) {
            mergeIdentityColumnRange(sheet, first0, last0, BnSummaryLayout.COL_TYPE, BnSummaryLayout.COL_PO);
        } else {
            mergeIdentityColumnRange(sheet, first0, last0, BnSummaryLayout.COL_TYPE, BnSummaryLayout.COL_TYPE);
            mergeIdentityColumnRange(sheet, first0, last0, BnSummaryLayout.COL_BUY, BnSummaryLayout.COL_BUY);
            mergeIdentityColumnRange(sheet, first0, last0, BnSummaryLayout.COL_PROC, BnSummaryLayout.COL_PROC);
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
