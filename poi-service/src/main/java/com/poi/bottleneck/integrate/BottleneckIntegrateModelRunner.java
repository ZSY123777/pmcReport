package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * 瓶颈集成共用编排：BOM 分组、输出表布局、机型循环（块内容由 {@link BottleneckIntegrateBlockHandler} 写入）。
 */
@Component
public class BottleneckIntegrateModelRunner {

    /** 前端勾选的机种过滤；selected 为空则返回全部。比较前做 normalize，避免不可见字符导致勾了却对不上。 */
    public static List<String> filterSelectedModels(List<String> all, List<String> selected) {
        if (all == null || all.isEmpty()) {
            return List.of();
        }
        if (selected == null || selected.isEmpty()) {
            return all;
        }
        Set<String> want = new LinkedHashSet<>();
        for (String sel : selected) {
            String key = modelFilterKey(sel);
            if (!key.isEmpty()) {
                want.add(key);
            }
        }
        if (want.isEmpty()) {
            return all;
        }
        List<String> out = new ArrayList<>();
        for (String model : all) {
            if (model == null) {
                continue;
            }
            if (want.contains(modelFilterKey(model))) {
                out.add(model);
            }
        }
        return out;
    }

    static String modelFilterKey(String model) {
        return BottleneckExcelUtils.normalizeText(model == null ? "" : model)
                .trim()
                .toUpperCase(Locale.ROOT);
    }

    /** 过滤后为空时的可读错误（含勾选与可集成列表，便于排查传参/编码问题） */
    public static String buildEmptySelectionMsg(List<String> all, List<String> selected) {
        StringBuilder sb = new StringBuilder("未选择任何可集成机种");
        if (selected != null && !selected.isEmpty()) {
            sb.append("：勾选 ").append(quoteList(selected));
            sb.append(" 与可集成列表对不上");
        }
        if (all != null && !all.isEmpty()) {
            sb.append("；当前可集成 ").append(quoteList(all));
        }
        return sb.toString();
    }

