package com.pva.bottleneck;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * POI {@code groupColumn}/{@code setColumnHidden} 会写出重叠的 {@code <col min max>}，Excel 直接判损坏。
 * 按列号合并后重写成不重叠的连续段。
 */
final class BnWorksheetColsFixer {

    private static final Pattern COL_TAG = Pattern.compile("<col\\b([^>/]*)/>");

    private BnWorksheetColsFixer() {
    }

    static byte[] fix(byte[] xml) {
        if (xml == null || xml.length == 0) {
            return xml;
        }
        String s = new String(xml, StandardCharsets.UTF_8);
        // 用 indexOf 定位 <cols>…</cols>：DOTALL 惰性正则在大 sheet（100MB+）上会把整篇扫一遍，非常慢。
        // <cols> 只会出现在 sheetData 之前，限定搜索窗口即可。
        int colsStart = s.indexOf("<cols>");
        if (colsStart < 0) {
            return xml;
        }
        int sheetData = s.indexOf("<sheetData");
        int limit = sheetData > colsStart ? sheetData : s.length();
        int colsEnd = s.indexOf("</cols>", colsStart);
        if (colsEnd < 0 || colsEnd > limit) {
            return xml;
        }
        colsEnd += "</cols>".length();
        String inner = s.substring(colsStart + "<cols>".length(), colsEnd - "</cols>".length());
        if (!inner.contains("outlineLevel") && !hasOverlappingColMins(inner)) {
            return xml;
        }
        List<ColDef> defs = parseColTags(inner);
        if (defs.isEmpty()) {
            return xml;
        }
        int maxCol = 0;
        for (ColDef d : defs) {
            maxCol = Math.max(maxCol, d.max);
        }
        ColProps[] cols = new ColProps[maxCol + 1];
        for (ColDef d : defs) {
            for (int c = d.min; c <= d.max; c++) {
                cols[c] = d.props;
            }
        }
        String rebuilt = buildCols(cols, maxCol);
        String out = s.substring(0, colsStart) + rebuilt + s.substring(colsEnd);
        return out.equals(s) ? xml : out.getBytes(StandardCharsets.UTF_8);
    }

    private static boolean hasOverlappingColMins(String inner) {
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        Matcher m = COL_TAG.matcher(inner);
        while (m.find()) {
            ColDef d = parseColAttrs(m.group(1));
            if (d == null) {
                continue;
            }
            if (!seen.add(d.min)) {
                return true;
            }
        }
        return false;
    }

    private static List<ColDef> parseColTags(String inner) {
        List<ColDef> out = new ArrayList<>();
        Matcher m = COL_TAG.matcher(inner);
        while (m.find()) {
            ColDef d = parseColAttrs(m.group(1));
            if (d != null) {
                out.add(d);
            }
        }
        return out;
    }

    private static ColDef parseColAttrs(String attrs) {
        Integer min = intAttr(attrs, "min");
        Integer max = intAttr(attrs, "max");
        if (min == null || max == null || min <= 0 || max < min) {
            return null;
        }
        ColProps p = new ColProps();
        p.width = dblAttr(attrs, "width");
        p.customWidth = boolAttr(attrs, "customWidth");
        p.hidden = boolAttr(attrs, "hidden");
        p.outlineLevel = intAttr(attrs, "outlineLevel");
        p.collapsed = boolAttr(attrs, "collapsed");
        ColDef d = new ColDef();
        d.min = min;
        d.max = max;
        d.props = p;
        return d;
    }

    private static String buildCols(ColProps[] cols, int maxCol) {
        StringBuilder sb = new StringBuilder(4096);
        sb.append("<cols>");
        int c = 1;
        while (c <= maxCol) {
            while (c <= maxCol && cols[c] == null) {
                c++;
            }
            if (c > maxCol) {
                break;
            }
            ColProps p = cols[c];
            int start = c;
            while (c <= maxCol && sameProps(cols[c], p)) {
                c++;
            }
            int end = c - 1;
            sb.append("<col min=\"").append(start).append("\" max=\"").append(end).append("\"");
            if (p.width != null) {
                sb.append(" width=\"").append(trimWidth(p.width)).append("\"");
            }
            if (p.customWidth != null && p.customWidth) {
                sb.append(" customWidth=\"true\"");
            }
            if (p.hidden != null && p.hidden) {
                sb.append(" hidden=\"true\"");
            }
            if (p.outlineLevel != null && p.outlineLevel > 0) {
                sb.append(" outlineLevel=\"").append(p.outlineLevel).append("\"");
            }
            if (p.collapsed != null && p.collapsed) {
                sb.append(" collapsed=\"true\"");
            }
            sb.append("/>");
        }
        sb.append("</cols>");
        return sb.toString();
    }

    private static boolean sameProps(ColProps a, ColProps b) {
        if (a == null || b == null) {
            return a == b;
        }
        return eq(a.width, b.width)
                && eq(a.customWidth, b.customWidth)
                && eq(a.hidden, b.hidden)
                && eq(a.outlineLevel, b.outlineLevel)
                && eq(a.collapsed, b.collapsed);
    }

    private static boolean eq(Object x, Object y) {
        return x == null ? y == null : x.equals(y);
    }

    private static String trimWidth(double w) {
        if (Math.rint(w) == w) {
            return String.valueOf((long) w);
        }
        return String.valueOf(w);
    }

    private static Integer intAttr(String attrs, String name) {
        Matcher m = Pattern.compile("\\b" + name + "=\"(-?\\d+)\"").matcher(attrs);
        return m.find() ? Integer.parseInt(m.group(1)) : null;
    }

    private static Double dblAttr(String attrs, String name) {
        Matcher m = Pattern.compile("\\b" + name + "=\"([0-9.]+)\"").matcher(attrs);
        return m.find() ? Double.parseDouble(m.group(1)) : null;
    }

    private static Boolean boolAttr(String attrs, String name) {
        Matcher m = Pattern.compile("\\b" + name + "=\"(true|false)\"").matcher(attrs);
        return m.find() ? Boolean.parseBoolean(m.group(1)) : null;
    }

    private static final class ColDef {
        int min;
        int max;
        ColProps props;
    }

    private static final class ColProps {
        Double width;
        Boolean customWidth;
        Boolean hidden;
        Integer outlineLevel;
        Boolean collapsed;
    }
}
