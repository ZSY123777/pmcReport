package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 月集成 Sheet（最终名「产销汇总」）索引：产品唯一键 + 业务分类定位行，月/周表头定位列，
 * 供「产销」合并表公式直链引用。
 */
public final class ModelProdSalesBundleSheetIndex {

    public static final String BIZ_SALES = "销售预测";
    public static final String BIZ_BOTTLENECK = "瓶颈物料";
    public static final String BIZ_OPTICS_YIELD = "Optics良率";
    public static final String BIZ_MODULE_YIELD = "Module 良率";
    public static final String BIZ_OPTICS_CYCLE = "Optics 周期";
    public static final String BIZ_MODULE_CYCLE = "Module 周期";

    private final String sheetName;
    private final Map<String, Integer> colByLabel;
    /** suiteInstanceId → 该套的业务行。套按源行分开，不把相同项目信息 SUM 到一起。 */
    private final Map<String, List<Map<String, Integer>>> rowByUnionBiz;
    private final int fixedColCount;

    private ModelProdSalesBundleSheetIndex(String sheetName, Map<String, Integer> colByLabel,
                                           Map<String, List<Map<String, Integer>>> rowByUnionBiz,
                                           int fixedColCount) {
        this.sheetName = sheetName;
        this.colByLabel = colByLabel;
        this.rowByUnionBiz = rowByUnionBiz;
        this.fixedColCount = fixedColCount;
    }

    public static ModelProdSalesBundleSheetIndex empty() {
        return new ModelProdSalesBundleSheetIndex("", Collections.<String, Integer>emptyMap(),
                Collections.<String, List<Map<String, Integer>>>emptyMap(), 0);
    }

