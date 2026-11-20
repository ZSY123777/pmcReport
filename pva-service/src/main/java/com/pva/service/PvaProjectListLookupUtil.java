package com.pva.service;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 项目清单名称/号解析（库存、OPO 提交校验共用）。 */
public final class PvaProjectListLookupUtil {

    private static final int LOOKUP_KEY_MAX = 512;

    private PvaProjectListLookupUtil() {
    }

    public static Map<String, String[]> buildLookup(JdbcTemplate jdbcTemplate) {
        Map<String, String[]> lookup = new HashMap<String, String[]>();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT ProjectNo, ProjectName, ProjectNameMerged, ProjectCode, ProjectAlias FROM dbo.PVA_ProjectList");
        for (Map<String, Object> row : rows) {
            String name = clean(row.get("ProjectName"));
            String no = clean(row.get("ProjectNo"));
            String code = clean(row.get("ProjectCode"));
            String canonical = PvaProjectText.canonicalProjectNo(no, code);
            String[] pair = new String[]{name, canonical};
            putLookup(lookup, name, pair);
            putLookup(lookup, canonical, pair);
            putLookup(lookup, code, pair);
            putLookup(lookup, clean(row.get("ProjectNameMerged")), pair);
            putLookup(lookup, clean(row.get("ProjectAlias")), pair);
            if (!no.isEmpty() && !no.equals(canonical)) {
                putLookup(lookup, no, pair);
            }
        }
        return lookup;
    }

    private static void putLookup(Map<String, String[]> lookup, String key, String[] pair) {
        if (key == null || key.isEmpty() || "NA".equalsIgnoreCase(key)) {
            return;
        }
        lookup.putIfAbsent(lookupKey(key), pair);
    }

    private static String lookupKey(String key) {
        String k = clean(key);
        if (k.length() > LOOKUP_KEY_MAX) {
            return k.substring(0, LOOKUP_KEY_MAX).toUpperCase(Locale.ROOT);
        }
        return k.toUpperCase(Locale.ROOT);
    }

    public static String[] lookup(Map<String, String[]> lookup, String no, String name, boolean preferName) {
        if (lookup == null || lookup.isEmpty()) {
            return null;
        }
        if (preferName) {
            String[] byName = lookup.get(lookupKey(name));
            if (byName != null) {
                return byName;
            }
        }
        String[] byNo = lookup.get(lookupKey(no));
        if (byNo != null) {
            return byNo;
        }
        return lookup.get(lookupKey(name));
    }

    /**
     * @return null 表示通过；非空为错误说明（项目名称允许留空）
     */
    public static String validateKnownProjectName(String projectName, Map<String, String[]> lookup) {
        String name = clean(projectName);
        if (name.isEmpty()) {
            return null;
        }
        if (lookup == null || lookup.isEmpty()) {
            return "项目清单为空，无法校验项目名称";
        }
        if (lookup(lookup, "", name, true) != null) {
            return null;
        }
        return "项目名称「" + name + "」不在项目清单内";
    }

    private static String clean(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }
}
