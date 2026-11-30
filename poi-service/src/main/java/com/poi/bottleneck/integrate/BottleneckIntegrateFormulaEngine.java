package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.util.IOUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.util.*;

/**
 * 集成数据（公式版 / 不合并 I 列公式版）核心引擎。
 * <p>两按钮共用本引擎；与数值版共用机种归属与 {@link BottleneckCacheSheetWriter#writeGlobal} 用量键逻辑。
 */
@Component
@Slf4j
public class BottleneckIntegrateFormulaEngine {

    @Autowired
    @Lazy
    private BottleneckFormulaBlockHandler formulaBlockHandler;

    @Autowired
    private BottleneckIntegrateModelRunner modelRunner;

    @Autowired
    private BottleneckIntegrateWorkbookFinisher workbookFinisher;

    @Autowired
    private BottleneckCacheSheetWriter cacheSheetWriter;

    private static BottleneckOutputColumnMap oc(BottleneckIntegrateContext ctx) {
        BottleneckOutputColumnMap m = ctx.getOutCols();
        if (m == null) {
            m = BottleneckOutputColumnMap.resolve(ctx);
            ctx.setOutCols(m);
        }
        return m;
    }

    public BottleneckIntegrateResult integrate(byte[] inputBytes) throws Exception {
        return integrate(inputBytes, null);
    }

    public BottleneckIntegrateResult integrate(byte[] inputBytes, List<String> selectedModels) throws Exception {
        return integrate(inputBytes, selectedModels, true);
    }

    /**
     * @param mergePnColumn 单料号是否合并 I 列；false 时复用全部公式逻辑，仅不合并料号列
     */
    public BottleneckIntegrateResult integrate(byte[] inputBytes, List<String> selectedModels,
                                               boolean mergePnColumn) throws Exception {
        IOUtils.setByteArrayMaxOverride(512 * 1024 * 1024);
        BottleneckHeapDiag.mark("FORMULA_OPEN_WB");
        Workbook wb;
        try (ByteArrayInputStream in = new ByteArrayInputStream(inputBytes)) {
            wb = WorkbookFactory.create(in);
        }
        BottleneckHeapDiag.mark("FORMULA_WB_OPENED", "sheets=" + wb.getNumberOfSheets());
        BottleneckIntegrateOpLog opLog = new BottleneckIntegrateOpLog(wb);
        String opTitle = mergePnColumn ? "集成数据(公式版)" : "集成数据(公式版·不合并I列)";
        opLog.beginOp(opTitle);
        BottleneckIntegrateFileLog.beginSession(opTitle);
        BottleneckIntegrateFormulaFileLog.beginSession(opTitle);
        BottleneckIntegrateResult result = new BottleneckIntegrateResult();
        BottleneckIntegrateContext ctx = null;
        try {
            ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setSourceWorkbookBytes(inputBytes);
            ctx.setMergePnColumn(mergePnColumn);
            ctx.setOpLog(opLog);

            opLog.step("init", "开始解析工作簿，Sheet数=" + wb.getNumberOfSheets());
            BottleneckSheetResolver.resolve(ctx);
            logResolvedSources(ctx);

            BottleneckLayoutEmbedEnsurer.ensureReady(ctx);
            BottleneckLayoutEmbedEnsurer.requireForIntegrate(ctx);

            BottleneckSheetResolver.validateForIntegrate(ctx);
            BottleneckUserSheetCatalog.logTemplateAndBindings(ctx);

            int[] bomStats = new int[3];
            String bomErr = BottleneckBomAltGroupRunner.run(ctx.getWsBom(), bomStats);
            opLog.step("bom", "替代组预处理 alt=" + bomStats[0] + " group=" + bomStats[1] + " skip=" + bomStats[2]);
            if (bomErr != null && !bomErr.isEmpty()) {
                throw new IllegalStateException("BOM替代组分组失败：" + bomErr);
            }

            BottleneckColumnMapResolver.prepareAll(ctx);
            BottleneckColumnMapResolver.logAllColumnMaps(ctx);
            logLayoutEmbed(ctx);

            StringBuilder planSkipLog = new StringBuilder();
            List<String> models = modelRunner.prepareIntegratableModels(ctx, planSkipLog);
            if (planSkipLog.length() > 0) {
                opLog.warn("略过", "投产计划机种未匹配BOM:\n" + planSkipLog);
            }
            if (models.isEmpty()) {
                String msg = modelRunner.buildNoIntegratableModelsMsg(ctx, planSkipLog);
                opLog.fail("init", msg);
                throw new IllegalStateException(msg);
            }
            List<String> allModels = models;
            models = BottleneckIntegrateModelRunner.filterSelectedModels(allModels, selectedModels);
            if (models.isEmpty()) {
                String msg = BottleneckIntegrateModelRunner.buildEmptySelectionMsg(allModels, selectedModels);
                opLog.fail("init", msg);
                throw new IllegalStateException(msg);
            }
            opLog.step("init", "可集成机种数=" + models.size() + " → " + String.join(" | ", models));
            BottleneckHeapDiag.mark("FORMULA_MODELS_READY", "models=" + models.size());

            // 与数值版、不合并公式版同一套：预读 + _L1Meta 用量键（同机种料号原地刷新）
            cacheSheetWriter.writeGlobal(ctx);

            // 不删除任何原有 Sheet；机种表重名时由 prepareOutputSheet 用「机种名（2）」新建
            opLog.step("init", "保留原有 Sheet；输出表重名则使用（2）（3）…后缀");

            int nMatAll = 0;
            int nModelsDone = 0;
            StringBuilder modelSkipLog = new StringBuilder();

            for (int i = 0; i < models.size(); i++) {
                String modelKey = models.get(i);
                opLog.step("output", "开始机型 " + (i + 1) + "/" + models.size() + "：「" + modelKey + "」", "SUM");
                ctx.setModelKeyLit(BottleneckExcelUtils.formulaLit(modelKey));
                int nMat = modelRunner.integrateOneModel(
                        ctx, modelKey, result, modelSkipLog, formulaBlockHandler);
                if (nMat > 0) {
                    nMatAll += nMat;
                    nModelsDone++;
                }
                opLog.step("output", "机型完成 " + (i + 1) + "/" + models.size()
                        + "：「" + modelKey + "」块数=" + nMat
                        + " 累计机型=" + nModelsDone + " 累计块=" + nMatAll, "SUM");
            }
            BottleneckHeapDiag.mark("FORMULA_MODELS_DONE",
                    "modelsDone=" + nModelsDone + " blocks=" + nMatAll);

            if (modelSkipLog.length() > 0) {
                opLog.warn("略过", "机型未写入:\n" + modelSkipLog);
            }
            if (nMatAll == 0) {
                String msg = "未集成任何物料块";
                opLog.fail("write", msg + "\n" + modelSkipLog);
                throw new IllegalStateException(msg);
            }

            result.setModelsDone(nModelsDone);
            result.setMaterialsIntegrated(nMatAll);
            result.setSummary("机型=" + nModelsDone + "|料号块=" + nMatAll
                    + (mergePnColumn ? "|模式=公式" : "|模式=公式(不合并I列)"));
            if (modelSkipLog.length() > 0) {
                result.setSkipLog(modelSkipLog.toString());
            }
            opLog.step("数据量", result.getSummary(), "SUM");
            BottleneckIntegrateFormulaFileLog.auditWorkbook(wb, ctx);
            opLog.step("公式日志", "已写入 " + BottleneckIntegrateFormulaFileLog.latestPath().toAbsolutePath(), "SUM");
            opLog.step("落盘", "开始写入结果文件（清理内部表 + OOXML sanitize）", "SUM");
            ctx.releaseHeavyCachesBeforeWrite();
            BottleneckHeapDiag.mark("FORMULA_BEFORE_FINISH");
            BottleneckIntegrateResult finished = workbookFinisher.finishFormula(wb, result, ctx);
            BottleneckHeapDiag.mark("FORMULA_AFTER_FINISH",
                    "bytes=" + (finished.getWorkbookBytes() == null ? 0 : finished.getWorkbookBytes().length));
            opLog.step("落盘", "结果文件写入完成 bytes=" + (finished.getWorkbookBytes() == null ? 0 : finished.getWorkbookBytes().length), "SUM");
            opLog.endOp("OK", result.getSummary());
            BottleneckIntegrateFileLog.endSession("OK", result.getSummary());
            BottleneckIntegrateFormulaFileLog.endSession("OK", result.getSummary());
            return finished;
        } catch (Exception e) {
            log.error("瓶颈集成(公式版)异常", e);
            BottleneckIntegrateFileLog.line("异常", e.getClass().getSimpleName() + ": " + e.getMessage());
            BottleneckIntegrateFileLog.endSession("失败", e.getMessage());
            BottleneckIntegrateFormulaFileLog.endSession("失败", e.getMessage());
            if (!opLog.isEnded()) {
                opLog.fail("异常", e.getClass().getSimpleName() + ": " + e.getMessage());
            }
            throw e;
        } finally {
            BottleneckExcelUtils.clearStyleCaches();
        }
    }


