package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * ??????????????????????
 */
public final class BnExportContext {

    public static final class MaterialBlock {
        public final String materialNo;
        public final String processOrPcba;
        public final String partType;
        public final String description;
        public final String parentPn;
        public final String versionRev;
        /**
         * 替代组去重键（{@code G|组号} / {@code G|制程+替代组} / {@code P|料号}）。
         * 同一颗料可能同时挂在两个替代组下，靠它区分成两个独立块。
         */
        public String altMergeKey = "";
        /** Top PN：与 Parent PN 一起界定「同一颗料」的多条 BOM 记录。 */
        public String topPn = "";
        /**
         * 该料号所在替代组（{@code AlternateGroup}，如 {@code A1}/{@code A3}）。
         * <p>同一颗料可能同时挂在两个组下（{@code 100-0086} 在 A1 组 256、A3 组 1184），
         * 用量必须按组分别取，否则两组合并后无法判断哪一组该丢。</p>
         */
        public String alternateGroup = "";
        /** 该料号在该替代组内的 Priority（1 = 主料）；无 BOM 行时为 {@code Integer.MAX_VALUE}。 */
        public int priority = Integer.MAX_VALUE;

        public MaterialBlock(String materialNo, String processOrPcba, String partType,
                             String description, String parentPn, String versionRev) {
            this.materialNo = materialNo == null ? "" : materialNo.trim();
            this.processOrPcba = processOrPcba == null ? "" : processOrPcba.trim();
            this.partType = partType == null ? "" : partType.trim();
            this.description = description == null ? "" : description.trim();
            this.parentPn = parentPn == null ? "" : parentPn.trim();
            this.versionRev = versionRev == null ? "" : versionRev.trim();
        }
    }

    public static final class PlanRow {
        public final int excelRow;
        public final String factory;
        public final String modelName;
        public final String processStage;

        public PlanRow(int excelRow, String factory, String modelName, String processStage) {
            this.excelRow = excelRow;
            this.factory = factory == null ? "" : factory.trim();
            this.modelName = modelName == null ? "" : modelName.trim();
            this.processStage = processStage == null ? "" : processStage.trim();
        }
    }

    private final String uploadUser;
    private final BnExportBounds bounds;
    private final List<String> periodLabels;
    private final List<String> models;
    private final Map<String, List<MaterialBlock>> materialsByModel;
    private final Map<String, Map<String, PlanRow>> planRowByModelProc;
    private final Map<String, String> sheetTitleByModel;
    /** 投产计划周期列 → 需求汇总 PeriodGroup（第 1 行表头 / 列 band，不用 A 列项目辅助）。 */
    private final Map<String, String> planDemandGroupByPeriod;
    private final BnRdDemandSheetLayout rdSheetLayout;

    private BnExportContext(String uploadUser, BnExportBounds bounds, List<String> periodLabels,
                            List<String> models, Map<String, List<MaterialBlock>> materialsByModel,
                            Map<String, Map<String, PlanRow>> planRowByModelProc,
                            Map<String, String> sheetTitleByModel,
                            Map<String, String> planDemandGroupByPeriod,
                            BnRdDemandSheetLayout rdSheetLayout) {
        this.uploadUser = uploadUser;
        this.bounds = bounds;
        this.periodLabels = periodLabels;
        this.models = models;
        this.materialsByModel = materialsByModel;
        this.planRowByModelProc = planRowByModelProc;
        this.sheetTitleByModel = sheetTitleByModel;
        this.planDemandGroupByPeriod = planDemandGroupByPeriod;
        this.rdSheetLayout = rdSheetLayout == null
                ? BnRdDemandSheetLayout.legacy(null, uploadUser)
                : rdSheetLayout;
    }

    /** 单测：构造最小导出上下文。 */
    static BnExportContext testInstance(BnExportBounds bounds, List<String> periodLabels) {
        return testInstance(bounds, periodLabels, BnRdDemandSheetLayout.legacy(null, "test"));
    }

    static BnExportContext testInstance(BnExportBounds bounds, List<String> periodLabels, BnRdDemandSheetLayout rd) {
        return new BnExportContext("test", bounds, periodLabels, List.of(), Map.of(), Map.of(), Map.of(), Map.of(), rd);
    }

