package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从「项目汇总」/月集成解析数据套与有数厂别：
 * <ul>
 *   <li>唯一键 = A–R 主数据列；同键合并为一套</li>
 *   <li>厂别套（产销xxxx）：Optics/Module「投产厂别 (xxxx)」有动态列值 → 出该厂别套；
 *       另：业务分类「销售预测（厂别）」括号唯一命中的厂别也出该厂套（即使该厂投产比例为空）</li>
 *   <li>销售预测按业务分类括号厂别落位，不按光学投产比例分摊</li>
 *   <li>项目套（产销汇总）：同 A–R 合并后各出一套</li>
 * </ul>
 */
public final class ModelProdSalesBundleDrivenSupport {

    private static final Pattern PLANT_BIZ = Pattern.compile("投产厂别\\s*[（(]\\s*([^）)]+?)\\s*[）)]");
    private static final String BIZ_OPTICS_CYCLE = "Optics 周期";

    private ModelProdSalesBundleDrivenSupport() {
    }

    public static final class Result {
        private final List<String> plantIds;
        private final List<ModelProdSalesRecord> records;
        private final List<ModelProdSalesRecord> projectRecords;
        private final List<String> warnings;

        Result(List<String> plantIds, List<ModelProdSalesRecord> records,
               List<ModelProdSalesRecord> projectRecords) {
            this(plantIds, records, projectRecords, Collections.<String>emptyList());
        }

        Result(List<String> plantIds, List<ModelProdSalesRecord> records,
               List<ModelProdSalesRecord> projectRecords, List<String> warnings) {
            this.plantIds = plantIds;
            this.records = records;
            this.projectRecords = projectRecords;
            this.warnings = warnings == null
                    ? Collections.<String>emptyList()
                    : Collections.unmodifiableList(warnings);
        }

        /** 厂别套（含厂别比例），驱动产销xxxx */
        public List<String> getPlantIds() {
            return plantIds;
        }

        public List<ModelProdSalesRecord> getRecords() {
            return records;
        }

        /** 项目套（无厂别比例），驱动产销汇总直链项目汇总 */
        public List<ModelProdSalesRecord> getProjectRecords() {
            return projectRecords;
        }

        /** 解析告警（如销售预测括号厂别未能唯一解析）。 */
        public List<String> getWarnings() {
            return warnings;
        }

        public boolean hasPlants() {
            return plantIds != null && !plantIds.isEmpty();
        }

        public boolean hasProjectSets() {
            return projectRecords != null && !projectRecords.isEmpty();
        }
    }

