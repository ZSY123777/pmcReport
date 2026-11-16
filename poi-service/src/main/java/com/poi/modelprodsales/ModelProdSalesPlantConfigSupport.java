package com.poi.modelprodsales;

import com.poi.entity.ModelProdSalesPlant;
import com.poi.mapper.ModelProdSalesPlantMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import javax.annotation.PostConstruct;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 产销厂别配置：读库缓存；空库回落 {@link ModelProdSalesConstants#SALES_FORECAST_PLANT_IDS}。
 * 静态工具可通过 {@link #get()} / {@link #tryGet()} 取当前配置。
 */
@Component
public class ModelProdSalesPlantConfigSupport {

    /** 投产厂别括号内厂名（数字或中文等） */
    private static final Pattern PLANT_RATIO_CODE = Pattern.compile(
            "投产厂别\\s*[（(]\\s*([^）)]+?)\\s*[）)]");

    /** Excel Sheet 名禁用字符 */
    private static final Pattern SHEET_ILLEGAL = Pattern.compile("[\\\\/?*\\[\\]]");

    private static volatile ModelProdSalesPlantConfigSupport INSTANCE;

    @Autowired
    private ModelProdSalesPlantMapper plantMapper;

    private volatile String[] cachedPlantIds;

    @PostConstruct
    void register() {
        INSTANCE = this;
    }

    public static ModelProdSalesPlantConfigSupport get() {
        ModelProdSalesPlantConfigSupport s = INSTANCE;
        if (s == null) {
            throw new IllegalStateException("厂别配置尚未初始化");
        }
        return s;
    }

    public static ModelProdSalesPlantConfigSupport tryGet() {
        return INSTANCE;
    }

    /** 当前启用厂别代码（有序）；库空则回落常量默认。 */
    public String[] activePlantIds() {
        String[] cached = cachedPlantIds;
        if (cached != null) {
            return cached.clone();
        }
        synchronized (this) {
            if (cachedPlantIds != null) {
                return cachedPlantIds.clone();
            }
            cachedPlantIds = loadFromDbOrDefault();
            return cachedPlantIds.clone();
        }
    }

    public String[] dateTemplateBizCategories() {
        return ModelProdSalesConstants.buildDateTemplateBizCategoriesForPlants(activePlantIds());
    }

    public String plantIdsJoined() {
        return String.join("/", activePlantIds());
    }

    public String plantIdsJoinedSpaced() {
        return String.join(" / ", activePlantIds());
    }

    public Map<String, Object> getConfigView() {
        String[] plants = activePlantIds();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 0; i < plants.length; i++) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("plantCode", plants[i]);
            row.put("sortNo", i + 1);
            rows.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("plantCodes", java.util.Arrays.asList(plants));
        out.put("plants", rows);
        out.put("count", plants.length);
        out.put("suiteRowCount", dateTemplateBizCategories().length);
        out.put("source", cachedFromDb() ? "db" : "default");
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> savePlantCodes(List<String> rawCodes, String username) {
        List<String> codes = normalizeAndValidate(rawCodes);
        plantMapper.deleteAll();
        LocalDateTime now = LocalDateTime.now();
        String actor = StringUtils.hasText(username) ? username.trim() : null;
        for (int i = 0; i < codes.size(); i++) {
            ModelProdSalesPlant row = new ModelProdSalesPlant();
            row.setPlantCode(codes.get(i));
            row.setSortNo(i + 1);
            row.setEnabled(Boolean.TRUE);
            row.setUpdatedBy(actor);
            row.setUpdatedAt(now);
            plantMapper.insert(row);
        }
        clearCache();
        return getConfigView();
    }

    public void clearCache() {
        cachedPlantIds = null;
    }

    /**
     * 工作簿厂别 Sheet 名（如 1000 / 产销1000）须 ⊆ 当前配置。
     */
    public void assertWorkbookPlantSheetsMatchConfig(org.apache.poi.ss.usermodel.Workbook wb) {
        if (wb == null) {
            return;
        }
        LinkedHashSet<String> configured = new LinkedHashSet<>();
        for (String p : activePlantIds()) {
            configured.add(p);
        }
        LinkedHashSet<String> unknown = new LinkedHashSet<>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (!ModelProdSalesConstants.isPlantOutputSheetName(name)) {
                continue;
            }
            String code = extractPlantCodeFromSheetName(name);
            if (code != null && !configured.contains(code)) {
                unknown.add(code);
            }
        }
        if (!unknown.isEmpty()) {
            throw new IllegalArgumentException(
                    "上传校验未通过：表内厂别 Sheet "
                            + String.join("、", unknown)
                            + " 不在产销配置中（当前配置："
                            + plantIdsJoined()
                            + "）。请先在「产销配置」中维护厂别，或修正表格后再上传。");
        }
    }

    private static String extractPlantCodeFromSheetName(String name) {
        if (name == null) {
            return null;
        }
        String t = name.trim();
        if (t.isEmpty()) {
            return null;
        }
        if (t.startsWith(ModelProdSalesConstants.OUTPUT_SHEET_PREFIX_LEGACY)
                && t.length() > ModelProdSalesConstants.OUTPUT_SHEET_PREFIX_LEGACY.length()) {
            String rest = t.substring(ModelProdSalesConstants.OUTPUT_SHEET_PREFIX_LEGACY.length()).trim();
            return rest.isEmpty() ? null : rest;
        }
        return t;
    }

    /**
     * 从表内业务分类收集厂别码，须全部属于当前配置；否则抛中文 IllegalArgumentException。
     */
    public void assertSheetPlantsMatchConfig(org.apache.poi.ss.usermodel.Sheet sheet, int bizCol) {
        if (sheet == null || bizCol < 0) {
            return;
        }
        LinkedHashSet<String> configured = new LinkedHashSet<>();
        for (String p : activePlantIds()) {
            configured.add(p);
        }
        LinkedHashSet<String> found = new LinkedHashSet<>();
        LinkedHashSet<String> unknown = new LinkedHashSet<>();
        int last = sheet.getLastRowNum();
        for (int r = 0; r <= last; r++) {
            String biz = com.poi.modelprodsales.integrate.ModelProdSalesCellReader.read(sheet, r, bizCol);
            if (biz == null || biz.trim().isEmpty()) {
                continue;
            }
            String t = biz.trim();
            if (ModelProdSalesConstants.isSalesForecastBizCategory(t)) {
                String plant = ModelProdSalesConstants.parseExclusiveSalesForecastPlant(t, activePlantIds());
                if (plant != null) {
                    found.add(plant);
                } else {
                    String inside = ModelProdSalesConstants.extractBizParenContent(t);
                    if (inside != null) {
                        String compact = inside.replace(" ", "").replace("\u3000", "");
                        if (!compact.isEmpty() && !compact.contains("需填写厂别")) {
                            // 未能唯一命中配置厂：整段括号内容视为未知厂名提示
                            unknown.add(compact);
                        }
                    }
                }
            }
            Matcher rm = PLANT_RATIO_CODE.matcher(t);
            if (rm.find()) {
                String code = rm.group(1);
                found.add(code);
                if (!configured.contains(code)) {
                    unknown.add(code);
                }
            }
        }
        if (!unknown.isEmpty()) {
            throw new IllegalArgumentException(
                    "上传校验未通过：表内厂别 "
                            + String.join("、", unknown)
                            + " 不在产销配置中（当前配置："
                            + plantIdsJoined()
                            + "）。请先在「产销配置」中维护厂别，或修正表格后再上传。");
        }
    }

    private boolean cachedFromDb() {
        try {
            List<ModelProdSalesPlant> rows = plantMapper.selectEnabledOrdered();
            return rows != null && !rows.isEmpty();
        } catch (Exception e) {
            return false;
        }
    }

    private String[] loadFromDbOrDefault() {
        try {
            List<ModelProdSalesPlant> rows = plantMapper.selectEnabledOrdered();
            if (rows != null && !rows.isEmpty()) {
                LinkedHashSet<String> codes = new LinkedHashSet<>();
                for (ModelProdSalesPlant row : rows) {
                    if (row == null || !StringUtils.hasText(row.getPlantCode())) {
                        continue;
                    }
                    String code = row.getPlantCode().trim();
                    if (isReservedPublicSlot(code)) {
                        continue;
                    }
                    codes.add(code);
                }
                if (!codes.isEmpty()) {
                    return codes.toArray(new String[0]);
                }
            }
        } catch (Exception e) {
            // 表未建或库不可用：回落默认，避免整页不可用
        }
        return ModelProdSalesConstants.SALES_FORECAST_PLANT_IDS.clone();
    }

    static List<String> normalizeAndValidate(List<String> rawCodes) {
        if (rawCodes == null || rawCodes.isEmpty()) {
            throw new IllegalArgumentException("至少配置一个厂别");
        }
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        List<String> out = new ArrayList<>();
        for (String raw : rawCodes) {
            if (raw == null) {
                continue;
            }
            String code = raw.trim().replace("\u3000", " ").replaceAll("\\s+", " ").trim();
            if (code.isEmpty()) {
                continue;
            }
            validatePlantName(code);
            String key = code.toLowerCase(Locale.ROOT);
            if (!seen.add(key)) {
                throw new IllegalArgumentException("厂别重复：" + code);
            }
            out.add(code);
        }
        if (out.isEmpty()) {
            throw new IllegalArgumentException("至少配置一个厂别");
        }
        if (out.size() > 32) {
            throw new IllegalArgumentException("厂别数量过多（最多 32 个）");
        }
        return out;
    }

    /** 厂别名：数字或中文等均可；须可作 Excel Sheet / 业务分类括号内容。 */
    static void validatePlantName(String code) {
        if (code == null || code.isEmpty()) {
            throw new IllegalArgumentException("厂别不能为空");
        }
        if (code.length() > 31) {
            throw new IllegalArgumentException("厂别最多 31 个字符（Excel 工作表名限制）：" + code);
        }
        if (SHEET_ILLEGAL.matcher(code).find()) {
            throw new IllegalArgumentException("厂别不能包含 \\ / ? * [ ]：" + code);
        }
        if (code.indexOf('(') >= 0 || code.indexOf(')') >= 0
                || code.indexOf('（') >= 0 || code.indexOf('）') >= 0) {
            throw new IllegalArgumentException("厂别不能包含括号：" + code);
        }
        if (isReservedPublicSlot(code)) {
            throw new IllegalArgumentException("5001 为公共坑位，不可配入产销厂别");
        }
        if (isReservedSheetName(code)) {
            throw new IllegalArgumentException("厂别不可与系统表名冲突：" + code);
        }
    }

    private static boolean isReservedPublicSlot(String code) {
        return "5001".equals(code == null ? null : code.trim());
    }

    private static boolean isReservedSheetName(String code) {
        if (code == null) {
            return false;
        }
        String t = code.trim();
        return ModelProdSalesConstants.SHEET_PROD_SALES_DATA.equals(t)
                || ModelProdSalesConstants.isProjectSummarySheetName(t)
                || ModelProdSalesConstants.isSummarySheetName(t)
                || ModelProdSalesConstants.isGroupSummarySheetName(t)
                || ModelProdSalesConstants.isPublicSheetSlot(t);
    }
}
