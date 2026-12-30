package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesBundleSheetIndex;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesSheetBalanceSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesUserSuiteSheetSupport;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 给工作簿宏看的产销配置。内容都来自页面上那一套：厂别、表头、上部 Total、套内类别。
 */
@Component
public class ModelProdSalesMacroConfigSupport {

    private static final String[][] HEADER_ROLES = {
            {"Dept", "部门"},
            {"Category", "类别"},
            {"ProjectNo", "项目号"},
            {"Pc", "RD/智禾 PC"},
            {"Model", "机种-DP/MRP"},
            {"Customer", "客户"},
            {"Config", "配置"},
            {"Rate", "速率"},
            {"Total", "Total"},
            {"Remark", "备注"}
    };

    @Autowired
    private ModelProdSalesPlantConfigSupport plantConfigSupport;

    @Autowired
    private ModelProdSalesHeaderMetaSupport headerMetaSupport;

    @Autowired
    private ModelProdSalesTopLayoutSupport topLayoutSupport;

    @Autowired
    private ModelProdSalesSortMapSupport sortMapSupport;

    @Autowired
    private ModelProdSalesYearWindowSupport yearWindowSupport;

    private volatile Map<String, Object> cachedView;

    public void clearViewCache() {
        cachedView = null;
    }

    public Map<String, Object> view() {
        Map<String, Object> hit = cachedView;
        if (hit != null) {
            return copyView(hit);
        }
        synchronized (this) {
            if (cachedView != null) {
                return copyView(cachedView);
            }
            Map<String, Object> built = buildView();
            cachedView = built;
            return copyView(built);
        }
    }

    private static Map<String, Object> copyView(Map<String, Object> src) {
        return new LinkedHashMap<String, Object>(src);
    }