    private void logResolvedSources(BottleneckIntegrateContext ctx) {
        BottleneckIntegrateOpLog opLog = ctx.getOpLog();
        if (opLog == null) {
            return;
        }
        opLog.step("解析", describeSheet(ctx.getWsPlan(), BottleneckConstants.SHEET_PLAN, null));
        opLog.step("解析", describeSheet(ctx.getWsBom(), "BOM", null));
        opLog.step("解析", describeSheet(ctx.getWsMat(), BottleneckConstants.SHEET_MAT, null));
        opLog.step("解析", describeSheet(ctx.getWsStock(), BottleneckConstants.SHEET_STOCK, null));
        opLog.step("解析", describeSheet(ctx.getWsRd(), BottleneckConstants.SHEET_RD, null));
        opLog.step("解析", describeSheet(ctx.getWsArrive(), BottleneckConstants.SHEET_ARRIVE, null));
    }

    private static String describeSheet(Sheet ws, String label, String expectedMarker) {
        if (ws == null) {
            return label + " 缺失";
        }
        String z1 = BottleneckExcelUtils.cellString(ws, 0, 25);
        StringBuilder sb = new StringBuilder();
        sb.append(label).append(" OK「").append(ws.getSheetName()).append("」");
        if (expectedMarker != null) {
            sb.append(" Z1=").append(z1.isEmpty() ? "(空)" : z1);
            if (!expectedMarker.equals(z1)) {
                sb.append(" 期望=").append(expectedMarker);
            }
        }
        return sb.toString();
    }

    private void logLayoutEmbed(BottleneckIntegrateContext ctx) {
        BottleneckIntegrateOpLog opLog = ctx.getOpLog();
        Sheet wsLayout = ctx.getWsUser();
        if (opLog == null || wsLayout == null) {
            return;
        }
        String z2 = BottleneckExcelUtils.cellString(wsLayout, 1, 25);
        int lead = ctx.getLayoutColLead() > 0 ? ctx.getLayoutColLead() : 1;
        String hdrSample = ctx.layoutCellString(BottleneckConstants.ROW_HDR, BottleneckConstants.COL_RISK);
        String itemSample = ctx.layoutCellString(BottleneckConstants.ROW_DATA_START, BottleneckConstants.COL_ITEM);
        opLog.step("版式", "Z2=" + (z2.isEmpty() ? "(空)" : z2)
                + " embed行=" + BottleneckConstants.LAYOUT_EMBED_ROW
                + " embed列=" + BottleneckExcelUtils.colLetter(BottleneckConstants.LAYOUT_EMBED_COL)
                + " layoutColLead=" + lead
                + " 表头样例[A]=" + hdrSample
                + " 块标签样例=" + itemSample);
        logLayoutHeaderTail(ctx);
    }

    private void logLayoutHeaderTail(BottleneckIntegrateContext ctx) {
        BottleneckIntegrateOpLog opLog = ctx.getOpLog();
        if (opLog == null) {
            return;
        }
        StringBuilder hdr = new StringBuilder();
        for (int c = 1; c <= Math.min(20, BottleneckConstants.COL_WEEK_START + 3); c++) {
            String v = ctx.layoutCellString(BottleneckConstants.ROW_HDR, c);
            if (!v.isEmpty()) {
                if (hdr.length() > 0) {
                    hdr.append(" | ");
                }
                hdr.append(BottleneckExcelUtils.colLetter(ctx.outColFromEmbed(c))).append("=").append(v);
            }
        }
        opLog.step("版式", "内嵌表头(前段): " + hdr);
        StringBuilder tail = new StringBuilder();
        for (int c = BottleneckConstants.COL_TAIL_START; c <= BottleneckConstants.COL_TAIL_END; c++) {
            String v = ctx.layoutCellString(BottleneckConstants.ROW_HDR, c);
            if (!v.isEmpty()) {
                if (tail.length() > 0) {
                    tail.append(" | ");
                }
                tail.append(BottleneckExcelUtils.colLetter(ctx.outColFromEmbed(c))).append("=").append(v);
            }
        }
        opLog.step("版式", "内嵌尾部表头: " + tail);
    }