    public BnRdDemandSheetLayout rdSheetLayout() {
        return rdSheetLayout;
    }

    public static BnExportContext load(JdbcTemplate jdbc, String uploadUser) {
        if (jdbc.getDataSource() == null) {
            BnRdDemandSheetLayout rdLayout = BnRdDemandSheetLayout.load(jdbc, uploadUser);
            return new BnExportContext(uploadUser, loadBounds(jdbc, uploadUser, rdLayout),
                    loadPeriodLabels(jdbc, uploadUser), loadModels(jdbc, uploadUser),
                    loadMaterials(jdbc, uploadUser), loadPlanRows(jdbc, uploadUser),
                    loadSheetTitlesByModel(jdbc, uploadUser), loadPlanDemandGroupByPeriod(jdbc, uploadUser),
                    rdLayout);
        }
        // rdLayout 与 bounds 有依赖：用 thenCombine 串联，避免「池内任务 join 另一池任务」造成等待环
        CompletableFuture<BnRdDemandSheetLayout> rdLayoutFuture =
                BnExportPrefetch.supplyAsync(() -> BnRdDemandSheetLayout.load(jdbc, uploadUser));
        CompletableFuture<BnExportBounds> boundsFuture = BnExportPrefetch.thenApplyAfter(
                rdLayoutFuture, rd -> loadBounds(jdbc, uploadUser, rd));
        CompletableFuture<List<String>> periodsFuture =
                BnExportPrefetch.supplyAsync(() -> loadPeriodLabels(jdbc, uploadUser));
        CompletableFuture<List<String>> modelsFuture =
                BnExportPrefetch.supplyAsync(() -> loadModels(jdbc, uploadUser));
        CompletableFuture<Map<String, List<MaterialBlock>>> materialsFuture =
                BnExportPrefetch.supplyAsync(() -> loadMaterials(jdbc, uploadUser));
        CompletableFuture<Map<String, Map<String, PlanRow>>> planFuture =
                BnExportPrefetch.supplyAsync(() -> loadPlanRows(jdbc, uploadUser));
        CompletableFuture<Map<String, String>> sheetTitleFuture =
                BnExportPrefetch.supplyAsync(() -> loadSheetTitlesByModel(jdbc, uploadUser));
        CompletableFuture<Map<String, String>> planGroupFuture =
                BnExportPrefetch.supplyAsync(() -> loadPlanDemandGroupByPeriod(jdbc, uploadUser));
        CompletableFuture.allOf(boundsFuture, periodsFuture, modelsFuture, materialsFuture, planFuture,
                sheetTitleFuture, planGroupFuture, rdLayoutFuture).join();
        return new BnExportContext(uploadUser, boundsFuture.join(), periodsFuture.join(), modelsFuture.join(),
                materialsFuture.join(), planFuture.join(), sheetTitleFuture.join(), planGroupFuture.join(),
                rdLayoutFuture.join());
    }

    /** 分机种「机型」行：按投产计划表头匹配需求汇总分配类型（如 瓶颈分配-物料、光学投产-DP）。 */
    public String planDemandGroupForPeriod(String periodLabel) {
        if (periodLabel == null || periodLabel.isEmpty()) {
            return "";
        }
        String key = BnDemandSummaryValues.periodKey(periodLabel);
        String g = planDemandGroupByPeriod.get(key);
        return g == null ? "" : g;
    }

    /**
     * 投产计划第 1 行分配类型 → 需求汇总/RD 列组；键未命中时按周区间/月份带 fallback（与导入 classify 一致）。
     */
    public String resolveDemandGroupForPeriod(String periodLabel) {
        String g = planDemandGroupForPeriod(periodLabel);
        if (!g.isEmpty()) {
            return g;
        }
        for (Map.Entry<String, String> e : planDemandGroupByPeriod.entrySet()) {
            if (BnPeriodUtil.rangeLabelsMatch(e.getKey(), periodLabel)) {
                return e.getValue();
            }
        }
        return demandGroupByBandFallback(periodLabel);
    }

