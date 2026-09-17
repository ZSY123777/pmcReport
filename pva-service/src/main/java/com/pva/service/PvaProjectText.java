package com.pva.service;

import java.util.Locale;

/** 项目号/名称文本解析与项目组展示规则。 */
public final class PvaProjectText {

    private PvaProjectText() {
    }

    /** PR/项目列常见格式：[400000-1]项目AAAAA */
    public static String[] parseBracketProject(String raw) {
        String text = trim(raw);
        if (text.startsWith("[")) {
            int end = text.indexOf(']');
            if (end > 1) {
                return new String[]{text.substring(end + 1).trim(), text.substring(1, end).trim()};
            }
        }
        return new String[]{text, ""};
    }

    public static String[] normalizeProjectNameNo(String name, String no) {
        String outName = trim(name);
        String outNo = trim(no);
        if (!outNo.isEmpty() && outNo.startsWith("[") && outNo.contains("]")) {
            String[] parsed = parseBracketProject(outNo);
            if (outName.isEmpty()) {
                outName = parsed[0];
            }
            outNo = parsed[1];
        }
        if (outName.startsWith("[") && outName.contains("]")) {
            String[] parsed = parseBracketProject(outName);
            if (!parsed[1].isEmpty()) {
                return new String[]{parsed[0], parsed[1]};
            }
            if (outNo.isEmpty()) {
                return parsed;
            }
            return new String[]{parsed[0], outNo};
        }
        return new String[]{outName, outNo};
    }

    public static String projectKey(String projectNo, String projectName) {
        String no = trim(projectNo);
        if (!no.isEmpty() && !"NA".equalsIgnoreCase(no)) {
            return no.toUpperCase(Locale.ROOT);
        }
        return trim(projectName).toUpperCase(Locale.ROOT);
    }

    /** 成研项目组并入「其他」。 */
    public static String normalizeProductGroup(String group) {
        String g = trim(group);
        if (g.isEmpty() || "NA".equalsIgnoreCase(g)) {
            return "其他";
        }
        if (g.contains("成研")) {
            return "其他";
        }
        return g;
    }

    /** 料号关联项目数 ≥2 → 公用，否则专用。 */
    public static String sharedTypeForProjectCount(int count) {
        return count >= 2 ? "公用" : "专用";
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