    /** 公式版整机种末步：周表头/天数行/缺口行/缺料天数数组公式 */
    void finishModelFormulaTail(BottleneckIntegrateContext ctx, Sheet wsOut, String modelKey,
                                 List<String> procOrder, Map<String, List<String>> procItems,
                                 int weekCnt, int firstMatRow) {
        BottleneckIntegrateOpLog opLog = ctx.getOpLog();
        int lastDataRow = BottleneckExcelUtils.lastRowWithData(wsOut, 0) + 1;
        BottleneckLayoutEmbedEnsurer.copyTailHeaderRowFromEmbed(ctx, wsOut, ctx.getWorkbook());
        int periodEnd = BottleneckOutputConditionalFormats.getPeriodDataEndCol(ctx);
        int weekStart = oc(ctx).weekStart();
        BottleneckOutputConditionalFormats.applyOrdGapWeekColumnColors(
                wsOut, ctx, procOrder, procItems, weekStart, periodEnd, lastDataRow);
        BottleneckOutputWeekHeaderBuilder.reapplyLtDaysFromHeaders(ctx, wsOut, weekCnt);
        BottleneckOutputWeekMetaWriter.hideWeekMetaRows(wsOut);
        int tailBaseRow = BottleneckConstants.OUT_ROW_DATA_START;
        for (String planProc : procOrder) {
            List<String> grp = procItems.get(planProc);
            if (grp == null || grp.isEmpty()) {
                continue;
            }
            int planRow = modelRunner.findPlanDataRow(ctx, modelKey, planProc);
            ctx.setIntegrateModelKey(modelKey);
            ctx.setIntegratePlanProc(planProc);
            ctx.setIntegrateFactory(modelRunner.getPlanFactoryValue(ctx, planRow));
            ctx.setIntegrateGroupHdrRow(tailBaseRow);
            ctx.setIntegratePlanRow(planRow);
            tailBaseRow += BottleneckConstants.GROUP_HDR_ROWS;
            applyGroupGapDaysFormulas(ctx, wsOut, tailBaseRow, grp);
            tailBaseRow += grp.size() * BottleneckConstants.BLOCK_SIZE;
        }
        if (opLog != null) {
            int weekFormulaN = BottleneckOutputWeekHeaderBuilder.countLtDaysFormulas(wsOut, weekStart, weekCnt);
            double s1v = BottleneckExcelUtils.cellDouble(wsOut,
                    BottleneckConstants.ROW_LT_DAYS - 1, weekStart - 1);
            opLog.step("周表头", "天数行公式数=" + weekFormulaN + "/" + weekCnt
                    + " " + BottleneckExcelUtils.colLetter(weekStart) + "1样例=" + s1v);
            opLog.step("样式", "条件格式 周列=" + BottleneckExcelUtils.colLetter(weekStart)
                    + ".." + BottleneckExcelUtils.colLetter(periodEnd)
                    + " 订单缺口正数绿/负数灰底");
        }
    }

    /** 整机种末步：样式/条件格式后再次刷库存列，避免 setCellStyle 冲掉公式 */
    void reapplyStockFormulasForModel(BottleneckIntegrateContext ctx, Sheet wsOut, String modelKey,
                                       List<String> procOrder, Map<String, List<String>> procItems) {
        if (ctx.getWsStock() == null || procOrder == null || procItems == null) {
            return;
        }
        int baseRow = BottleneckConstants.OUT_ROW_DATA_START;
        for (String planProc : procOrder) {
            List<String> grp = procItems.get(planProc);
            if (grp == null || grp.isEmpty()) {
                continue;
            }
            baseRow += BottleneckConstants.GROUP_HDR_ROWS;
            ctx.setIntegrateModelKey(modelKey);
            ctx.setIntegratePlanProc(planProc);
            reapplyStockFormulasForGroup(ctx, wsOut, baseRow, grp);
            reapplyStockColumnFormatsForGroup(ctx, wsOut, baseRow, grp);
            baseRow += grp.size() * BottleneckConstants.BLOCK_SIZE;
        }
    }

    private void reapplyStockColumnFormatsForGroup(BottleneckIntegrateContext ctx, Sheet wsOut,
                                                    int grpFirstRow, List<String> grp) {
        BottleneckOutputStockColumnFormats.applyForGroup(ctx, wsOut, grpFirstRow, grp);
    }

    void validateFormulaOutputSheet(BottleneckIntegrateContext ctx, Sheet wsOut, int nMat, int firstMatRow) {
        String sheetName = wsOut.getSheetName();
        int formulaCells = BottleneckExcelUtils.countFormulaCells(wsOut, BottleneckConstants.ROW_HDR - 1);
        int sourceRefs = countDirectSourceFormulaRefs(ctx, wsOut);
        if (formulaCells < 1) {
            throw new IllegalStateException("输出表「" + sheetName + "」未写入任何公式");
        }
        if (sourceRefs < nMat) {
            throw new IllegalStateException("输出表「" + sheetName + "」源表直连引用不足(需≥料号块数"
                    + nMat + "，实际=" + sourceRefs + ")");
        }
        int weekStart = oc(ctx).weekStart();
        int weekCnt = 0;
        if (ctx.getWeekColMap() != null) {
            weekCnt = ctx.getWeekColMap().weekCount();
        }
        if (weekCnt < 1) {
            for (int c = weekStart; c < BottleneckConstants.COL_TAIL_START; c++) {
                if (BottleneckExcelUtils.cellString(wsOut, BottleneckConstants.ROW_HDR - 1, c - 1).isEmpty()) {
                    break;
                }
                weekCnt++;
            }
        }
        int ltFormulas = BottleneckOutputWeekHeaderBuilder.countLtDaysFormulas(wsOut, weekStart, weekCnt);
        if (weekCnt > 0 && ltFormulas < weekCnt) {
            throw new IllegalStateException("输出表「" + sheetName + "」天数行公式不足(需="
                    + weekCnt + "，实际=" + ltFormulas + ")，不得写成纯数值");
        }
        log.debug("[瓶颈集成] 表「{}」公式={} 源表直连={} 天数公式={}", sheetName, formulaCells, sourceRefs, ltFormulas);
        if (ctx.getWsStock() != null && firstMatRow > 0 && nMat > 0) {
            int stkCol = oc(ctx).rdStk();
            int pnCol = oc(ctx).pn();
            int expected = nMat;
            int stkN = countStockFormulasForModel(ctx, wsOut, stkCol, pnCol);
            if (ctx.getValidateProcItems() != null && ctx.getValidateProcOrder() != null) {
                expected = countMaterialBlocksInValidateScope(ctx);
            }
            if (stkN < expected) {
                String msg = "输出表「" + sheetName + "」库存列公式覆盖不足(期望="
                        + expected + " 块，检出=" + stkN + ")，"
                        + BottleneckExcelUtils.colLetter(stkCol) + " 列应有 SUMIFS/LET 公式（不删表）";
                BottleneckIntegrateOpLog opLog = ctx.getOpLog();
                if (opLog != null) {
                    opLog.warn("write", msg);
                }
                log.warn("[瓶颈集成] {}", msg);
            }
        }
    }

    private static int countStockFormulasForModel(BottleneckIntegrateContext ctx, Sheet wsOut,
                                                 int stkCol, int pnCol) {
        List<String> procOrder = ctx.getValidateProcOrder();
        Map<String, List<String>> procItems = ctx.getValidateProcItems();
        if (procOrder == null || procItems == null || procOrder.isEmpty()) {
            return 0;
        }
        int n = 0;
        int baseRow = BottleneckConstants.OUT_ROW_DATA_START;
        for (String planProc : procOrder) {
            List<String> grp = procItems.get(planProc);
            if (grp == null || grp.isEmpty()) {
                continue;
            }
            baseRow += BottleneckConstants.GROUP_HDR_ROWS;
            for (String matKey : grp) {
                BottleneckMaterialItem mat = ctx.getMatStore().get(matKey);
                if (mat == null) {
                    baseRow += BottleneckConstants.BLOCK_SIZE;
                    continue;
                }
                String pn = mat.getPn() == null ? "" : mat.getPn().trim();
                if (!pn.isEmpty() && blockHasStockFormula(wsOut, baseRow, stkCol, pnCol)) {
                    n++;
                }
                baseRow += BottleneckConstants.BLOCK_SIZE;
            }
        }
        return n;
    }