    private String demandGroupByBandFallback(String periodLabel) {
        List<String> labels = periodLabels;
        if (labels == null || labels.isEmpty() || periodLabel == null || periodLabel.isEmpty()) {
            return "";
        }
        List<BnPeriodLayout.ColLabel> cols = new ArrayList<>();
        for (int i = 0; i < labels.size(); i++) {
            final int idx = i;
            cols.add(new BnPeriodLayout.ColLabel() {
                @Override
                public int getCol() {
                    return BnSourceCols.PLAN_WEEK_START + idx;
                }

                @Override
                public String getLabel() {
                    return labels.get(idx);
                }
            });
        }
        for (BnPeriodLayout.ClassifiedPeriod cp : BnPeriodLayout.classify(cols)) {
            if (cp.label.equals(periodLabel) || BnPeriodUtil.rangeLabelsMatch(cp.label, periodLabel)) {
                return BnPeriodLayout.demandSummaryGroup(cp.band);
            }
        }
        return "";
    }

    /** 分机种 Sheet 名（BN_ProdPlan.SheetTitle，≤31 字）。 */
    public String sheetTitleForModel(String model) {
        if (model == null) {
            return "";
        }
        String t = sheetTitleByModel.get(model.trim());
        return t == null ? "" : t;
    }

    public String uploadUser() {
        return uploadUser;
    }

    public BnExportBounds bounds() {
        return bounds;
    }

    public List<String> periodLabels() {
        return periodLabels;
    }

    public int weekCount() {
        return periodLabels.size();
    }

    public List<String> models() {
        return models;
    }

    public List<MaterialBlock> materialsForModel(String model) {
        if (model == null) {
            return List.of();
        }
        String wanted = model.trim();
        List<MaterialBlock> exact = materialsByModel.get(wanted);
        if (exact != null) {
            return exact;
        }
        // BOM/投产计划的机种名可能差一个配置段（如 VM8 的 BOM 少了「Ara A1,」）。
        // 后续用量查询 BnIntegrateValues.modelMatches 本来就按双向包含匹配，
        // 这里若只认全等，会导致整张分机种 Sheet 在写数据前 blocks=0。
        String bestKey = null;
        int bestLen = -1;
        for (String key : materialsByModel.keySet()) {
            if (BnModelNameMatcher.matches(key, wanted) && key.length() > bestLen) {
                bestKey = key;
                bestLen = key.length();
            }
        }
        if (bestKey == null) {
            return List.of();
        }
        return materialsByModel.getOrDefault(bestKey, List.of());
    }

    /** ???????????????????PCBA/COC/CB????*/
    public List<String> planProcsInOrder(String model) {
        Map<String, PlanRow> procMap = planRowByModelProc.get(model);
        if (procMap == null || procMap.isEmpty()) {
            return List.of();
        }
        List<PlanRow> rows = new ArrayList<>(procMap.values());
        rows.sort((a, b) -> {
            int oa = BnOutLayout.planProcOrderIndex(a.processStage);
            int ob = BnOutLayout.planProcOrderIndex(b.processStage);
            if (oa != ob) {
                return Integer.compare(oa, ob);
            }
            return Integer.compare(a.excelRow, b.excelRow);
        });
        List<String> out = new ArrayList<>();
        java.util.Set<String> seen = new LinkedHashSet<>();
        for (PlanRow row : rows) {
            String canon = BnOutLayout.resolvePlanProc(row.processStage);
            if (seen.add(canon)) {
                out.add(canon);
            }
        }
        return out;
    }

    public PlanRow planRow(String model, String process) {
        Map<String, PlanRow> procMap = planRowByModelProc.get(model);
        if (procMap == null) {
            return null;
        }
        PlanRow row = procMap.get(process);
        if (row != null) {
            return row;
        }
        String canon = BnOutLayout.resolvePlanProc(process);
        row = procMap.get(canon);
        if (row != null) {
            return row;
        }
        for (Map.Entry<String, PlanRow> e : procMap.entrySet()) {
            if (canon.equals(BnOutLayout.resolvePlanProc(e.getKey()))
                    || canon.equals(BnOutLayout.resolvePlanProc(e.getValue().processStage))) {
                return e.getValue();
            }
        }
        if (BnOutLayout.isPcbaProcess(process)) {
            for (Map.Entry<String, PlanRow> e : procMap.entrySet()) {
                if (BnOutLayout.isPcbaProcess(e.getKey())) {
                    return e.getValue();
                }
            }
        }
        return null;
    }