    public static Result empty() {
        return new Result(Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
    }

    public static Result build(Sheet sheet, List<Integer> years) {
        if (sheet == null) {
            return empty();
        }
        int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        Row header = sheet.getRow(headerRow0);
        if (header == null) {
            return empty();
        }
        Map<String, Integer> colByHeader = new LinkedHashMap<String, Integer>();
        Map<String, Integer> dynCols = new LinkedHashMap<String, Integer>();
        short last = header.getLastCellNum();
        int fixedColCount = ModelProdSalesHeaderCatalog.fillFixedCount();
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
            if (c >= fixedColCount) {
                dynCols.putIfAbsent(t, c);
            }
        }
        Integer modelCol = ModelProdSalesConstants.findHeaderCol(colByHeader, "机种-DP/MRP");
        Integer customerCol = colByHeader.get("客户");
        Integer configCol = colByHeader.get("配置");
        Integer bizCol = colByHeader.get(ModelProdSalesConstants.COL_BIZ_CATEGORY);
        if (modelCol == null || customerCol == null || configCol == null || bizCol == null) {
            return empty();
        }
        Integer majorCol = ModelProdSalesConstants.resolveMajorModelCol(colByHeader, modelCol);
        if (majorCol == null) {
            return empty();
        }

        Map<String, ModelProdSalesRecord> projectByKey = new LinkedHashMap<String, ModelProdSalesRecord>();
        Map<String, ModelProdSalesRecord> plantByKey = new LinkedHashMap<String, ModelProdSalesRecord>();
        Set<String> plantIdSet = new LinkedHashSet<String>();
        List<String> warnings = new ArrayList<String>();
        int lastRow = sheet.getLastRowNum();

        for (int r = headerRow0 + 1; r <= lastRow; ) {
            String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
            if (!ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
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
            // 四键可空：项目号等中文项目信息任一列有值也要出厂别套
            if (!key.hasAnyKey() && ModelProdSalesProductKey.isBlank(key.productUniqueKey())) {
                r += setSize;
                continue;
            }

            Map<String, Integer> bizRows = new LinkedHashMap<String, Integer>();
            for (int i = 0; i < setSize && r + i <= lastRow; i++) {
                String b = ModelProdSalesCellReader.read(sheet, r + i, bizCol);
                if (b != null && !b.trim().isEmpty()) {
                    bizRows.putIfAbsent(b.trim(), r + i);
                }
            }
            Integer cycleWeeks = readCycleWeeks(sheet, findBizRow(bizRows, BIZ_OPTICS_CYCLE), dynCols);
            Set<String> plants = detectPlants(sheet, bizRows, dynCols, fixedColCount);
            String salesPlantId = ModelProdSalesConstants.parseExclusiveSalesForecastPlant(
                    biz == null ? null : biz.trim());
            if (salesPlantId == null) {
                // Excel 行号 = r+1；C 模式非跨段依赖此厂别，解析失败则 R 无人接
                warnings.add("项目汇总第 " + (r + 1) + " 行业务分类「"
                        + (biz == null ? "" : biz.trim())
                        + "」未能解析销售预测厂别（括号内写一个厂别；对不上当前配置会按原名保留。"
                        + "不要留「需填写厂别」，也不要写多个厂别）");
            }
            // 销售预测括号厂别也要在该厂出套（哪怕本厂投产厂别比例为空）
            if (salesPlantId != null
                    && !ModelProdSalesConstants.isPublicTailSheet(salesPlantId)
                    && !ModelProdSalesConstants.isPublicSheetSlot(salesPlantId)) {
                plants.add(salesPlantId);
            }

            ModelProdSalesRecord projectRec = new ModelProdSalesRecord(
                    major, model, customer, config, null, Integer.valueOf(r), null, cycleWeeks,
                    plants.size() > 1, fixedFields, salesPlantId);
            String productKey = projectRec.productUniqueKey();
            ModelProdSalesRecord existingProject = projectByKey.get(productKey);
            if (existingProject == null) {
                projectByKey.put(productKey, projectRec);
            } else if (!existingProject.hasSalesPlantId() && projectRec.hasSalesPlantId()) {
                projectByKey.put(productKey, projectRec);
            }

            for (String plantId : plants) {
                String salesForPlant = plantId.equals(salesPlantId) ? salesPlantId : null;
                ModelProdSalesRecord record = new ModelProdSalesRecord(
                        major, model, customer, config, plantId, Integer.valueOf(r), null, cycleWeeks,
                        false, fixedFields, salesForPlant);
                String plantKey = record.plantRecordKey();
                ModelProdSalesRecord existing = plantByKey.get(plantKey);
                if (existing == null) {
                    plantByKey.put(plantKey, record);
                } else if (!existing.hasSalesPlantId() && record.hasSalesPlantId()) {
                    // 同 A–R+厂别合并：保留带销售落位的那套
                    plantByKey.put(plantKey, record);
                }
                plantIdSet.add(plantId);
            }
            r += setSize;
        }

        if (plantByKey.isEmpty() && projectByKey.isEmpty()) {
            return empty();
        }
        List<ModelProdSalesRecord> records =
                ModelProdSalesDatasetBuilder.applyCrossPlantFlags(new ArrayList<ModelProdSalesRecord>(plantByKey.values()));
        List<ModelProdSalesRecord> projectRecords =
                ModelProdSalesDatasetBuilder.applyCrossPlantFlags(new ArrayList<ModelProdSalesRecord>(projectByKey.values()));
        return new Result(orderPlantIds(plantIdSet), records, projectRecords, warnings);
    }

    /** 有数据的厂按产销配置顺序输出；配置外的厂名排在后面。 */
    private static List<String> orderPlantIds(Set<String> found) {
        List<String> ordered = new ArrayList<String>();
        if (found == null || found.isEmpty()) {
            return ordered;
        }
        for (String plant : ModelProdSalesConstants.activeSalesForecastPlantIds()) {
            if (plant != null && found.contains(plant)) {
                ordered.add(plant);
            }
        }
        for (String plant : found) {
            if (!ordered.contains(plant)) {
                ordered.add(plant);
            }
        }
        return ordered;
    }

    private static Integer findBizRow(Map<String, Integer> bizRows, String want) {
        if (bizRows == null || want == null) {
            return null;
        }
        Integer exact = bizRows.get(want);
        if (exact != null) {
            return exact;
        }
        String compactWant = want.replace(" ", "").replace("\u3000", "").trim().toUpperCase();
        for (Map.Entry<String, Integer> e : bizRows.entrySet()) {
            if (e.getKey() == null) {
                continue;
            }
            String c = e.getKey().replace(" ", "").replace("\u3000", "").trim().toUpperCase();
            if (c.equals(compactWant)) {
                return e.getValue();
            }
        }
        return null;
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

    /**
     * Optics / Module「投产厂别 (厂别号)」任一行有动态列值 → 收录该厂别号。
     * 例：仅 Module 投产厂别 (5000) 有数也会出 5000 套。
     * <p>销售预测括号厂别在 {@link #build} 中另行并入，不在此解析。</p>
     */
    private static Set<String> detectPlants(Sheet sheet, Map<String, Integer> bizRows,
                                            Map<String, Integer> dynCols, int fixedColCount) {
        Set<String> plants = new LinkedHashSet<String>();
        for (Map.Entry<String, Integer> e : bizRows.entrySet()) {
            Matcher m = PLANT_BIZ.matcher(e.getKey());
            if (!m.find()) {
                continue;
            }
            if (rowHasAnyDynamicValue(sheet, e.getValue(), dynCols, fixedColCount)) {
                String raw = m.group(1) == null ? "" : m.group(1).trim();
                String plantId = ModelProdSalesConstants.resolveConfiguredPlant(
                        raw, ModelProdSalesConstants.activeSalesForecastPlantIds());
                if (plantId == null) {
                    plantId = ModelProdSalesConstants.keepUnknownPlantToken(raw);
                }
                if (plantId == null || plantId.isEmpty()
                        || ModelProdSalesConstants.isPublicTailSheet(plantId)
                        || ModelProdSalesConstants.isPublicSheetSlot(plantId)) {
                    continue;
                }
                plants.add(plantId);
            }
        }
        return plants;
    }

    private static boolean rowHasAnyDynamicValue(Sheet sheet, int row0,
                                                 Map<String, Integer> dynCols, int fixedColCount) {
        for (Integer c : dynCols.values()) {
            if (c == null || c < fixedColCount) {
                continue;
            }
            String text = ModelProdSalesCellReader.read(sheet, row0, c);
            if (isMeaningfulPlantRatioText(text)) {
                return true;
            }
        }
        return false;
    }

    /** 空 / "-" / 0% 不算「有厂」，避免空厂别行误进跨厂。 */
    public static boolean isMeaningfulPlantRatioText(String text) {
        if (text == null) {
            return false;
        }
        String t = text.trim();
        if (t.isEmpty() || "-".equals(t) || "—".equals(t) || "－".equals(t)) {
            return false;
        }
        String compact = t.replace("%", "").replace(",", "").trim();
        try {
            double v = Double.parseDouble(compact);
            return v != 0.0 && !Double.isNaN(v);
        } catch (NumberFormatException ex) {
            return true;
        }
    }

    private static Integer readCycleWeeks(Sheet sheet, Integer row0, Map<String, Integer> dynCols) {
        if (row0 == null) {
            return null;
        }
        for (Integer c : dynCols.values()) {
            if (c == null) {
                continue;
            }
            String text = ModelProdSalesCellReader.read(sheet, row0, c);
            if (text == null || text.trim().isEmpty() || "-".equals(text.trim())) {
                continue;
            }
            try {
                return Integer.valueOf((int) Math.round(Double.parseDouble(text.trim())));
            } catch (NumberFormatException ignored) {
                // next
            }
        }
        return null;
    }
}
