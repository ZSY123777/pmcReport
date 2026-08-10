package com.poi.demandplan;

import com.poi.util.DemandPlanYieldMatchKeys;

import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 与前端 {@code computeDemandPlanGroupPlanOutputCells} / {@code syncOpticalPlanOutputToModulePlanInput}
 * 及两轮 group 遍历对齐，在内存 Map 行上重算 Plan Output 与模块 Plan Input 周格。
 */
public final class DemandPlanPlanOutputFormulaRunner {

    private static final String[] GROUP_KEY_COLS = new String[]{
            "PC", "产品组", "PM", "项目名称", "项目代码", "厂区", "线别", "制程"
    };

    private static final String SRC_MANUAL = "manual";
    private static final String SRC_FORMULA = "formula";

    private DemandPlanPlanOutputFormulaRunner() {
    }

    public static void run(List<Map<String, Object>> rows,
                           List<String> dateLabels,
                           Map<String, Map<String, Object>> yieldByKey) {
        if (rows == null || rows.isEmpty() || dateLabels == null || dateLabels.isEmpty()) {
            return;
        }
        Map<String, List<Map<String, Object>>> groups = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String gk = buildGroupKey(row);
            groups.computeIfAbsent(gk, k -> new ArrayList<>()).add(row);
        }
        for (List<Map<String, Object>> group : groups.values()) {
            computeDemandPlanGroupPlanOutputCells(group, dateLabels, yieldByKey);
        }
        syncOpticalPlanOutputToModulePlanInput(rows, dateLabels);
        for (List<Map<String, Object>> group : groups.values()) {
            Map<String, Object> planOut = findPlanOutputRow(group);
            if (isModuleProcess(planOut)) {
                computeDemandPlanGroupPlanOutputCells(group, dateLabels, yieldByKey);
            }
        }
    }

    /** 与投产明细分组一致：PC、产品组、PM、项目名称、项目代码、厂区、线别、制程 */
    public static String buildDetailGroupKey(Map<String, Object> row) {
        return buildGroupKey(row);
    }

    private static String buildGroupKey(Map<String, Object> row) {
        StringBuilder sb = new StringBuilder();
        for (String c : GROUP_KEY_COLS) {
            if (sb.length() > 0) {
                sb.append('\t');
            }
            sb.append(DemandPlanYieldMatchKeys.normPart(row.get(c)));
        }
        return sb.toString();
    }

    private static Map<String, Object> findPlanRow(List<Map<String, Object>> groupRows, String label) {
        for (Map<String, Object> r : groupRows) {
            String t = r.get("Item") == null ? "" : String.valueOf(r.get("Item")).trim();
            if (label.equals(t) || DemandPlanYieldMatchKeys.normPart(r.get("Item")).equals(label)) {
                return r;
            }
        }
        return null;
    }

    private static Map<String, Object> findPlanOutputRow(List<Map<String, Object>> groupRows) {
        return findPlanRow(groupRows, "Plan Output");
    }

    private static boolean isModuleProcess(Map<String, Object> planOutputRow) {
        if (planOutputRow == null) {
            return false;
        }
        String p = String.valueOf(planOutputRow.getOrDefault("制程", "")).trim();
        String pl = p.toLowerCase(Locale.ROOT);
        return "模块".equals(p) || "module".equals(pl);
    }

    @SuppressWarnings("unchecked")
    private static String getCellSource(Map<String, Object> row, String weekLabel) {
        Object o = row.get("_period_cell_source");
        if (!(o instanceof Map)) {
            return null;
        }
        Object v = ((Map<?, ?>) o).get(weekLabel);
        return normalizeCellSource(v);
    }

    @SuppressWarnings("unchecked")
    private static void markCellSource(Map<String, Object> row, String weekLabel, String source) {
        Object o = row.get("_period_cell_source");
        if (!(o instanceof Map)) {
            row.put("_period_cell_source", new LinkedHashMap<String, Object>());
        }
        Map<String, Object> m = (Map<String, Object>) row.get("_period_cell_source");
        if (source == null) {
            m.remove(weekLabel);
        } else {
            m.put(weekLabel, source);
        }
    }

    private static String normalizeCellSource(Object v) {
        if (v == null) {
            return null;
        }
        String s = String.valueOf(v).trim().toLowerCase(Locale.ROOT);
        if ("manual".equals(s)) {
            return SRC_MANUAL;
        }
        if ("formula".equals(s)) {
            return SRC_FORMULA;
        }
        return null;
    }

    private static double parseNum(Object v) {
        if (v == null) {
            return 0;
        }
        String s = String.valueOf(v).trim().replace(",", "");
        if (s.isEmpty()) {
            return 0;
        }
        try {
            double n = Double.parseDouble(s);
            return Double.isNaN(n) ? 0 : n;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static double parseYieldRate(Object v) {
        if (v == null) {
            return 0;
        }
        String s = String.valueOf(v).trim();
        if (s.isEmpty()) {
            return 0;
        }
        if (s.contains("%")) {
            try {
                double num = Double.parseDouble(s.replace("%", "").trim());
                return Double.isNaN(num) ? 0 : num / 100.0;
            } catch (NumberFormatException e) {
                return 0;
            }
        }
        return parseNum(v);
    }

    private static void computeDemandPlanGroupPlanOutputCells(List<Map<String, Object>> groupRows,
                                                              List<String> dateLabels,
                                                              Map<String, Map<String, Object>> yieldMap) {
        Map<String, Object> planInputRow = findPlanRow(groupRows, "Plan Input");
        Map<String, Object> realInputRow = findPlanRow(groupRows, "Real Input");
        Map<String, Object> planOutputRow = findPlanOutputRow(groupRows);
        if (planOutputRow == null) {
            return;
        }
        String yieldKey = DemandPlanYieldMatchKeys.buildKey(planOutputRow);
        Map<String, Object> yieldRow = (yieldKey != null && !yieldKey.isEmpty()) ? yieldMap.get(yieldKey) : null;

        String cycleStr = Objects.toString(planOutputRow.getOrDefault("制程周期", ""), "").trim();
        if (planInputRow != null && !StringUtils.hasText(cycleStr)) {
            cycleStr = Objects.toString(planInputRow.getOrDefault("制程周期", ""), "").trim();
        }
        if (realInputRow != null && !StringUtils.hasText(cycleStr)) {
            cycleStr = Objects.toString(realInputRow.getOrDefault("制程周期", ""), "").trim();
        }
        int cycle;
        try {
            cycle = Integer.parseInt(cycleStr);
        } catch (NumberFormatException e) {
            return;
        }
        if (cycle == 0) {
            return;
        }

        for (int i = 0; i < dateLabels.size(); i++) {
            String outLabel = dateLabels.get(i);
            String curStr = planOutputRow.get(outLabel) == null ? "" : String.valueOf(planOutputRow.get(outLabel)).trim();
            String existingSrc = getCellSource(planOutputRow, outLabel);
            if (SRC_MANUAL.equals(existingSrc) && !curStr.isEmpty()) {
                continue;
            }
            planOutputRow.put(outLabel, "");
            markCellSource(planOutputRow, outLabel, null);
        }

        for (int i = 0; i < dateLabels.size(); i++) {
            String outLabel = dateLabels.get(i);
            int targetIndex = i + cycle;
            if (targetIndex < 0 || targetIndex >= dateLabels.size()) {
                continue;
            }
            String srcLabel = dateLabels.get(targetIndex);
            Object realVal = realInputRow != null ? realInputRow.get(srcLabel) : null;
            boolean hasReal = realVal != null && !String.valueOf(realVal).trim().isEmpty();

            Object baseVal = hasReal ? realVal : (planInputRow != null ? planInputRow.get(srcLabel) : "");
            Object computedVal = baseVal;
            if (computedVal != null && !String.valueOf(computedVal).trim().isEmpty() && yieldRow != null) {
                double baseNum = parseNum(computedVal);
                if (baseNum != 0) {
                    Object yRaw = yieldRow.get(srcLabel);
                    if (yRaw != null && !String.valueOf(yRaw).trim().isEmpty()) {
                        double y = parseYieldRate(yRaw);
                        if (y != 0 && !Double.isNaN(y)) {
                            computedVal = Math.round(baseNum * y);
                        }
                    }
                }
            }

            String curStr = planOutputRow.get(outLabel) == null ? "" : String.valueOf(planOutputRow.get(outLabel)).trim();
            String computedStr = computedVal == null ? "" : String.valueOf(computedVal).trim();
            String existingSrc = getCellSource(planOutputRow, outLabel);

            if (SRC_MANUAL.equals(existingSrc) && !curStr.isEmpty()) {
                markCellSource(planOutputRow, outLabel, SRC_MANUAL);
                continue;
            }

            if (!computedStr.isEmpty()) {
                planOutputRow.put(outLabel, computedVal);
                markCellSource(planOutputRow, outLabel, SRC_FORMULA);
            } else {
                planOutputRow.put(outLabel, "");
                markCellSource(planOutputRow, outLabel, null);
            }
        }
    }

    private static void syncOpticalPlanOutputToModulePlanInput(List<Map<String, Object>> rows, List<String> dateLabels) {
        if (rows == null || rows.isEmpty() || dateLabels == null || dateLabels.isEmpty()) {
            return;
        }
        java.util.function.Function<Object, String> norm = v -> {
            if (v == null) {
                return "";
            }
            String s = String.valueOf(v).replace('\u00A0', ' ').replaceAll("\\s+", " ").trim();
            s = s.replaceFirst("^'+", "");
            if (s.endsWith(".0")) {
                s = s.substring(0, s.length() - 2);
            }
            return s;
        };
        java.util.function.BiFunction<Object, Object, Boolean> eqNorm = (a, b) ->
                norm.apply(a).toLowerCase(Locale.ROOT).equals(norm.apply(b).toLowerCase(Locale.ROOT));
        java.util.function.Function<Object, String> compactLower = v ->
                norm.apply(v).toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
        java.util.function.Predicate<Object> isPlanOutputItem = v -> "planoutput".equals(compactLower.apply(v));
        java.util.function.Predicate<Object> isPlanInputItem = v -> "planinput".equals(compactLower.apply(v));
        java.util.function.Predicate<Object> isOpticalProcess = v -> eqNorm.apply(v, "光学") || eqNorm.apply(v, "optical");
        java.util.function.Predicate<Object> isModuleProcess = v -> eqNorm.apply(v, "模块") || eqNorm.apply(v, "module");
        java.util.function.Predicate<Object> isLab = v -> eqNorm.apply(v, "Lab");
        java.util.function.Predicate<Object> isMfg = v -> eqNorm.apply(v, "MFG");
        java.util.function.Predicate<Object> is1000 = v -> "1000".equals(norm.apply(v));
        java.util.function.Predicate<Object> is5000 = v -> "5000".equals(norm.apply(v));

        java.util.function.BiFunction<Object, Object, String[]> getTargetSiteLine = (site, lineType) -> {
            if (is1000.test(site) && isLab.test(lineType)) {
                return new String[]{"1000", "Lab"};
            }
            if (is5000.test(site) && isLab.test(lineType)) {
                return new String[]{"5000", "Lab"};
            }
            if (is1000.test(site) && isMfg.test(lineType)) {
                return new String[]{"5000", "MFG"};
            }
            if (is5000.test(site) && isMfg.test(lineType)) {
                return new String[]{"5000", "MFG"};
            }
            return null;
        };

        java.util.function.Function<Map<String, Object>, String> buildBaseKey = row ->
                norm.apply(row.get("PC")) + "\t" + norm.apply(row.get("产品组")) + "\t" + norm.apply(row.get("PM"))
                        + "\t" + norm.apply(row.get("项目名称")) + "\t" + norm.apply(row.get("项目代码"));

        java.util.function.BiFunction<String, String, String> buildMappedKey = (baseKey, siteLine) ->
                baseKey + "\t" + siteLine;

        Map<String, Map<String, Object>> sourceMap = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            if (!isPlanOutputItem.test(row.get("Item"))) {
                continue;
            }
            if (!isOpticalProcess.test(row.get("制程"))) {
                continue;
            }
            String[] target = getTargetSiteLine.apply(row.get("厂区"), row.get("线别"));
            if (target == null) {
                continue;
            }
            String k = buildBaseKey.apply(row);
            if (k.isEmpty()) {
                continue;
            }
            String mk = buildMappedKey.apply(k, norm.apply(target[0]) + "\t" + norm.apply(target[1]));
            Map<String, Object> agg = sourceMap.computeIfAbsent(mk, x -> new LinkedHashMap<>());
            for (String label : dateLabels) {
                Object nextVal = row.get(label);
                if (nextVal == null || String.valueOf(nextVal).trim().isEmpty()) {
                    continue;
                }
                double curNum = parseNum(agg.get(label));
                double addNum = parseNum(nextVal);
                agg.put(label, curNum + addNum);
            }
        }

        for (Map<String, Object> row : rows) {
            if (!isPlanInputItem.test(row.get("Item"))) {
                continue;
            }
            if (!isModuleProcess.test(row.get("制程"))) {
                continue;
            }
            String k = buildBaseKey.apply(row);
            if (k.isEmpty()) {
                continue;
            }
            String mk = buildMappedKey.apply(k, norm.apply(row.get("厂区")) + "\t" + norm.apply(row.get("线别")));
            Map<String, Object> src = sourceMap.get(mk);
            if (src == null) {
                continue;
            }
            for (String label : dateLabels) {
                Object curRaw = row.get(label);
                String curStr = curRaw == null ? "" : String.valueOf(curRaw).trim();
                Object nextVal = src.get(label) != null ? src.get(label) : "";
                String nextStr = nextVal == null ? "" : String.valueOf(nextVal).trim();
                String existingSrc = getCellSource(row, label);
                if (existingSrc == null && !curStr.isEmpty()) {
                    if (!nextStr.isEmpty() && curStr.equals(nextStr)) {
                        markCellSource(row, label, SRC_FORMULA);
                        existingSrc = SRC_FORMULA;
                    } else {
                        markCellSource(row, label, SRC_MANUAL);
                        existingSrc = SRC_MANUAL;
                    }
                }
                if (SRC_MANUAL.equals(existingSrc) && !curStr.isEmpty()) {
                    markCellSource(row, label, SRC_MANUAL);
                    continue;
                }
                if (!nextStr.isEmpty()) {
                    row.put(label, nextVal);
                    markCellSource(row, label, SRC_FORMULA);
                } else {
                    row.put(label, "");
                    markCellSource(row, label, null);
                }
            }
        }
    }
}
