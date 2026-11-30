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
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 产销厂别配置：读库缓存；空库回落 {@link ModelProdSalesConstants#SALES_FORECAST_PLANT_IDS}。
 * 静态工具可通过 {@link #get()} / {@link #tryGet()} 取当前配置。
 */
@Component
public class ModelProdSalesPlantConfigSupport {

    /** Excel Sheet 名禁用字符 */
    private static final Pattern SHEET_ILLEGAL = Pattern.compile("[\\\\/?*\\[\\]]");

    private static volatile ModelProdSalesPlantConfigSupport INSTANCE;

    @Autowired
    private ModelProdSalesPlantMapper plantMapper;

    private volatile String[] cachedPlantIds;

    /** 单测注入「旧页签 → 当前厂别」。生产路径不要调用；传 null 恢复。 */
    private static volatile Map<String, String> formerNamesOverride;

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
        List<ModelProdSalesPlant> stored = readEnabledRows();
        List<Map<String, Object>> rows = new ArrayList<>();
        List<String> codes = new ArrayList<>();
        if (stored.isEmpty()) {
            for (String code : ModelProdSalesConstants.SALES_FORECAST_PLANT_IDS) {
                codes.add(code);
                rows.add(plantViewRow(code, rows.size() + 1, Collections.<String>emptyList()));
            }
        } else {
            for (ModelProdSalesPlant plant : stored) {
                if (plant == null || !StringUtils.hasText(plant.getPlantCode())) {
                    continue;
                }
                String code = plant.getPlantCode().trim();
                codes.add(code);
                rows.add(plantViewRow(code, rows.size() + 1, splitFormers(plant.getFormerCodes())));
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("plantCodes", codes);
        out.put("plants", rows);
        out.put("count", codes.size());
        out.put("suiteRowCount", ModelProdSalesConstants.buildDateTemplateBizCategoriesForPlants(
                codes.toArray(new String[0])).length);
        out.put("source", stored.isEmpty() ? "default" : "db");
        return out;
    }

    /**
     * @param rawFormers 与厂别一一对应的旧页签；null 表示按厂别代码保留库里已有的旧名称
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> savePlantCodes(List<String> rawCodes, List<List<String>> rawFormers,
                                               String username) {
        List<String> codes = normalizeAndValidate(rawCodes);
        Map<String, List<String>> kept = rawFormers == null ? loadFormerByCode() : null;
        List<List<String>> cleaned = new ArrayList<>();
        for (int i = 0; i < codes.size(); i++) {
            List<String> incoming;
            if (rawFormers == null) {
                incoming = kept.containsKey(codes.get(i))
                        ? kept.get(codes.get(i)) : Collections.<String>emptyList();
            } else if (i < rawFormers.size() && rawFormers.get(i) != null) {
                incoming = rawFormers.get(i);
            } else {
                incoming = Collections.emptyList();
            }
            cleaned.add(cleanFormers(codes.get(i), incoming, codes));
        }
        assertNoSharedFormers(cleaned);
        plantMapper.deleteAll();
        LocalDateTime now = LocalDateTime.now();
        String actor = StringUtils.hasText(username) ? username.trim() : null;
        for (int i = 0; i < codes.size(); i++) {
            ModelProdSalesPlant row = new ModelProdSalesPlant();
            row.setPlantCode(codes.get(i));
            row.setSortNo(i + 1);
            row.setEnabled(Boolean.TRUE);
            row.setFormerCodes(joinFormers(cleaned.get(i)));
            row.setUpdatedBy(actor);
            row.setUpdatedAt(now);
            plantMapper.insert(row);
        }
        clearCache();
        return getConfigView();
    }

    /** 旧页签 → 当前厂别。没有配置或单测未注入时为空。 */
    public static Map<String, String> formerToCurrent() {
        Map<String, String> over = formerNamesOverride;
        if (over != null) {
            return new LinkedHashMap<>(over);
        }
        ModelProdSalesPlantConfigSupport s = INSTANCE;
        if (s == null) {
            return new LinkedHashMap<>();
        }
        return s.loadFormerToCurrent();
    }

    public static void useFormerNamesForTest(Map<String, String> formerToCurrent) {
        formerNamesOverride = formerToCurrent == null
                ? null : new LinkedHashMap<>(formerToCurrent);
    }

    /** 当前厂别已经有一张旧页签时，不要再另建一张新名字的空表。 */
    public static boolean formerSheetPresent(org.apache.poi.ss.usermodel.Workbook wb, String currentName) {
        if (wb == null || currentName == null || currentName.isEmpty()) {
            return false;
        }
        for (Map.Entry<String, String> e : formerToCurrent().entrySet()) {
            if (currentName.equals(e.getValue()) && wb.getSheet(e.getKey()) != null) {
                return true;
            }
        }
        return false;
    }

    public void clearCache() {
        cachedPlantIds = null;
    }

    /**
     * 厂别 Sheet 名不再要求 ⊆ 当前配置。对不上的页签原样保留，汇总时照样叠入。
     */
    public void assertWorkbookPlantSheetsMatchConfig(org.apache.poi.ss.usermodel.Workbook wb) {
    }

    /**
     * 表内厂别不再要求 ⊆ 当前配置。对不上的厂别按原名出 Sheet，并进入集团汇总。
     */
    public void assertSheetPlantsMatchConfig(org.apache.poi.ss.usermodel.Sheet sheet, int bizCol) {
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

    static void assertNoSharedFormers(List<List<String>> rows) {
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        if (rows == null) {
            return;
        }
        for (List<String> row : rows) {
            if (row == null) {
                continue;
            }
            for (String code : row) {
                if (code == null) {
                    continue;
                }
                String key = code.trim().toLowerCase(Locale.ROOT);
                if (!seen.add(key)) {
                    throw new IllegalArgumentException("旧名称重复：" + code.trim());
                }
            }
        }
    }

    static List<String> cleanFormers(String current, List<String> raw, List<String> allCurrent) {
        LinkedHashSet<String> live = new LinkedHashSet<>();
        if (allCurrent != null) {
            for (String code : allCurrent) {
                if (StringUtils.hasText(code)) {
                    live.add(code.trim().toLowerCase(Locale.ROOT));
                }
            }
        }
        String currentKey = current == null ? "" : current.trim().toLowerCase(Locale.ROOT);
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        List<String> out = new ArrayList<>();
        if (raw == null) {
            return out;
        }
        for (String item : raw) {
            if (item == null) {
                continue;
            }
            String code = item.trim().replace("\u3000", " ").replaceAll("\\s+", " ").trim();
            if (code.isEmpty()) {
                continue;
            }
            String key = code.toLowerCase(Locale.ROOT);
            if (key.equals(currentKey)) {
                continue;
            }
            if (live.contains(key)) {
                throw new IllegalArgumentException("旧名称「" + code + "」仍是当前厂别");
            }
            validatePlantName(code);
            if (!seen.add(key)) {
                continue;
            }
            out.add(code);
        }
        if (joinFormers(out) != null && joinFormers(out).length() > 500) {
            throw new IllegalArgumentException("厂别「" + current + "」的旧名称过多");
        }
        return out;
    }

    private Map<String, Object> plantViewRow(String code, int sortNo, List<String> formers) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("plantCode", code);
        row.put("sortNo", sortNo);
        row.put("formerCodes", formers == null ? Collections.<String>emptyList() : formers);
        return row;
    }

    private List<ModelProdSalesPlant> readEnabledRows() {
        try {
            List<ModelProdSalesPlant> rows = plantMapper.selectEnabledOrdered();
            return rows == null ? Collections.<ModelProdSalesPlant>emptyList() : rows;
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    private Map<String, List<String>> loadFormerByCode() {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (ModelProdSalesPlant row : readEnabledRows()) {
            if (row == null || !StringUtils.hasText(row.getPlantCode())) {
                continue;
            }
            out.put(row.getPlantCode().trim(), splitFormers(row.getFormerCodes()));
        }
        return out;
    }

    private Map<String, String> loadFormerToCurrent() {
        Map<String, String> out = new LinkedHashMap<>();
        for (ModelProdSalesPlant row : readEnabledRows()) {
            if (row == null || !StringUtils.hasText(row.getPlantCode())) {
                continue;
            }
            String current = row.getPlantCode().trim();
            for (String former : splitFormers(row.getFormerCodes())) {
                out.put(former, current);
            }
        }
        return out;
    }

    static List<String> splitFormers(String stored) {
        List<String> out = new ArrayList<>();
        if (!StringUtils.hasText(stored)) {
            return out;
        }
        String[] parts = stored.split("[\\r\\n|]+");
        for (String part : parts) {
            if (part == null) {
                continue;
            }
            String code = part.trim();
            if (!code.isEmpty()) {
                out.add(code);
            }
        }
        return out;
    }

    static String joinFormers(List<String> formers) {
        if (formers == null || formers.isEmpty()) {
            return null;
        }
        return String.join("\n", formers);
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
                || ModelProdSalesConstants.isPublicSheetSlot(t)
                || ModelProdSalesConstants.isSortMapSheet(t);
    }
}