    public List<MaterialBlock> allMaterialsDistinct() {
        Set<String> seen = new LinkedHashSet<>();
        List<MaterialBlock> out = new ArrayList<>();
        for (List<MaterialBlock> blocks : materialsByModel.values()) {
            for (MaterialBlock b : blocks) {
                if (b.materialNo.isEmpty()) {
                    continue;
                }
                String key = b.materialNo + "\t" + b.processOrPcba;
                if (seen.add(key)) {
                    out.add(b);
                }
            }
        }
        return out;
    }

    /** ???????????????????*/
    public List<MaterialBlock> distinctMaterialsByPn() {
        return distinctMaterialsByPnInModelOrder();
    }

    /**
     * ????????????????????? BOM ?????????????
     */
    public List<MaterialBlock> distinctMaterialsByPnInModelOrder() {
        Set<String> seen = new LinkedHashSet<>();
        List<MaterialBlock> out = new ArrayList<>();
        for (String model : models) {
            for (MaterialBlock b : materialsForModel(model)) {
                if (b.materialNo.isEmpty() || !seen.add(b.materialNo)) {
                    continue;
                }
                out.add(b);
            }
        }
        return out;
    }

    /** 按投产计划机种顺序、大替代组只保留一组（首见料号代表）。 */
    public List<MaterialBlock> distinctMaterialsByAltGroupInModelOrder(BnIntegrateValues values) {
        Set<String> seenGroup = new LinkedHashSet<>();
        List<MaterialBlock> out = new ArrayList<>();
        for (String model : models) {
            for (MaterialBlock b : materialsForModel(model)) {
                if (b.materialNo.isEmpty()) {
                    continue;
                }
                if (!seenGroup.add(values.altGroupExportKey(b.materialNo))) {
                    continue;
                }
                out.add(representativeAltGroupBlock(values, b, materialsForModel(model)));
            }
        }
        return out;
    }

    /** 大替代组块元数据用汇总竖排首行料号（主料优先），避免首见料号无采购/描述。 */
    private static MaterialBlock representativeAltGroupBlock(BnIntegrateValues values, MaterialBlock seen,
                                                             List<MaterialBlock> modelMaterials) {
        if (!values.hasAltGroupSiblings(seen.materialNo)) {
            return seen;
        }
        List<String> order = values.altGroupMembersForSummary(seen.materialNo);
        if (order.isEmpty()) {
            return seen;
        }
        for (String pn : order) {
            for (MaterialBlock b : modelMaterials) {
                if (pn.equalsIgnoreCase(b.materialNo)) {
                    return b;
                }
            }
        }
        return seen;
    }

    /** ??????BOM ???????? BOM / RD ?????*/
    public String versionForModelMaterial(String model, String materialNo) {
        if (model == null || materialNo == null || materialNo.isEmpty()) {
            return "";
        }
        for (MaterialBlock b : materialsForModel(model)) {
            if (materialNo.equals(b.materialNo)) {
                return b.versionRev;
            }
        }
        return "";
    }

    /** ??????????????BOM / RD ?????*/
    public List<String> modelsForMaterial(String materialNo) {
        List<String> out = new ArrayList<>();
        if (materialNo == null || materialNo.isEmpty()) {
            return out;
        }
        for (String model : models) {
            for (MaterialBlock b : materialsForModel(model)) {
                if (materialNo.equals(b.materialNo)) {
                    out.add(model);
                    break;
                }
            }
        }
        return out;
    }

