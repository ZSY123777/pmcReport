package com.poi.modelprodsales.integrate;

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
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 从「项目汇总」/月集成解析数据套与有数厂别：
 * <ul>
 *   <li>唯一键 = 全部主数据列；同键多套并存，不按键去重合并</li>
 *   <li>厂别套（产销xxxx）：Optics/Module「投产厂别 (xxxx)」有动态列值 → 出该厂别套</li>
 *   <li>项目套（产销汇总）：每个源套各出一套，公式按套实例直链</li>
 * </ul>
 */
public final class ModelProdSalesBundleDrivenSupport {

    private static final Pattern PLANT_BIZ = Pattern.compile("投产厂别\\s*\\((\\d+)\\)");
    private static final String BIZ_SALES = "销售预测";
    private static final String BIZ_OPTICS_CYCLE = "Optics 周期";

    private ModelProdSalesBundleDrivenSupport() {
    }

    public static final class Result {
        private final List<String> plantIds;
        private final List<ModelProdSalesRecord> records;
        private final List<ModelProdSalesRecord> projectRecords;

        Result(List<String> plantIds, List<ModelProdSalesRecord> records,
               List<ModelProdSalesRecord> projectRecords) {
            this.plantIds = plantIds;
            this.records = records;
            this.projectRecords = projectRecords;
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
        int fixedColCount = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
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
        Integer majorCol = colByHeader.get("大机种");
        Integer modelCol = colByHeader.get("机种");
        Integer customerCol = colByHeader.get("客户");
        Integer configCol = colByHeader.get("配置");
        Integer bizCol = colByHeader.get(ModelProdSalesConstants.COL_BIZ_CATEGORY);
        if (majorCol == null || modelCol == null || customerCol == null || configCol == null || bizCol == null) {
            return empty();
        }

        int setSize = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length;
        List<ModelProdSalesRecord> records = new ArrayList<ModelProdSalesRecord>();
        List<ModelProdSalesRecord> projectRecords = new ArrayList<ModelProdSalesRecord>();
        Set<String> plantIdSet = new TreeSet<String>();
        int lastRow = sheet.getLastRowNum();

        for (int r = headerRow0 + 1; r <= lastRow; ) {
            String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
            if (!BIZ_SALES.equals(biz == null ? null : biz.trim())) {
                r++;
                continue;
            }
            String major = ModelProdSalesCellReader.read(sheet, r, majorCol);
            String model = ModelProdSalesCellReader.read(sheet, r, modelCol);
            String customer = ModelProdSalesCellReader.read(sheet, r, customerCol);
            String config = ModelProdSalesCellReader.read(sheet, r, configCol);
            ModelProdSalesRecord key = new ModelProdSalesRecord(major, model, customer, config);
            if (!key.hasAnyKey()) {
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
            Map<String, String> fixedFields = readFixedFields(sheet, r, colByHeader);
            Integer cycleWeeks = readCycleWeeks(sheet, bizRows.get(BIZ_OPTICS_CYCLE), dynCols);
            Set<String> plants = detectPlants(sheet, bizRows, dynCols, fixedColCount);

            // 项目级套：无厂别比例；同唯一键多套并存（不按键去重）
            ModelProdSalesRecord projectRec = new ModelProdSalesRecord(
                    major, model, customer, config, null, Integer.valueOf(r), null, cycleWeeks,
                    plants.size() > 1, fixedFields);
            projectRecords.add(projectRec);

            for (String plantId : plants) {
                ModelProdSalesRecord record = new ModelProdSalesRecord(
                        major, model, customer, config, plantId, Integer.valueOf(r), null, cycleWeeks,
                        false, fixedFields);
                records.add(record);
                plantIdSet.add(plantId);
            }
            r += setSize;
        }

        if (records.isEmpty() && projectRecords.isEmpty()) {
            return empty();
        }
        records = ModelProdSalesDatasetBuilder.applyCrossPlantFlags(records);
        projectRecords = ModelProdSalesDatasetBuilder.applyCrossPlantFlags(projectRecords);
        return new Result(new ArrayList<String>(plantIdSet), records, projectRecords);
    }

    private static Map<String, String> readFixedFields(Sheet sheet, int setStartRow0,
                                                       Map<String, Integer> colByHeader) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (String h : ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS) {
            if (ModelProdSalesConstants.COL_BIZ_CATEGORY.equals(h)) {
                continue;
            }
            Integer c = colByHeader.get(h);
            if (c == null && ModelProdSalesConstants.HEADER_REGION.equals(h)) {
                c = colByHeader.get(ModelProdSalesConstants.HEADER_REGION_LEGACY);
            }
            if (c == null) {
                continue;
            }
            String v = ModelProdSalesCellReader.read(sheet, setStartRow0, c);
            if (v != null && !v.trim().isEmpty()) {
                out.put(h, v.trim());
            }
        }
        return out;
    }

    /**
     * Optics / Module「投产厂别 (厂别号)」任一行有动态列值 → 收录该厂别号。
     * 例：仅 Module 投产厂别 (5000) 有数也会出 5000 套。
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
                plants.add(m.group(1));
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
            Integer parsed = ModelProdSalesBundleSheetIndex.parseCycleWeeksValue(
                    ModelProdSalesCellReader.read(sheet, row0, c));
            if (parsed != null) {
                return parsed;
            }
        }
        return null;
    }
}
