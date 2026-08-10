package com.poi.util;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 需求计划「良率」与「投产明细 / 变更数据」行映射比对：前后端统一五列键。
 * <p>列顺序固定为：项目名称、项目代码、厂区、线别、制程；匹配前规范化去空（空白/不间断空格/千分位等）。</p>
 */
public final class DemandPlanYieldMatchKeys {

    private DemandPlanYieldMatchKeys() {
    }

    /** 与前端 {@code YIELD_MATCH_KEY_COLS} 一致 */
    public static final List<String> COLS = Collections.unmodifiableList(Arrays.asList(
            "项目名称", "项目代码", "厂区", "线别", "制程"));

    private static final Map<String, List<String>> FIELD_KEYS;

    static {
        Map<String, List<String>> m = new LinkedHashMap<>();
        m.put("项目名称", Arrays.asList("项目名称", "ProjectName", "projectName"));
        m.put("项目代码", Arrays.asList("项目代码", "ProjectCode", "projectCode"));
        m.put("厂区", Arrays.asList("厂区", "厂别", "Site", "site"));
        m.put("线别", Arrays.asList("线别", "线程", "LineType", "lineType"));
        m.put("制程", Arrays.asList("制程", "Process", "process"));
        FIELD_KEYS = Collections.unmodifiableMap(m);
    }

    /** 与前端 stripThousandsSeparatorsInNumericKey：仅纯数字千分位串去逗号 */
    private static final Pattern THOUSANDS_NUMERIC = Pattern.compile("^-?\\d{1,3}(,\\d{3})+(\\.\\d+)?$");

    public static Object getField(Map<String, ?> row, String canonical) {
        if (row == null) {
            return null;
        }
        List<String> keys = FIELD_KEYS.getOrDefault(canonical, Collections.singletonList(canonical));
        for (String k : keys) {
            if (row.containsKey(k)) {
                return row.get(k);
            }
        }
        return row.get(canonical);
    }

    /**
     * 单字段规范化：去零宽字符、NBSP→空格、多空格收敛、trim、Excel 式 .0 后缀、纯数字千分位去逗号。
     */
    public static String normPart(Object v) {
        if (v == null) {
            return "";
        }
        String s = String.valueOf(v);
        s = s.replaceAll("[\\u200B-\\u200D\\uFEFF]", "");
        s = s.replace('\u00A0', ' ');
        s = s.replaceAll("\\s+", " ").trim();
        // 与前端 normKeyPartForMatch 一致：去掉 Excel 常见「数字.0」后缀
        if (s.endsWith(".0")) {
            s = s.substring(0, s.length() - 2);
        }
        if (THOUSANDS_NUMERIC.matcher(s).matches()) {
            s = s.replace(",", "");
        }
        return s;
    }

    /** 五列用制表符拼接，与前端 {@code buildYieldMatchKey} 一致 */
    public static String buildKey(Map<String, ?> row) {
        StringBuilder sb = new StringBuilder();
        for (String col : COLS) {
            if (sb.length() > 0) {
                sb.append('\t');
            }
            sb.append(normPart(getField(row, col)));
        }
        return sb.toString();
    }
}