    public static ModelProdSalesBundleSheetIndex build(Sheet sheet, List<Integer> years) {
        if (sheet == null) {
            return empty();
        }
        int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        Row header = sheet.getRow(headerRow0);
        if (header == null) {
            return empty();
        }
        Map<String, Integer> colByHeader = new HashMap<String, Integer>();
        Map<String, Integer> colByLabel = new LinkedHashMap<String, Integer>();
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String h = ModelProdSalesCellReader.read(sheet, headerRow0, c);
            if (h == null || h.trim().isEmpty()) {
                continue;
            }
            String t = h.trim();
            if (!colByHeader.containsKey(t)) {
                colByHeader.put(t, c);
            }
            String canon = ModelProdSalesConstants.canonicalFixedHeader(t);
            if (!canon.equals(t) && !colByHeader.containsKey(canon)) {
                colByHeader.put(canon, c);
            }
            if (c >= ModelProdSalesHeaderCatalog.fillFixedCount()) {
                String normWeek = ModelProdSalesPlantMasterScanner.normalizeWeekLabel(t, years);
                java.util.Set<String> expectedMonths = expectedMonthLabels(years);
                String normMonth = ModelProdSalesPlantMasterScanner.normalizeMonthLabel(
                        t, expectedMonths, years);
                if (normWeek != null) {
                    if (!colByLabel.containsKey(normWeek)) {
                        colByLabel.put(normWeek, c);
                    }
                } else if (normMonth != null) {
                    if (!colByLabel.containsKey(normMonth)) {
                        colByLabel.put(normMonth, c);
                    }
                } else if (!colByLabel.containsKey(t)) {
                    colByLabel.put(t, c);
                }
            }
        }
        Integer modelCol = ModelProdSalesConstants.findHeaderCol(colByHeader, "机种-DP/MRP");
        Integer customerCol = ModelProdSalesConstants.findHeaderCol(colByHeader, "客户");
        Integer configCol = ModelProdSalesConstants.findHeaderCol(colByHeader, "配置");
        // 项目/填写表现名是「类别」，旧表是「业务分类」——不能只用 get("业务分类")
        Integer bizCol = ModelProdSalesConstants.findHeaderCol(
                colByHeader, ModelProdSalesConstants.COL_BIZ_CATEGORY);
        if (bizCol == null) {
            bizCol = ModelProdSalesConstants.findHeaderCol(colByHeader, "类别");
        }
        if (modelCol == null || customerCol == null || configCol == null || bizCol == null) {
            return empty();
        }
        Integer majorCol = ModelProdSalesConstants.resolveMajorModelCol(colByHeader, modelCol);
        if (majorCol == null) {
            return empty();
        }
        Map<String, List<Map<String, Integer>>> rowByUnionBiz =
                new LinkedHashMap<String, List<Map<String, Integer>>>();
        int lastRow = sheet.getLastRowNum();
        // 以「销售预测…」行为套起点；相同项目信息按源行各记一套
        for (int r = headerRow0 + 1; r <= lastRow; ) {
            String firstBiz = ModelProdSalesCellReader.read(sheet, r, bizCol);
            if (!ModelProdSalesConstants.isSalesForecastBizCategory(firstBiz)) {
                r++;
                continue;
            }
            int setSize = ModelProdSalesBizSuiteWalkSupport.suiteLengthAt(sheet, r, bizCol, lastRow);
            if (setSize <= 0) {
                break;
            }
            String major = ModelProdSalesCellReader.read(sheet, r, majorCol);
            String model = ModelProdSalesCellReader.read(sheet, r, modelCol);
            String customer = ModelProdSalesCellReader.read(sheet, r, customerCol);
            String config = ModelProdSalesCellReader.read(sheet, r, configCol);
            Map<String, String> fixedFields = readFixedFields(sheet, r, colByHeader);
            ModelProdSalesRecord key = new ModelProdSalesRecord(
                    major, model, customer, config, null, null, null, null, false, fixedFields);
            if (!key.hasAnyKey() && ModelProdSalesProductKey.isBlank(key.productUniqueKey())) {
                r += setSize;
                continue;
            }
            Map<String, Integer> bizRows = new LinkedHashMap<String, Integer>();
            for (int i = 0; i < setSize && r + i <= lastRow; i++) {
                String biz = ModelProdSalesCellReader.read(sheet, r + i, bizCol);
                if (biz != null && !biz.trim().isEmpty() && !bizRows.containsKey(biz.trim())) {
                    bizRows.put(biz.trim(), r + i);
                }
            }
            if (!bizRows.isEmpty()) {
                ModelProdSalesRecord keyed = new ModelProdSalesRecord(
                        major, model, customer, config, null, Integer.valueOf(r), null, null, false, fixedFields);
                String sid = keyed.suiteInstanceId();
                List<Map<String, Integer>> list = rowByUnionBiz.get(sid);
                if (list == null) {
                    list = new ArrayList<Map<String, Integer>>();
                    rowByUnionBiz.put(sid, list);
                }
                list.add(bizRows);
            }
            r += setSize;
        }
        return new ModelProdSalesBundleSheetIndex(sheet.getSheetName(), colByLabel, rowByUnionBiz,
                ModelProdSalesHeaderCatalog.fillFixedCount());
    }

    public boolean isEmpty() {
        return rowByUnionBiz.isEmpty() || sheetName == null || sheetName.isEmpty();
    }

    public String quotedSheetName() {
        return "'" + sheetName.replace("'", "''") + "'";
    }

    public Integer row0(ModelProdSalesRecord record, String bizCategory) {
        if (record == null || bizCategory == null) {
            return null;
        }
        List<Map<String, Integer>> suites = rowByUnionBiz.get(record.suiteInstanceId());
        if (suites == null || suites.isEmpty()) {
            return null;
        }
        String want = bizCategory.trim();
        for (Map<String, Integer> bizRows : suites) {
            Integer exact = bizRows.get(want);
            if (exact != null) {
                return exact;
            }
            Integer fuzzy = findBizRowFuzzy(bizRows, want);
            if (fuzzy != null) {
                return fuzzy;
            }
        }
        return null;
    }

    /** Optics良率 / Module 良率 / 销售预测（厂别）等常见写法兼容 */
    private static Integer findBizRowFuzzy(Map<String, Integer> bizRows, String want) {
        String compactWant = compactBiz(want);
        for (Map.Entry<String, Integer> e : bizRows.entrySet()) {
            if (e.getKey() == null) {
                continue;
            }
            if (compactBiz(e.getKey()).equals(compactWant)) {
                return e.getValue();
            }
        }
        if (ModelProdSalesConstants.isSalesForecastBizCategory(want)
                || BIZ_SALES.equals(want)) {
            for (Map.Entry<String, Integer> e : bizRows.entrySet()) {
                if (ModelProdSalesConstants.isSalesForecastBizCategory(e.getKey())) {
                    return e.getValue();
                }
            }
        }
        // 良率：名称含 Optics+良率 / 光学+良率
        if (compactWant.contains("良率")) {
            boolean wantOptics = compactWant.contains("OPTICS") || compactWant.contains("光学");
            boolean wantModule = compactWant.contains("MODULE") || compactWant.contains("模块");
            for (Map.Entry<String, Integer> e : bizRows.entrySet()) {
                String c = compactBiz(e.getKey());
                if (!c.contains("良率")) {
                    continue;
                }
                boolean isOptics = c.contains("OPTICS") || c.contains("光学");
                boolean isModule = c.contains("MODULE") || c.contains("模块");
                if (wantOptics && isOptics) {
                    return e.getValue();
                }
                if (wantModule && isModule) {
                    return e.getValue();
                }
            }
        }
        String capacity = ModelProdSalesCapacityCaptureSupport.canonicalCategory(want);
        if (!capacity.isEmpty()) {
            for (Map.Entry<String, Integer> e : bizRows.entrySet()) {
                if (capacity.equals(ModelProdSalesCapacityCaptureSupport.canonicalCategory(e.getKey()))) {
                    return e.getValue();
                }
            }
        }
        return null;
    }

    private static String compactBiz(String s) {
        if (s == null) {
            return "";
        }
        return s.replace(" ", "").replace("\u3000", "").trim().toUpperCase();
    }

    /** 动态列（月/周标签）列下标；无则 null */
    public Integer colOfLabel(String label) {
        return label == null ? null : colByLabel.get(label);
    }

    /** 跨表单元格相对引用（不含 $），如 {@code '项目汇总'!AY13}。一套只引用自己的源行。 */
    public String absoluteCellRef(ModelProdSalesRecord record, String biz, String label) {
        if (record == null || biz == null || label == null) {
            return null;
        }
        Integer c = colOfLabel(label);
        if (c == null) {
            return null;
        }
        List<Map<String, Integer>> suites = rowByUnionBiz.get(record.suiteInstanceId());
        if (suites == null || suites.isEmpty()) {
            return null;
        }
        List<String> refs = new ArrayList<String>();
        for (Map<String, Integer> bizRows : suites) {
            Integer r = bizRows.get(biz.trim());
            if (r == null) {
                r = findBizRowFuzzy(bizRows, biz.trim());
            }
            if (r == null) {
                continue;
            }
            refs.add(ModelProdSalesExcelUtils.sheetCellRef(quotedSheetName(), c, r + 1));
        }
        if (refs.isEmpty()) {
            return null;
        }
        return ModelProdSalesExcelFormula.sumRefs(refs.toArray(new String[0]));
    }

    /**
     * 先按 label 取格；若为周标签且无此列，回退到该月月列（远窗比例/良率常在月列）。
     */
    public String absoluteCellRefOrMonthFallback(ModelProdSalesRecord record, String biz, String label) {
        String direct = absoluteCellRef(record, biz, label);
        if (direct != null) {
            return direct;
        }
        String monthLabel = monthLabelOfWeek(label);
        if (monthLabel == null || monthLabel.equals(label)) {
            return null;
        }
        return absoluteCellRef(record, biz, monthLabel);
    }

    /**
     * 取周/月值表达式：优先当前 label；若当前周格为空/0，则回退到同月月格。
     * 适用于远窗只填月值、但周列仍存在空格/0 的比例/良率场景。
     */
    public String valueExprOrMonthFallback(ModelProdSalesRecord record, String biz, String label) {
        String direct = absoluteCellRef(record, biz, label);
        String monthLabel = monthLabelOfWeek(label);
        String monthRef = monthLabel == null || monthLabel.equals(label)
                ? null
                : absoluteCellRef(record, biz, monthLabel);
        if (direct != null && monthRef != null) {
            return ModelProdSalesExcelFormula.preferPrimaryOrFallback(
                    direct,
                    ModelProdSalesExcelFormula.ifEmptyOrZero(monthRef));
        }
        if (direct != null) {
            return ModelProdSalesExcelFormula.ifEmptyOrZero(direct);
        }
        if (monthRef != null) {
            return ModelProdSalesExcelFormula.ifEmptyOrZero(monthRef);
        }
        return null;
    }

    /**
     * 月列取值（兼容展开）：
     * <pre>
     * 先取汇总月格；非空且非 0 → 用月值
     * 否则 → SUM(该月四周)
     * </pre>
     */
    public String monthFormula(ModelProdSalesRecord record, String biz, String monthLabel) {
        String direct = absoluteCellRef(record, biz, monthLabel);
        List<String> weekRefs = new ArrayList<String>();
        for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
            String weekLabel = weekLabelOfMonth(monthLabel, w);
            String ref = absoluteCellRef(record, biz, weekLabel);
            if (ref != null) {
                weekRefs.add(ref);
            }
        }
        String weeksFallback = weekRefs.isEmpty()
                ? null
                : ModelProdSalesExcelFormula.ifSumZero(
                        ModelProdSalesExcelFormula.sumRefs(weekRefs.toArray(new String[0])));
        if (direct != null && weeksFallback != null) {
            return ModelProdSalesExcelFormula.preferPrimaryOrFallback(direct, weeksFallback);
        }
        if (direct != null) {
            return ModelProdSalesExcelFormula.ifEmptyOrZero(direct);
        }
        return weeksFallback;
    }

    /**
     * 周列取值（兼容展开）：
     * <pre>
     * 先取汇总周格；非空且非 0 → 用周值
     * 否则 → 该月月格 / 4
     * </pre>
     */
    public String weekFormula(ModelProdSalesRecord record, String biz, String weekLabel) {
        return ModelProdSalesBundleWeekFactIndex.of(this).weekFact(
                record, biz, weekLabel, ModelProdSalesBundleWeekFactIndex.Kind.QUANTITY);
    }

    /**
     * 指定周的取值表达式：
     * - 先取对应周格
     * - 周格空/0/"-" 时回退到对应月格
     * - 若 {@code splitMonthToWeek=true}，月格回退时用 month/4
     * - 否则直接用月格本值
     */
    public String weekExprOrMonthFallback(ModelProdSalesRecord record, String biz,
                                          String weekLabel, boolean splitMonthToWeek) {
        return ModelProdSalesBundleWeekFactIndex.of(this).weekFact(
                record, biz, weekLabel,
                splitMonthToWeek
                        ? ModelProdSalesBundleWeekFactIndex.Kind.QUANTITY
                        : ModelProdSalesBundleWeekFactIndex.Kind.RATIO);
    }

    public String yieldWeekRefOrDefault(ModelProdSalesRecord record, String yieldBiz, String weekLabel) {
        return ModelProdSalesBundleWeekFactIndex.of(this).weekFactOr(
                record, yieldBiz, weekLabel,
                ModelProdSalesBundleWeekFactIndex.Kind.RATIO, "1");
    }

    public String yieldLabelRefOrDefault(ModelProdSalesRecord record, String yieldBiz, String label) {
        String ref = absoluteCellRef(record, yieldBiz, label);
        if (ref != null) {
            return ref;
        }
        // 近月只有周列、良率填在月列（或反过来）时互备
        String monthLabel = monthLabelOfWeek(label);
        if (monthLabel != null) {
            String monthRef = absoluteCellRef(record, yieldBiz, monthLabel);
            if (monthRef != null) {
                return monthRef;
            }
        }
        for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
            String weekLabel = weekLabelOfMonth(label, w);
            String weekRef = absoluteCellRef(record, yieldBiz, weekLabel);
            if (weekRef != null) {
                return weekRef;
            }
        }
        return "1";
    }

    /**
     * 产销汇总中业务分类在指定周/月列的裸引用（或月÷4 / 四周 SUM 表达式），
     * 供投产计划-DP 等计算直接取数，不含 ifEmptyOrZero 包装。
     */
    public String sourceValueRef(ModelProdSalesRecord record, String biz, String label) {
        if (record == null || biz == null || label == null) {
            return null;
        }
        String direct = absoluteCellRef(record, biz, label);
        if (direct != null) {
            return direct;
        }
        // 项目表不再有月列，周列缺失时不把月÷4。月标签本身则改为四周之和。
        List<String> weekRefs = new ArrayList<String>();
        for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
            String weekLabel = weekLabelOfMonth(label, w);
            String ref = absoluteCellRef(record, biz, weekLabel);
            if (ref != null) {
                weekRefs.add(ref);
            }
        }
        if (weekRefs.isEmpty()) {
            return null;
        }
        return ModelProdSalesExcelFormula.sumRefs(weekRefs.toArray(new String[0]));
    }

    /**
     * 投产计划-DP 基础往前周数 = |Optics 周期| + |Module 周期|（不含厂别比例加周）。
     */
    public int dpPlanBaseLeadWeeksForLabel(Sheet sheet, ModelProdSalesRecord record, String label) {
        int optics = processCycleWeeksForLabel(sheet, record, BIZ_OPTICS_CYCLE, label);
        int module = processCycleWeeksForLabel(sheet, record, BIZ_MODULE_CYCLE, label);
        return Math.abs(optics) + Math.abs(module);
    }

    /**
     * 投产计划-DP 往前推总周数 = 基础周期 [+ 厂别跨厂加周]。
     * <p>语义：销售预测在周 S，DP 填入周 S − total；写公式时当前 DP 周取销售源周 = 当前周 + total。</p>
     * <p>厂别比例加周须在<strong>销售源周</strong>上判定，不能在 DP 目标周上判（比例常只填在源周）。
     * 写格请用 {@link #resolveDpPlanSourceWeekIdx}。</p>
     */
    public int dpPlanLeadWeeksForLabel(Sheet sheet, ModelProdSalesRecord record, String label) {
        return dpPlanBaseLeadWeeksForLabel(sheet, record, label)
                + dpPlanExtraLeadWeeks(sheet, record, label);
    }

    /** 同 {@link #dpPlanLeadWeeksForLabel}，不按周格、取行内首个有效周期；无 label 时不做比例加周。 */
    public int dpPlanLeadWeeks(Sheet sheet, ModelProdSalesRecord record) {
        int optics = processCycleWeeks(sheet, record, BIZ_OPTICS_CYCLE);
        int module = processCycleWeeks(sheet, record, BIZ_MODULE_CYCLE);
        return Math.abs(optics) + Math.abs(module);
    }

    /** 同产品至少 2 个厂别套时才允许 DP 比例加周；并保留厂别套列表供产销汇总「任一厂加周则同周」。 */
    private static final ThreadLocal<Set<String>> DP_MULTI_PLANT_PRODUCTS = new ThreadLocal<Set<String>>();
    private static final ThreadLocal<List<ModelProdSalesRecord>> DP_PLANT_RECORDS =
            new ThreadLocal<List<ModelProdSalesRecord>>();

    public static void installDpMultiPlantProducts(List<ModelProdSalesRecord> plantRecords) {
        if (plantRecords == null || plantRecords.isEmpty()) {
            DP_MULTI_PLANT_PRODUCTS.remove();
            DP_PLANT_RECORDS.remove();
            return;
        }
        Map<String, Set<String>> plantsBySuite = new HashMap<String, Set<String>>();
        List<ModelProdSalesRecord> plants = new ArrayList<ModelProdSalesRecord>();
        for (ModelProdSalesRecord r : plantRecords) {
            if (r == null || !r.hasPlantRatio()) {
                continue;
            }
            plants.add(r);
            String sid = r.suiteInstanceId();
            Set<String> set = plantsBySuite.get(sid);
            if (set == null) {
                set = new HashSet<String>();
                plantsBySuite.put(sid, set);
            }
            if (r.getRatio() != null && !r.getRatio().isEmpty()) {
                set.add(r.getRatio());
            }
        }
        DP_PLANT_RECORDS.set(Collections.unmodifiableList(plants));
        Set<String> multi = new HashSet<String>();
        for (Map.Entry<String, Set<String>> e : plantsBySuite.entrySet()) {
            if (e.getValue() != null && e.getValue().size() >= 2) {
                multi.add(e.getKey());
            }
        }
        if (multi.isEmpty()) {
            DP_MULTI_PLANT_PRODUCTS.remove();
        } else {
            DP_MULTI_PLANT_PRODUCTS.set(Collections.unmodifiableSet(multi));
        }
    }

    public static void clearDpMultiPlantProducts() {
        DP_MULTI_PLANT_PRODUCTS.remove();
        DP_PLANT_RECORDS.remove();
    }

    static boolean isDpMultiPlantProduct(ModelProdSalesRecord record) {
        if (record == null) {
            return false;
        }
        if (record.isCrossPlant()) {
            return true;
        }
        Set<String> multi = DP_MULTI_PLANT_PRODUCTS.get();
        if (multi == null || multi.isEmpty()) {
            return false;
        }
        return multi.contains(record.suiteInstanceId());
    }

    /**
     * 解析 DP 目标周 idx 应对应的销售源周下标（多源时取 lead 最大者；写公式请用
     * {@link #resolveAllDpPlanSourceWeekIndices} 求和）。
     * <ul>
     *   <li>base / 加周均在<strong>候选销售源周</strong>上取（勿用 DP 目标周读周期）</li>
     *   <li>命中：{@code targetIdx + base(src) + extra(src) == src}</li>
     *   <li>产销汇总：同产品任一厂应加周则与厂别同 lead（同周）</li>
     * </ul>
     */
    public int resolveDpPlanSourceWeekIdx(Sheet sheet, ModelProdSalesRecord record,
                                          ModelProdSalesWeekAxis weekAxis, int targetIdx) {
        int[] all = resolveAllDpPlanSourceWeekIndices(sheet, record, weekAxis, targetIdx);
        if (all.length == 0) {
            return -1;
        }
        int bestSrc = all[0];
        int bestLead = bestSrc - targetIdx;
        for (int i = 1; i < all.length; i++) {
            int lead = all[i] - targetIdx;
            if (lead >= bestLead) {
                bestLead = lead;
                bestSrc = all[i];
            }
        }
        return bestSrc;
    }

    /**
     * DP 目标周对应的全部销售源周（可多周落入同一 DP 格，写公式时应逐源贡献后相加）。
     * <p>勿再「只取 lead 最大」：否则空销售的高 lead 周会挤掉有销量的低 lead 周
     * （例：9/8 销量 lead5→8/1，却被 9/15 空销量 lead6 占格）。</p>
     */
    public int[] resolveAllDpPlanSourceWeekIndices(Sheet sheet, ModelProdSalesRecord record,
                                                   ModelProdSalesWeekAxis weekAxis, int targetIdx) {
        if (weekAxis == null || targetIdx < 0 || targetIdx >= weekAxis.size()) {
            return new int[0];
        }
        int limit = Math.min(weekAxis.size() - 1, targetIdx + 60);
        java.util.ArrayList<Integer> hits = new java.util.ArrayList<Integer>();
        for (int src = targetIdx; src <= limit; src++) {
            String srcLabel = weekAxis.weekLabelAt(src);
            if (srcLabel == null || srcLabel.isEmpty()) {
                continue;
            }
            int base = dpPlanBaseLeadWeeksForLabel(sheet, record, srcLabel);
            int extra = dpPlanExtraLeadWeeks(sheet, record, srcLabel);
            int lead = base + extra;
            if (lead < 0) {
                continue;
            }
            if (targetIdx + lead == src) {
                hits.add(Integer.valueOf(src));
            }
        }
        int[] out = new int[hits.size()];
        for (int i = 0; i < hits.size(); i++) {
            out[i] = hits.get(i).intValue();
        }
        return out;
    }

    /**
     * 同套兄弟厂别记录（已 installDpMultiPlantProducts）；无则仅含本厂。
     */
    static List<ModelProdSalesRecord> siblingPlantRecords(ModelProdSalesRecord record) {
        List<ModelProdSalesRecord> all = DP_PLANT_RECORDS.get();
        List<ModelProdSalesRecord> out = new ArrayList<ModelProdSalesRecord>();
        if (record == null) {
            return out;
        }
        if (all == null || all.isEmpty()) {
            if (record.hasPlantRatio()) {
                out.add(record);
            }
            return out;
        }
        String suiteId = record.suiteInstanceId();
        for (ModelProdSalesRecord p : all) {
            if (p != null && p.hasPlantRatio() && suiteId.equals(p.suiteInstanceId())) {
                out.add(p);
            }
        }
        if (out.isEmpty() && record.hasPlantRatio()) {
            out.add(record);
        }
        return out;
    }

    /**
     * 两段式跨份额（小数）：{@code max(0, 光% − 模%)}；空当 0。
     */
    static double dpPlanCrossShareFraction(Double opticsPlantRatio, Double modulePlantRatio) {
        double o = opticsPlantRatio == null ? 0.0 : opticsPlantRatio.doubleValue();
        double m = modulePlantRatio == null ? 0.0 : modulePlantRatio.doubleValue();
        double d = o - m;
        return d > 0.0 ? d : 0.0;
    }

    /**
     * DP 测试版 A：先站在 {@code W_cross = S - (|光|+|模|+1)} 用投产比例判跨厂（不看销量）；
     * 跨厂则 lead=base+1，否则 lead=base；命中 {@code targetIdx + lead == src} 的销售源周。
     */
    public int[] resolveAllDpPlanSourceWeekIndicesTest(Sheet sheet, ModelProdSalesRecord record,
                                                       ModelProdSalesWeekAxis weekAxis, int targetIdx) {
        if (weekAxis == null || targetIdx < 0 || targetIdx >= weekAxis.size()) {
            return new int[0];
        }
        int limit = Math.min(weekAxis.size() - 1, targetIdx + 60);
        java.util.ArrayList<Integer> hits = new java.util.ArrayList<Integer>();
        for (int src = targetIdx; src <= limit; src++) {
            String srcLabel = weekAxis.weekLabelAt(src);
            if (srcLabel == null || srcLabel.isEmpty()) {
                continue;
            }
            int base = dpPlanBaseLeadWeeksForLabel(sheet, record, srcLabel);
            if (base < 0) {
                continue;
            }
            int extra = 0;
            int wCross = src - (base + 1);
            if (wCross >= 0) {
                String wCrossLabel = weekAxis.weekLabelAt(wCross);
                if (wCrossLabel != null && !wCrossLabel.isEmpty()) {
                    extra = dpPlanExtraLeadWeeks(sheet, record, wCrossLabel);
                }
            }
            int lead = base + (extra == 1 ? 1 : 0);
            if (targetIdx + lead == src) {
                hits.add(Integer.valueOf(src));
            }
        }
        int[] out = new int[hits.size()];
        for (int i = 0; i < hits.size(); i++) {
            out[i] = hits.get(i).intValue();
        }
        return out;
    }

    /**
     * DP 测试 B/C 两段式反查：同一销售源可同时贡献 W_cross（跨份额&gt;0）与 W_normal（剩余）。
     * @param salesPlantOnlyNormal true=C：跨段同 B；非跨段仅销售预测厂
     */
    public int[] resolveAllDpPlanSourceWeekIndicesTestBC(Sheet sheet, ModelProdSalesRecord record,
                                                         ModelProdSalesWeekAxis weekAxis, int targetIdx,
                                                         boolean salesPlantOnlyNormal) {
        if (weekAxis == null || targetIdx < 0 || targetIdx >= weekAxis.size()) {
            return new int[0];
        }
        // 无厂别套：回退 A
        if (record == null || !record.hasPlantRatio()) {
            return resolveAllDpPlanSourceWeekIndicesTest(sheet, record, weekAxis, targetIdx);
        }
        int limit = Math.min(weekAxis.size() - 1, targetIdx + 60);
        java.util.LinkedHashSet<Integer> hitSet = new java.util.LinkedHashSet<Integer>();
        ModelProdSalesBundleWeekNumericFacts nums = ModelProdSalesBundleWeekNumericFacts.of(this, sheet);
        String plant = record.getRatio() == null ? "" : record.getRatio().trim();
        String opticsBiz = "Optics \u6295\u4ea7\u5382\u522b (" + plant + ")";
        String moduleBiz = "Module \u6295\u4ea7\u5382\u522b (" + plant + ")";
        for (int src = targetIdx; src <= limit; src++) {
            String srcLabel = weekAxis.weekLabelAt(src);
            if (srcLabel == null || srcLabel.isEmpty()) {
                continue;
            }
            int base = dpPlanBaseLeadWeeksForLabel(sheet, record, srcLabel);
            if (base < 0) {
                continue;
            }
            int wCross = src - (base + 1);
            int wNormal = src - base;
            if (targetIdx == wCross && wCross >= 0) {
                String wCrossLabel = weekAxis.weekLabelAt(wCross);
                if (wCrossLabel != null && !wCrossLabel.isEmpty()) {
                    Double o = nums.ratioIfPresent(record, opticsBiz, wCrossLabel);
                    Double m = nums.ratioIfPresent(record, moduleBiz, wCrossLabel);
                    if (dpPlanCrossShareFraction(o, m) > 0.0) {
                        hitSet.add(Integer.valueOf(src));
                    }
                }
            }
            if (targetIdx == wNormal) {
                if (salesPlantOnlyNormal && !record.salesPlantMatchesRatio()) {
                    // C：非销售预测厂不接剩余段
                } else {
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

    /**
     * 厂别套：本厂比例判定；产销汇总（无厂别）：同产品任一厂应加周则 +1。
     */
    public int dpPlanExtraLeadWeeks(Sheet sheet, ModelProdSalesRecord record, String label) {
        if (record != null && record.hasPlantRatio()) {
            return dpPlanPlantRatioExtraLeadWeeks(sheet, record, label);
        }
        return dpPlanAnyPlantExtraLeadWeeks(sheet, record, label);
    }

    /** 产销汇总：同产品多厂且任一厂在该周应加周 → 1。 */
    public int dpPlanAnyPlantExtraLeadWeeks(Sheet sheet, ModelProdSalesRecord projectRecord, String label) {
        if (projectRecord == null || sheet == null || label == null || label.isEmpty() || isEmpty()) {
            return 0;
        }
        if (!isDpMultiPlantProduct(projectRecord)) {
            return 0;
        }
        List<ModelProdSalesRecord> plants = DP_PLANT_RECORDS.get();
        if (plants == null || plants.isEmpty()) {
            return 0;
        }
        String suiteId = projectRecord.suiteInstanceId();
        for (ModelProdSalesRecord p : plants) {
            if (p == null || !p.hasPlantRatio()) {
                continue;
            }
            if (!suiteId.equals(p.suiteInstanceId())) {
                continue;
            }
            if (dpPlanPlantRatioExtraLeadWeeks(sheet, p, label) == 1) {
                return 1;
            }
        }
        return 0;
    }

    /**
     * 厂别套跨厂：同产品多厂；光学有值且（模块空或光学&lt;模块）→ DP 总周期 +1。
     * <p>投产计划-DP 跟投产厂别比例走，不再因「量产PC 命中本厂但光学在别厂」加周
     * （那种形态销售在需求厂、DP 仍落在有比例的投产厂，周期只算光+模）。</p>
     * 比例周优先回退月；空/-/缺行/显式 0% 皆当空；比较按百分数一位小数。
     */
    public int dpPlanPlantRatioExtraLeadWeeks(Sheet sheet, ModelProdSalesRecord record, String label) {
        if (record == null || !record.hasPlantRatio() || sheet == null
                || label == null || label.isEmpty() || isEmpty()) {
            return 0;
        }
        // 多厂：优先 record.isCrossPlant()（数据集已打标）；ThreadLocal 为辅
        if (!record.isCrossPlant() && !isDpMultiPlantProduct(record)) {
            return 0;
        }
        String plant = record.getRatio();
        if (plant == null || plant.trim().isEmpty()) {
            return 0;
        }
        String p = plant.trim();
        String opticsBiz = "Optics \u6295\u4ea7\u5382\u522b (" + p + ")";
        String moduleBiz = "Module \u6295\u4ea7\u5382\u522b (" + p + ")";
        ModelProdSalesBundleWeekNumericFacts nums = ModelProdSalesBundleWeekNumericFacts.of(this, sheet);
        Double opticsRatio = nums.ratioIfPresent(record, opticsBiz, label);
        Double moduleRatio = nums.ratioIfPresent(record, moduleBiz, label);
        return dpPlanPlantRatioExtraLead(opticsRatio, moduleRatio);
    }

    /**
     * @param opticsPlantRatio 小数比例（0.5=50%）；null/0%=空
     * @param modulePlantRatio 同上
     * @return 光学有且（模块空或光学&lt;模块）→ 1，否则 0；比较用百分数一位小数
     */
    static int dpPlanPlantRatioExtraLead(Double opticsPlantRatio, Double modulePlantRatio) {
        Double opticsPct = dpRatioToPresentPercent1dp(opticsPlantRatio);
        Double modulePct = dpRatioToPresentPercent1dp(modulePlantRatio);
        if (opticsPct == null) {
            return 0;
        }
        if (modulePct == null) {
            return 1;
        }
        return opticsPct.doubleValue() < modulePct.doubleValue() ? 1 : 0;
    }

    /** 小数比例 → 百分数一位小数；null 或四舍五入后 0 → null（空）。 */
    static Double dpRatioToPresentPercent1dp(Double fraction) {
        if (fraction == null) {
            return null;
        }
        double pct = Math.round(fraction.doubleValue() * 1000.0) / 10.0;
        if (pct == 0.0) {
            return null;
        }
        return Double.valueOf(pct);
    }

    /**
     * 读取「Optics/Module 周期」行制程周数（可负；DP 总周期请用 {@link #dpPlanLeadWeeksForLabel}）。
     */
    public int processCycleWeeks(Sheet sheet, ModelProdSalesRecord record, String cycleBiz) {
        Integer r = row0(record, cycleBiz);
        if (r == null || sheet == null) {
            return 0;
        }
        for (Integer c : colByLabel.values()) {
            if (c == null || c < fixedColCount) {
                continue;
            }
            Integer parsed = parseCycleWeeksValue(ModelProdSalesCellReader.read(sheet, r, c));
            if (parsed != null) {
                return parsed;
            }
        }
        return 0;
    }

    /**
     * 制程周期按当前周/月取值：优先对应周格；周格无值时回退对应月格；再不行才回退整行首个有效值。
     */
    public int processCycleWeeksForLabel(Sheet sheet, ModelProdSalesRecord record, String cycleBiz, String label) {
        Integer r = row0(record, cycleBiz);
        if (r == null || sheet == null) {
            return 0;
        }
        Integer directCol = label == null ? null : colByLabel.get(label);
        if (directCol != null) {
            Integer parsed = parseCycleWeeksValue(ModelProdSalesCellReader.read(sheet, r, directCol));
            if (parsed != null) {
                return parsed;
            }
        }
        String monthLabel = monthLabelOfWeek(label);
        Integer monthCol = monthLabel == null ? null : colByLabel.get(monthLabel);
        if (monthCol != null) {
            Integer parsed = parseCycleWeeksValue(ModelProdSalesCellReader.read(sheet, r, monthCol));
            if (parsed != null) {
                return parsed;
            }
        }
        return processCycleWeeks(sheet, record, cycleBiz);
    }

    /** 非空且非 0 的制程周数（可负） */
    static Integer parseCycleWeeksValue(String text) {
        if (text == null || text.trim().isEmpty() || "-".equals(text.trim())) {
            return null;
        }
        try {
            double v = Double.parseDouble(text.trim().replace(",", ""));
            if (Double.isNaN(v) || v == 0) {
                return null;
            }
            return (int) Math.round(v);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String monthLabelOfWeek(String weekLabel) {
        if (weekLabel == null || weekLabel.trim().isEmpty()) {
            return null;
        }
        String[] p = weekLabel.trim().split("/");
        if (p.length < 2) {
            return null;
        }
        try {
            int yy = Integer.parseInt(p[0].trim());
            int month = Integer.parseInt(p[1].trim());
            int year = yy < 100 ? 2000 + yy : yy;
            return ModelProdSalesLayout.monthHeaderText(year, month);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String weekLabelOfMonth(String monthLabel, int weekIndex) {
        Integer ym = parseMonthHeader(monthLabel);
        if (ym == null) {
            return null;
        }
        return ModelProdSalesLayout.weekHeaderText(ym / 100, ym % 100, weekIndex);
    }

    private static Integer parseMonthHeader(String monthLabel) {
        if (monthLabel == null || monthLabel.trim().isEmpty()) {
            return null;
        }
        String t = monthLabel.trim();
        String[] months = {"Jan", "Feb", "Mar", "Apr", "May", "Jun",
                "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};
        for (int i = 0; i < months.length; i++) {
            if (t.regionMatches(true, 0, months[i], 0, 3) && t.length() >= 6 && t.charAt(3) == '-') {
                try {
                    int yy = Integer.parseInt(t.substring(4).trim());
                    int year = yy < 100 ? 2000 + yy : yy;
                    return year * 100 + (i + 1);
                } catch (NumberFormatException ignored) {
                    return null;
                }
            }
        }
        return null;
    }

    private static java.util.Set<String> expectedMonthLabels(List<Integer> years) {
        java.util.Set<String> out = new java.util.HashSet<String>();
        if (years == null) {
            return out;
        }
        for (Integer y : years) {
            if (y == null) {
                continue;
            }
            for (int m = 1; m <= ModelProdSalesLayout.MONTHS_PER_YEAR; m++) {
                out.add(ModelProdSalesLayout.monthHeaderText(y, m));
            }
        }
        return out;
    }

    private static Map<String, String> readFixedFields(Sheet sheet, int setStartRow0,
                                                       Map<String, Integer> colByHeader) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (String h : ModelProdSalesHeaderCatalog.fillFixedHeaders()) {
            if (ModelProdSalesConstants.COL_BIZ_CATEGORY.equals(h)) {
                continue;
            }
            Integer c = ModelProdSalesConstants.findHeaderCol(colByHeader, h);
            if (c == null) {
                continue;
            }
            String v = ModelProdSalesCellReader.read(sheet, setStartRow0, c);
            if (v != null && !v.trim().isEmpty()) {
                out.put(ModelProdSalesConstants.canonicalFixedHeader(h), v.trim());
            }
        }
        return out;
    }
}
