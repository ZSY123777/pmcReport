package com.pva.bottleneck;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Excel 365 存储 LET 时变量名须带 {@code _xlpm.}（对齐 poi BottleneckExcelUtils）。 */
final class BnLetFormulaTransform {

    private BnLetFormulaTransform() {
    }

    static String transformLetXlpm(String formula) {
        if (formula == null || !formula.toUpperCase(Locale.ROOT).contains("LET(")) {
            return formula;
        }
        StringBuilder out = new StringBuilder();
        int pos = 0;
        while (pos < formula.length()) {
            int letIdx = indexOfLetCall(formula, pos);
            if (letIdx < 0) {
                out.append(formula.substring(pos));
                break;
            }
            boolean xlfn = letIdx >= 6 && formula.regionMatches(true, letIdx - 6, "_xlfn.", 0, 6);
            int emitFrom = xlfn ? letIdx - 6 : letIdx;
            out.append(formula, pos, emitFrom);
            int paren = formula.indexOf('(', letIdx);
            if (paren < 0) {
                out.append(formula.substring(emitFrom));
                break;
            }
            int close = findMatchingParen(formula, paren);
            if (close < 0) {
                out.append(formula.substring(emitFrom));
                break;
            }
            String inner = transformLetInside(formula.substring(paren + 1, close));
            List<String> innerArgs = splitTopLevelComma(inner);
            if (innerArgs.size() == 1 && !innerArgs.get(0).isEmpty()) {
                out.append(innerArgs.get(0));
                pos = close + 1;
                continue;
            }
            if (xlfn) {
                out.append("_xlfn.");
            }
            out.append("LET(").append(inner).append(")");
            pos = close + 1;
        }
        return out.toString();
    }

    private static int indexOfLetCall(String s, int from) {
        for (int i = from; i < s.length() - 3; i++) {
            if (i >= 6 && s.regionMatches(true, i - 6, "_xlfn.", 0, 6)
                    && s.regionMatches(true, i, "LET", 0, 3)
                    && i + 3 < s.length() && s.charAt(i + 3) == '(') {
                return i;
            }
            if (!s.regionMatches(true, i, "LET", 0, 3)) {
                continue;
            }
            if (i > 0) {
                char prev = s.charAt(i - 1);
                if (Character.isLetterOrDigit(prev) || prev == '_' || prev == '.') {
                    continue;
                }
            }
            if (i + 3 < s.length() && s.charAt(i + 3) == '(') {
                return i;
            }
        }
        return -1;
    }

    private static int findMatchingParen(String s, int openIdx) {
        int depth = 0;
        boolean inStr = false;
        for (int i = openIdx; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '"') {
                if (inStr && i + 1 < s.length() && s.charAt(i + 1) == '"') {
                    i++;
                    continue;
                }
                inStr = !inStr;
                continue;
            }
            if (inStr) {
                continue;
            }
            if (ch == '(') {
                depth++;
            } else if (ch == ')') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static String transformLetInside(String inside) {
        List<String> args = splitTopLevelComma(inside);
        if (args.size() < 3) {
            return inside;
        }
        List<String> names = new ArrayList<>();
        for (int i = 0; i < args.size() - 1; i += 2) {
            String n = args.get(i).trim();
            if (n.regionMatches(true, 0, "_xlpm.", 0, 6)) {
                n = n.substring(6);
            }
            names.add(n);
            // Excel 的 LET 变量【定义处也带 _xlpm.】，这是 xlsx 的正式写法
            // （_xlpm. = LAMBDA parameter prefix）。不要为了让 POI 解析器通过而去掉它。
            args.set(i, "_xlpm." + n);
        }
        for (int i = 1; i < args.size(); i++) {
            if (i % 2 == 1 || i == args.size() - 1) {
                String part = transformLetXlpm(args.get(i));
                args.set(i, prefixXlpmVarRefs(part, names));
            }
        }
        String sep = inside.indexOf('\n') >= 0 ? ",\n" : ",";
        return String.join(sep, args);
    }

    private static List<String> splitTopLevelComma(String s) {
        List<String> parts = new ArrayList<>();
        int paren = 0;
        int brace = 0;
        boolean inStr = false;
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '"') {
                if (inStr && i + 1 < s.length() && s.charAt(i + 1) == '"') {
                    cur.append("\"\"");
                    i++;
                    continue;
                }
                inStr = !inStr;
                cur.append(ch);
                continue;
            }
            if (!inStr) {
                if (ch == '(') {
                    paren++;
                } else if (ch == ')') {
                    paren--;
                } else if (ch == '{') {
                    brace++;
                } else if (ch == '}') {
                    brace--;
                } else if (ch == ',' && paren == 0 && brace == 0) {
                    parts.add(cur.toString().trim());
                    cur.setLength(0);
                    continue;
                }
            }
            cur.append(ch);
        }
        if (cur.length() > 0) {
            parts.add(cur.toString().trim());
        }
        return parts;
    }

    private static String prefixXlpmVarRefs(String expr, List<String> names) {
        if (expr == null || expr.isEmpty() || names.isEmpty()) {
            return expr;
        }
        List<String> sorted = new ArrayList<>(names);
        sorted.sort(Comparator.comparingInt(String::length).reversed());
        StringBuilder out = new StringBuilder(expr.length() + 32);
        int i = 0;
        while (i < expr.length()) {
            char ch = expr.charAt(i);
            if (ch == '"') {
                int end = readExcelString(expr, i);
                out.append(expr, i, end);
                i = end;
                continue;
            }
            int nextQuote = expr.indexOf('"', i);
            int segmentEnd = nextQuote < 0 ? expr.length() : nextQuote;
            String segment = expr.substring(i, segmentEnd);
            for (String n : sorted) {
                if (n == null || n.isEmpty()) {
                    continue;
                }
                Pattern p = Pattern.compile("(?<![A-Za-z0-9_.])" + Pattern.quote(n) + "(?![A-Za-z0-9_])");
                segment = p.matcher(segment).replaceAll("_xlpm." + n);
            }
            out.append(segment);
            i = segmentEnd;
        }
        return out.toString().replace("_xlpm._xlpm.", "_xlpm.");
    }

    /** @return index after closing quote (handles "" escape) */
    private static int readExcelString(String s, int start) {
        if (start >= s.length() || s.charAt(start) != '"') {
            return start;
        }
        int i = start + 1;
        while (i < s.length()) {
            if (s.charAt(i) == '"') {
                if (i + 1 < s.length() && s.charAt(i + 1) == '"') {
                    i += 2;
                    continue;
                }
                return i + 1;
            }
            i++;
        }
        return s.length();
    }
}