    private Map<String, Object> buildView() {
        Map<String, Object> plantView = plantConfigSupport.getConfigView();
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("plants", plantView.get("plantCodes"));
        out.put("formers", formersOf(plantView.get("plants")));
        // 宏⑩项目类别括号内旧厂→新厂：与 plants 解耦的平行数组，便于 VBA JsonStrings 解析
        putFormerPairs(out);
        out.put("legacyPlantPrefix", ModelProdSalesConstants.OUTPUT_SHEET_PREFIX_LEGACY);
        out.put("neverPlant", Arrays.asList(
                ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME,
                ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME_LEGACY,
                ModelProdSalesConstants.SUMMARY_SHEET_NAME,
                ModelProdSalesConstants.SUMMARY_SHEET_NAME_LEGACY,
                ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME,
                ModelProdSalesConstants.SHEET_PUBLIC_5001,
                ModelProdSalesConstants.SHEET_SORT_MAP,
                ModelProdSalesConstants.SHEET_PROD_SALES_DATA,
                ModelProdSalesConstants.SHEET_PCS_DP_DETAIL,
                ModelProdSalesUserSuiteSheetSupport.KEY_SHEET));
        out.put("projectSheets", Arrays.asList(
                ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME,
                ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME_LEGACY));
        out.put("groupSheet", ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
        out.put("checkSheets", Arrays.asList(
                ModelProdSalesConstants.SUMMARY_SHEET_NAME,
                ModelProdSalesConstants.SUMMARY_SHEET_NAME_LEGACY,
                ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME));
        putHeaders(out, "plant", "plant");
        putHeaders(out, "group", "group");
        putHeaders(out, "project", "master");
        putPlantSheetHeaders(out);
        out.put("plantSuite", listOf(ModelProdSalesLayout.PLANT_SUITE_LABELS));
        out.put("groupSuite", listOf(ModelProdSalesLayout.GROUP_SUITE_LABELS));
        out.put("salesPrefix", ModelProdSalesConstants.BIZ_SALES_FORECAST_PREFIX);
        out.put("stopLabels", Arrays.asList(
                ModelProdSalesSheetBalanceSupport.ROW_RD_REPAIR));
        out.put("pmcLabel", ModelProdSalesLayout.PLANT_SUITE_LABELS[1]);
        out.put("projectBottleneck", ModelProdSalesBundleSheetIndex.BIZ_BOTTLENECK);
        out.put("plantBottleneck", ModelProdSalesLayout.PLANT_SUITE_LABELS[3]);
        out.put("skipMonth", Arrays.asList(
                ModelProdSalesLayout.ITEM_LABEL_OPTICAL_DIFF,
                ModelProdSalesLayout.ITEM_LABEL_MODULE_DIFF,
                ModelProdSalesLayout.PLANT_SUITE_LABELS[1]));
        putDiffs(out);
        out.putAll(topLayoutSupport.view());
        out.put("groupBlockDept", ModelProdSalesLayout.GROUP_TOTAL_DEPT);
        putSort(out);
        if (yearWindowSupport != null) {
            out.putAll(yearWindowSupport.view());
        } else {
            out.putAll(ModelProdSalesYearWindowSupport.defaultsView());
        }
        return out;
    }

    /** 产销配置里的排序：部门、速率按同一行序成对。行序靠前的组排在前面。 */
    private void putSort(Map<String, Object> out) {
        List<String> depts = new ArrayList<String>();
        List<String> speeds = new ArrayList<String>();
        List<String[]> rows = sortMapSupport == null ? null : sortMapSupport.rows();
        if (rows != null) {
            for (int i = 0; i < rows.size(); i++) {
                String[] row = rows.get(i);
                if (row == null || row.length < 2) {
                    continue;
                }
                depts.add(row[0] == null ? "" : row[0]);
                speeds.add(row[1] == null ? "" : row[1]);
            }
        }
        out.put("sortDepts", depts);
        out.put("sortSpeeds", speeds);
    }

    /** 分厂表头按配置的固定列顺序，加上合计、备注的现名。月份和周仍按版本年展开。 */
    private void putPlantSheetHeaders(Map<String, Object> out) {
        out.put("plantFixed", plantFixedNames());
        out.put("plantTotalName", ruleName("plant", "plant_total", "Total"));
        out.put("plantRemarkName", ruleName("plant", "plant_remark", "备注"));
    }

    private List<String> plantFixedNames() {
        try {
            String[] names = headerMetaSupport.fixedHeaderNames("plant");
            List<String> fixed = new ArrayList<String>();
            if (names != null) {
                for (String name : names) {
                    if (name != null && !name.isBlank()) {
                        fixed.add(name.trim());
                    }
                }
            }
            if (!fixed.isEmpty()) {
                return fixed;
            }
        } catch (RuntimeException ex) {
            // 库不可用时用分厂固定列
        }
        return new ArrayList<String>(Arrays.asList(ModelProdSalesLayout.FIXED_HEADERS));
    }

    private String ruleName(String scope, String rule, String fallback) {
        try {
            String name = headerMetaSupport.expandRuleHeaderName(scope, rule);
            if (name != null && !name.isBlank()) {
                return name.trim();
            }
        } catch (RuntimeException ex) {
            // 用调用方给的现名
        }
        return fallback;
    }

    private void putHeaders(Map<String, Object> out, String prefix, String scope) {
        String[] canonicals = new String[HEADER_ROLES.length];
        for (int i = 0; i < HEADER_ROLES.length; i++) {
            canonicals[i] = HEADER_ROLES[i][1];
        }
        Map<String, List<String>> aliases = headerMetaSupport.headerAliasesForScope(scope, canonicals);
        for (String[] role : HEADER_ROLES) {
            List<String> names = aliases == null ? null : aliases.get(role[1]);
            out.put(prefix + role[0], names == null ? headerMetaSupport.headerAliases(scope, role[1]) : names);
        }
    }

    private static void putDiffs(Map<String, Object> out) {
        List<String> labels = new ArrayList<String>();
        List<String> minuends = new ArrayList<String>();
        List<String> subtrahends = new ArrayList<String>();
        String[] suite = ModelProdSalesLayout.PLANT_SUITE_LABELS;
        for (int i = 0; i < suite.length; i++) {
            int minuend = ModelProdSalesLayout.suiteDiffMinuend(i);
            int subtrahend = ModelProdSalesLayout.suiteDiffSubtrahend(i);
            if (minuend < 0 || subtrahend < 0 || minuend >= suite.length || subtrahend >= suite.length) {
                continue;
            }
            labels.add(suite[i]);
            minuends.add(suite[minuend]);
            subtrahends.add(suite[subtrahend]);
        }
        out.put("diffLabels", labels);
        out.put("diffMinuends", minuends);
        out.put("diffSubtrahends", subtrahends);
    }

    private static List<String> formersOf(Object plants) {
        List<String> out = new ArrayList<String>();
        if (!(plants instanceof List)) {
            return out;
        }
        for (Object row : (List<?>) plants) {
            if (!(row instanceof Map)) {
                continue;
            }
            Object raw = ((Map<?, ?>) row).get("formerCodes");
            if (!(raw instanceof List)) {
                continue;
            }
            for (Object item : (List<?>) raw) {
                if (item == null) {
                    continue;
                }
                String code = String.valueOf(item).trim();
                if (!code.isEmpty() && !out.contains(code)) {
                    out.add(code);
                }
            }
        }
        return out;
    }

    /** formerFrom[i] → formerTo[i]，与扁平 formers 并存，供宏按旧名换新名。 */
    private void putFormerPairs(Map<String, Object> out) {
        List<String> from = new ArrayList<String>();
        List<String> to = new ArrayList<String>();
        Map<String, String> map = ModelProdSalesPlantConfigSupport.formerToCurrent();
        if (map != null) {
            for (Map.Entry<String, String> e : map.entrySet()) {
                if (e == null || e.getKey() == null || e.getValue() == null) {
                    continue;
                }
                String oldName = e.getKey().trim();
                String newName = e.getValue().trim();
                if (oldName.isEmpty() || newName.isEmpty() || oldName.equals(newName)) {
                    continue;
                }
                from.add(oldName);
                to.add(newName);
            }
        }
        out.put("formerFrom", from);
        out.put("formerTo", to);
    }

    private static List<String> listOf(String[] values) {
        return values == null ? new ArrayList<String>() : new ArrayList<String>(Arrays.asList(values));
    }
}
