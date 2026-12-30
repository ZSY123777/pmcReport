package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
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

        List<BnModelSheetGroups.Group> groups = BnModelSheetGroups.group(ctx.models(), ctx::sheetTitleForModel);
        Map<BnModelSheetGroups.Group, String> groupSheetNames = new LinkedHashMap<>();
        for (BnModelSheetGroups.Group group : groups) {
            String base = BnExcelRef.sheetNameForModel(group.sheetBase);
            groupSheetNames.put(group, uniqueSheetName(wb, base));
        }

        long tSummary = System.currentTimeMillis();
        new BnSummaryExporter().export(wb, ctx, values, demandSummary, periodQty);
        long summaryMs = System.currentTimeMillis() - tSummary;

        long tModels = System.currentTimeMillis();
        for (BnModelSheetGroups.Group group : groups) {
            writeModelSheet(wb, ctx, values, demandSummary, periodQty, extras, theme,
                    group.models, groupSheetNames.get(group));
        }
        BnExportSession.recordModelSheetsWriteMs(System.currentTimeMillis() - tModels);
        org.slf4j.LoggerFactory.getLogger(BnIntegrateExporter.class)
                .info("bn integrate write summaryMs={} modelSheetsMs={} models={} sheets={}",
                        summaryMs, BnExportSession.modelSheetsWriteMs(), ctx.models().size(), groups.size());
        return ctx.weekCount();
    }

    private void writeModelSheet(SXSSFWorkbook wb, BnExportContext ctx, BnIntegrateValues values,
                                 BnDemandSummaryValues demandSummary, BnPeriodQtyValues periodQty,
                                 BnSheetExtraStore extras, BnOutSheetTheme theme,
                                 List<String> sheetModels, String sheetName) {
        Sheet sheet = wb.createSheet(sheetName);
        org.slf4j.LoggerFactory.getLogger(BnIntegrateExporter.class)
                .info("bn writeModelSheet name={} models={} sheetIndex={}",
                        sheetName, sheetModels, wb.getSheetIndex(sheet));
        BnExportSession.registerModelOutputSheet(sheetName);
        BnOutSheetTheme.applyLayout(sheet, ctx.weekCount());
        writeOutputHeaders(sheet, ctx, theme);
        BnModelSheetColumns userCols = BnModelSheetColumns.fromHeaderRow(sheet, ctx.weekCount());
        stampModelSheet(sheet, String.join(",", sheetModels), theme);
        int baseRow = BnOutLayout.ROW_DATA_START;
        int blockSize = BnOutLayout.modelBlockSize(sheetModels.size());

        Map<String, List<BnExportContext.MaterialBlock>> byProc = unionMaterialsByProc(ctx, values, sheetModels);
        if (byProc.isEmpty()) {
            applyOutlines(sheet, extras.outlines(sheetName));
            BnExportAutoFilter.apply(sheet, BnOutLayout.ROW_HDR, BnOutLayout.ROW_HDR,
                    BnOutLayout.COL_PROD_RISK, BnOutLayout.periodEndCol(ctx.weekCount()));
            return;
        }
        // 已写入的料号：同一料号在本 Sheet 只写一块（跨制程也共享）。
        // unionMaterialsByProc 只按制程去重，若同一料号出现在多个制程分组里，
        // 或下面用「带替代组」的 altKey 再过滤时因不同机种产生不同 key，
        // 都会让同一料号写两块、表里出现两个一模一样的块（100-0086 重复）。
        Set<String> writtenPns = new LinkedHashSet<>();
        for (String planProc : fullProcOrder(ctx, sheetModels, byProc)) {
            // 每个机种一行制程组头（黄行），机型行分别引用各自组头周量
            int[] groupHdrRows = new int[sheetModels.size()];
            boolean mergedSheet = sheetModels.size() > 1;
            for (int i = 0; i < sheetModels.size(); i++) {
                groupHdrRows[i] = baseRow;
                writeProcGroupHeader(sheet, ctx, theme, sheetModels.get(i), planProc, baseRow, mergedSheet);
                baseRow += BnOutLayout.GROUP_HDR_ROWS;
            }
            List<BnExportContext.MaterialBlock> blocks = byProc.get(planProc);
            if (blocks == null || blocks.isEmpty()) {
                continue;
            }
            String factory = firstFactory(ctx, sheetModels, planProc);
            Set<String> seenAltGroup = new LinkedHashSet<>();
            for (BnExportContext.MaterialBlock mat : blocks) {
                // 成员清单同样按块所属替代组取，不能按料号猜组
                List<String> altMembers = values.bomMergedAlternateGroupMembers(
                        sheetModels, planProc, mat.materialNo, mat.alternateGroup);
                if (altMembers.isEmpty()) {
                    // 该料号在此替代组已被判定为「别组主料」，本组不单独出块
                    // （100-0086 在 A1 是主料 → A3 组不再重复出现它）
                    continue;
                }
                // 块首必须是该组的成员：mat 若是被剔除的替代料，用成员清单里存在的那颗
                BnExportContext.MaterialBlock blockMat = blockAnchorFor(blocks, altMembers, mat);
                // 判重必须用【实际写入的料号】blockMat：不同 mat 可能因 altMembers 指向同一块首，
                // 用 mat 判重会漏掉，结果同一料号写两块、内容一模一样（100-0086 重复）。
                if (!writtenPns.add(blockMat.materialNo)) {
                    continue;
                }
                // 块去重键带替代组：同一颗料挂在 A1/A3 两组时必须出两块（用量各不相同）
                String altKey = values.sheetMergedAltKey(sheetModels, planProc, blockMat.materialNo,
                        blockMat.alternateGroup);
                if (!seenAltGroup.add(altKey)) {
                    continue;
                }
                writeMaterialBlock(sheet, ctx, values, demandSummary, periodQty, extras, theme, sheetName,
                        sheetModels, planProc, factory, groupHdrRows, baseRow, blockMat, userCols, blockSize);
                baseRow += blockSize;
            }
        }
        applyOutlines(sheet, extras.outlines(sheetName));
        int lastRow = Math.max(baseRow - 1, BnOutLayout.ROW_DATA_START);
        // A/B 风险列：单元格写的是公式，这里挂条件格式按文字自动上色（删日期列后等级变化即换色）
        // 必须作用在底层 XSSFSheet 上：SXSSF 的 getSheetConditionalFormatting 写不出 <dxfs>，颜色会丢
        BnModelRiskFormatter.apply(unwrapXssf(sheet), BnOutLayout.ROW_DATA_START, lastRow);
        BnModelGapFormatter.applySheet((org.apache.poi.xssf.usermodel.XSSFSheet) unwrapXssf(sheet),
                BnOutLayout.ROW_DATA_START, lastRow, BnOutLayout.periodEndCol(ctx.weekCount()));
        BnExportAutoFilter.apply(sheet, BnOutLayout.ROW_HDR, lastRow,
                BnOutLayout.COL_PROD_RISK, BnOutLayout.periodEndCol(ctx.weekCount()));
        flushModelSheet(sheet);
    }

    private static org.apache.poi.xssf.usermodel.XSSFSheet unwrapXssf(Sheet sheet) {
        if (sheet instanceof SXSSFSheet) {
            SXSSFSheet sx = (SXSSFSheet) sheet;
            return sx.getWorkbook().getXSSFWorkbook().getSheet(sx.getSheetName());
        }
        return (org.apache.poi.xssf.usermodel.XSSFSheet) sheet;
    }

    /**
     * 按制程合并各机种的料号块。
     *
     * <p>同一颗料可能挂在多个替代组下（如 {@code 100-0086} 在 A1 组用量 256、在 A3 组用量 1184），
     * 合并后会出现两条同料号条目。这里做一次过滤：同机种+同制程下，
     * 同一料号的多个替代组条目中若存在<b>用量全为 0</b> 的，丢掉那一条 ——
     * 只保留真正有需求的组，避免同一颗料在表里重复占两块的库存。</p>
     *
     * <p><b>跨机种也要去重</b>：一张 Sheet 可能合并多个机种（如 655 + 666），
     * 同料号在各机种各有一条 BOM 记录（Parent PN 不同），直接 append 会出现两块，
     * 而且用量公式只按「料号+机种」匹配、两块的用量完全相同 → 表里出现两遍一模一样的数据。
     * 合并表里机种是「项目」列逐行展开的，一块就能覆盖所有机种，因此同料号只保留一块。</p>
     */
    private static Map<String, List<BnExportContext.MaterialBlock>> unionMaterialsByProc(
            BnExportContext ctx, BnIntegrateValues values, List<String> sheetModels) {
        Map<String, List<BnExportContext.MaterialBlock>> byProc = new LinkedHashMap<>();
        // 每个制程下「料号 → 已选块」，用于跨机种去重
        Map<String, Map<String, BnExportContext.MaterialBlock>> pickedPerProc = new LinkedHashMap<>();
        for (String model : sheetModels) {
            List<BnExportContext.MaterialBlock> blocks =
                    dropZeroDemandAltDuplicates(values, model, ctx.materialsForModel(model));
            for (BnExportContext.MaterialBlock mat : blocks) {
                String planProc = BnOutLayout.resolvePlanProc(mat.processOrPcba);
                Map<String, BnExportContext.MaterialBlock> picked =
                        pickedPerProc.computeIfAbsent(planProc, k -> new LinkedHashMap<>());
                BnExportContext.MaterialBlock existing = picked.get(mat.materialNo);
                if (existing == null) {
                    picked.put(mat.materialNo, mat);
                    continue;
                }
                // 同一颗料在多个机种都有：只保留一块，但必须【优先保留有替代组的那条】。
                // 例：100-0086 在 655 无替代组、在 666 属于 A1 组（有 100-0411/100-0364/100-0399 三个替代料）。
                // 若保留 655 那条，块里就只有它自己、替代料全丢；
                // 保留 666 的 A1 那条，替代料才能按成员清单竖排显示。
                if (existing.alternateGroup.isEmpty() && !mat.alternateGroup.isEmpty()) {
                    picked.put(mat.materialNo, mat);
                }
            }
        }
        for (Map.Entry<String, Map<String, BnExportContext.MaterialBlock>> e : pickedPerProc.entrySet()) {
            byProc.put(e.getKey(), new ArrayList<>(e.getValue().values()));
        }
        if (org.slf4j.LoggerFactory.getLogger(BnIntegrateExporter.class).isInfoEnabled()) {
            // 诊断用：合并后每制程的块数与重复料号
            StringBuilder sb = new StringBuilder();
            int dupCount = 0;
            for (Map.Entry<String, List<BnExportContext.MaterialBlock>> e : byProc.entrySet()) {
                sb.append(" | ").append(e.getKey()).append("=").append(e.getValue().size());
                java.util.Set<String> pns = new java.util.LinkedHashSet<>();
                for (BnExportContext.MaterialBlock b : e.getValue()) {
                    if (!pns.add(b.materialNo)) {
                        dupCount++;
                        sb.append(" DUP:").append(b.materialNo)
                                .append("/alt=").append(b.alternateGroup)
                                .append("/proc=").append(b.processOrPcba)
                                .append("/top=").append(b.topPn)
                                .append("/parent=").append(b.parentPn);
                    }
                }
            }
            org.slf4j.LoggerFactory.getLogger(BnIntegrateExporter.class)
                    .info("bn union models={} procs={} blocks={} dups={} detail={}",
                            sheetModels, byProc.size(),
                            byProc.values().stream().mapToInt(List::size).sum(),
                            dupCount, sb.toString());
        }
        return byProc;
    }

    /**
     * 同机种+同制程下，同一料号若有多条（多个替代组 / 多行），做一次收敛。
     *
     * <p><b>用量必须按替代组分别取</b>：同一颗料可能同时挂在两个组下，
     * 例如 {@code 100-0086} 在 A1 组用量 256（Priority 1）、在 A3 组用量 1184（Priority 4）。</p>
     *
     * <p>规则：</p>
     * <ol>
     *   <li>按替代组分别算用量；<b>用量为 0 的组整块丢掉</b>（该组没有真实需求）</li>
     *   <li>同料号跨多组都有用量时，只保留它<b>优先级最优</b>（Priority 最小）的那一组 ——
     *       这才能保证「替代料位置的那条被删掉、自己独立需求的那条留下」</li>
     *   <li>若全部为 0，只保留 1 条</li>
     * </ol>
     *
     * <p>原实现只按「机种+制程+料号」取合计用量，两个组都算成 {@code 256+1184=1440}，
     * 于是两块全保留，{@code 100-0086} 在表里出现两次。</p>
     */
    private static List<BnExportContext.MaterialBlock> dropZeroDemandAltDuplicates(
            BnIntegrateValues values, String model, List<BnExportContext.MaterialBlock> blocks) {
        if (blocks == null || blocks.size() <= 1) {
            return blocks == null ? List.of() : blocks;
        }
        Map<String, List<BnExportContext.MaterialBlock>> byPn = new LinkedHashMap<>();
        for (BnExportContext.MaterialBlock b : blocks) {
            // 「同一颗料」= 制程 + 料号 + Top PN + Parent PN；替代组不同仍算同一颗料
            String key = BnOutLayout.resolvePlanProc(b.processOrPcba) + "\u0001" + b.materialNo
                    + "\u0001" + b.topPn + "\u0001" + b.parentPn;
            byPn.computeIfAbsent(key, k -> new ArrayList<>()).add(b);
        }
        boolean hasDuplicate = false;
        for (List<BnExportContext.MaterialBlock> same : byPn.values()) {
            if (same.size() > 1) {
                hasDuplicate = true;
                break;
            }
        }
        if (!hasDuplicate) {
            return blocks;
        }
        // 只为真正重复的料号查用量，且每个 (制程|料号|替代组) 只查一次
        Map<String, java.math.BigDecimal> qtyCache = new HashMap<>();
        java.util.Set<BnExportContext.MaterialBlock> drop = new java.util.HashSet<>();
        for (List<BnExportContext.MaterialBlock> same : byPn.values()) {
            if (same.size() <= 1) {
                continue;
            }
            Map<BnExportContext.MaterialBlock, java.math.BigDecimal> qtyByBlock = new LinkedHashMap<>();
            boolean anyNonZero = false;
            for (BnExportContext.MaterialBlock b : same) {
                String qk = b.processOrPcba + "\u0001" + b.materialNo + "\u0001" + b.alternateGroup;
                java.math.BigDecimal q = qtyCache.get(qk);
                if (q == null && !qtyCache.containsKey(qk)) {
                    q = values == null ? null
                            : values.bomQtyInAltGroup(model, b.processOrPcba, b.materialNo, b.alternateGroup);
                    qtyCache.put(qk, q);
                }
                qtyByBlock.put(b, q);
                if (q != null && q.signum() != 0) {
                    anyNonZero = true;
                }
            }
            if (anyNonZero) {
                // 先丢掉用量为 0 的组
                for (Map.Entry<BnExportContext.MaterialBlock, java.math.BigDecimal> e : qtyByBlock.entrySet()) {
                    if (e.getValue() == null || e.getValue().signum() == 0) {
                        drop.add(e.getKey());
                    }
                }
                // 同料号跨多组都有用量：只保留 Priority 最优（最小）的那一组
                // （100-0086：A1 是主料 Priority=1 → 保留 A1 的 256 块，丢掉 A3 的替代料块）
                List<BnExportContext.MaterialBlock> stillKept = new ArrayList<>();
                for (BnExportContext.MaterialBlock b : same) {
                    if (!drop.contains(b)) {
                        stillKept.add(b);
                    }
                }
                if (stillKept.size() > 1) {
                    BnExportContext.MaterialBlock keep = stillKept.get(0);
                    int keepPri = priorityOf(values, model, keep);
                    for (int i = 1; i < stillKept.size(); i++) {
                        BnExportContext.MaterialBlock b = stillKept.get(i);
                        int pri = priorityOf(values, model, b);
                        if (pri < keepPri) {
                            keep = b;
                            keepPri = pri;
                        }
                    }
                    for (BnExportContext.MaterialBlock b : stillKept) {
                        if (b != keep) {
                            drop.add(b);
                        }
                    }
                }
            } else {
                for (int i = 1; i < same.size(); i++) {
                    drop.add(same.get(i));
                }
            }
        }
        if (drop.isEmpty()) {
            return blocks;
        }
        List<BnExportContext.MaterialBlock> out = new ArrayList<>(blocks.size());
        for (BnExportContext.MaterialBlock b : blocks) {
            if (drop.contains(b)) {
                continue;
            }
            // 该料号在别的替代组是主料 → 本组这条（作为替代料）不再单独立块，
            // 它已经在自己的主料组里有独立块（100-0086 只出 A1 那一组）。
            // 无替代组的料默认独立成块，这里一律保留。
            if (values != null
                    && BnAltGroupRules.shouldExcludeAsCrossGroupSubstitute(
                            b.alternateGroup,
                            BnAltGroupRules.hasAltGroup(b.alternateGroup)
                                    && values.isAltMainInOtherGroup(model, b.processOrPcba,
                                            b.materialNo, b.alternateGroup))) {
                continue;
            }
            out.add(b);
        }
        return out.isEmpty() ? blocks : out;
    }

    /** 块内 Priority（优先用块上缓存的，否则按替代组现查）。 */
    private static int priorityOf(BnIntegrateValues values, String model, BnExportContext.MaterialBlock b) {
        if (values == null) {
            return Integer.MAX_VALUE;
        }
        return values.bomPriorityInAltGroup(model, b.processOrPcba, b.materialNo, b.alternateGroup);
    }

    private static String firstFactory(BnExportContext ctx, List<String> sheetModels, String planProc) {
        for (String model : sheetModels) {
            BnExportContext.PlanRow plan = ctx.planRow(model, planProc);
            if (plan != null && plan.factory != null && !plan.factory.isEmpty()) {
                return plan.factory;
            }
        }
        return "";
    }

    private static BnExportContext.MaterialBlock materialBlockForPn(List<BnExportContext.MaterialBlock> blocks,
                                                                    String pn, BnExportContext.MaterialBlock fallback) {
        if (blocks == null || pn == null) {
            return fallback;
        }
        for (BnExportContext.MaterialBlock block : blocks) {
            if (pn.equals(block.materialNo)) {
                return block;
            }
        }
        return fallback;
    }

    /**
     * 选本块的「块首料号」所对应的 {@link BnExportContext.MaterialBlock}。
     *
     * <p>成员清单第一位是该组主料（Priority=1）。如果它不在 blocks 里（被去重/剔除），
     * 就依次往成员后面找 —— <b>绝不能用 {@code mat} 兜底</b>：
     * {@code mat} 可能正是被剔除的那颗替代料（例如 A3 组遍历时先遇到 {@code 100-0086}），
     * 用它会写错块首、把其它成员的块挤掉。</p>
     */
    private static BnExportContext.MaterialBlock blockAnchorFor(List<BnExportContext.MaterialBlock> blocks,
                                                                List<String> altMembers,
                                                                BnExportContext.MaterialBlock fallback) {
        if (blocks == null || blocks.isEmpty()) {
            return fallback;
        }
        if (altMembers != null) {
            for (String member : altMembers) {
                if (member == null || member.isEmpty()) {
                    continue;
                }
                for (BnExportContext.MaterialBlock block : blocks) {
                    if (member.equals(block.materialNo)) {
                        return block;
                    }
                }
            }
        }
        return fallback;
    }

    private static void flushModelSheet(Sheet sheet) {
        if (sheet instanceof SXSSFSheet) {
            try {
                ((SXSSFSheet) sheet).flushRows();
            } catch (java.io.IOException ignored) {
                // flush 失败不阻断导出
            }
        }
    }

    private void writeProcGroupHeader(Sheet sheet, BnExportContext ctx, BnOutSheetTheme theme,
                                      String modelKey, String planProc, int targetRow, boolean mergedSheet) {
        String displayProc = displayPlanProc(ctx, modelKey, planProc);
        int tailEnd = BnOutLayout.tailEndCol(ctx.weekCount());
        clearProcGroupMetaColumns(sheet, targetRow);
        paintRowStyle(sheet, targetRow, BnOutLayout.COL_PROD_RISK, tailEnd, theme.pcbaRow);
        BnExportCells.value(sheet, targetRow, BnOutLayout.COL_ITEM, displayProc, theme.pcbaRow, theme.pcbaRow);
        if (mergedSheet && modelKey != null && !modelKey.isEmpty()) {
            BnExportCells.value(sheet, targetRow, BnOutLayout.COL_PN, modelKey, theme.pcbaRow, theme.pcbaRow);
        }

        BnExportContext.PlanRow plan = ctx.planRow(modelKey, planProc);
        int planExcelRow = plan == null ? BnSourceCols.PLAN_DATA_START : plan.excelRow;
        // 机种用字面值（单机种时 COL_PN 不写机种名），制程用组头行「项目」列单元格；
        // 两者合起来动态定位投产计划行，用户插删行后自动跟随
        String modelKeyExpr = BnExcelRef.lit(modelKey == null ? "" : modelKey);
        String procKeyAddr = BnExcelRef.addr(BnOutLayout.COL_ITEM, targetRow);
        for (int w = 1; w <= ctx.weekCount(); w++) {
            int outCol = BnOutLayout.COL_WEEK_START + w - 1;
            BnExportCells.formula(sheet, targetRow, outCol,
                    BnFormulaBuilder.planWeekRefByKey(ctx, modelKeyExpr, procKeyAddr, displayProc, planExcelRow, w),
                    theme.pcbaRow);
        }
        BnOutSheetTheme.setProcGroupRowHeight(sheet, targetRow);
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
                                    String sheetName, List<String> sheetModels, String planProc, String factory,
                                    int[] groupHdrRows, int baseRow, BnExportContext.MaterialBlock mat,
                                    BnModelSheetColumns userCols, int blockSize) {
        int modelCount = sheetModels.size();
        int mainRow = baseRow;
        if ("100-0086".equals(mat.materialNo)) {
            org.slf4j.LoggerFactory.getLogger(BnIntegrateExporter.class)
                    .info("bn writeBlock sheet={} pn={} alt={} baseRow={} proc={}",
                            sheetName, mat.materialNo, mat.alternateGroup, baseRow, planProc);
        }
        int otherRow = baseRow + modelCount;
        int arrRow = otherRow + 1;
        int prodRow = arrRow + 1;
        int ordRow = prodRow + 1;
        int blockEnd = baseRow + blockSize - 1;
        int pnRowCapacity = Math.max(modelCount + 2, BnOutLayout.BLOCK_SIZE); // 机型行+其他机种+到料

        writeBlockLabels(sheet, theme, baseRow, sheetModels);
        // 行高在整块写完后再统一套，避免机种行尚未创建时漏设

        List<String> altMembers = values.bomMergedAlternateGroupMembers(
                sheetModels, planProc, mat.materialNo, mat.alternateGroup);
        boolean altGroupSiblings = altMembers.size() > 1;
        String anchorModel = sheetModels.get(0);
        if (!altGroupSiblings) {
            BnExportCells.value(sheet, mainRow, BnOutLayout.COL_PN, mat.materialNo,
                    theme.metaText, theme.metaQty);
        }

        String pnAddr = BnExcelRef.addr(BnOutLayout.COL_PN, mainRow);
        // L/T：优先块内料号主数据；主料只在 BOM 并集内解析（不用大替代组表里未上 BOM 的料）
        String mainLtPn = BnMaterialLt.lookupPn(values, sheetModels, planProc, mat.materialNo, altMembers);
        List<String> modelAddrs = new ArrayList<>();
        for (int i = 0; i < modelCount; i++) {
            int row = baseRow + i;
            String model = sheetModels.get(i);
            BnExportCells.value(sheet, row, BnOutLayout.COL_ITEM, model, theme.metaText, theme.metaQty);
            // 元数据写首行；各机种行只写用量（引用块首料号，合并格公式可读）
            if (i == 0) {
                writeMetaValuesForPn(sheet, ctx, values, theme, model, planProc, row, mat, mat.materialNo,
                        false, mainLtPn);
            }
            // 用量：同一机种下跨多个替代组时 —— 先锁定主料所在的替代组，再在该组内取 Priority=1。
            // 例：666 的 100-0086 在 A1(P1)=256、A3(P4)=1184 → P="A1" AND Q=1 → 256（不是 1440）。
            // 不跨组时整列求和（655 那条唯一记录 → 1184）。不同机种之间互不求和。
            String mainAlt = values.mainAltGroupOf(model, planProc, mat.materialNo);
            boolean onlyMain = !mainAlt.isEmpty();
            BnExportCells.formula(sheet, row, BnOutLayout.COL_QTY,
                    BnFormulaBuilder.bomQtySumInAltGroup(ctx,
                            BnExcelRef.addr(BnOutLayout.COL_ITEM, row),
                            planProc, pnAddr, mainAlt, onlyMain),
                    theme.metaQty);
            // 机种列引用必须锁列不锁行（$U4）：往右拖动周列时机种引用不能跟着跑
            modelAddrs.add(BnExcelRef.addrAbsCol(BnOutLayout.COL_ITEM, row));
        }
        if (!altGroupSiblings) {
            writeStockFormulas(sheet, ctx, theme, anchorModel, planProc, mainRow, pnAddr, modelAddrs,
                    factory, true, altMembers);
        }
        BnExportCells.value(sheet, mainRow, BnOutLayout.COL_SHARED,
                sharedUsageLabel(demandSummary, mat.materialNo, sheetModels), theme.metaText, theme.metaQty);
        int tailStart = BnOutLayout.tailStartCol(ctx.weekCount());

        // 计算（风险/缺口天数/订单缺口周列底色）只按主料 L/T；缺料天数按投产缺口
        int ltDays = BnMaterialLt.resolveDays(values, mat.materialNo, altMembers);
        boolean sameLt = !altGroupSiblings || BnMaterialLt.sameLeadTimes(values, altMembers);
        boolean mergeLt = sameLt;
        java.util.List<String> periodLabels = ctx.periodLabels();
        int weekCount = ctx.weekCount();
        boolean demandFromSummary = demandSummary.hasData();
        for (int w = 1; w <= weekCount; w++) {
            int outCol = BnOutLayout.COL_WEEK_START + w - 1;
            String periodLabel = periodLabels.get(w - 1);
            for (int i = 0; i < modelCount; i++) {
                int modelRow = baseRow + i;
                // 机型行永远取「上方制程组头（PCBA/BOSA…）× 本行用量」= AK$3*$V6，不乘超领。
                // 不走 RD需求汇总：组头那行已经是投产计划的分机种周量，再跨表 SUMIFS 会取成
                // 「瓶颈分配-物料」全机种合计，同一颗料在多个机种页上会拿到相同数值，机种区分就丢了。
                int hdrRow = groupHdrRows[Math.min(i, groupHdrRows.length - 1)];
                BnExportCells.formula(sheet, modelRow, outCol,
                        BnFormulaBuilder.mainWeekQtyNoOver(hdrRow, modelRow, outCol), theme.weekFormula);
            }
            if (demandFromSummary) {
                writeWeekOrDash(sheet, otherRow, outCol,
                        BnFormulaBuilder.modelOtherDemandWeekAllocAfterForMaterial(ctx, demandSummary, outCol,
                                BnOutLayout.ROW_HDR, mainRow, modelAddrs, altGroupSiblings, altMembers, periodLabel,
                                pnRowCapacity),
                        theme);
            } else {
                writeWeekOrDash(sheet, otherRow, outCol,
                        BnFormulaBuilder.rdOtherWeekForMaterial(ctx, outCol, mainRow, modelAddrs, altGroupSiblings,
                                altMembers, pnRowCapacity), theme);
            }
            BnExportCells.formula(sheet, arrRow, outCol,
                    BnFormulaBuilder.arrivalWeekForModelBlock(mainRow, outCol, weekCount, BnOutLayout.COL_PN,
                            BnOutLayout.ROW_HDR, altGroupSiblings, altMembers, pnRowCapacity),
                    theme.weekFormula);
            BnExportCells.formula(sheet, prodRow, outCol,
                    BnFormulaBuilder.gapProdCumulative(ctx, mainRow, otherRow, arrRow, ordRow, outCol, factory,
                            modelAddrs, altGroupSiblings),
                    theme.weekGap);
            BnExportCells.formula(sheet, ordRow, outCol,
                    BnFormulaBuilder.gapOrdCumulative(ctx, mainRow, otherRow, arrRow, ordRow, outCol, factory,
                            modelAddrs, altGroupSiblings),
                    theme.weekOrdGapWeekCell(w - 1, ltDays, periodLabels));
        }
        writeBlockTailFormulas(sheet, ctx, theme, mainRow, otherRow, prodRow, ordRow, pnAddr, tailStart);
        boolean mergePn = !altGroupSiblings;

        List<BnModelGapCalculator.ModelDemand> demands = new ArrayList<>();
        for (String model : sheetModels) {
            // 用量按块所属替代组取：同一颗料挂在 A1/A3 两组时，各块的风险必须用各自的用量
            BigDecimal bomQty = values.bomQtyInAltGroup(model, planProc, mat.materialNo, mat.alternateGroup);
            BigDecimal overIssue = values.resolveScrapNumeric(model, planProc, mat.materialNo);
            BnExportContext.PlanRow plan = ctx.planRow(model, planProc);
            String planStage = plan == null ? planProc : plan.processStage;
            int planExcelRow = plan == null ? 0 : plan.excelRow;
            demands.add(new BnModelGapCalculator.ModelDemand(model, planStage, planExcelRow, bomQty, overIssue));
        }
        Map<String, BigDecimal> gapByPeriod = BnModelGapCalculator.prodGapByPeriod(
                ctx, values, periodQty, demandSummary, demands, factory, mat.materialNo,
                periodLabels, altMembers, altGroupSiblings, blockSize);
        Map<String, BigDecimal> ordGapByPeriod = BnModelGapCalculator.orderGapByPeriod(
                ctx, values, periodQty, demandSummary, demands, factory, mat.materialNo,
                periodLabels, altMembers, altGroupSiblings, blockSize);
        // 块内其余行要留下与 Excel 公式相同的风险字，筛选才能整组留下。
        // 旧的日历口径会把「拆周后周缺口为负」判成潜在风险，和公式的高风险对不上。
        String prodRisk = BnRiskEvaluator.evaluateLikeSheetFormula(periodLabels, gapByPeriod, ltDays);
        String ordRisk = BnOrdGapRiskEvaluator.evaluateLikeSheetFormula(
                periodLabels, ordGapByPeriod, ltDays, LocalDate.now());
        writeBlockRiskLabels(sheet, ctx, mainRow, blockEnd, prodRow, ordRow, prodRisk, ordRisk, theme);
        repeatMetaColumnsForMerge(sheet, ctx, baseRow, blockEnd, altGroupSiblings);
        if (altGroupSiblings) {
            writeAltGroupPns(sheet, baseRow, arrRow, blockEnd, altMembers, theme);
            writeAltGroupSuppliers(sheet, ctx, theme, baseRow, arrRow, blockEnd);
            writeAltGroupStocks(sheet, ctx, theme, anchorModel, planProc, baseRow, arrRow, altMembers, factory,
                    modelAddrs);
            if (!sameLt) {
                // 主/替代交期不同：各料号行各自展示；主料行仍是主料 LT，供尾部公式引用
                writeAltGroupLts(sheet, ctx, theme, baseRow, arrRow, blockEnd, altMembers);
            }
        }
        BnModelBlockMerger.apply(sheet, baseRow, altGroupSiblings, ctx.weekCount(), blockSize, mergeLt);
        BnModelBlockBorderPainter.paintBlock(sheet, baseRow, blockEnd, theme, prodRisk, ordRisk, mergePn, mergeLt,
                tailStart);
        fillMergedFilterValues(sheet, theme, baseRow, blockEnd, values.matBuy(mat.materialNo));
        writeBlockUserExtras(sheet, extras, theme, sheetName, baseRow, blockEnd, mat.materialNo, userCols);
        paintMaterialBlock(sheet, theme, baseRow, blockSize);
    }

    /** 料号块固定 5 行：备注/下单备注按 Sheet+料号+块内行 1~5 回写（非公式）。 */
    private static void writeBlockUserExtras(Sheet sheet, BnSheetExtraStore extras, BnOutSheetTheme theme,
                                             String sheetName, int baseRow, int blockEnd, String defaultPn,
                                             BnModelSheetColumns userCols) {
        int orderCol = userCols.orderNoteCol;
        for (int row = baseRow; row <= blockEnd; row++) {
            int blockLine = row - baseRow + 1;
            int edges = BnSummaryBorderSupport.blockEdges(row, baseRow, blockEnd);
            String remark = extras.remark(sheetName, defaultPn, blockLine, row);
            if (!remark.isEmpty() && userCols.remarkCol > 0) {
                BnExportCells.textValue(sheet, row, userCols.remarkCol, remark,
                        theme.remarkBorder(edges));
            }
            String orderNote = extras.supplierRemark(sheetName, defaultPn, blockLine, row);
            if (!orderNote.isEmpty() && orderCol > 0) {
                CellStyle noteStyle = row == baseRow ? theme.metaMergeTop
                        : theme.identityBorder(false, edges);
                BnExportCells.textValue(sheet, row, orderCol, orderNote, noteStyle);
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

    private static void writeBlockTailFormulas(Sheet sheet, BnExportContext ctx, BnOutSheetTheme theme,
                                               int mainRow, int otherRow, int prodGapRow, int ordRow, String pnAddr,
                                               int tailStart) {
        int weekCount = ctx.weekCount();
        tailFormula(sheet, mainRow, tailStart,
                BnTailFormulaBuilder.gapDays(mainRow, prodGapRow, weekCount), theme.metaGapDays, 0);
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
                BnTailFormulaBuilder.stockKitQty(mainRow, otherRow, ordRow), theme.metaQty);
        BnExportCells.formula(sheet, mainRow, tailStart + 8,
                BnTailFormulaBuilder.ltRatio(projLtAddr, totalLtAddr), theme.metaLtRatio);
    }

    private static void tailFormula(Sheet sheet, int mainRow, int col, String formula, CellStyle style, int tailOffset) {
        BnExportCells.formula(sheet, mainRow, col, formula, style, BnTailFormulaBuilder.isArrayTailColumn(tailOffset));
    }

    /** 周列：能算出公式就写公式，解析不到就按用户要求写 `-`，绝不写空公式（Excel 会判损坏）。 */
    private static void writeWeekOrDash(Sheet sheet, int row, int col, String formula, BnOutSheetTheme theme) {
        if (formula == null || formula.isEmpty()) {
            BnExportCells.value(sheet, row, col, "-", theme.metaText, theme.weekFormula);
            return;
        }
        BnExportCells.formula(sheet, row, col, formula, theme.weekFormula);
    }

    private void writeMetaValuesForPn(Sheet sheet, BnExportContext ctx, BnIntegrateValues values, BnOutSheetTheme theme,
                                      String modelKey, String planProc, int row,
                                      BnExportContext.MaterialBlock mat, String pn, boolean writeUsageQty,
                                      String mainLtPn) {
        // 品类/版本/描述 全部改成公式（按料号 VLOOKUP），改 BOM 或物料主数据后重算即更新；
        // 只有料号本身仍是写死值，避免整块复制后公式找不到锚点。
        String pnAddr = BnExcelRef.addr(BnOutLayout.COL_PN, row);
        BnExportCells.formula(sheet, row, BnOutLayout.COL_CATEGORY,
                BnFormulaBuilder.bomPartTypeVlookup(ctx, pnAddr), theme.metaText);
        BnExportCells.formula(sheet, row, BnOutLayout.COL_BUY,
                BnFormulaBuilder.matVlookup(ctx, BnSourceCols.MAT_BUY, pnAddr, "\"\""), theme.metaText);
        BnExportCells.formula(sheet, row, BnOutLayout.COL_VER,
                BnFormulaBuilder.bomRevVlookup(ctx, pnAddr), theme.metaText);
        BnExportCells.formula(sheet, row, BnOutLayout.COL_DESC,
                BnFormulaBuilder.bomDescVlookup(ctx, pnAddr), theme.metaText);
        BnExportCells.formula(sheet, row, BnOutLayout.COL_SUPP,
                BnFormulaBuilder.bomSupplierVlookup(ctx, pnAddr), theme.metaText);
        // L/T：有界 VLOOKUP 主料料号（不用 LET）；与单元格料号解耦，替代组竖排也不丢交期
        String ltKey = (mainLtPn == null || mainLtPn.isEmpty()) ? pn : mainLtPn;
        BnExportCells.formula(sheet, row, BnOutLayout.COL_LT,
                BnFormulaBuilder.matLtVlookup(ctx, BnExcelRef.lit(ltKey)), theme.metaQty);
        BnExportCells.formula(sheet, row, BnOutLayout.COL_OVER_ISSUE,
                BnFormulaBuilder.matScrapFactor(ctx, BnExcelRef.addr(BnOutLayout.COL_PN, row)), theme.metaPct);
        if (writeUsageQty) {
            BnExportCells.formula(sheet, row, BnOutLayout.COL_QTY,
                    BnFormulaBuilder.bomQtySum(ctx, BnExcelRef.addr(BnOutLayout.COL_ITEM, row), planProc, pnAddr),
                    theme.metaQty);
        }
    }

    private void writeStockFormulas(Sheet sheet, BnExportContext ctx, BnOutSheetTheme theme, String modelKey,
                                    String planProc, int row, String pnAddr, java.util.List<String> modelAddrs,
                                    String factory, boolean combineAltGroupInventory,
                                    java.util.List<String> altMembers) {
        String modelAddr = modelAddrs == null || modelAddrs.isEmpty() ? "" : modelAddrs.get(0);
        if (combineAltGroupInventory && altMembers != null && altMembers.size() > 1) {
            BnExportCells.formula(sheet, row, BnOutLayout.COL_RD_STK,
                    BnFormulaBuilder.rdStockPlantsAltGroup(ctx, altMembers, factory, BnOutLayout.RD_STK_PLANTS_1000),
                    theme.metaQty);
            BnExportCells.formula(sheet, row, BnOutLayout.COL_RD_STK_M2000,
                    BnFormulaBuilder.rdStockPlantsAltGroup(ctx, altMembers, factory, BnOutLayout.RD_STK_PLANTS_2000),
                    theme.metaQty);
            BnExportCells.formula(sheet, row, BnOutLayout.COL_RD_STK_M5000,
                    BnFormulaBuilder.rdStockPlantsAltGroup(ctx, altMembers, factory, BnOutLayout.RD_STK_PLANTS_5000),
                    theme.metaQty);
            BnExportCells.formula(sheet, row, BnOutLayout.COL_MFG_STK_M1000,
                    BnFormulaBuilder.mfgStockPlantsAltGroup(ctx, altMembers, modelAddrs, factory,
                            BnOutLayout.MFG_STK_PLANTS_1000), theme.metaQty);
            BnExportCells.formula(sheet, row, BnOutLayout.COL_MFG_STK_M2000,
                    BnFormulaBuilder.mfgStockPlantsAltGroup(ctx, altMembers, modelAddrs, factory,
                            BnOutLayout.MFG_STK_PLANTS_2000), theme.metaQty);
            BnExportCells.formula(sheet, row, BnOutLayout.COL_MFG_STK_M5000,
                    BnFormulaBuilder.mfgStockPlantsAltGroup(ctx, altMembers, modelAddrs, factory,
                            BnOutLayout.MFG_STK_PLANTS_5000), theme.metaQty);
            BnExportCells.formula(sheet, row, BnOutLayout.COL_RD_OPEN,
                    BnFormulaBuilder.rdOpoAltGroup(ctx, altMembers, factory), theme.metaQty);
            BnExportCells.formula(sheet, row, BnOutLayout.COL_RD_OPR,
                    BnFormulaBuilder.rdOprAltGroup(ctx, modelAddr, altMembers, factory), theme.metaQty);
            return;
        }
        BnExportCells.formula(sheet, row, BnOutLayout.COL_RD_STK,
                BnFormulaBuilder.rdStock1000(ctx, pnAddr, factory), theme.metaQty);
        BnExportCells.formula(sheet, row, BnOutLayout.COL_RD_STK_M2000,
                BnFormulaBuilder.rdStock2000(ctx, pnAddr, factory), theme.metaQty);
        BnExportCells.formula(sheet, row, BnOutLayout.COL_RD_STK_M5000,
                BnFormulaBuilder.rdStock5000(ctx, pnAddr, factory), theme.metaQty);
        BnExportCells.formula(sheet, row, BnOutLayout.COL_MFG_STK_M1000,
                BnFormulaBuilder.mfgStock1000(ctx, pnAddr, modelAddrs, factory), theme.metaQty);
        BnExportCells.formula(sheet, row, BnOutLayout.COL_MFG_STK_M2000,
                BnFormulaBuilder.mfgStock2000(ctx, pnAddr, modelAddrs, factory), theme.metaQty);
        BnExportCells.formula(sheet, row, BnOutLayout.COL_MFG_STK_M5000,
                BnFormulaBuilder.mfgStock5000(ctx, pnAddr, modelAddrs, factory), theme.metaQty);
        BnExportCells.formula(sheet, row, BnOutLayout.COL_RD_OPEN,
                BnFormulaBuilder.stockOpoTotalByPn(ctx, pnAddr, modelAddr, planProc, factory), theme.metaQty);
        BnExportCells.formula(sheet, row, BnOutLayout.COL_RD_OPR,
                BnFormulaBuilder.stockAllFactories(ctx, BnSourceCols.STK_RD_OPR, pnAddr, modelAddr, planProc, factory),
                theme.metaQty);
    }

    private void writeOutputHeaders(Sheet sheet, BnExportContext ctx, BnOutSheetTheme theme) {
        header(sheet, BnOutLayout.ROW_LT_DAYS, BnOutLayout.COL_RD_OPEN, "天数", theme.daysPlain());

        // 顺序与 BnOutLayout 一致：A~G 折叠1 → H~N 可见 → O~R 折叠2 → S~V 可见
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_ORD_RISK, "订单风险", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_CATEGORY, "品类", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_RD_STK_M5000, "RD库存-5000/5001", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_RD_STK_M2000, "RD库存-2000/2002", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_MFG_STK_M5000, "MFG库存-5000/5001", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_MFG_STK_M2000, "MFG库存-2000/2002", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_MFG_STK_M1000, "MFG库存-1000", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_PROD_RISK, "风险", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_REMARK, "备注", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_SHARED, "专&公用", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_OVER_ISSUE, "超领", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_RD_OPR, "ICORD-审核中PR", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_BUY, "采购", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_PN, "物料号", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_VER, "版本", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_DESC, "描述", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_SUPP, "供应商", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_LT, "L/T", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_RD_STK, "库存-SZ", theme);
        header(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_RD_OPEN, "未清", theme);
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
        // 表头行整行铺蓝底：从 A 列到尾部末列
        paintRowStyle(sheet, BnOutLayout.ROW_HDR, BnOutLayout.COL_ORD_RISK,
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

    private static void header(Sheet sheet, int row, int col, String text, CellStyle style) {
        BnExportCells.header(sheet, row, col, text, style);
    }

    /**
     * 筛选合并前复制首行元数据。
     * A 列订单风险、品类/库存列（B~G）以及采购/物料号/版本/描述/供应商/L-T 在此复制；
     * 风险/备注/专&公用/超领/ICORD/库存-SZ/未清/项目/用量 不参与。
     *
     * <p>采购/品类/版本/描述/供应商是<b>公式</b>（按本行料号 VLOOKUP）。合并单元格后
     * Excel 只认首行值，筛选只能命中首行（「假合并」）。因此这些列在每行都写自己的公式，
     * 再配合合并区域的「跨列居中」显示 — 值逐行存在，筛选能找到整组。</p>
     */
    private static void repeatMetaColumnsForMerge(Sheet sheet, BnExportContext ctx, int baseRow, int blockEnd,
                                                  boolean altGroupSiblings) {
        BnFilterableMerge.repeatColumns(sheet, baseRow, blockEnd,
                BnOutLayout.COL_ORD_RISK, BnOutLayout.COL_MFG_STK_M1000);
        BnFilterableMerge.repeatColumns(sheet, baseRow, blockEnd,
                BnOutLayout.COL_BUY, BnOutLayout.COL_LT);
        writeMetaFormulasEveryRow(sheet, ctx, baseRow, blockEnd);
    }

    /**
     * 品类/采购/版本/描述/供应商：只在<b>块内合并区的左上角（块首行）</b>写一份公式。
     *
     * <p><b>为什么不能每行都写</b>：这 5 列在块内是纵向合并的（{@code mergeCell B5:B10}），
     * Excel 规定合并区内除左上角以外不能有内容 —— 每行都写公式会让 Excel 打开时
     * 把整条公式当损坏记录删掉（「已删除的记录: 公式」，出现在 sheet12/13/14）。</p>
     *
     * <p>因此保持合并版式，公式只写锚点行（块首行）。</p>
     */
    private static void writeMetaFormulasEveryRow(Sheet sheet, BnExportContext ctx, int baseRow, int blockEnd) {
        Cell pnCell = ensureCell(sheet, baseRow, BnOutLayout.COL_PN);
        String pnText = cellText(pnCell);
        if (pnText.isEmpty()) {
            return;
        }
        String pnAddr = BnExcelRef.addr(BnOutLayout.COL_PN, baseRow);
        CellStyle textStyle = pnCell.getCellStyle();
        BnExportCells.formula(sheet, baseRow, BnOutLayout.COL_CATEGORY,
                BnFormulaBuilder.bomPartTypeVlookup(ctx, pnAddr), textStyle);
        BnExportCells.formula(sheet, baseRow, BnOutLayout.COL_BUY,
                BnFormulaBuilder.matVlookup(ctx, BnSourceCols.MAT_BUY, pnAddr, "\"\""), textStyle);
        BnExportCells.formula(sheet, baseRow, BnOutLayout.COL_VER,
                BnFormulaBuilder.bomRevVlookup(ctx, pnAddr), textStyle);
        BnExportCells.formula(sheet, baseRow, BnOutLayout.COL_DESC,
                BnFormulaBuilder.bomDescVlookup(ctx, pnAddr), textStyle);
        BnExportCells.formula(sheet, baseRow, BnOutLayout.COL_SUPP,
                BnFormulaBuilder.bomSupplierVlookup(ctx, pnAddr), textStyle);
    }

    /** 采购列合并后，块内其余行仍留下同值，筛选时整组保留。风险列整组都是公式，不在这里写文字。 */
    private static void fillMergedFilterValues(Sheet sheet, BnOutSheetTheme theme, int baseRow, int blockEnd,
                                               String buy) {
        if (!isColumnMerged(sheet, baseRow, blockEnd, BnOutLayout.COL_BUY)) {
            return;
        }
        for (int row = baseRow + 1; row <= blockEnd; row++) {
            if (buy != null && !buy.isEmpty()) {
                BnExportCells.textValue(sheet, row, BnOutLayout.COL_BUY, buy, theme.metaText);
            }
        }
    }

    private static boolean isColumnMerged(Sheet sheet, int blockFirst, int blockEnd, int col1) {
        int col0 = col1 - 1;
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            org.apache.poi.ss.util.CellRangeAddress m = sheet.getMergedRegion(i);
            if (m.getFirstColumn() == col0 && m.getLastColumn() == col0
                    && m.getFirstRow() + 1 <= blockFirst && m.getLastRow() + 1 >= blockEnd) {
                return true;
            }
        }
        return false;
    }

    private static String cellText(Cell cell) {
        if (cell == null) {
            return "";
        }
        if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING) {
            return cell.getStringCellValue() == null ? "" : cell.getStringCellValue().trim();
        }
        return "";
    }

    /** 机型/其他机种/到料行：各替代料一行库存（不合并成合计）。 */
    private void writeAltGroupStocks(Sheet sheet, BnExportContext ctx, BnOutSheetTheme theme, String modelKey,
                                     String planProc, int baseRow, int arrRow, List<String> altMembers,
                                     String factory, java.util.List<String> blockModelAddrs) {
        for (int row = baseRow; row <= arrRow; row++) {
            int idx = row - baseRow;
            if (idx >= altMembers.size()) {
                break;
            }
            String pnAddr = BnExcelRef.addr(BnOutLayout.COL_PN, row);
            writeStockFormulas(sheet, ctx, theme, modelKey, planProc, row, pnAddr, blockModelAddrs, factory, false,
                    java.util.List.of(altMembers.get(idx)));
        }
    }

    /** 机型…到料行各占一个料号；投产缺口、订单缺口行留空。多机种时竖排写满并集替代料。 */
    private static void writeAltGroupPns(Sheet sheet, int baseRow, int arrRow, int blockEnd,
                                         List<String> altMembers, BnOutSheetTheme theme) {
        for (int row = baseRow; row <= arrRow; row++) {
            int idx = row - baseRow;
            String pn = idx < altMembers.size() ? altMembers.get(idx) : null;
            BnExportCells.value(sheet, row, BnOutLayout.COL_PN, pn, theme.metaText, theme.metaQty);
        }
        for (int row = arrRow + 1; row <= blockEnd; row++) {
            BnExportCells.value(sheet, row, BnOutLayout.COL_PN, null, theme.metaText, theme.metaQty);
        }
    }

    /** 供应商跟原来料号一样：各料号行写各自供应商，缺口行留空。 */
    private static void writeAltGroupSuppliers(Sheet sheet, BnExportContext ctx, BnOutSheetTheme theme,
                                               int baseRow, int arrRow, int blockEnd) {
        for (int row = baseRow; row <= arrRow; row++) {
            String pn = cellText(ensureCell(sheet, row, BnOutLayout.COL_PN));
            if (pn.isEmpty()) {
                BnExportCells.value(sheet, row, BnOutLayout.COL_SUPP, null, theme.metaText, theme.metaQty);
                continue;
            }
            BnExportCells.formula(sheet, row, BnOutLayout.COL_SUPP,
                    BnFormulaBuilder.bomSupplierVlookup(ctx, BnExcelRef.addr(BnOutLayout.COL_PN, row)),
                    theme.metaText);
        }
        for (int row = arrRow + 1; row <= blockEnd; row++) {
            BnExportCells.value(sheet, row, BnOutLayout.COL_SUPP, null, theme.metaText, theme.metaQty);
        }
    }

    /** 主/替代 L/T 不同时：各竖排料号行写各自 VLOOKUP；缺口行留空。 */
    private void writeAltGroupLts(Sheet sheet, BnExportContext ctx, BnOutSheetTheme theme,
                                  int baseRow, int arrRow, int blockEnd, List<String> altMembers) {
        for (int row = baseRow; row <= arrRow; row++) {
            int idx = row - baseRow;
            if (idx >= altMembers.size()) {
                break;
            }
            String pn = altMembers.get(idx);
            if (pn == null || pn.isEmpty()) {
                continue;
            }
            BnExportCells.formula(sheet, row, BnOutLayout.COL_LT,
                    BnFormulaBuilder.matLtVlookup(ctx, BnExcelRef.lit(pn)), theme.metaQty);
        }
        for (int row = arrRow + 1; row <= blockEnd; row++) {
            BnExportCells.value(sheet, row, BnOutLayout.COL_LT, null, theme.metaText, theme.metaQty);
        }
    }

    private static void writeBlockLabels(Sheet sheet, BnOutSheetTheme theme, int baseRow,
                                         List<String> sheetModels) {
        int modelCount = sheetModels.size();
        // 机型行标签随后被机种名覆盖；先写尾部四行
        BnExportCells.value(sheet, baseRow + modelCount, BnOutLayout.COL_ITEM, "其他机种",
                theme.label, theme.metaQty);
        BnExportCells.value(sheet, baseRow + modelCount + 1, BnOutLayout.COL_ITEM, "到料计划",
                theme.label, theme.metaQty);
        BnExportCells.value(sheet, baseRow + modelCount + 2, BnOutLayout.COL_ITEM, "投产缺口",
                theme.label, theme.metaQty);
        BnExportCells.value(sheet, baseRow + modelCount + 3, BnOutLayout.COL_ITEM, "订单缺口",
                theme.label, theme.metaQty);
    }

    /**
     * 风险列整组先写<b>同一条公式</b>，再合并：每行都带自己的公式，筛选时整组一起留下。
     * 风险等级按当前列重新判定，配合同列条件格式自动换色。
     *
     * <p>列范围用相对引用（本表周列首列 ~ 末列），删列时 Excel 自动收紧。
     * 找不到公式生成条件时退回与公式同口径的预写文字，避免整列空白。</p>
     */
    private static void writeBlockRiskLabels(Sheet sheet, BnExportContext ctx, int mainRow, int blockEnd,
                                             int prodGapRow, int ordGapRow, String prodRisk, String ordRisk,
                                             BnOutSheetTheme theme) {
        int lastWeekCol = BnOutLayout.periodEndCol(ctx.weekCount());
        if (lastWeekCol >= BnOutLayout.COL_WEEK_START) {
            String prodFormula = BnModelRiskFormula.prodRiskFormula(mainRow, prodGapRow, lastWeekCol);
            String ordFormula = BnModelRiskFormula.ordRiskFormula(mainRow, ordGapRow, lastWeekCol);
            for (int row = mainRow; row <= blockEnd; row++) {
                BnExportCells.formula(sheet, row, BnOutLayout.COL_PROD_RISK, prodFormula, theme.metaText);
                BnExportCells.formula(sheet, row, BnOutLayout.COL_ORD_RISK, ordFormula, theme.metaText);
            }
            return;
        }
        for (int row = mainRow; row <= blockEnd; row++) {
            if (prodRisk != null && !prodRisk.isEmpty()) {
                BnExportCells.textValue(sheet, row, BnOutLayout.COL_PROD_RISK, prodRisk, theme.metaText);
            }
            if (ordRisk != null && !ordRisk.isEmpty()) {
                BnExportCells.textValue(sheet, row, BnOutLayout.COL_ORD_RISK, ordRisk, theme.metaText);
            }
        }
    }

    /** 行高 + 投产/订单缺口行标签样式；周列/库存列由写格与 {@link BnModelBlockBorderPainter} 负责。 */
    private static void paintMaterialBlock(Sheet sheet, BnOutSheetTheme theme, int baseRow, int blockSize) {
        int blockEnd = baseRow + blockSize - 1;
        // 标签列与周列同色，避免「投产缺口」字样仍是白底
        ensureCell(sheet, blockEnd - 1, BnOutLayout.COL_ITEM).setCellStyle(theme.weekGap);
        ensureCell(sheet, blockEnd, BnOutLayout.COL_ITEM).setCellStyle(theme.weekOrdGap);
        BnOutSheetTheme.setBlockRowHeights(sheet, baseRow, blockSize);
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
     * 制程组头仅来自投产计划该机种行；可补标准制程（PCBA/COC/CB…）且 BOM 有料但计划未写的一档。
     * 不为 BOM 杂项制程（如「包装」）单独开黄行组头——避免计划无此行却引用错误周量。
     * 合并 Sheet：按组内机种计划行顺序并集制程。
     */
    private static List<String> fullProcOrder(BnExportContext ctx, List<String> sheetModels,
                                              Map<String, List<BnExportContext.MaterialBlock>> procItems) {
        List<String> out = new ArrayList<>();
        Set<String> added = new LinkedHashSet<>();
        for (String modelKey : sheetModels) {
            for (String proc : ctx.planProcsInOrder(modelKey)) {
                if (added.add(proc)) {
                    out.add(proc);
                }
            }
        }
        for (String canon : BnOutLayout.canonPlanProcs()) {
            if (procItems.containsKey(canon) && added.add(canon)) {
                out.add(canon);
            }
        }
        return out;
    }

    private static void applyOutlines(Sheet sheet, List<BnSheetExtraStore.OutlineGroup> groups) {
        sheet.setRowSumsBelow(false);
        for (BnSheetExtraStore.OutlineGroup g : groups) {
            if (g.endRow > g.startRow) {
                int start0 = g.startRow - 1;
                sheet.groupRow(start0, g.endRow - 1);
                sheet.setRowGroupCollapsed(start0, true);
            }
        }
    }

    private static String sharedUsageLabel(BnDemandSummaryValues demandSummary, String pn,
                                           List<String> sheetModels) {
        Set<String> sheet = new LinkedHashSet<>(sheetModels);
        int inSheet = 0;
        for (String model : demandSummary.modelsForBomPn(pn)) {
            if (sheet.contains(model)) {
                inSheet++;
            } else {
                return "公用";
            }
        }
        return inSheet > 1 ? "公用" : "专用";
    }

    private static String uniqueSheetName(SXSSFWorkbook wb, String base) {
        Set<String> used = new LinkedHashSet<>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            used.add(wb.getSheetName(i));
        }
        return BnModelOutputSheetNames.uniqueAmong(used, base);
    }
}