    private static int countMaterialBlocksInValidateScope(BottleneckIntegrateContext ctx) {
        List<String> procOrder = ctx.getValidateProcOrder();
        Map<String, List<String>> procItems = ctx.getValidateProcItems();
        if (procOrder == null || procItems == null) {
            return 0;
        }
        int n = 0;
        for (String planProc : procOrder) {
            List<String> grp = procItems.get(planProc);
            if (grp == null) {
                continue;
            }
            for (String matKey : grp) {
                BottleneckMaterialItem mat = ctx.getMatStore().get(matKey);
                if (mat == null) {
                    continue;
                }
                String pn = mat.getPn() == null ? "" : mat.getPn().trim();
                if (!pn.isEmpty()) {
                    n++;
                }
            }
        }
        return n;
    }

    private static boolean blockHasPn(Sheet wsOut, int mainR, int pnCol) {
        if (pnCol < 1) {
            return false;
        }
        int r0 = mainR - 1;
        int c0 = pnCol - 1;
        if (!BottleneckExcelUtils.cellString(wsOut, r0, c0).trim().isEmpty()) {
            return true;
        }
        Row row = wsOut.getRow(r0);
        if (row == null) {
            return false;
        }
        Cell cell = row.getCell(c0);
        return BottleneckExcelUtils.isFormulaCell(cell);
    }

    private static boolean blockHasStockFormula(Sheet wsOut, int mainR, int stkCol, int pnCol) {
        if (stkCol < 1) {
            return false;
        }
        for (int i = 0; i < BottleneckConstants.BLOCK_SIZE; i++) {
            int rowR = mainR + i;
            if (!blockHasPn(wsOut, rowR, pnCol)) {
                continue;
            }
            String f = BottleneckExcelUtils.cellFormulaText(wsOut, rowR - 1, stkCol - 1);
            if (f.contains("SUMIFS") || f.contains("库存数据") || f.contains("库存")) {
                return true;
            }
        }
        return false;
    }

    /** 输出区公式应直连 BOM/物料等源表，不再依赖 _L1Meta 缓存列 */
    private static int countDirectSourceFormulaRefs(BottleneckIntegrateContext ctx, Sheet wsOut) {
        int n = 0;
        n += countIfSheetPresent(ctx.getWsBom(), wsOut);
        n += countIfSheetPresent(ctx.getWsMat(), wsOut);
        n += countIfSheetPresent(ctx.getWsRd(), wsOut);
        n += countIfSheetPresent(ctx.getWsStock(), wsOut);
        n += countIfSheetPresent(ctx.getWsArrive(), wsOut);
        n += countIfSheetPresent(ctx.getWsPlan(), wsOut);
        return n;
    }

    private static int countIfSheetPresent(Sheet src, Sheet wsOut) {
        if (src == null) {
            return 0;
        }
        String name = src.getSheetName();
        return BottleneckExcelUtils.countFormulaCellsContaining(wsOut, name);
    }


    void writeMaterialBlockFormula(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow,
                                            BottleneckMaterialItem mat, String modelKey, String planProc,
                                            int weekCnt, int planDataRow) {
        int mainR = baseRow;
        int otherR = baseRow + 1;
        int arrR = baseRow + 2;
        String pn = mat.getPn() == null ? "" : mat.getPn().trim();

        writeBlockItemLabels(ctx, wsOut, baseRow);

        if (pn.isEmpty()) {
            return;
        }

        if (mat.isMerged()) {
            fillMaterialMetaMergedFormula(ctx, wsOut, baseRow, mat, modelKey, planProc, weekCnt, planDataRow);
            return;
        }

        BottleneckMaterialItem.Member mem = mat.getMembers().get(0);
        String planProcLit = BottleneckExcelUtils.formulaLit(planProc);
        BottleneckOutputColumnMap cols = oc(ctx);
        String pnAddr = BottleneckExcelUtils.colAddr(cols.pn(), mainR);
        String modelAddr = BottleneckExcelUtils.colAddr(cols.item(), mainR);

        BottleneckExcelUtils.setCellString(wsOut, mainR - 1, cols.pn() - 1, mat.getPn());
        resetBlockOverIssueColumn(ctx, wsOut, mainR);
        setItemPlanModelFormula(ctx, wsOut, mainR, cols.item(), modelKey, planProc);
        applyMemberMetaFormulas(ctx, wsOut, mainR, pnAddr, modelAddr, planProcLit, true, true,
                modelKey, planProc, mat.getPn());

        if (ctx.getWsRd() != null && ctx.getWsBom() != null && ctx.getBomColProject() > 0) {
            BottleneckExcelUtils.setFormula(wsOut, mainR - 1, cols.shared() - 1,
                    "=" + BottleneckFormulaBuilder.letSharedUsage(ctx, ctx.getWsRd(), pnAddr,
                            modelAddr, planProcLit));
        }

        applyStockColumnFormulas(ctx, wsOut, mainR, pnAddr, modelAddr, planProcLit);

        applyRdOtherWeekFormulas(ctx, wsOut, otherR, weekCnt, mainR, 1);
        applyArrivalWeekFormulas(ctx, wsOut, arrR, pnAddr, weekCnt);
        clearBlockOverIssueNonMemberRows(ctx, wsOut, mainR, 1);
        BottleneckBlockIdentityMerge.apply(wsOut, mainR, cols, mat, ctx.isMergePnColumn());
    }

    private void setItemPlanModelFormula(BottleneckIntegrateContext ctx, Sheet wsOut, int rowR,
                                          int itemCol, String modelKey, String planProc) {
        // 对齐数值版：机种写常量，供 $Q 行拼 _L1Meta/BOM 键；不做投产计划反查公式
        if (modelKey == null || modelKey.trim().isEmpty()) {
            BottleneckExcelUtils.clearCell(wsOut, rowR - 1, itemCol - 1);
            return;
        }
        BottleneckExcelUtils.setCellString(wsOut, rowR - 1, itemCol - 1, modelKey.trim());
    }