    private static BnExportBounds loadBounds(JdbcTemplate jdbc, String user, BnRdDemandSheetLayout rdLayout) {
        int rd = rdLayout.rdEndRow;
        if (jdbc.getDataSource() == null) {
            return new BnExportBounds(
                    countRows(jdbc, "BN_BomList", user, BnSourceCols.BOM_DATA_START),
                    countRows(jdbc, "BN_MaterialMaster", user, BnSourceCols.MAT_DATA_START),
                    rd,
                    countRows(jdbc, "BN_Inventory", user, BnSourceCols.STK_DATA_START),
                    countRows(jdbc, "BN_ArrivalPlan", user, BnSourceCols.ARR_DATA_START),
                    countRows(jdbc, "BN_ProdPlan", user, BnSourceCols.PLAN_DATA_START),
                    countRows(jdbc, "BN_InventoryBlock", user, BnSheetLayout.InventoryBlock.DATA_START_ROW));
        }
        CompletableFuture<Integer> bom = BnExportPrefetch.supplyAsync(
                () -> countRows(jdbc, "BN_BomList", user, BnSourceCols.BOM_DATA_START));
        CompletableFuture<Integer> mat = BnExportPrefetch.supplyAsync(
                () -> countScoped(BnBomScopedGlobal.materialMasterCount(jdbc, user), BnSourceCols.MAT_DATA_START));
        CompletableFuture<Integer> stk = BnExportPrefetch.supplyAsync(
                () -> countScoped(BnBomScopedGlobal.inventoryCount(jdbc, user), BnSourceCols.STK_DATA_START));
        CompletableFuture<Integer> arr = BnExportPrefetch.supplyAsync(
                () -> countRows(jdbc, "BN_ArrivalPlan", user, BnSourceCols.ARR_DATA_START));
        CompletableFuture<Integer> plan = BnExportPrefetch.supplyAsync(
                () -> countRows(jdbc, "BN_ProdPlan", user, BnSourceCols.PLAN_DATA_START));
        CompletableFuture<Integer> invBlk = BnExportPrefetch.supplyAsync(
                () -> countRowsBlock(jdbc, user, BnSheetLayout.InventoryBlock.DATA_START_ROW));
        CompletableFuture.allOf(bom, mat, stk, arr, plan, invBlk).join();
        return new BnExportBounds(bom.join(), mat.join(), rd, stk.join(), arr.join(), plan.join(), invBlk.join());
    }

    /** 库存禁用行数：公共全表按本人 BOM 料号过滤后的行数。 */
    private static int countRowsBlock(JdbcTemplate jdbc, String user, int dataStart) {
        return countScoped(BnBomScopedGlobal.inventoryBlockCount(jdbc, user), dataStart);
    }

    private static int countScoped(int count, int dataStart) {
        if (count <= 0) {
            return dataStart;
        }
        return dataStart + count - 1;
    }