    private static String quoteList(List<String> items) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                sb.append(" ； ");
            }
            sb.append('「').append(items.get(i)).append('」');
        }
        sb.append(']');
        return sb.toString();
    }

    public List<String> prepareIntegratableModels(BottleneckIntegrateContext ctx, StringBuilder planSkipLog) {
        ctx.setPlanModelDataset(loadDistinctPlanModels(ctx));
        if (ctx.getOpLog() != null) {
            ctx.getOpLog().step("init", "投产计划去重机种数=" + ctx.getPlanModelDataset().size()
                    + " → " + String.join(" | ", ctx.getPlanModelDataset()));
        }
        return collectIntegratableModels(ctx, planSkipLog);
    }

    public String buildNoIntegratableModelsMsg(BottleneckIntegrateContext ctx, StringBuilder planSkipLog) {
        StringBuilder msg = new StringBuilder("没有可集成的机型（投产计划机种去重后，BOM 行需能归属到对应机种）");
        msg.append("（BOM表头行=").append(ctx.getBomHdrRow())
                .append(" 机种=").append(BottleneckExcelUtils.colLetter(ctx.getBomColModel()))
                .append(" 制程=").append(BottleneckExcelUtils.colLetter(ctx.getBomColProc()))
                .append(" 料号=").append(BottleneckExcelUtils.colLetter(ctx.getBomColPn()))
                .append("；投产计划表头行=").append(ctx.getPlanHdrRow())
                .append(" 机型=").append(BottleneckExcelUtils.colLetter(ctx.getPlanColModel()))
                .append(" 制程=").append(BottleneckExcelUtils.colLetter(ctx.getPlanColProc()))
                .append("）");
        if (planSkipLog != null && planSkipLog.length() > 0) {
            msg.append("\n未匹配样例：\n").append(planSkipLog);
        }
        return msg.toString();
    }

    public int integrateOneModel(BottleneckIntegrateContext ctx, String modelKey,
                                  BottleneckIntegrateResult result, StringBuilder modelSkipLog,
                                  BottleneckIntegrateBlockHandler handler) {
        BottleneckIntegrateOpLog opLog = ctx.getOpLog();
        if (opLog != null) {
            opLog.step("output", "导出机型「" + modelKey + "」");
        }
        ctx.clearIntegrateLookupCaches();

        Map<String, List<String>> procItems = new LinkedHashMap<>();
        int bomRowsScanned = collectBomGrouped(ctx, modelKey, procItems);
        if (procItems.isEmpty()) {
            modelSkipLog.append("  · ").append(modelKey).append(" → BOM无制程/料号块\n");
            if (opLog != null) {
                opLog.warn("bom", "「" + modelKey + "」BOM扫描行=" + bomRowsScanned + " 无匹配制程/料号块");
            }
            return 0;
        }

        List<String> procOrder = buildPlanProcOrder(procItems);
        if (procOrder.isEmpty()) {
            modelSkipLog.append("  · ").append(modelKey).append(" → BOM无制程/料号块\n");
            if (opLog != null) {
                opLog.warn("bom", "「" + modelKey + "」制程序列为空");
            }
            return 0;
        }
        if (opLog != null) {
            StringBuilder procDetail = new StringBuilder();
            procDetail.append("「").append(modelKey).append("」制程数=").append(procOrder.size());
            for (String proc : procOrder) {
                List<String> grp = procItems.get(proc);
                procDetail.append(" | ").append(proc).append("(").append(grp == null ? 0 : grp.size()).append("块)");
            }
            opLog.step("bom", procDetail.toString());
        }

        Sheet wsOut = prepareOutputSheet(ctx, modelKey);
        String outSheetName = wsOut.getSheetName();
        result.getOutputSheetNames().add(outSheetName);

        int weekCnt = capOutputWeekCount(ctx, getWeekColumnCountFromPlan(ctx));
        handler.buildOutputWeekHeaders(ctx, wsOut, weekCnt);
        handler.onOutputSheetReady(ctx, modelKey, wsOut, weekCnt);
        if (opLog != null) {
            opLog.step("output", "表「" + wsOut.getSheetName() + "」周数=" + weekCnt
                    + " 末列=" + BottleneckExcelUtils.colLetter(getOutputLastCol(ctx, weekCnt)));
        }

        ctx.getPlanProcRowCache().clear();
        int baseRow = BottleneckConstants.OUT_ROW_DATA_START;
        int nMat = 0;
        int firstMatRow = -1;

        for (String planProc : procOrder) {
            List<String> grp = procItems.get(planProc);
            if (grp == null || grp.isEmpty()) {
                continue;
            }
            int procTotal = grp.size();
            int procDone = 0;
            int planDataRow = baseRow;
            int planRow = findPlanDataRow(ctx, modelKey, planProc);
            int fmtLastCol = Math.min(getLayoutLastCol(ctx), getOutputLastCol(ctx, weekCnt));
            copyProcGroupHeaderStyles(ctx, wsOut, baseRow, fmtLastCol);
            handler.writeProcGroupHeader(ctx, wsOut, modelKey, baseRow, planProc, weekCnt, planRow);
            // 写完组头后再贴一次黄底（对齐 VBA ApplyGroupHeaderRowStyle；并补齐空列断色）
            copyProcGroupHeaderStyles(ctx, wsOut, baseRow, fmtLastCol);
            int matFirstRow = baseRow + BottleneckConstants.GROUP_HDR_ROWS;
            baseRow = matFirstRow;
            String factory = getPlanFactoryValue(ctx, planRow);
            ctx.setIntegrateModelKey(modelKey);
            ctx.setIntegratePlanProc(planProc);
            ctx.setIntegrateFactory(factory);
            ctx.setIntegrateGroupHdrRow(planDataRow);
            ctx.setIntegratePlanRow(planRow);
            if (opLog != null) {
                opLog.step("write", "组头 机种=" + modelKey + " 制程=" + planProc
                        + " 计划行=" + planRow + " 工厂=" + (factory.isEmpty() ? "(空)" : factory)
                        + " 料号块=" + grp.size() + " 起始行=" + baseRow);
            }

            for (String matKey : grp) {
                BottleneckMaterialItem mat = ctx.getMatStore().get(matKey);
                if (mat == null) {
                    if (opLog != null) {
                        opLog.warn("write", "matKey未找到: " + matKey);
                    }
                    continue;
                }
                copyMaterialBlockLayoutStyles(ctx, wsOut, baseRow, fmtLastCol);
                String pn = mat.getPn() == null ? "" : mat.getPn().trim();
                if (!pn.isEmpty() && firstMatRow < 0) {
                    firstMatRow = baseRow;
                }
                handler.writeMaterialBlock(ctx, wsOut, baseRow, mat, modelKey, planProc, weekCnt, planDataRow);
                if (!pn.isEmpty()) {
                    nMat++;
                    handler.applyMaterialBlock(ctx, wsOut, baseRow, weekCnt, planDataRow, factory, mat);
                } else if (opLog != null) {
                    opLog.warn("write", "空料号块 row=" + baseRow + " key=" + matKey);
                }
                procDone++;
                if (opLog != null && (procDone == procTotal)) {
                    opLog.step("write", "块进度 机种=" + modelKey
                            + " 制程=" + planProc
                            + " " + procDone + "/" + procTotal
                            + " 已写料号块=" + nMat, "SUM");
                }
                baseRow += BottleneckConstants.BLOCK_SIZE;
            }
            if (!grp.isEmpty()) {
                applyGroupTailFormatsFromEmbed(ctx, wsOut, matFirstRow, grp);
                handler.afterProcGroupBlocks(ctx, wsOut, matFirstRow, grp, weekCnt);
                if (opLog != null) {
                    opLog.step("write", "制程完成 机种=" + modelKey
                            + " 制程=" + planProc
                            + " 块数=" + procTotal
                            + " 累计料号块=" + nMat, "SUM");
                }
            }
        }

        if (nMat == 0) {
            modelSkipLog.append("  · ").append(modelKey).append(" → 无可集成料号块\n");
            wbRemoveSheet(ctx.getWorkbook(), outSheetName);
            result.getOutputSheetNames().remove(outSheetName);
            if (opLog != null) {
                opLog.warn("output", "「" + modelKey + "」删除空输出表（无可集成料号块）");
            }
            return 0;
        }

        int dataLastCol = getOutputLastCol(ctx, weekCnt);
        applyOutputFormats(ctx, wsOut, procOrder, procItems, dataLastCol, baseRow - 1);
        BottleneckExcelUtils.copyLayoutColumnWidths(ctx.getWsUser(), wsOut, dataLastCol, ctx.getLayoutColLead());
        handler.finishModel(ctx, wsOut, modelKey, procOrder, procItems, weekCnt, baseRow - 1, firstMatRow);

        BottleneckOutputWeekMetaWriter.hideWeekMetaRows(wsOut);

        applyFinalPeriodNegativeRedFont(ctx, wsOut, baseRow - 1);
        BottleneckRemarkCopier.copyRemarksFromPriorSheet(ctx, modelKey, wsOut, opLog);
        stampOutputSheetMarker(wsOut, modelKey);
        applyOutputHeaderFieldNotes(ctx, wsOut, dataLastCol);
        ctx.setValidateProcOrder(procOrder);
        ctx.setValidateProcItems(procItems);
        handler.prepareForValidate(ctx, wsOut, modelKey, procOrder, procItems);
        try {
            handler.validateOutputSheet(ctx, wsOut, nMat, firstMatRow);
        } catch (IllegalStateException e) {
            if (opLog != null) {
                opLog.fail("write", e.getMessage());
            }
            modelSkipLog.append("  · ").append(modelKey).append(" → ").append(e.getMessage()).append("\n");
            if (opLog != null) {
                opLog.warn("output", "「" + outSheetName + "」校验未通过但保留输出表，请检查公式列");
            }
            return nMat;
        }
        if (opLog != null) {
            opLog.step("output", "完成「" + outSheetName + "」料号块=" + nMat
                    + " 制程组=" + procOrder.size() + " 数据末行=" + (baseRow - 1)
                    + " 末列=" + BottleneckExcelUtils.colLetter(dataLastCol)
                    + " 模式=" + handler.modeTag());
        }
        return nMat;
    }

    public int findPlanDataRow(BottleneckIntegrateContext ctx, String modelKey, String planProc) {
        String cacheKey = planRowCacheKey(modelKey, planProc);
        Integer cached = ctx.getPlanProcRowCache().get(cacheKey);
        if (cached != null) {
            return cached;
        }
        Sheet wsPlan = ctx.getWsPlan();
        int last = BottleneckExcelUtils.lastRowWithData(wsPlan, ctx.getPlanColModel() - 1) + 1;
        for (int r = ctx.sheetDataStartRow(wsPlan); r <= last; r++) {
            if (!BottleneckExcelUtils.modelMatches(
                    BottleneckExcelUtils.cellString(wsPlan, r - 1, ctx.getPlanColModel() - 1), modelKey)) {
                continue;
            }
            String proc = BottleneckExcelUtils.cellString(wsPlan, r - 1, ctx.getPlanColProc() - 1);
            if (planProc.equalsIgnoreCase(proc)) {
                ctx.getPlanProcRowCache().put(cacheKey, r);
                return r;
            }
        }
        ctx.getPlanProcRowCache().put(cacheKey, 0);
        return 0;
    }

    private static BottleneckOutputColumnMap oc(BottleneckIntegrateContext ctx) {
        BottleneckOutputColumnMap m = ctx.getOutCols();
        if (m == null) {
            m = BottleneckOutputColumnMap.resolve(ctx);
            ctx.setOutCols(m);
        }
        return m;
    }

    private List<String> collectIntegratableModels(BottleneckIntegrateContext ctx, StringBuilder skipLog) {
        Sheet wsBom = ctx.getWsBom();
        Sheet wsPlan = ctx.getWsPlan();
        List<String> planModels = ctx.getPlanModelDataset();
        if (wsBom == null || wsPlan == null || planModels == null || planModels.isEmpty()) {
            if (skipLog != null) {
                skipLog.append("缺 BOM、投产计划或计划机种为空");
            }
            return List.of();
        }
        ctx.getPlanProcRowCache().clear();
        List<String> out = new ArrayList<>();
        for (String planModel : planModels) {
            if (hasIntegratableBomRowsForPlanModel(ctx, planModel)) {
                out.add(planModel);
            } else if (skipLog != null) {
                skipLog.append("  · ").append(planModel)
                        .append(" → 过滤后 BOM 无归属该机种的料号/制程\n");
            }
        }
        return out;
    }

    private List<String> loadDistinctPlanModels(BottleneckIntegrateContext ctx) {
        Sheet wsPlan = ctx.getWsPlan();
        if (wsPlan == null) {
            return List.of();
        }
        LinkedHashSet<String> seenFull = new LinkedHashSet<>();
        LinkedHashSet<String> seenSheet = new LinkedHashSet<>();
        List<String> out = new ArrayList<>();
        int lastR = BottleneckExcelUtils.lastRowWithData(wsPlan, ctx.getPlanColModel() - 1) + 1;
        for (int r = ctx.sheetDataStartRow(wsPlan); r <= lastR; r++) {
            String mdl = BottleneckExcelUtils.normalizeText(
                    BottleneckExcelUtils.cellString(wsPlan, r - 1, ctx.getPlanColModel() - 1));
            if (mdl.isEmpty()) {
                continue;
            }
            String fullKey = mdl.toUpperCase(Locale.ROOT);
            String sheetKey = BottleneckExcelUtils.sanitizeSheetName(mdl).toUpperCase(Locale.ROOT);
            if (seenFull.add(fullKey) && seenSheet.add(sheetKey)) {
                out.add(mdl);
            }
        }
        return out;
    }

    private boolean bomModelInPlanDataset(String bomModel, List<String> planModels) {
        return resolvePlanModelOwner(bomModel, planModels) != null;
    }

    private String resolvePlanModelOwner(String bomModel, List<String> planModels) {
        if (bomModel == null || bomModel.trim().isEmpty() || planModels == null) {
            return null;
        }
        String bom = bomModel.trim();
        for (String planModel : planModels) {
            if (bom.equalsIgnoreCase(planModel.trim())) {
                return planModel;
            }
        }
        for (String planModel : planModels) {
            if (BottleneckExcelUtils.modelMatches(bom, planModel)) {
                return planModel;
            }
        }
        return null;
    }

    private boolean hasIntegratableBomRowsForPlanModel(BottleneckIntegrateContext ctx, String planModel) {
        Sheet wsBom = ctx.getWsBom();
        List<String> planModels = ctx.getPlanModelDataset();
        int lastR = BottleneckExcelUtils.lastRowWithData(wsBom, ctx.getBomColPn() - 1) + 1;
        for (int r = ctx.sheetDataStartRow(wsBom); r <= lastR; r++) {
            if (!isBomRowForPlanModel(ctx, wsBom, r, planModel, planModels)) {
                continue;
            }
            String bomProc = BottleneckExcelUtils.cellString(wsBom, r - 1, ctx.getBomColProc() - 1);
            if (bomProc.isEmpty()) {
                continue;
            }
            String planProc = BottleneckExcelUtils.resolvePlanProcForBom(bomProc);
            if (findPlanDataRow(ctx, planModel, planProc) >= 1) {
                return true;
            }
        }
        return false;
    }

    private boolean isBomRowForPlanModel(BottleneckIntegrateContext ctx, Sheet wsBom, int r,
                                          String planModel, List<String> planModels) {
        String bomModel = BottleneckExcelUtils.cellString(wsBom, r - 1, ctx.getBomColModel() - 1);
        if (bomModel.isEmpty()) {
            return false;
        }
        String pn = BottleneckExcelUtils.cellString(wsBom, r - 1, ctx.getBomColPn() - 1);
        if (pn.isEmpty()) {
            return false;
        }
        if (!bomModelInPlanDataset(bomModel, planModels)) {
            return false;
        }
        String owner = resolvePlanModelOwner(bomModel, planModels);
        return owner != null && owner.equals(planModel);
    }

    private int collectBomGrouped(BottleneckIntegrateContext ctx, String modelKey, Map<String, List<String>> procItems) {
        Sheet ws = ctx.getWsBom();
        List<String> planModels = ctx.getPlanModelDataset();
        ctx.getMatStore().clear();
        int lastR = BottleneckExcelUtils.lastRowWithData(ws, ctx.getBomColPn() - 1) + 1;
        int scanned = 0;
        int matched = 0;
        Map<String, String> altPnMap = buildAltGroupPnMap(ctx, modelKey);

        for (int r = ctx.sheetDataStartRow(ws); r <= lastR; r++) {
            scanned++;
            if (!isBomRowForPlanModel(ctx, ws, r, modelKey, planModels)) {
                continue;
            }
            String bomProc = BottleneckExcelUtils.cellString(ws, r - 1, ctx.getBomColProc() - 1);
            if (bomProc.isEmpty()) {
                continue;
            }
            String planProc = BottleneckExcelUtils.resolvePlanProcForBom(bomProc);
            if (findPlanDataRow(ctx, modelKey, planProc) < 1) {
                continue;
            }
            matched++;
            String pn = BottleneckExcelUtils.cellString(ws, r - 1, ctx.getBomColPn() - 1);
            String mergeKey = resolveBomMergeKey(ctx, ws, r, modelKey, pn, altPnMap);
            String matKey = planProc + BottleneckConstants.MAT_KEY_SEP + mergeKey;
            BottleneckMaterialItem mat = ctx.getMatStore().get(matKey);
            if (mat != null) {
                mat.appendRow(ctx, ws, r);
            } else {
                String existingKey = findMatKeyContainingPn(ctx, procItems, planProc, pn);
                if (existingKey != null) {
                    ctx.getMatStore().get(existingKey).appendRow(ctx, ws, r);
                } else {
                    String groupLabel = mergeKey.startsWith("G|") ? mergeKey.substring(2) : "";
                    mat = BottleneckMaterialItem.fromBomRow(ctx, ws, r, matKey, groupLabel);
                    ctx.getMatStore().put(matKey, mat);
                    procItems.computeIfAbsent(planProc, k -> new ArrayList<>()).add(matKey);
                }
            }
        }
        BottleneckIntegrateOpLog opLog = ctx.getOpLog();
        if (opLog != null && procItems.isEmpty()) {
            opLog.step("bom", "「" + modelKey + "」扫描BOM行=" + scanned + " 匹配行=" + matched + " 无有效块");
        }
        return scanned;
    }

    private Map<String, String> buildAltGroupPnMap(BottleneckIntegrateContext ctx, String modelKey) {
        Map<String, String> d = new HashMap<>();
        Sheet ws = ctx.getWsAltGroup();
        if (ws == null) {
            return d;
        }
        int hdr = ctx.getSheetHeaderRow(ws);
        int colModel = findColInSheet(ws, hdr, "机种", "使用机种");
        int colPn = findColInSheet(ws, hdr, "料号", "物料号");
        int colAlt = findColInSheet(ws, hdr, "AlternateGroup", "替代组");
        if (colPn < 1 || colAlt < 1) {
            return d;
        }
        int lastR = BottleneckExcelUtils.lastRowWithData(ws, colPn - 1) + 1;
        for (int r = hdr + 1; r <= lastR; r++) {
            String mdl = BottleneckExcelUtils.cellString(ws, r - 1, colModel > 0 ? colModel - 1 : 0);
            String pn = BottleneckExcelUtils.cellString(ws, r - 1, colPn - 1);
            String alt = BottleneckExcelUtils.cellString(ws, r - 1, colAlt - 1);
            if (pn.isEmpty() || alt.isEmpty()) {
                continue;
            }
            if (!BottleneckExcelUtils.modelMatches(mdl, modelKey)) {
                continue;
            }
            d.putIfAbsent(modelKey + "|" + pn, alt);
        }
        return d;
    }

    private int findColInSheet(Sheet ws, int hdrRow, String... names) {
        for (String n : names) {
            for (int c = 0; c < 200; c++) {
                if (n.equalsIgnoreCase(BottleneckExcelUtils.cellString(ws, hdrRow - 1, c))) {
                    return c + 1;
                }
            }
        }
        return 0;
    }

    private static String findMatKeyContainingPn(BottleneckIntegrateContext ctx,
                                                  Map<String, List<String>> procItems,
                                                  String planProc, String pn) {
        if (pn == null || pn.trim().isEmpty() || procItems == null) {
            return null;
        }
        List<String> keys = procItems.get(planProc);
        if (keys == null) {
            return null;
        }
        String pnUp = pn.trim().toUpperCase(Locale.ROOT);
        for (String k : keys) {
            BottleneckMaterialItem m = ctx.getMatStore().get(k);
            if (m == null) {
                continue;
            }
            for (BottleneckMaterialItem.Member mem : m.getMembers()) {
                String mp = mem.getPn() == null ? "" : mem.getPn().trim();
                if (!mp.isEmpty() && mp.toUpperCase(Locale.ROOT).equals(pnUp)) {
                    return k;
                }
            }
        }
        return null;
    }

    private String resolveBomMergeKey(BottleneckIntegrateContext ctx, Sheet ws, int r,
                                       String modelKey, String pn, Map<String, String> altMap) {
        // 优先用预处理「组号」（已按 机种+制程端原值+AlternateGroup 编号）；勿先吃 AlternateGroup，
        // 否则同 ALT、不同 504-* 会在 planProc=PCBA 下被合成一块。
        String groupLabel = ctx.getBomColGroup() > 0
                ? BottleneckExcelUtils.cellString(ws, r - 1, ctx.getBomColGroup() - 1) : "";
        String altVal = ctx.getBomColAlt() > 0
                ? BottleneckExcelUtils.cellString(ws, r - 1, ctx.getBomColAlt() - 1) : "";
        if (altVal.isEmpty()) {
            altVal = altMap.getOrDefault(modelKey + "|" + pn, "");
        }
        String bomProcExact = ctx.getBomColProc() > 0
                ? BottleneckExcelUtils.cellString(ws, r - 1, ctx.getBomColProc() - 1) : "";
        return buildBomMergeKey(groupLabel, bomProcExact, altVal, pn);
    }

    /**
     * 料号块合并键：组号优先；否则须「制程端/PCBA料号」原值一模一样 + AlternateGroup；
     * 不用 504- 前缀归一（与 {@link BottleneckExcelUtils#resolvePlanProcForBom} 的计划制程归类分开）。
     */
    static String buildBomMergeKey(String groupLabel, String bomProcExact, String altVal, String pn) {
        if (groupLabel != null && !groupLabel.trim().isEmpty()) {
            return "G|" + groupLabel.trim();
        }
        if (altVal != null && !altVal.trim().isEmpty()) {
            String proc = bomProcExact == null ? "" : bomProcExact.trim();
            return "G|" + proc + "\u0001" + altVal.trim();
        }
        return "P|" + (pn == null ? "" : pn);
    }

    private List<String> buildPlanProcOrder(Map<String, List<String>> procItems) {
        List<String> canon = Arrays.asList(BottleneckConstants.ITEM_PCBA, "COC", "CB", "OE", "BOSA", "Module");
        List<String> out = new ArrayList<>();
        Set<String> added = new HashSet<>();
        for (String c : canon) {
            for (String k : procItems.keySet()) {
                if (canonProcMatches(c, k) && added.add(k)) {
                    out.add(k);
                }
            }
        }
        List<String> rest = new ArrayList<>();
        for (String k : procItems.keySet()) {
            if (!added.contains(k)) {
                rest.add(k);
            }
        }
        rest.sort(String.CASE_INSENSITIVE_ORDER);
        out.addAll(rest);
        return out;
    }

    private boolean canonProcMatches(String canon, String procKey) {
        if (canon.equalsIgnoreCase(procKey)) {
            return true;
        }
        if (BottleneckConstants.ITEM_PCBA.equals(canon)) {
            return BottleneckConstants.ITEM_PCBA.equalsIgnoreCase(procKey)
                    || procKey.toUpperCase().startsWith(BottleneckConstants.PCBA_PREFIX.toUpperCase());
        }
        if ("CB".equals(canon)) {
            return "CB".equalsIgnoreCase(procKey) || procKey.toUpperCase().startsWith("CB");
        }
        return false;
    }

    private static String planRowCacheKey(String modelKey, String planProc) {
        return BottleneckExcelUtils.normalizeText(modelKey).toUpperCase(Locale.ROOT)
                + "|" + BottleneckExcelUtils.normalizeText(planProc).toUpperCase(Locale.ROOT);
    }

    public String getPlanFactoryValue(BottleneckIntegrateContext ctx, int planR) {
        if (planR < 1 || ctx.getPlanColFactory() < 1) {
            return "";
        }
        return BottleneckExcelUtils.cellString(ctx.getWsPlan(), planR - 1, ctx.getPlanColFactory() - 1);
    }

    private Sheet prepareOutputSheet(BottleneckIntegrateContext ctx, String modelKey) {
        Workbook wb = ctx.getWorkbook();
        Sheet layout = ctx.getWsUser();
        int layoutLast = getLayoutLastCol(ctx);
        int lastCol = capOutputCol(layoutLast - ctx.getLayoutColLead() + 1);
        if (lastCol < BottleneckConstants.COL_WEEK_START) {
            lastCol = BottleneckConstants.COL_TAIL_END;
        }

        String baseName = BottleneckExcelUtils.sanitizeSheetName(modelKey);
        // 同名则用 原名（2）、（3）…，不覆盖已有表（含与源表撞名）
        String nm = BottleneckExcelUtils.uniqueSheetNameParen(wb, baseName);
        ctx.setOutSheetName(nm);
        Sheet ws = wb.createSheet(nm);
        // 完整机种写入隐藏元数据列（Sheet 名可能截断，备注/对比勿依赖表名）
        stampOutputSheetModelKey(ws, modelKey);

        BottleneckLayoutEmbedEnsurer.copyLayoutHeaderToOutput(ctx, ws, layoutLast, wb);
        BottleneckExcelUtils.copyLayoutHeaderRowHeights(layout, ws);
        BottleneckExcelUtils.copyLayoutColumnWidths(layout, ws, lastCol, ctx.getLayoutColLead());

        clearOutputDataArea(ws, lastCol);
        BottleneckIntegrateOpLog opLog = ctx.getOpLog();
        if (opLog != null) {
            String nameNote = nm.equals(baseName) ? "" : "（基名「" + baseName + "」已占用）";
            opLog.step("output", "新建表「" + nm + "」" + nameNote + " layoutLast=" + layoutLast
                    + " outCol=" + lastCol + " layoutColLead=" + ctx.getLayoutColLead()
                    + " embed起点=" + BottleneckExcelUtils.colLetter(BottleneckConstants.LAYOUT_EMBED_COL));
        }
        return ws;
    }

    private void clearOutputDataArea(Sheet ws, int lastCol) {
        int lastR = ws.getLastRowNum();
        if (lastR < BottleneckConstants.OUT_ROW_DATA_START - 1) {
            return;
        }
        BottleneckExcelUtils.clearRange(ws,
                BottleneckConstants.OUT_ROW_DATA_START - 1, 0,
                lastR, lastCol - 1);
    }

    private int getLayoutLastCol(BottleneckIntegrateContext ctx) {
        int mx = BottleneckConstants.COL_TAIL_END;
        for (int c = 1; c <= BottleneckConstants.COL_OUTPUT_MAX; c++) {
            if (!ctx.layoutCellString(BottleneckConstants.ROW_HDR, c).isEmpty()) {
                mx = Math.max(mx, c);
            }
            if (!ctx.layoutCellString(BottleneckConstants.ROW_PCBA, c).isEmpty()) {
                mx = Math.max(mx, c);
            }
        }
        return mx;
    }

    int getOutputLastCol(BottleneckIntegrateContext ctx, int weekCnt) {
        int lastCol = getLayoutLastCol(ctx);
        if (weekCnt > 0) {
            lastCol = Math.max(lastCol, oc(ctx).weekStart() + weekCnt - 1);
        }
        if (ctx.getTailEndOut() > lastCol) {
            lastCol = ctx.getTailEndOut();
        }
        return capOutputCol(lastCol);
    }

    private void copyProcGroupHeaderStyles(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow, int fmtLastCol) {
        Sheet layout = ctx.getWsUser();
        if (layout == null) {
            return;
        }
        int lead = Math.max(1, ctx.getLayoutColLead());
        BottleneckExcelUtils.copyLayoutEmbedRange(layout, wsOut,
                BottleneckConstants.ROW_PCBA, lead, BottleneckConstants.ROW_PCBA, fmtLastCol,
                baseRow, 1, ctx.getWorkbook(), false, true);
    }

    private void copyMaterialBlockLayoutStyles(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow, int fmtLastCol) {
        Sheet layout = ctx.getWsUser();
        if (layout == null) {
            return;
        }
        int lead = Math.max(1, ctx.getLayoutColLead());
        BottleneckExcelUtils.copyLayoutEmbedRange(layout, wsOut,
                BottleneckConstants.ROW_DATA_START, lead,
                BottleneckConstants.ROW_DATA_START + BottleneckConstants.BLOCK_SIZE - 1, fmtLastCol,
                baseRow, 1, ctx.getWorkbook(), false, true);
    }

    private void applyOutputFormats(BottleneckIntegrateContext ctx, Sheet wsOut,
                                    List<String> procOrder, Map<String, List<String>> procItems,
                                    int dataLastCol, int lastDataRow) {
        if (lastDataRow < BottleneckConstants.OUT_ROW_DATA_START) {
            return;
        }
        applyMaterialRowHeightsFromEmbed(ctx, wsOut, procOrder, procItems);
    }

    private void applyMaterialRowHeightsFromEmbed(BottleneckIntegrateContext ctx, Sheet wsOut,
                                                   List<String> procOrder, Map<String, List<String>> procItems) {
        Sheet layout = ctx.getWsUser();
        if (layout == null) {
            return;
        }
        int baseRow = BottleneckConstants.OUT_ROW_DATA_START;
        for (String planProc : procOrder) {
            List<String> grp = procItems.get(planProc);
            if (grp == null || grp.isEmpty()) {
                continue;
            }
            copyRowHeight(layout, wsOut, BottleneckConstants.ROW_PCBA, baseRow);
            baseRow += BottleneckConstants.GROUP_HDR_ROWS;
            for (int i = 0; i < grp.size(); i++) {
                for (int o = 0; o < BottleneckConstants.BLOCK_SIZE; o++) {
                    copyRowHeight(layout, wsOut, BottleneckConstants.ROW_DATA_START + o, baseRow + o);
                }
                baseRow += BottleneckConstants.BLOCK_SIZE;
            }
        }
    }

    private static void copyRowHeight(Sheet layout, Sheet dest, int layoutRow, int destRowExcel) {
        Row src = layout.getRow(BottleneckExcelUtils.layoutRow(layoutRow) - 1);
        if (src == null || src.getHeight() <= 0) {
            return;
        }
        Row destRow = dest.getRow(destRowExcel - 1);
        if (destRow == null) {
            destRow = dest.createRow(destRowExcel - 1);
        }
        destRow.setHeight(src.getHeight());
    }

    private int capOutputCol(int col) {
        return Math.min(Math.max(col, 1), BottleneckConstants.COL_OUTPUT_MAX);
    }

    private int capOutputWeekCount(BottleneckIntegrateContext ctx, int weekCnt) {
        int weekStart = oc(ctx).weekStart();
        int mx = BottleneckConstants.COL_OUTPUT_MAX - weekStart + 1;
        int tail = ctx.getColGapDays() > weekStart
                ? ctx.getColGapDays() : BottleneckConstants.COL_TAIL_START;
        if (tail > weekStart) {
            mx = Math.min(mx, tail - weekStart);
        }
        return Math.min(weekCnt, mx);
    }

    private int getWeekColumnCountFromPlan(BottleneckIntegrateContext ctx) {
        Sheet wsPlan = ctx.getWsPlan();
        if (wsPlan == null) {
            return 0;
        }
        int hdrRow = ctx.getSheetHeaderRow(wsPlan);
        int last = BottleneckExcelUtils.lastColWithData(wsPlan, hdrRow - 1) + 1;
        int w = 0;
        for (int c = ctx.getPlanColWeekStart(); c <= last; c++) {
            if (BottleneckPlanWeekHdr.columnLooksLikeWeek(wsPlan, hdrRow, c)) {
                w++;
            }
        }
        return w;
    }

    private void applyFinalPeriodNegativeRedFont(BottleneckIntegrateContext ctx, Sheet wsOut, int lastDataRow) {
        if (wsOut == null || lastDataRow < BottleneckConstants.ROW_LT_DAYS) {
            return;
        }
        int weekStart = oc(ctx).weekStart();
        int redEnd = BottleneckOutputConditionalFormats.getNegativeRedFontEndCol(ctx);
        BottleneckOutputConditionalFormats.applyPeriodNegativeRedFont(wsOut, weekStart, redEnd, lastDataRow);
        BottleneckIntegrateOpLog opLog = ctx.getOpLog();
        if (opLog != null) {
            opLog.step("样式", "末步负数红字 " + BottleneckExcelUtils.colLetter(weekStart)
                    + ".." + BottleneckExcelUtils.colLetter(redEnd)
                    + " 行" + BottleneckConstants.ROW_LT_DAYS + ".." + lastDataRow);
        }
    }

    private void applyGroupTailFormatsFromEmbed(BottleneckIntegrateContext ctx, Sheet wsOut,
                                                 int grpFirstRow, List<String> grp) {
        if (grp == null || grp.isEmpty()) {
            return;
        }
        int baseRow = grpFirstRow;
        for (String matKey : grp) {
            BottleneckMaterialItem mat = ctx.getMatStore().get(matKey);
            if (mat == null) {
                baseRow += BottleneckConstants.BLOCK_SIZE;
                continue;
            }
            applyMatBlockTailFormatsFromEmbed(ctx, wsOut, baseRow, mat);
            baseRow += BottleneckConstants.BLOCK_SIZE;
        }
    }

    private void applyMatBlockTailFormatsFromEmbed(BottleneckIntegrateContext ctx, Sheet wsOut,
                                                    int baseRow, BottleneckMaterialItem mat) {
        Sheet layout = ctx.getWsUser();
        Workbook wb = ctx.getWorkbook();
        int embTailStart = ctx.getEmbedTailStartLc() > 0
                ? ctx.getEmbedTailStartLc() : BottleneckConstants.COL_TAIL_START;
        int embTailEnd = ctx.getEmbedTailLastLc() > 0
                ? ctx.getEmbedTailLastLc() : BottleneckConstants.COL_TAIL_END;
        int tailStartOut = ctx.getColGapDays() > 0
                ? ctx.getColGapDays() : ctx.outColFromEmbed(embTailStart);
        int tailEndOut = ctx.getTailEndOut() > 0
                ? ctx.getTailEndOut() : ctx.outColFromEmbed(embTailEnd);
        if (tailEndOut < tailStartOut) {
            return;
        }
        for (int o = 0; o < BottleneckConstants.BLOCK_SIZE; o++) {
            int outRow = baseRow + o;
            int embLayoutRow = BottleneckConstants.ROW_DATA_START + o;
            BottleneckExcelUtils.copyLayoutEmbedRange(layout, wsOut,
                    embLayoutRow, embTailStart, embLayoutRow, embTailEnd,
                    outRow, tailStartOut, wb, false, true);
        }
    }

    private void wbRemoveSheet(Workbook wb, String name) {
        if (wb == null || name == null || name.isEmpty()) {
            return;
        }
        String want = name.trim();
        for (int i = wb.getNumberOfSheets() - 1; i >= 0; i--) {
            String sn = wb.getSheetAt(i).getSheetName();
            if (sn != null && sn.trim().equalsIgnoreCase(want)) {
                wb.removeSheetAt(i);
            }
        }
    }

    private static void stampOutputSheetMarker(Sheet ws, String modelKey) {
        stampOutputSheetModelKey(ws, modelKey);
        BottleneckExcelUtils.setCellString(ws, 0, BottleneckConstants.COL_OUTPUT_MAX - 1,
                BottleneckConstants.OUTPUT_SHEET_MARKER);
    }

    /** 完整机种名 → DY1（Sheet 名可能被截断到末尾 25 字） */
    private static void stampOutputSheetModelKey(Sheet ws, String modelKey) {
        if (ws == null || modelKey == null || modelKey.isBlank()) {
            return;
        }
        BottleneckExcelUtils.setCellString(ws, 0, BottleneckConstants.OUTPUT_SHEET_MODEL_KEY_COL - 1,
                modelKey.trim());
    }

    /** 对齐宏 ApplyOutputFieldNotes：在输出表头写入「取值来源」批注。 */
    private void applyOutputHeaderFieldNotes(BottleneckIntegrateContext ctx, Sheet wsOut, int lastCol) {
        if (ctx == null || wsOut == null || lastCol < 1) {
            return;
        }
        for (int c = 1; c <= lastCol; c++) {
            String note = fieldNoteTextForOutputCol(ctx, wsOut, c);
            if (note.isEmpty()) {
                continue;
            }
            BottleneckExcelUtils.setCellComment(wsOut, BottleneckConstants.ROW_HDR - 1, c - 1, note);
        }
    }

    private String fieldNoteTextForOutputCol(BottleneckIntegrateContext ctx, Sheet wsOut, int outCol) {
        if (ctx.getWsUser() != null) {
            String fromLayout = layoutHeaderCommentText(ctx, outCol);
            if (!fromLayout.isEmpty()) {
                return fromLayout;
            }
        }
        String hdr = BottleneckExcelUtils.normHdr(BottleneckExcelUtils.cellString(
                wsOut, BottleneckConstants.ROW_HDR - 1, outCol - 1));
        if (hdr.isEmpty()) {
            return "";
        }
        if (outCol >= oc(ctx).weekStart() && BottleneckPlanWeekHdr.isPlanWeekHeaderText(
                BottleneckPlanWeekHdr.normalizeOutputWeekHdrText(hdr))) {
            return "来源：投产计划表周/月列\n匹配：机种 + 制程";
        }
        return fieldRelationByHeader(ctx, hdr);
    }

    private String fieldRelationByHeader(BottleneckIntegrateContext ctx, String hdr) {
        switch (hdr) {
            case "采购":
                return note(
                        sheetColRef(ctx.getWsMat(), ctx.getMatHdrRow(), ctx.getMatColPn()),
                        "按料号匹配",
                        sheetColRef(ctx.getWsMat(), ctx.getMatHdrRow(), ctx.getMatColBuy()));
            case "BOM料号":
            case "料号":
                return note(
                        sheetColRef(ctx.getWsBom(), ctx.getBomHdrRow(), ctx.getBomColPn()),
                        "按当前料号块",
                        "直接写入输出料号列");
            case "版本":
                return note(
                        sheetColRef(ctx.getWsMat(), ctx.getMatHdrRow(), ctx.getMatColPn()),
                        "按料号匹配",
                        sheetColRef(ctx.getWsMat(), ctx.getMatHdrRow(), ctx.getMatColVer()));
            case "描述":
                return note(
                        sheetColRef(ctx.getWsBom(), ctx.getBomHdrRow(), ctx.getBomColDesc()),
                        "优先按 BOM 料号；缺失时回退物料主数据",
                        sheetColRef(ctx.getWsMat(), ctx.getMatHdrRow(), ctx.getMatColDesc()));
            case "供应商":
                return note(
                        sheetColRef(ctx.getWsBom(), ctx.getBomHdrRow(), ctx.getBomColSupp()),
                        "优先按 BOM 料号；缺失时回退物料主数据",
                        sheetColRef(ctx.getWsMat(), ctx.getMatHdrRow(), ctx.getMatColSupp()));
            case "L/T":
                return note(
                        sheetColRef(ctx.getWsMat(), ctx.getMatHdrRow(), ctx.getMatColLt()),
                        "按料号匹配",
                        "写入输出 L/T 列");
            case "超领":
                return note(
                        sheetColRef(ctx.getWsMat(), ctx.getMatHdrRow(), ctx.getMatColAssemblyScrap()),
                        "按料号匹配",
                        "写入输出超领列");
            case "RD库存-1000":
            case "RD库存-2000":
            case "RD库存-5000":
                return note(
                        sheetColRef(ctx.getWsStock(), ctx.getStkHdrRow(), ctx.getStkColRdStk()),
                        "按料号匹配，并按工厂(1000/2000/5000)过滤汇总",
                        "写入对应 RD 库存列");
            case "RD未清-总":
            case "RD OPO":
            case "RD OPO-总":
                return note(
                        sheetColRef(ctx.getWsStock(), ctx.getStkHdrRow(), ctx.getStkColRdOpen()),
                        "按料号匹配，工厂 1000/2000/5000 合计",
                        "写入 RD未清-总");
            case "RD OPR-总":
            case "RD OPR":
                return note(
                        sheetColRef(ctx.getWsStock(), ctx.getStkHdrRow(), ctx.getStkColRdOpr()),
                        "按料号匹配，工厂 1000/2000/5000 合计",
                        "写入 RD OPR-总");
            case "公用/专用":
                return note(
                        sheetColRef(ctx.getWsRd(), ctx.getRdHdrRow(), ctx.getRdColProj()),
                        "按料号 + 项目匹配 RD总需求",
                        "输出公用/专用标识");
            case "品类":
            case "三级品类":
                return note(
                        sheetColRef(ctx.getWsMat(), ctx.getMatHdrRow(), ctx.getMatColCategory()),
                        "按料号匹配",
                        "写入品类列");
            case "项目":
            case "机型":
                return "来源：投产计划制程列 / 当前机种常量\n匹配：组头按制程，料号行按当前机种";
            case "用量":
            case "Qty":
                return note(
                        sheetColRef(ctx.getWsBom(), ctx.getBomHdrRow(), ctx.getBomColQty()),
                        "按料号 + 机种 + 制程匹配 BOM",
                        "写入用量列");
            default:
                return "来源：版式或公式字段\n匹配：按当前列公式规则";
        }
    }

    private String layoutHeaderCommentText(BottleneckIntegrateContext ctx, int outCol) {
        if (ctx == null || ctx.getWsUser() == null) {
            return "";
        }
        int lc = ctx.embedColFromOut(outCol);
        Row row = ctx.getWsUser().getRow(BottleneckExcelUtils.layoutRow(BottleneckConstants.ROW_HDR) - 1);
        if (row == null) {
            return "";
        }
        return BottleneckExcelUtils.cellCommentText(row.getCell(BottleneckExcelUtils.layoutCol(lc) - 1));
    }

    private String sheetColRef(Sheet ws, int hdrRow, int col) {
        if (ws == null || hdrRow < 1 || col < 1) {
            return "(未匹配源列)";
        }
        String h = BottleneckExcelUtils.cellString(ws, hdrRow - 1, col - 1);
        return "表「" + ws.getSheetName() + "」" + BottleneckExcelUtils.colLetter(col)
                + "列" + (h.isEmpty() ? "" : "（" + h + "）");
    }

    private String note(String source, String match, String value) {
        String finalSource = source;
        if (value != null && !value.isBlank() && !value.startsWith("写入")) {
            finalSource = source + "；" + value;
        }
        return "来源：" + finalSource
                + "\n匹配：" + match;
    }
}
