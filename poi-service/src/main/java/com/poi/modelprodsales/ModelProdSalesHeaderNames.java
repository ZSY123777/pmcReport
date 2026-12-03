package com.poi.modelprodsales;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * 表头名对照。当前名来自表头配置；旧名指向当前名，改名后仍能对上旧表。
 */
public final class ModelProdSalesHeaderNames {

    /** 代码里一直认的旧名。库里的 former_names 优先，并可再往后指到更新的名字。 */
    private static final Map<String, String> BUILTIN;

    private static volatile Map<String, String> formerToCurrent = Collections.emptyMap();

    /** 每一套表头自己的旧名 → 当前名。项目、分厂、集团汇总互不影响。 */
    private static volatile Map<String, Map<String, String>> scopeToCurrent = Collections.emptyMap();

    static {
        Map<String, String> builtin = new LinkedHashMap<String, String>();
        builtin.put("厂区-DP", "量产PC");
        builtin.put("厂区DP", "量产PC");
        builtin.put("未清销售PC", "未清销售PO");
        builtin.put("PIC 版本", "PIC版本");
        builtin.put("项目代码", "项目号");
        builtin.put("机种", "机种-DP/MRP");
        builtin.put("业务分类", "类别");
        BUILTIN = Collections.unmodifiableMap(builtin);
    }

    private ModelProdSalesHeaderNames() {
    }

    /** 旧名 → 当前表头名。保存表头配置后刷新。 */
    public static void install(Map<String, String> formerNames) {
        if (formerNames == null || formerNames.isEmpty()) {
            formerToCurrent = Collections.emptyMap();
            return;
        }
        formerToCurrent = Collections.unmodifiableMap(new LinkedHashMap<String, String>(formerNames));
    }

    /** 按套安装旧名。某一套里的改名不会写进另一套。 */
    public static void installScopes(Map<String, Map<String, String>> scopes) {
        if (scopes == null || scopes.isEmpty()) {
            scopeToCurrent = Collections.emptyMap();
            return;
        }
        Map<String, Map<String, String>> copy = new LinkedHashMap<String, Map<String, String>>();
        for (Map.Entry<String, Map<String, String>> entry : scopes.entrySet()) {
            if (entry.getKey() == null || entry.getValue() == null || entry.getValue().isEmpty()) {
                continue;
            }
            copy.put(entry.getKey(), Collections.unmodifiableMap(new LinkedHashMap<String, String>(entry.getValue())));
        }
        scopeToCurrent = Collections.unmodifiableMap(copy);
    }

    public static String canonical(String header) {
        if (header == null) {
            return null;
        }
        String name = header.trim();
        if (name.isEmpty()) {
            return name;
        }
        Set<String> seen = new HashSet<String>();
        for (int i = 0; i < 6; i++) {
            if (!seen.add(name)) {
                return name;
            }
            String viaConfig = formerToCurrent.get(name);
            if (viaConfig != null && !viaConfig.equals(name)) {
                name = viaConfig;
                continue;
            }
            String viaBuiltin = BUILTIN.get(name);
            if (viaBuiltin != null && !viaBuiltin.equals(name)) {
                name = viaBuiltin;
                continue;
            }
            return name;
        }
        return name;
    }

    /** 某一套表头里，代码用的旧名字现在叫什么。 */
    public static String canonical(String scope, String header) {
        if (header == null) {
            return null;
        }
        String name = header.trim();
        if (name.isEmpty()) {
            return name;
        }
        Map<String, String> scopeMap = scope == null ? null : scopeToCurrent.get(scope);
        Set<String> seen = new HashSet<String>();
        for (int i = 0; i < 6; i++) {
            if (!seen.add(name)) {
                return name;
            }
            if (scopeMap != null) {
                String viaScope = scopeMap.get(name);
                if (viaScope != null && !viaScope.equals(name)) {
                    name = viaScope;
                    continue;
                }
            }
            String viaBuiltin = BUILTIN.get(name);
            if (viaBuiltin != null && !viaBuiltin.equals(name)) {
                name = viaBuiltin;
                continue;
            }
            return name;
        }
        return name;
    }

    /** 页面上要跟着改名的列。键是代码里的旧名字，值是当前表头。 */
    public static Map<String, String> currentLabels() {
        return currentLabels(null);
    }

    /** 项目、分厂、集团汇总各自的当前表头名。键仍是代码里的旧名字。 */
    public static Map<String, Map<String, String>> labelScopes() {
        Map<String, Map<String, String>> out = new LinkedHashMap<String, Map<String, String>>();
        out.put("master", currentLabels("master"));
        out.put("plant", currentLabels("plant"));
        out.put("group", currentLabels("group"));
        return out;
    }

    public static Map<String, String> currentLabels(String scope) {
        String[] names = {
                "部门", "速率", "量产PC", "项目号", "RD/智禾 PC", "SM/MM", "平台",
                "大机种", "机种-DP/MRP", "客户", "配置", "上月未开工单",
                "WIP(换算成模块产出)", "Module 库存", "VIM库存", "未清销售PO",
                "Total良率", "总生产周期", "PIC版本", "倍数", "类别", "业务分类"
        };
        Map<String, String> out = new LinkedHashMap<String, String>();
        for (int i = 0; i < names.length; i++) {
            String current = scope == null ? canonical(names[i]) : canonical(scope, names[i]);
            out.put(names[i], current == null || current.isEmpty() ? names[i] : current);
        }
        return out;
    }

    /** 项目表这一列。现在叫「类别」，旧表仍写「业务分类」。 */
    public static boolean isProjectBizHeader(String header) {
        if (header == null) {
            return false;
        }
        String name = header.trim();
        return "类别".equalsIgnoreCase(name) || "业务分类".equalsIgnoreCase(name);
    }

    public static boolean same(String left, String right) {
        if (left == null || right == null) {
            return false;
        }
        String a = left.trim();
        String b = right.trim();
        if (a.equals(b) || canonical(a).equals(canonical(b))) {
            return true;
        }
        for (Map<String, String> scopeMap : scopeToCurrent.values()) {
            if (walk(scopeMap, a).equals(walk(scopeMap, b))) {
                return true;
            }
        }
        return false;
    }

    private static String walk(Map<String, String> scopeMap, String header) {
        String name = header == null ? "" : header.trim();
        Set<String> seen = new HashSet<String>();
        for (int i = 0; i < 6 && seen.add(name); i++) {
            String next = scopeMap == null ? null : scopeMap.get(name);
            if (next == null || next.equals(name)) {
                String builtin = BUILTIN.get(name);
                if (builtin == null || builtin.equals(name)) {
                    return name;
                }
                name = builtin;
                continue;
            }
            name = next;
        }
        return name;
    }

    static Map<String, String> builtinAliases() {
        return BUILTIN;
    }
}