    private static int countRows(JdbcTemplate jdbc, String table, String user, int dataStart) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo." + table + " WHERE " + BnUserDataScope.userWhere(jdbc),
                Integer.class, BnUserDataScope.bindUser(jdbc, user));
        int count = n == null ? 0 : n;
        if (count <= 0) {
            return dataStart;
        }
        return dataStart + count - 1;
    }

    private static List<String> loadPeriodLabels(JdbcTemplate jdbc, String user) {
        List<String> labels = loadPeriodLabelsFrom(jdbc, "BN_ProdPlan", user);
        if (!labels.isEmpty()) {
            return labels;
        }
        labels = loadPeriodLabelsFrom(jdbc, "BN_RdDemand", user);
        if (!labels.isEmpty()) {
            return labels;
        }
        return loadPeriodLabelsFrom(jdbc, "BN_ArrivalPlan", user);
    }

    private static List<String> loadPeriodLabelsFrom(JdbcTemplate jdbc, String table, String user) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc, 
                "SELECT DISTINCT PeriodLabel, PeriodColNo FROM dbo." + table
                        + " WHERE UploadUser=? AND PeriodLabel IS NOT NULL AND LTRIM(RTRIM(PeriodLabel))<>'' "
                        + "AND PeriodColNo IS NOT NULL AND PeriodColNo > 0 "
                        + "ORDER BY PeriodColNo, PeriodLabel", user);
        List<String> labels = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            labels.add(BnPeriodUtil.canonicalPeriodLabel(String.valueOf(row.get("PeriodLabel"))));
        }
        return labels;
    }

    private static List<String> loadModels(JdbcTemplate jdbc, String user) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc, 
                "SELECT DISTINCT ModelName FROM dbo.BN_ProdPlan "
                        + "WHERE UploadUser=? AND ModelName IS NOT NULL AND LTRIM(RTRIM(ModelName))<>'' "
                        + "ORDER BY ModelName", user);
        List<String> models = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            models.add(String.valueOf(row.get("ModelName")).trim());
        }
        if (!models.isEmpty()) {
            return models;
        }
        rows = BnUserDataScope.queryForList(jdbc, 
                "SELECT DISTINCT ModelName FROM dbo.BN_BomList "
                        + "WHERE UploadUser=? AND ModelName IS NOT NULL AND LTRIM(RTRIM(ModelName))<>'' "
                        + "ORDER BY ModelName", user);
        for (Map<String, Object> row : rows) {
            models.add(String.valueOf(row.get("ModelName")).trim());
        }
        if (!models.isEmpty()) {
            return models;
        }
        rows = BnUserDataScope.queryForList(jdbc, 
                "SELECT DISTINCT ModelName FROM dbo.BN_RdDemand "
                        + "WHERE UploadUser=? AND ModelName IS NOT NULL AND LTRIM(RTRIM(ModelName))<>'' "
                        + "ORDER BY ModelName", user);
        for (Map<String, Object> row : rows) {
            models.add(String.valueOf(row.get("ModelName")).trim());
        }
        return models;
    }

    private static Map<String, List<MaterialBlock>> loadMaterials(JdbcTemplate jdbc, String user) {
        Map<String, List<MaterialBlock>> map = new LinkedHashMap<>();
        List<Map<String, Object>> rdRows = loadRdMaterialRows(jdbc, user);
        Map<String, RdMaterialMeta> rdMeta = rdMetaFromRows(rdRows);
        loadMaterialsFromBom(jdbc, user, map, rdMeta);
        for (Map<String, Object> row : rdRows) {
            putMaterial(map, row, "BomMaterialNo");
        }
        return map;
    }

    private static List<Map<String, Object>> loadRdMaterialRows(JdbcTemplate jdbc, String user) {
        return BnUserDataScope.queryForList(jdbc, 
                "SELECT ModelName, ProcessOrPcba, BomMaterialNo, "
                        + "MAX(PartType) AS PartType, MAX(Description) AS Description, MAX(ParentPn) AS ParentPn, "
                        + "MAX(VersionRev) AS VersionRev "
                        + "FROM dbo.BN_RdDemand "
                        + "WHERE UploadUser=? AND BomMaterialNo IS NOT NULL AND LTRIM(RTRIM(BomMaterialNo))<>'' "
                        + "GROUP BY ModelName, ProcessOrPcba, BomMaterialNo "
                        + "ORDER BY ModelName, ProcessOrPcba, BomMaterialNo", user);
    }

    private static Map<String, RdMaterialMeta> rdMetaFromRows(List<Map<String, Object>> rows) {
        Map<String, RdMaterialMeta> map = new HashMap<>();
        for (Map<String, Object> row : rows) {
            String model = str(row.get("ModelName"));
            String pn = str(row.get("BomMaterialNo"));
            if (model.isEmpty() || pn.isEmpty()) {
                continue;
            }
            String key = model + "\t" + pn;
            map.putIfAbsent(key, new RdMaterialMeta(
                    str(row.get("PartType")),
                    str(row.get("Description")),
                    str(row.get("ParentPn")),
                    str(row.get("VersionRev"))));
        }
        return map;
    }

    private static void loadMaterialsFromBom(JdbcTemplate jdbc, String user, Map<String, List<MaterialBlock>> map,
                                             Map<String, RdMaterialMeta> rdMeta) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc, 
                "SELECT ModelName, ProcessOrPcba, MaterialNo, AlternateGroup, GroupNo, "
                        + "MAX(PartType) AS PartType, MAX(Description) AS Description, MAX(ParentPn) AS ParentPn, "
                        + "MAX(NULLIF(LTRIM(RTRIM(MaterialRev)), '')) AS MaterialRev "
                        + "FROM dbo.BN_BomList "
                        + "WHERE UploadUser=? AND MaterialNo IS NOT NULL AND LTRIM(RTRIM(MaterialNo))<>'' "
                        + "GROUP BY ModelName, ProcessOrPcba, MaterialNo, AlternateGroup, GroupNo "
                        + "ORDER BY ModelName, ProcessOrPcba, MaterialNo", user);
        Map<String, List<Map<String, Object>>> byMergeKey = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String model = str(row.get("ModelName"));
            String proc = str(row.get("ProcessOrPcba"));
            String mergeKey = model + "\t" + BnOutLayout.resolvePlanProc(proc) + "\t" + bomMergeKey(row);
            byMergeKey.computeIfAbsent(mergeKey, k -> new ArrayList<>()).add(row);
        }
        for (List<Map<String, Object>> group : byMergeKey.values()) {
            for (Map<String, Object> row : group) {
                putMaterialFromBom(map, row, rdMeta);
            }
        }
    }

    /**
     * 从 BOM 追加一个料号块。
     *
     * <p>去重键必须带<b>替代组</b>：同一颗料可能同时挂在两个替代组下
     * （如 {@code 100-0086} 既在 A1 组用量 256、又在 A3 组用量 1184），
     * 只按「料号+制程」去重会把第二组整行丢掉，导致用量少算。</p>
     */
    private static void putMaterialFromBom(Map<String, List<MaterialBlock>> map, Map<String, Object> row,
                                           Map<String, RdMaterialMeta> rdMeta) {
        String model = str(row.get("ModelName"));
        String pn = str(row.get("MaterialNo"));
        if (model.isEmpty() || pn.isEmpty()) {
            return;
        }
        String proc = str(row.get("ProcessOrPcba"));
        String altKey = bomMergeKey(row);
        for (MaterialBlock existing : map.getOrDefault(model, List.of())) {
            if (existing.materialNo.equals(pn) && existing.processOrPcba.equals(proc)
                    && altKey.equals(existing.altMergeKey)) {
                return;
            }
        }
        RdMaterialMeta rd = rdMeta.get(model + "\t" + pn);
        MaterialBlock block = new MaterialBlock(
                pn, proc,
                firstNonEmpty(str(row.get("PartType")), rd == null ? "" : rd.partType),
                firstNonEmpty(str(row.get("Description")), rd == null ? "" : rd.description),
                firstNonEmpty(str(row.get("ParentPn")), rd == null ? "" : rd.parentPn),
                firstNonEmpty(str(row.get("MaterialRev")), rd == null ? "" : rd.versionRev));
        block.altMergeKey = altKey;
        block.topPn = str(row.get("TopPn"));
        block.alternateGroup = str(row.get("AlternateGroup"));
        map.computeIfAbsent(model, k -> new ArrayList<>()).add(block);
    }

    private static String bomMergeKey(Map<String, Object> row) {
        String groupNo = row.get("GroupNo") == null ? "" : String.valueOf(row.get("GroupNo")).trim();
        if (!groupNo.isEmpty()) {
            return "G|" + groupNo;
        }
        String alt = row.get("AlternateGroup") == null ? "" : String.valueOf(row.get("AlternateGroup")).trim();
        if (!alt.isEmpty()) {
            String proc = row.get("ProcessOrPcba") == null ? "" : String.valueOf(row.get("ProcessOrPcba")).trim();
            return "G|" + proc + "\u0001" + alt;
        }
        String pn = row.get("MaterialNo") == null ? "" : String.valueOf(row.get("MaterialNo")).trim();
        return "P|" + pn;
    }

    private static void putMaterial(Map<String, List<MaterialBlock>> map, Map<String, Object> row, String pnCol) {
        String model = str(row.get("ModelName"));
        String pn = str(row.get(pnCol));
        if (model.isEmpty() || pn.isEmpty()) {
            return;
        }
        String proc = str(row.get("ProcessOrPcba"));
        for (MaterialBlock existing : map.getOrDefault(model, List.of())) {
            if (existing.materialNo.equals(pn) && existing.processOrPcba.equals(proc)) {
                return;
            }
        }
        MaterialBlock block = new MaterialBlock(
                pn, proc,
                str(row.get("PartType")),
                str(row.get("Description")),
                str(row.get("ParentPn")),
                str(row.get("VersionRev")));
        map.computeIfAbsent(model, k -> new ArrayList<>()).add(block);
    }

    private static String str(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private static String firstNonEmpty(String primary, String fallback) {
        return primary.isEmpty() ? fallback : primary;
    }

    private static final class RdMaterialMeta {
        final String partType;
        final String description;
        final String parentPn;
        final String versionRev;

        RdMaterialMeta(String partType, String description, String parentPn, String versionRev) {
            this.partType = partType;
            this.description = description;
            this.parentPn = parentPn;
            this.versionRev = versionRev;
        }
    }

    private static Map<String, String> loadPlanDemandGroupByPeriod(JdbcTemplate jdbc, String user) {
        List<BnPeriodCol> cols = BnPeriodCol.load(jdbc, "BN_ProdPlan", user, BnSheetLayout.ProdPlan.FIRST_PERIOD_COL);
        if (cols.isEmpty()) {
            return Map.of();
        }
        List<Map<String, Object>> capRows = BnUserDataScope.queryForList(jdbc,
                "SELECT PeriodColNo, MAX(PeriodRow1Caption) AS Row1 FROM dbo.BN_ProdPlan "
                        + "WHERE UploadUser=? AND PeriodColNo IS NOT NULL GROUP BY PeriodColNo", user);
        Map<Integer, String> row1ByCol = new HashMap<>();
        for (Map<String, Object> row : capRows) {
            Object col = row.get("PeriodColNo");
            if (col == null) {
                continue;
            }
            row1ByCol.put(((Number) col).intValue(), str(row.get("Row1")));
        }
        List<BnPeriodLayout.ClassifiedPeriod> classified = BnPeriodLayout.classify(cols);
        Map<String, String> map = new LinkedHashMap<>();
        for (BnPeriodLayout.ClassifiedPeriod cp : classified) {
            String group = BnPeriodLayout.normalizePeriodGroupCaption(row1ByCol.get(cp.col));
            if (group.isEmpty()) {
                group = BnPeriodLayout.demandSummaryGroup(cp.band);
            }
            // 同一日期在投产计划里可能有两列（光学投产-DP / 瓶颈分配-物料）。Excel MATCH 取第一列，这里也保留第一列。
            map.putIfAbsent(BnDemandSummaryValues.periodKey(cp.label), group);
        }
        return map;
    }

    private static Map<String, String> loadSheetTitlesByModel(JdbcTemplate jdbc, String user) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc,
                "SELECT ModelName, MAX(SheetTitle) AS SheetTitle FROM dbo.BN_ProdPlan "
                        + "WHERE UploadUser=? AND SheetTitle IS NOT NULL AND LTRIM(RTRIM(SheetTitle))<>'' "
                        + "GROUP BY ModelName", user);
        Map<String, String> map = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            map.put(String.valueOf(row.get("ModelName")).trim(), String.valueOf(row.get("SheetTitle")).trim());
        }
        return map;
    }

    private static Map<String, Map<String, PlanRow>> loadPlanRows(JdbcTemplate jdbc, String user) {
        List<Map<String, Object>> rows = BnUserDataScope.queryForList(jdbc, 
                "SELECT DISTINCT RowNo, Factory, ModelName, ProcessStage FROM dbo.BN_ProdPlan "
                        + "WHERE UploadUser=? ORDER BY RowNo", user);
        Map<String, Map<String, PlanRow>> map = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            int rowNo = ((Number) row.get("RowNo")).intValue();
            int excelRow = BnSourceCols.PLAN_DATA_START + rowNo - 1;
            String model = String.valueOf(row.get("ModelName")).trim();
            String proc = String.valueOf(row.get("ProcessStage")).trim();
            PlanRow pr = new PlanRow(excelRow,
                    row.get("Factory") == null ? "" : String.valueOf(row.get("Factory")),
                    model, proc);
            Map<String, PlanRow> procMap = map.computeIfAbsent(model, k -> new LinkedHashMap<>());
            procMap.put(proc, pr);
            String canon = BnOutLayout.resolvePlanProc(proc);
            procMap.putIfAbsent(canon, pr);
        }
        return map;
    }
}
