package com.poi.service.impl;

import com.poi.demandplan.DemandPlanPlanOutputFormulaRunner;
import com.poi.util.DemandPlanYieldMatchKeys;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 良率/改周期触发的 Plan Output 重算：仅落库与五键相关的分组及光学↔模块联动涉及的分组。
 */
final class DemandPlanFormulaRecalcScope {

    private DemandPlanFormulaRecalcScope() {
    }

    static Map<String, List<Map<String, Object>>> groupRowsByDetailKey(List<Map<String, Object>> rows) {
        Map<String, List<Map<String, Object>>> groups = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String gk = DemandPlanPlanOutputFormulaRunner.buildDetailGroupKey(row);
            groups.computeIfAbsent(gk, k -> new ArrayList<>()).add(row);
        }
        return groups;
    }

    static Set<String> seedGroupKeysFromYieldFiveKeys(Map<String, List<Map<String, Object>>> groups, Set<String> yieldFiveKeys) {
        Set<String> seed = new LinkedHashSet<>();
        for (Map.Entry<String, List<Map<String, Object>>> en : groups.entrySet()) {
            Map<String, Object> planOut = findPlanOutputRow(en.getValue());
            if (planOut == null) {
                continue;
            }
            String yk = DemandPlanYieldMatchKeys.buildKey(planOut);
            if (yk != null && !yk.isEmpty() && yieldFiveKeys.contains(yk)) {
                seed.add(en.getKey());
            }
        }
        return seed;
    }

    /**
     * 在「全表内存重算」之前，确定哪些 8 键分组在落库时需要写回（含光学→模块双向扩展）。
     */
    static Set<String> expandPersistGroupKeys(Map<String, List<Map<String, Object>>> groups, Set<String> seedGroupKeys) {
        Set<String> out = new LinkedHashSet<>(seedGroupKeys);
        boolean changed = true;
        int guard = 0;
        while (changed && guard++ < 10) {
            changed = false;
            for (String gk : new ArrayList<>(out)) {
                List<Map<String, Object>> grp = groups.get(gk);
                if (grp == null) {
                    continue;
                }
                Map<String, Object> optPo = findOpticalPlanOutputRow(grp);
                if (optPo != null) {
                    String omk = opticalPlanOutputSyncKey(optPo);
                    if (omk != null && !omk.isEmpty()) {
                        for (Map.Entry<String, List<Map<String, Object>>> en2 : groups.entrySet()) {
                            Map<String, Object> modPi = findModulePlanInputRow(en2.getValue());
                            if (modPi == null) {
                                continue;
                            }
                            if (omk.equals(modulePlanInputSyncKey(modPi)) && out.add(en2.getKey())) {
                                changed = true;
                            }
                        }
                    }
                }
                Map<String, Object> modPi = findModulePlanInputRow(grp);
                if (modPi != null) {
                    String mmk = modulePlanInputSyncKey(modPi);
                    if (mmk != null && !mmk.isEmpty()) {
                        for (Map.Entry<String, List<Map<String, Object>>> en2 : groups.entrySet()) {
                            Map<String, Object> optPo2 = findOpticalPlanOutputRow(en2.getValue());
                            if (optPo2 == null) {
                                continue;
                            }
                            if (mmk.equals(opticalPlanOutputSyncKey(optPo2)) && out.add(en2.getKey())) {
                                changed = true;
                            }
                        }
                    }
                }
            }
        }
        return out;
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

    private static Map<String, Object> findPlanInputRow(List<Map<String, Object>> groupRows) {
        return findPlanRow(groupRows, "Plan Input");
    }

    private static Map<String, Object> findOpticalPlanOutputRow(List<Map<String, Object>> groupRows) {
        Map<String, Object> po = findPlanOutputRow(groupRows);
        if (po == null) {
            return null;
        }
        String p = String.valueOf(po.getOrDefault("制程", "")).trim();
        String pl = p.toLowerCase(Locale.ROOT);
        if ("光学".equals(p) || "optical".equals(pl)) {
            return po;
        }
        return null;
    }

    private static Map<String, Object> findModulePlanInputRow(List<Map<String, Object>> groupRows) {
        Map<String, Object> pi = findPlanInputRow(groupRows);
        if (pi == null) {
            return null;
        }
        String p = String.valueOf(pi.getOrDefault("制程", "")).trim();
        String pl = p.toLowerCase(Locale.ROOT);
        if ("模块".equals(p) || "module".equals(pl)) {
            return pi;
        }
        return null;
    }

    private static String normCell(Object v) {
        if (v == null) {
            return "";
        }
        String s = String.valueOf(v).replace('\u00A0', ' ').replaceAll("\\s+", " ").trim();
        s = s.replaceFirst("^'+", "");
        if (s.endsWith(".0")) {
            s = s.substring(0, s.length() - 2);
        }
        return s;
    }

    private static boolean eqNorm(Object a, Object b) {
        return normCell(a).toLowerCase(Locale.ROOT).equals(normCell(b).toLowerCase(Locale.ROOT));
    }

    private static String[] getOpticalTargetSiteLine(Object site, Object lineType) {
        if ("1000".equals(normCell(site)) && eqNorm(lineType, "Lab")) {
            return new String[]{"1000", "Lab"};
        }
        if ("5000".equals(normCell(site)) && eqNorm(lineType, "Lab")) {
            return new String[]{"5000", "Lab"};
        }
        if ("1000".equals(normCell(site)) && eqNorm(lineType, "MFG")) {
            return new String[]{"5000", "MFG"};
        }
        if ("5000".equals(normCell(site)) && eqNorm(lineType, "MFG")) {
            return new String[]{"5000", "MFG"};
        }
        return null;
    }

    private static String buildProjectBaseKey(Map<String, Object> row) {
        return normCell(row.get("PC")) + "\t" + normCell(row.get("产品组")) + "\t" + normCell(row.get("PM"))
                + "\t" + normCell(row.get("项目名称")) + "\t" + normCell(row.get("项目代码"));
    }

    private static String opticalPlanOutputSyncKey(Map<String, Object> opticalPlanOutputRow) {
        String[] target = getOpticalTargetSiteLine(opticalPlanOutputRow.get("厂区"), opticalPlanOutputRow.get("线别"));
        if (target == null) {
            return null;
        }
        String k = buildProjectBaseKey(opticalPlanOutputRow);
        if (k.isEmpty()) {
            return null;
        }
        return k + "\t" + normCell(target[0]) + "\t" + normCell(target[1]);
    }

    private static String modulePlanInputSyncKey(Map<String, Object> modulePlanInputRow) {
        String k = buildProjectBaseKey(modulePlanInputRow);
        if (k.isEmpty()) {
            return null;
        }
        return k + "\t" + normCell(modulePlanInputRow.get("厂区")) + "\t" + normCell(modulePlanInputRow.get("线别"));
    }
}
