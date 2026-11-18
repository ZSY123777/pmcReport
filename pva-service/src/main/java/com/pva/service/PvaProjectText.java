package com.pva.service;

/**
 * 项目号 / 项目名文本规范化（PR「[项目号]项目名」、公用/专用、产品组）。
 */
public final class PvaProjectText {

    private PvaProjectText() {
    }

    /** 优先项目号，否则项目名；空串表示无效。 */
    public static String projectKey(String projectNo, String projectName) {
        String no = clean(projectNo);
        if (!no.isEmpty()) {
            return no;
        }
        return clean(projectName);
    }

    /**
     * 规范化项目名/号。
     *
     * @return [项目名, 项目号]
     */
    public static String[] normalizeProjectNameNo(String name, String no) {
        String outName = clean(name);
        String outNo = clean(no);
        if (outNo.isEmpty() && looksBracketProject(outName)) {
            return parseBracketProject(outName);
        }
        return new String[]{outName, outNo};
    }

    /**
     * 解析 PR 风格「[项目号]项目名」。
     *
     * @return [项目名, 项目号]；无不成括号时整段作项目名、号为空
     */
    public static String[] parseBracketProject(String raw) {
        String text = clean(raw);
        if (!looksBracketProject(text)) {
            return new String[]{text, ""};
        }
        int end = text.indexOf(']');
        String no = text.substring(1, end).trim();
        String name = text.substring(end + 1).trim();
        return new String[]{clean(name), clean(no)};
    }

    /** 同料号落到多个项目 → 公用，否则专用。 */
    public static String sharedTypeForProjectCount(int count) {
        return count > 1 ? "公用" : "专用";
    }

    /** 产品组 / 项目组展示用：去空白与占位 NA。 */
    public static String normalizeProductGroup(String value) {
        return clean(value);
    }

    /** 清单展示/落库用项目号：ProjectNo 为空时用 ProjectCode。 */
    public static String canonicalProjectNo(String projectNo, String projectCode) {
        String no = clean(projectNo);
        if (!no.isEmpty()) {
            return no;
        }
        return clean(projectCode);
    }

    /** 分析报表：500491-1-OB → 500491-1（仅尾缀 -OB，大小写不敏感）。 */
    public static String stripObProjectNoSuffix(String projectNo) {
        String no = clean(projectNo);
        if (no.length() > 3 && no.regionMatches(true, no.length() - 3, "-OB", 0, 3)) {
            return no.substring(0, no.length() - 3).trim();
        }
        return no;
    }

    public static boolean hasObProjectNoSuffix(String projectNo) {
        String no = clean(projectNo);
        return no.length() > 3 && no.regionMatches(true, no.length() - 3, "-OB", 0, 3);
    }

    private static boolean looksBracketProject(String text) {
        if (text == null || text.isEmpty() || text.charAt(0) != '[') {
            return false;
        }
        int end = text.indexOf(']');
        return end > 1;
    }

    private static String clean(String value) {
        if (value == null) {
            return "";
        }
        String text = value.trim();
        if (text.isEmpty()
                || "NA".equalsIgnoreCase(text)
                || "N/A".equalsIgnoreCase(text)
                || "null".equalsIgnoreCase(text)) {
            return "";
        }
        return text;
    }
}