    private void applyStockColumnFormulas(BottleneckIntegrateContext ctx, Sheet wsOut, int rowR,
                                           String pnAddr, String modelAddr, String planProcLit) {
        Sheet wsStk = ctx.getWsStock();
        Sheet wsBom = ctx.getWsBom();
        if (wsStk == null) {
            return;
        }
        BottleneckOutputColumnMap cols = oc(ctx);
        BottleneckExcelUtils.setFormula(wsOut, rowR - 1, cols.rdStk() - 1,
                "=" + BottleneckFormulaBuilder.letStockRdMfg(ctx, wsStk, wsBom, ctx.getStkColRdStk(),
                        pnAddr, BottleneckConstants.STK_FAC_1000, modelAddr, planProcLit));
        BottleneckExcelUtils.setFormula(wsOut, rowR - 1, cols.rdStkM2000() - 1,
                "=" + BottleneckFormulaBuilder.letStockRdMfg(ctx, wsStk, wsBom, ctx.getStkColRdStk(),
                        pnAddr, BottleneckConstants.STK_FAC_2000, modelAddr, planProcLit));
        BottleneckExcelUtils.setFormula(wsOut, rowR - 1, cols.rdStkM5000() - 1,
                "=" + BottleneckFormulaBuilder.letStockRdMfg(ctx, wsStk, wsBom, ctx.getStkColRdStk(),
                        pnAddr, BottleneckConstants.STK_FAC_5000, modelAddr, planProcLit));
        BottleneckExcelUtils.setFormula(wsOut, rowR - 1, cols.rdOpen() - 1,
                "=" + BottleneckFormulaBuilder.letStockRdMfgAllFactories(ctx, wsStk, wsBom,
                        ctx.getStkColRdOpen(), pnAddr, modelAddr, planProcLit));
        BottleneckExcelUtils.setFormula(wsOut, rowR - 1, cols.rdOpr() - 1,
                "=" + BottleneckFormulaBuilder.letStockRdMfgAllFactories(ctx, wsStk, wsBom,
                        ctx.getStkColRdOpr(), pnAddr, modelAddr, planProcLit));
        applyStockColumnFormatsFromEmbed(ctx, wsOut, rowR, cols);
    }

    private void applyStockColumnFormatsFromEmbed(BottleneckIntegrateContext ctx, Sheet wsOut,
                                                   int rowR, BottleneckOutputColumnMap cols) {
        BottleneckOutputStockColumnFormats.applyForRow(ctx, wsOut, rowR, cols);
    }

    /** 写块后兜底：确保料号成员行库存列均为直连源表公式（版式粘贴后可能缺公式）。 */
    void ensureStockFormulasForBlock(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow,
                                      BottleneckMaterialItem mat, String modelKey, String planProc) {
        if (ctx.getWsStock() == null || mat == null) {
            return;
        }
        String pn = mat.getPn() == null ? "" : mat.getPn().trim();
        if (pn.isEmpty()) {
            return;
        }
        String planProcLit = BottleneckExcelUtils.formulaLit(planProc);
        int mainR = baseRow;
        BottleneckOutputColumnMap cols = oc(ctx);
        String modelAddr = BottleneckExcelUtils.colAddr(cols.item(), mainR);
        boolean wrote = false;

        if (mat.isMerged()) {
            for (int i = 0; i < mat.getMembers().size() && i < BottleneckConstants.BLOCK_SIZE; i++) {
                if (!isFirstMemberPn(mat.getMembers(), i)) {
                    continue;
                }
                int rowR = mainR + i;
                String pnAddr = BottleneckExcelUtils.colAddr(cols.pn(), rowR);
                applyStockColumnFormulas(ctx, wsOut, rowR, pnAddr, modelAddr, planProcLit);
                wrote = true;
            }
        } else {
            String pnAddr = BottleneckExcelUtils.colAddr(cols.pn(), mainR);
            applyStockColumnFormulas(ctx, wsOut, mainR, pnAddr, modelAddr, planProcLit);
            wrote = true;
        }
        if (!wrote && blockHasPn(wsOut, mainR, cols.pn())) {
            String pnAddr = BottleneckExcelUtils.colAddr(cols.pn(), mainR);
            applyStockColumnFormulas(ctx, wsOut, mainR, pnAddr, modelAddr, planProcLit);
        }
    }

    /** 组内贴版式后重刷库存列公式 */
    void reapplyStockFormulasForGroup(BottleneckIntegrateContext ctx, Sheet wsOut,
                                       int grpFirstRow, List<String> grp) {
        if (ctx.getWsStock() == null || grp == null || grp.isEmpty()) {
            return;
        }
        String modelKey = ctx.getIntegrateModelKey();
        String planProc = ctx.getIntegratePlanProc();
        int baseRow = grpFirstRow;
        for (String matKey : grp) {
            BottleneckMaterialItem mat = ctx.getMatStore().get(matKey);
            if (mat != null) {
                ensureStockFormulasForBlock(ctx, wsOut, baseRow, mat, modelKey, planProc);
            }
            baseRow += BottleneckConstants.BLOCK_SIZE;
        }
    }

