package com.pva.mrp.mps;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 项目套内「类别」行序（与 poi {@code ModelProdSalesConstants#buildDateTemplateBizCategoriesForPlants} 一致）。
 */
public final class MpsProjectSuiteMetricOrder {

    public static final int SLOT_SALES_FORECAST = 0;
    public static final int SLOT_BOTTLENECK = 1;
    public static final int SLOT_OPTICS_YIELD = 2;
    public static final int SLOT_MODULE_YIELD = 3;
    public static final int SLOT_OPTICS_CYCLE = 4;
    public static final int SLOT_MODULE_CYCLE = 5;
    /** 6 + i = Optics 投产厂别；6+plants + j = Module 投产厂别 */
    public static final int SLOT_OPTICS_PLANT_BASE = 6;

    private static final Pattern OPTICS_PLANT = Pattern.compile(
            "Optics\\s*投产厂别\\s*[(（]([^)）]+)[)）]", Pattern.CASE_INSENSITIVE);
    private static final Pattern MODULE_PLANT = Pattern.compile(
            "Module\\s*投产厂别\\s*[(（]([^)）]+)[)）]", Pattern.CASE_INSENSITIVE);

    private MpsProjectSuiteMetricOrder() {
    }

    /** 模板固定厂别（顺序固定，与 Excel 模板一致）。 */
    public static final List<String> TEMPLATE_PLANTS = java.util.Collections.unmodifiableList(
            java.util.Arrays.asList("1000", "2000", "5000", "6000", "淮安", "越南"));

    /** 固定模板厂别：每组都补同一套，空行也保留。 */
    public static List<String> templatePlantIds() {
        return new ArrayList<String>(TEMPLATE_PLANTS);
    }

    /** 从已导入数据里收集厂别；仅在数据出现模板外厂别时追加。 */
    public static List<String> discoverPlantIds(List<Map<String, Object>> rows) {
        LinkedHashSet<String> found = new LinkedHashSet<String>();
        if (rows != null) {
            for (Map<String, Object> row : rows) {
                collectPlant(found, str(row.get("metric")), OPTICS_PLANT);
            }
            for (Map<String, Object> row : rows) {
                collectPlant(found, str(row.get("metric")), MODULE_PLANT);
            }
        }
        return canonicalOrder(found);
    }

    /** 模板固定顺序：先模板厂别，再补数据里多出来的（保持首次出现顺序）。 */
    public static List<String> canonicalOrder(java.util.Collection<String> found) {
        LinkedHashSet<String> ordered = new LinkedHashSet<String>(TEMPLATE_PLANTS);
        for (String f : found) {
            if (f == null || f.trim().isEmpty()) {
                continue;
            }
            boolean dup = false;
            for (String o : ordered) {
                if (o.equalsIgnoreCase(f.trim())) {
                    dup = true;
                    break;
                }
            }
            if (!dup) {
                ordered.add(f.trim());
            }
        }
        return new ArrayList<String>(ordered);
    }

    private static void collectPlant(LinkedHashSet<String> ordered, String metric, Pattern pattern) {
        if (metric == null || metric.isEmpty()) {
            return;
        }
        Matcher m = pattern.matcher(metric.trim());
        if (m.find()) {
            String id = m.group(1).trim();
            if (!id.isEmpty()) {
                ordered.add(id);
            }
        }
    }

    /** 套内行序（0=销售预测；与 Excel 模板一致）。 */
    public static int metricSlot(String metric, List<String> plantIds) {
        if (metric == null || metric.isBlank()) {
            return 9999;
        }
        String m = metric.trim();
        if (MpsProjectSheetMeta.isSalesForecastBizCategory(m)) {
            return SLOT_SALES_FORECAST;
        }
        String n = norm(m);
        if (n.contains("瓶颈物料")) {
            return SLOT_BOTTLENECK;
        }
        if (n.contains("optics") && n.contains("良率")) {
            return SLOT_OPTICS_YIELD;
        }
        if (n.contains("module") && n.contains("良率")) {
            return SLOT_MODULE_YIELD;
        }
        if (n.contains("optics") && n.contains("周期")) {
            return SLOT_OPTICS_CYCLE;
        }
        if (n.contains("module") && n.contains("周期")) {
            return SLOT_MODULE_CYCLE;
        }
        List<String> plants = plantIds != null && !plantIds.isEmpty()
                ? plantIds
                : defaultPlantIds();
        Matcher om = OPTICS_PLANT.matcher(m);
        if (om.find()) {
            int idx = indexPlant(plants, om.group(1).trim());
            if (idx >= 0) {
                return SLOT_OPTICS_PLANT_BASE + idx;
            }
        }
        Matcher mm = MODULE_PLANT.matcher(m);
        if (mm.find()) {
            int idx = indexPlant(plants, mm.group(1).trim());
            if (idx >= 0) {
                return SLOT_OPTICS_PLANT_BASE + plants.size() + idx;
            }
        }
        return 8999;
    }

    public static int suiteMetricRowCount(List<String> plantIds) {
        List<String> plants = plantIds != null && !plantIds.isEmpty()
                ? plantIds
                : defaultPlantIds();
        return SLOT_OPTICS_PLANT_BASE + plants.size() * 2;
    }

    private static List<String> defaultPlantIds() {
        List<String> list = new ArrayList<String>();
        for (String p : MpsProjectSheetMeta.DEFAULT_PLANT_IDS) {
            list.add(p);
        }
        list.add("淮安");
        list.add("越南");
        return list;
    }

    private static int indexPlant(List<String> plants, String id) {
        for (int i = 0; i < plants.size(); i++) {
            if (plants.get(i).equalsIgnoreCase(id)) {
                return i;
            }
        }
        return -1;
    }

    /** 套内固定行序（不含销售预测行，销售预测单独置顶一条）。 */
    public static List<String> suiteMetricTemplates(List<String> plantIds) {
        List<String> list = new ArrayList<String>();
        list.add("瓶颈物料");
        list.add("Optics良率");
        list.add("Module 良率");
        list.add("Optics 周期");
        list.add("Module 周期");
        if (plantIds != null) {
            for (String plant : plantIds) {
                list.add("Optics 投产厂别 (" + plant.trim() + ")");
            }
            for (String plant : plantIds) {
                list.add("Module 投产厂别 (" + plant.trim() + ")");
            }
        }
        return list;
    }

    public static boolean matchesMetric(String actual, String template) {
        if (actual == null || template == null) {
            return false;
        }
        String a = norm(actual);
        String t = norm(template);
        if (t.equals(a)) {
            return true;
        }
        if ("瓶颈物料".equals(t)) {
            return a.contains("瓶颈物料");
        }
        if (t.startsWith("optics投产厂别")) {
            return plantLineMatch(actual, template, true);
        }
        if (t.startsWith("module投产厂别")) {
            return plantLineMatch(actual, template, false);
        }
        return false;
    }

    private static boolean plantLineMatch(String actual, String template, boolean optics) {
        String want = extractPlantId(template);
        if (want == null) {
            return false;
        }
        Matcher m = (optics ? OPTICS_PLANT : MODULE_PLANT).matcher(actual.trim());
        if (!m.find()) {
            return false;
        }
        return want.equalsIgnoreCase(m.group(1).trim());
    }

    private static String extractPlantId(String template) {
        Matcher m = OPTICS_PLANT.matcher(template);
        if (m.find()) {
            return m.group(1).trim();
        }
        m = MODULE_PLANT.matcher(template);
        if (m.find()) {
            return m.group(1).trim();
        }
        return null;
    }

    public static Map<String, Object> findSalesForecastRow(List<Map<String, Object>> suiteRows) {
        if (suiteRows == null) {
            return null;
        }
        for (Map<String, Object> row : suiteRows) {
            if (MpsProjectSheetMeta.isSalesForecastBizCategory(str(row.get("metric")))) {
                return row;
            }
        }
        return null;
    }

    public static Map<String, Object> findRowForTemplate(List<Map<String, Object>> suiteRows, String template) {
        if (suiteRows == null) {
            return null;
        }
        for (Map<String, Object> row : suiteRows) {
            if (matchesMetric(str(row.get("metric")), template)) {
                return row;
            }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    public static Map<String, Object> placeholderRow(Map<String, Object> anchor, String metric,
            Integer suiteAnchorRow) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        if (anchor != null) {
            row.putAll(anchor);
        }
        row.put("metric", metric);
        row.put("cells", new LinkedHashMap<String, String>());
        row.put("value_placeholder", Boolean.TRUE);
        if (suiteAnchorRow != null) {
            row.put("suite_anchor_row", suiteAnchorRow);
            row.put("suiteAnchorRow", suiteAnchorRow);
        }
        Object er = anchor != null ? anchor.get("excel_row") : null;
        row.put("excel_row", er);
        return row;
    }

    private static String norm(String s) {
        if (s == null) {
            return "";
        }
        return s.trim().replace(" ", "").toLowerCase(Locale.ROOT);
    }

    private static String str(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }
}