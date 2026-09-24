package com.pva.bottleneck;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 把登记公式直写进 worksheet.xml 的 {@code <c>} 节点（单次扫描，避免 O(公式数×XML大小)）。 */
final class BnWorksheetFormulaInjector {

    private static final Pattern ROW_OPEN = Pattern.compile("<row\\b[^>]*\\br=\"(\\d+)\"[^>]*>");

    private BnWorksheetFormulaInjector() {
    }

    static byte[] inject(byte[] xml, List<BnFormulaRegistry.Entry> formulas) {
        if (xml == null || xml.length == 0 || formulas == null || formulas.isEmpty()) {
            return xml;
        }
        Map<String, String> fTags = new HashMap<>(formulas.size() * 2);
        for (BnFormulaRegistry.Entry entry : formulas) {
            String prepared = BnOoxmlFormulaSanitizer.prepareForStorage(entry.formula);
            String addr = entry.cellAddr();
            String fOpen = entry.arrayFormula
                    ? "<f t=\"array\" ref=\"" + addr + "\">"
                    : "<f t=\"normal\">";
            fTags.put(addr, fOpen + escapeXml(prepared) + "</f>");
        }
        String s = new String(xml, StandardCharsets.UTF_8);
        StringBuilder out = new StringBuilder(s.length() + formulas.size() * 128);
        int i = 0;
        boolean changed = false;
        while (i < s.length()) {
            int cStart = s.indexOf("<c ", i);
            if (cStart < 0) {
                out.append(s.substring(i));
                break;
            }
            out.append(s, i, cStart);
            int tagEnd = s.indexOf('>', cStart);
            if (tagEnd < 0) {
                out.append(s.substring(cStart));
                break;
            }
            String openTag = s.substring(cStart, tagEnd + 1);
            String addr = cellAddress(openTag);
            String fTag = addr == null ? null : fTags.get(addr);
            if (fTag == null) {
                int cEnd = s.indexOf("</c>", tagEnd);
                if (cEnd < 0) {
                    out.append(s.substring(cStart));
                    break;
                }
                out.append(s, cStart, cEnd + 4);
                i = cEnd + 4;
                continue;
            }
            fTags.remove(addr);
            changed = true;
            if (openTag.endsWith("/>")) {
                out.append(openTag, 0, openTag.length() - 2).append('>').append(fTag).append("</c>");
                i = tagEnd + 1;
                continue;
            }
            int cEnd = s.indexOf("</c>", tagEnd);
            if (cEnd < 0) {
                out.append(s.substring(cStart));
                break;
            }
            String inner = stripTag(stripTag(s.substring(tagEnd + 1, cEnd), "f"), "v");
            out.append(openTag).append(fTag).append(inner).append("</c>");
            i = cEnd + 4;
        }
        if (fTags.isEmpty()) {
            return changed ? out.toString().getBytes(StandardCharsets.UTF_8) : xml;
        }
        String base = changed ? out.toString() : s;
        return appendMissingCells(base, fTags).getBytes(StandardCharsets.UTF_8);
    }

    /** SXSSF flush 后占位格可能不在 XML 中，在对应 {@code <row>} 或 sheetData 末尾补写公式格。 */
    private static String appendMissingCells(String xml, Map<String, String> fTags) {
        Map<Integer, List<String>> byRow = new TreeMap<>();
        for (String addr : fTags.keySet()) {
            byRow.computeIfAbsent(parseRow(addr), k -> new ArrayList<>()).add(addr);
        }
        for (List<String> addrs : byRow.values()) {
            addrs.sort(Comparator.comparingInt(BnWorksheetFormulaInjector::parseCol));
        }
        int sheetDataEnd = xml.lastIndexOf("</sheetData>");
        if (sheetDataEnd < 0) {
            return xml;
        }
        StringBuilder inserted = new StringBuilder();
        for (Map.Entry<Integer, List<String>> rowEntry : byRow.entrySet()) {
            int rowNum = rowEntry.getKey();
            int rowClose = findRowClose(xml, rowNum);
            if (rowClose >= 0) {
                StringBuilder cells = new StringBuilder();
                for (String addr : rowEntry.getValue()) {
                    cells.append("<c r=\"").append(addr).append("\">")
                            .append(fTags.get(addr)).append("</c>");
                }
                xml = xml.substring(0, rowClose) + cells + xml.substring(rowClose);
                continue;
            }
            inserted.append("<row r=\"").append(rowNum).append("\">");
            for (String addr : rowEntry.getValue()) {
                inserted.append("<c r=\"").append(addr).append("\">")
                        .append(fTags.get(addr)).append("</c>");
            }
            inserted.append("</row>");
        }
        if (inserted.length() == 0) {
            return xml;
        }
        return xml.substring(0, sheetDataEnd) + inserted + xml.substring(sheetDataEnd);
    }

    private static int findRowClose(String xml, int rowNum) {
        Matcher m = ROW_OPEN.matcher(xml);
        while (m.find()) {
            if (Integer.parseInt(m.group(1)) != rowNum) {
                continue;
            }
            int close = xml.indexOf("</row>", m.end());
            return close < 0 ? -1 : close;
        }
        return -1;
    }

    private static int parseRow(String addr) {
        int i = 0;
        while (i < addr.length() && Character.isLetter(addr.charAt(i))) {
            i++;
        }
        return Integer.parseInt(addr.substring(i));
    }

    private static int parseCol(String addr) {
        int col = 0;
        for (int i = 0; i < addr.length() && Character.isLetter(addr.charAt(i)); i++) {
            col = col * 26 + (addr.charAt(i) - 'A' + 1);
        }
        return col;
    }

    private static String cellAddress(String openTag) {
        int r = openTag.indexOf("r=\"");
        if (r < 0) {
            return null;
        }
        int start = r + 3;
        int end = openTag.indexOf('"', start);
        return end > start ? openTag.substring(start, end) : null;
    }

    private static String stripTag(String inner, String tag) {
        String open = "<" + tag;
        while (true) {
            int p = inner.indexOf(open);
            if (p < 0) {
                return inner;
            }
            if (p + open.length() < inner.length() && inner.charAt(p + open.length()) == '>') {
                int end = inner.indexOf("</" + tag + ">", p);
                if (end < 0) {
                    return inner;
                }
                inner = inner.substring(0, p) + inner.substring(end + tag.length() + 3);
                continue;
            }
            if (inner.regionMatches(p, open + "/>", 0, open.length() + 2)) {
                inner = inner.substring(0, p) + inner.substring(p + open.length() + 2);
                continue;
            }
            int gt = inner.indexOf('>', p);
            if (gt < 0) {
                return inner;
            }
            if (inner.charAt(gt - 1) == '/') {
                inner = inner.substring(0, p) + inner.substring(gt + 1);
                continue;
            }
            int end = inner.indexOf("</" + tag + ">", gt);
            if (end < 0) {
                return inner;
            }
            inner = inner.substring(0, p) + inner.substring(end + tag.length() + 3);
        }
    }

    private static String escapeXml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;");
    }
}