    private void applyRdOtherWeekFormulas(BottleneckIntegrateContext ctx, Sheet wsOut, int otherR,
                                           int weekCnt, int mainR, int memberCount) {
        Sheet wsRd = ctx.getWsRd();
        if (wsRd == null || weekCnt < 1) {
            return;
        }
        BottleneckOutputColumnMap cols = oc(ctx);
        int n = Math.max(1, Math.min(memberCount, BottleneckConstants.BLOCK_SIZE));
        java.util.List<String> pnAddrs = new java.util.ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            pnAddrs.add(BottleneckExcelUtils.colAddr(cols.pn(), mainR + i));
        }
        String modelExcludeAddr = BottleneckExcelUtils.colAddr(cols.item(), mainR);
        for (int w = 1; w <= weekCnt; w++) {
            int col = cols.weekStart() + w - 1;
            BottleneckExcelUtils.setFormula(wsOut, otherR - 1, col - 1,
                    "=" + BottleneckFormulaBuilder.letRdOtherWeekSum(ctx, wsRd, col, pnAddrs, modelExcludeAddr));
        }
    }

    private void applyArrivalWeekFormulas(BottleneckIntegrateContext ctx, Sheet wsOut, int arrR,
                                           String pnAddr, int weekCnt) {
        Sheet wsArr = ctx.getWsArrive();
        if (wsArr == null || weekCnt < 1) {
            return;
        }
        for (int w = 1; w <= weekCnt; w++) {
            int col = oc(ctx).weekStart() + w - 1;
            BottleneckExcelUtils.setFormula(wsOut, arrR - 1, col - 1,
                    "=" + BottleneckFormulaBuilder.letArrivalLookup(ctx, wsArr, col, pnAddr));
        }
    }

    void applyBlockFormulas(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow,
                                     int weekCnt, int planDataRow, String factory,
                                     BottleneckMaterialItem mat) {
        int mainR = baseRow;
        int otherR = baseRow + 1;
        int arrR = baseRow + 2;
        int prodR = baseRow + 3;
        int ordR = baseRow + 4;

        BottleneckOutputColumnMap cols = oc(ctx);
        if (weekCnt > 0) {
            for (int w = 1; w <= weekCnt; w++) {
                int col = cols.weekStart() + w - 1;
                String cLet = BottleneckExcelUtils.colLetter(col);
                BottleneckExcelUtils.setFormula(wsOut, mainR - 1, col - 1,
                        "=" + BottleneckFormulaBuilder.mainWeekQty(planDataRow, mainR, ordR, col, cols));
                BottleneckExcelUtils.setFormula(wsOut, prodR - 1, col - 1,
                        "=" + BottleneckFormulaBuilder.gapProdCumulative(cols, mainR, otherR, arrR, ordR, cLet, factory));
                BottleneckExcelUtils.setFormula(wsOut, ordR - 1, col - 1,
                        "=" + BottleneckFormulaBuilder.gapOrdCumulative(cols, mainR, otherR, arrR, ordR, cLet, factory));
            }
        }

        // 尾部公式在组内贴版式后统一写入；缺料天数数组公式在整机种末步写入
    }

    /** 对齐 VBA WriteBlockTailFormulas（不含缺料天数；缺料天数见 {@link #applyGroupGapDaysFormulas}） */
    private void writeBlockTailFormulas(BottleneckIntegrateContext ctx, Sheet wsOut, int mainR,
                                         BottleneckOutputColumnMap cols, BottleneckMaterialItem mat) {
        int otherR = mainR + 1;
        int ordR = mainR + BottleneckConstants.BLOCK_SIZE - 1;
        int periodEnd = resolvePeriodEndCol(ctx, cols);
        int tailStart = ctx.getColGapDays();
        int tailEnd = ctx.getTailEndOut();
        if (tailStart < 1) {
            if (ctx.getOpLog() != null) {
                ctx.getOpLog().warn("write", "尾部列未映射(colGapDays=" + tailStart
                        + ")，跳过 tail 公式 row=" + mainR);
            }
            return;
        }
        if (tailEnd < tailStart) {
            tailEnd = ctx.getColOrderNote() > 0 ? ctx.getColOrderNote()
                    : ctx.outColFromEmbed(BottleneckConstants.COL_TAIL_END);
        }

        String pnAddr = BottleneckExcelUtils.colAddr(cols.pn(), mainR);
        String moqAddr = "";
        if (ctx.getColMoq() > 0 && ctx.getWsMat() != null && ctx.getMatColMoq() > 0) {
            moqAddr = BottleneckExcelUtils.colAddr(ctx.getColMoq(), mainR);
            BottleneckExcelUtils.setFormula(wsOut, mainR - 1, ctx.getColMoq() - 1,
                    "=" + "IFERROR(" + BottleneckFormulaBuilder.letPnLookup(ctx, ctx.getWsMat(),
                    ctx.getMatColPn(), ctx.getMatColMoq(), pnAddr, "0") + ",0)");
        }

        String projLtAddr = "";
        String totalLtAddr = "";
        String projReplAddr = "";
        String totalReplAddr = "";

        if (ctx.getColProjLt() > 0) {
            BottleneckExcelUtils.setFormula(wsOut, mainR - 1, ctx.getColProjLt() - 1,
                    "=" + BottleneckFormulaBuilder.tailLtDemand(cols, mainR, otherR, periodEnd, false));
            projLtAddr = BottleneckExcelUtils.colAddr(ctx.getColProjLt(), mainR);
        }
        if (ctx.getColTotalLt() > 0) {
            BottleneckExcelUtils.setFormula(wsOut, mainR - 1, ctx.getColTotalLt() - 1,
                    "=" + BottleneckFormulaBuilder.tailLtDemand(cols, mainR, otherR, periodEnd, true));
            totalLtAddr = BottleneckExcelUtils.colAddr(ctx.getColTotalLt(), mainR);
        }
        if (ctx.getColProjRepl() > 0 && !projLtAddr.isEmpty()) {
            BottleneckExcelUtils.setFormula(wsOut, mainR - 1, ctx.getColProjRepl() - 1,
                    "=" + BottleneckFormulaBuilder.tailReplCalc(cols, mainR, ordR, projLtAddr));
            projReplAddr = BottleneckExcelUtils.colAddr(ctx.getColProjRepl(), mainR);
        }
        if (ctx.getColTotalRepl() > 0 && !totalLtAddr.isEmpty()) {
            BottleneckExcelUtils.setFormula(wsOut, mainR - 1, ctx.getColTotalRepl() - 1,
                    "=" + BottleneckFormulaBuilder.tailReplCalc(cols, mainR, ordR, totalLtAddr));
            totalReplAddr = BottleneckExcelUtils.colAddr(ctx.getColTotalRepl(), mainR);
        }
        if (ctx.getColReplenQty() > 0 && !projReplAddr.isEmpty() && !totalReplAddr.isEmpty()
                && !moqAddr.isEmpty() && !projLtAddr.isEmpty()) {
            BottleneckExcelUtils.setFormula(wsOut, mainR - 1, ctx.getColReplenQty() - 1,
                    "=" + BottleneckFormulaBuilder.tailReplenQty(projReplAddr, totalReplAddr, moqAddr, projLtAddr));
        }
        if (ctx.getColStockKit() > 0) {
            BottleneckExcelUtils.setFormula(wsOut, mainR - 1, ctx.getColStockKit() - 1,
                    "=" + BottleneckFormulaBuilder.tailStockKitQty(cols, mainR, otherR, ordR));
        }
        if (ctx.getColRatio() > 0 && !projLtAddr.isEmpty() && !totalLtAddr.isEmpty()) {
            BottleneckExcelUtils.setFormula(wsOut, mainR - 1, ctx.getColRatio() - 1,
                    "=" + BottleneckFormulaBuilder.tailLtRatio(projLtAddr, totalLtAddr));
        }
        if (ctx.getColOrderNote() > 0) {
            BottleneckExcelUtils.setCellString(wsOut, mainR - 1, ctx.getColOrderNote() - 1, "");
        }

        clearBlockTailNonMainRows(wsOut, mainR, tailStart, tailEnd);
    }

    private void writeBlockGapDaysFormula(BottleneckIntegrateContext ctx, Sheet wsOut, int mainR,
                                           BottleneckOutputColumnMap cols, int ordR, int periodEnd) {
        if (ctx.getColGapDays() < 1) {
            return;
        }
        String f = BottleneckFormulaBuilder.tailGapDays(cols, mainR, ordR, periodEnd);
        BottleneckExcelUtils.setFormula(wsOut, mainR - 1, ctx.getColGapDays() - 1, "=" + f);
    }

    private static int resolvePeriodEndCol(BottleneckIntegrateContext ctx, BottleneckOutputColumnMap cols) {
        return BottleneckOutputConditionalFormats.getPeriodDataEndCol(ctx);
    }

    /** 对齐 VBA ClearBlockTailNonMainRows：仅清空 mainR+1…ordR，保留主行尾部公式 */
    private void clearBlockTailNonMainRows(Sheet wsOut, int mainR, int tailStartCol, int tailEndCol) {
        BottleneckTailColumnUtils.clearBlockTailNonMainRows(wsOut, mainR, tailStartCol, tailEndCol);
    }

    /** 整机种末步：周表头/天数行/订单缺口行就绪后，批量写缺料天数数组公式 */
    private void applyGroupGapDaysFormulas(BottleneckIntegrateContext ctx, Sheet wsOut,
                                            int grpFirstRow, List<String> grp) {
        if (ctx.getColGapDays() < 1 || grp == null || grp.isEmpty()) {
            return;
        }
        BottleneckOutputColumnMap cols = oc(ctx);
        int periodEnd = resolvePeriodEndCol(ctx, cols);
        int baseRow = grpFirstRow;
        for (String matKey : grp) {
            BottleneckMaterialItem mat = ctx.getMatStore().get(matKey);
            if (mat == null) {
                baseRow += BottleneckConstants.BLOCK_SIZE;
                continue;
            }
            String pn = mat.getPn() == null ? "" : mat.getPn().trim();
            if (!pn.isEmpty()) {
                writeBlockGapDaysFormula(ctx, wsOut, baseRow, cols,
                        baseRow + BottleneckConstants.BLOCK_SIZE - 1, periodEnd);
            }
            baseRow += BottleneckConstants.BLOCK_SIZE;
        }
    }

    /** 版式尾部格式粘贴后重刷公式（POI setCellStyle 可能冲掉主行尾部公式） */
    void reapplyGroupTailFormulas(BottleneckIntegrateContext ctx, Sheet wsOut,
                                           int grpFirstRow, List<String> grp) {
        BottleneckOutputColumnMap cols = oc(ctx);
        int baseRow = grpFirstRow;
        for (String matKey : grp) {
            BottleneckMaterialItem mat = ctx.getMatStore().get(matKey);
            if (mat == null) {
                baseRow += BottleneckConstants.BLOCK_SIZE;
                continue;
            }
            String pn = mat.getPn() == null ? "" : mat.getPn().trim();
            if (!pn.isEmpty()) {
                writeBlockTailFormulas(ctx, wsOut, baseRow, cols, mat);
            }
            baseRow += BottleneckConstants.BLOCK_SIZE;
        }
    }

    private void fillMaterialMetaMergedFormula(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow,
                                                BottleneckMaterialItem mat, String modelKey, String planProc,
                                                int weekCnt, int planDataRow) {
        int mainR = baseRow;
        BottleneckOutputColumnMap cols = oc(ctx);
        String modelAddr = BottleneckExcelUtils.colAddr(cols.item(), mainR);

        BottleneckExcelUtils.clearRange(wsOut, mainR - 1, cols.pn() - 1,
                mainR + BottleneckConstants.BLOCK_SIZE - 2, cols.rdOpen() - 1);

        resetBlockOverIssueColumn(ctx, wsOut, mainR);
        setItemPlanModelFormula(ctx, wsOut, mainR, cols.item(), modelKey, planProc);

        Sheet wsMat = ctx.getWsMat();
        Sheet wsBom = ctx.getWsBom();
        Sheet wsStk = ctx.getWsStock();
        Sheet wsRd = ctx.getWsRd();
        String planProcLit = BottleneckExcelUtils.formulaLit(planProc);

        for (int i = 0; i < mat.getMembers().size() && i < BottleneckConstants.BLOCK_SIZE; i++) {
            int rowR = mainR + i;
            BottleneckMaterialItem.Member mem = mat.getMembers().get(i);
            BottleneckExcelUtils.setCellString(wsOut, rowR - 1, cols.pn() - 1, mem.getPn());
            String pnAddr = BottleneckExcelUtils.colAddr(cols.pn(), rowR);
            // 互替分组：用量只写套内首行（替代料号行不写用量）
            applyMemberMetaFormulas(ctx, wsOut, rowR, pnAddr, modelAddr, planProcLit, false, i == 0,
                    modelKey, planProc, mem.getPn());
            if (i > 0) {
                BottleneckExcelUtils.clearCell(wsOut, rowR - 1, cols.qty() - 1);
            }
            if (wsStk != null && isFirstMemberPn(mat.getMembers(), i)) {
                applyStockColumnFormulas(ctx, wsOut, rowR, pnAddr, modelAddr, planProcLit);
            }
        }

        if (wsMat != null) {
            String pnMain = BottleneckExcelUtils.colAddr(cols.pn(), mainR);
            setMatLookupFormula(ctx, wsOut, mainR, cols.buy(), ctx.getMatColBuy(), pnMain);
            setMatLookupFormula(ctx, wsOut, mainR, cols.category(), ctx.getMatColCategory(), pnMain);
            // 套内第一行 L/T：仅查第一个料号，替代料号不参与合计（对齐业务：只显示首条 L/T）
            setMatLookupNumFormula(ctx, wsOut, mainR, cols.lt(), ctx.getMatColLt(), pnMain);
        }
        if (wsRd != null && wsBom != null && ctx.getBomColProject() > 0) {
            String pnMain = BottleneckExcelUtils.colAddr(cols.pn(), mainR);
            BottleneckExcelUtils.setFormula(wsOut, mainR - 1, cols.shared() - 1,
                    "=" + BottleneckFormulaBuilder.letSharedUsage(ctx, wsRd, pnMain, modelAddr, planProcLit));
        }
        applyRdOtherWeekFormulas(ctx, wsOut, mainR + 1, weekCnt, mainR,
                Math.max(1, Math.min(mat.getMembers().size(), BottleneckConstants.BLOCK_SIZE)));
        applyArrivalWeekFormulas(ctx, wsOut, mainR + 2,
                BottleneckExcelUtils.colAddr(cols.pn(), mainR), weekCnt);
        clearBlockOverIssueNonMemberRows(ctx, wsOut, mainR, mat.getMembers().size());
        BottleneckBlockIdentityMerge.apply(wsOut, mainR, cols, mat, ctx.isMergePnColumn());
    }

    /** 对齐 VBA FillMaterialMetaBlockFormula / FillMaterialMetaMergedFormula 元数据列 */
    private void applyMemberMetaFormulas(BottleneckIntegrateContext ctx, Sheet wsOut, int rowR,
                                          String pnAddr, String modelAddr, String planProcLit,
                                          boolean includeMainOnlyCols, boolean writeQty,
                                          String modelKey, String planProc, String pn) {
        Sheet wsMat = ctx.getWsMat();
        Sheet wsBom = ctx.getWsBom();
        BottleneckOutputColumnMap cols = oc(ctx);

        // 供应商：只读 BOM「Suppier/供应商」，机种+料号；不回退物料主数据
        if (wsBom != null && ctx.getBomColSupp() > 0) {
            BottleneckExcelUtils.setFormula(wsOut, rowR - 1, cols.supp() - 1,
                    "=" + BottleneckFormulaBuilder.bomSuppByModelPn(ctx, wsBom, modelAddr, pnAddr));
        }

        if (wsMat != null) {
            setMatLookupFormula(ctx, wsOut, rowR, cols.desc(), ctx.getMatColDesc(), pnAddr);
            setMatLookupFormula(ctx, wsOut, rowR, cols.ver(), ctx.getMatColVer(), pnAddr);
            if (includeMainOnlyCols) {
                setMatLookupFormula(ctx, wsOut, rowR, cols.buy(), ctx.getMatColBuy(), pnAddr);
                setMatLookupFormula(ctx, wsOut, rowR, cols.category(), ctx.getMatColCategory(), pnAddr);
                setMatLookupNumFormula(ctx, wsOut, rowR, cols.lt(), ctx.getMatColLt(), pnAddr);
            }
        } else if (wsBom != null) {
            setBomLookupFormula(ctx, wsOut, rowR, cols.desc(), ctx.getBomColDesc(),
                    modelAddr, planProcLit, pnAddr);
        }
        if (writeQty && wsBom != null) {
            setBomLookupNumFormula(ctx, wsOut, rowR, cols.qty(), ctx.getBomColQty(),
                    modelAddr, planProcLit, pnAddr, modelKey, planProc, pn);
        }
        applyOverIssueFormulaAtRow(ctx, wsOut, rowR, pnAddr);
    }

    /** VBA FormulaMatLookup */
    private void setMatLookupFormula(BottleneckIntegrateContext ctx, Sheet wsOut, int rowR, int outCol,
                                      int returnCol, String pnAddr) {
        Sheet wsMat = ctx.getWsMat();
        if (wsMat == null || returnCol < 1) {
            return;
        }
        BottleneckExcelUtils.setFormula(wsOut, rowR - 1, outCol - 1,
                "=" + BottleneckFormulaBuilder.letPnLookup(ctx, wsMat, ctx.getMatColPn(), returnCol, pnAddr, "\"\""));
    }

    /** VBA FormulaMatLookupNum → FormulaNumIfErr0 */
    private void setMatLookupNumFormula(BottleneckIntegrateContext ctx, Sheet wsOut, int rowR, int outCol,
                                         int returnCol, String pnAddr) {
        Sheet wsMat = ctx.getWsMat();
        if (wsMat == null || returnCol < 1) {
            return;
        }
        String inner = BottleneckFormulaBuilder.letPnLookup(ctx, wsMat, ctx.getMatColPn(), returnCol, pnAddr, "0");
        BottleneckExcelUtils.setFormula(wsOut, rowR - 1, outCol - 1,
                "=" + "IFERROR(" + inner + ",0)");
        BottleneckExcelUtils.ensureCellDataFormat(wsOut, rowR - 1, outCol - 1, ctx.getWorkbook(), "0");
    }

    /** VBA FormulaBomLookup */
    private void setBomLookupFormula(BottleneckIntegrateContext ctx, Sheet wsOut, int rowR, int outCol,
                                      int returnCol, String modelAddr, String planProcLit, String pnAddr) {
        Sheet wsBom = ctx.getWsBom();
        if (wsBom == null || returnCol < 1) {
            return;
        }
        BottleneckExcelUtils.setFormula(wsOut, rowR - 1, outCol - 1,
                "=" + BottleneckFormulaBuilder.letBomLookup(ctx, wsBom, returnCol,
                        modelAddr, planProcLit, pnAddr, "\"\""));
    }

    /** VBA FormulaBomLookupNum */
    private void setBomLookupNumFormula(BottleneckIntegrateContext ctx, Sheet wsOut, int rowR, int outCol,
                                         int returnCol, String modelAddr, String planProcLit, String pnAddr,
                                         String modelKey, String planProc, String pn) {
        Sheet wsBom = ctx.getWsBom();
        if (wsBom == null || returnCol < 1) {
            return;
        }
        BottleneckExcelUtils.setFormula(wsOut, rowR - 1, outCol - 1,
                "=" + BottleneckFormulaBuilder.letBomLookupNum(ctx, wsBom, returnCol,
                        modelAddr, planProcLit, pnAddr, modelKey, planProc, pn));
        BottleneckExcelUtils.ensureCellDataFormat(wsOut, rowR - 1, outCol - 1, ctx.getWorkbook(), "0");
    }

    /** 输出超领：物料主数据「装配报废率」，仅按料号 */
    private void applyOverIssueFormulaAtRow(BottleneckIntegrateContext ctx, Sheet wsOut, int rowR, String pnAddr) {
        BottleneckOutputColumnMap cols = oc(ctx);
        if (ctx.getWsMat() == null || ctx.getMatColAssemblyScrap() < 1) {
            BottleneckExcelUtils.clearCell(wsOut, rowR - 1, cols.overIssue() - 1);
            return;
        }
        BottleneckExcelUtils.setFormula(wsOut, rowR - 1, cols.overIssue() - 1,
                "=" + BottleneckFormulaBuilder.matAssemblyScrapDisplay(ctx, pnAddr));
        BottleneckExcelUtils.ensureCellDataFormat(wsOut, rowR - 1, cols.overIssue() - 1, ctx.getWorkbook(), "0");
    }

    /** 料号块写超领前先清空整块，再仅成员行写物料装配报废率公式 */
    private void resetBlockOverIssueColumn(BottleneckIntegrateContext ctx, Sheet wsOut, int mainR) {
        int overCol = oc(ctx).overIssue() - 1;
        int end = mainR + BottleneckConstants.BLOCK_SIZE - 1;
        for (int r = mainR; r <= end; r++) {
            BottleneckExcelUtils.clearCell(wsOut, r - 1, overCol);
        }
    }

    /**
     * 对齐 VBA：仅成员行写 {@link BottleneckFormulaBuilder#matAssemblyScrapDisplay}；
     * 块内其余行保持空白。
     */
    private void clearBlockOverIssueNonMemberRows(BottleneckIntegrateContext ctx, Sheet wsOut, int mainR, int memberCount) {
        int overCol = oc(ctx).overIssue() - 1;
        int end = mainR + BottleneckConstants.BLOCK_SIZE - 1;
        for (int r = mainR + Math.max(memberCount, 0); r <= end; r++) {
            BottleneckExcelUtils.clearCell(wsOut, r - 1, overCol);
        }
    }

    private static boolean isFirstMemberPn(List<BottleneckMaterialItem.Member> members, int idx) {
        if (members == null || idx < 0 || idx >= members.size()) {
            return false;
        }
        String pn = members.get(idx).getPn();
        if (pn == null || pn.isEmpty()) {
            return false;
        }
        String key = pn.trim().toUpperCase(Locale.ROOT);
        for (int i = 0; i < idx; i++) {
            String other = members.get(i).getPn();
            if (other != null && other.trim().equalsIgnoreCase(key)) {
                return false;
            }
        }
        return true;
    }

    void writeBlockItemLabels(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow) {
        int otherR = baseRow + 1;
        int arrR = baseRow + 2;
        int itemCol = oc(ctx).item() - 1;
        BottleneckExcelUtils.setFormula(wsOut, otherR - 1, itemCol, "=" + BottleneckExcelUtils.formulaLit(ctx.getLblOther()));
        BottleneckExcelUtils.setFormula(wsOut, arrR - 1, itemCol, "=" + BottleneckExcelUtils.formulaLit(ctx.getLblArrive()));
        BottleneckExcelUtils.setFormula(wsOut, baseRow + 3 - 1, itemCol, "=" + BottleneckExcelUtils.formulaLit(ctx.getLblProdGap()));
        BottleneckExcelUtils.setFormula(wsOut, baseRow + 4 - 1, itemCol, "=" + BottleneckExcelUtils.formulaLit(ctx.getLblOrdGap()));
    }

}

