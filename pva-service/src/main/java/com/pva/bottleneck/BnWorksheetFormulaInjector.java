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
            String addr = entry.cellAddr();
            String body = BnOoxmlFormulaSanitizer.formatFormulaBodyForXmlStorage(entry.formula);
            String fOpen = BnOoxmlFormulaSanitizer.formulaElementOpenTag(addr, entry.arrayFormula, body);
            fTags.put(addr, fOpen + body + "</f>");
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
                String open = withFormulaCellAttrs(openTag.substring(0, openTag.length() - 2) + ">", false);
                out.append(open).append(fTag).append(formulaCachedValue()).append("</c>");
                i = tagEnd + 1;
                continue;
            }
            int cEnd = s.indexOf("</c>", tagEnd);
            if (cEnd < 0) {
                out.append(s.substring(cStart));
                break;
            }
            String rawInner = s.substring(tagEnd + 1, cEnd);
            String cached = existingCachedValue(rawInner);
            boolean stringResult = hasInlineString(rawInner) || openTag.contains(" t=\"str\"");
            String inner = stripTag(stripTag(stripTag(rawInner, "f"), "v"), "is");
            out.append(withFormulaCellAttrs(openTag, stringResult))
                    .append(fTag)
                    .append(cached)
                    .append(inner)
                    .append("</c>");
            i = cEnd + 4;
        }
        if (fTags.isEmpty()) {
            return changed ? out.toString().getBytes(StandardCharsets.UTF_8) : xml;
        }
        String base = changed ? out.toString() : s;
        return appendMissingCells(base, fTags).getBytes(StandardCharsets.UTF_8);
    }

    /** 公式格缓存值：Excel 打开会按此值先显示，重算后覆盖。 */
    private static String formulaCachedValue() {
        return "<v>0</v>";
    }

    /** 投产计划等格子若已写入真实值，注入公式时保留该缓存，不改成 0。 */
    private static String existingCachedValue(String inner) {
        if (inner == null || inner.isEmpty()) {
            return formulaCachedValue();
        }
        int vStart = inner.indexOf("<v>");
        if (vStart >= 0) {
            int vEnd = inner.indexOf("</v>", vStart);
            if (vEnd > vStart) {
                return inner.substring(vStart, vEnd + 4);
            }
        }
        int isStart = inner.indexOf("<is>");
        if (isStart >= 0) {
            int isEnd = inner.indexOf("</is>", isStart);
            if (isEnd > isStart) {
                // 公式格字符串缓存必须是 t="str" + <v>文本</v>，不能保留内联 <is>。
                String is = inner.substring(isStart + 4, isEnd);
                StringBuilder text = new StringBuilder();
                int p = 0;
                while (true) {
                    int tStart = is.indexOf("<t", p);
                    if (tStart < 0) {
                        break;
                    }
                    int gt = is.indexOf('>', tStart);
                    if (gt < 0) {
                        break;
                    }
                    int tEnd = is.indexOf("</t>", gt + 1);
                    if (tEnd < 0) {
                        break;
                    }
                    text.append(is, gt + 1, tEnd);
                    p = tEnd + 4;
                }
                return "<v>" + text + "</v>";
            }
        }
        return formulaCachedValue();
    }

    private static boolean hasInlineString(String inner) {
        return inner != null && inner.contains("<is>");
    }

    /**
     * 公式格开标签：去掉 {@code cm="1"}（表级富数据指针，POI 写出后无对应 metadata 会触发修复）。
     *
     * <p>字符串缓存必须是 {@code t="str"}；数值/布尔/错误缓存不能留 {@code inlineStr}。
     * 否则 Excel 会把整张 sheet 当损坏内容修复。</p>
     */
    private static String withFormulaCellAttrs(String openTag) {
        return withFormulaCellAttrs(openTag, false);
    }

    private static String withFormulaCellAttrs(String openTag, boolean stringResult) {
        if (openTag == null) {
            return null;
        }
        String tag = openTag.replace(" cm=\"1\"", "");
        if (stringResult) {
            if (tag.matches("<c\\b[^>]*\\bt=\"[^\"]*\"[^>]*>")) {
                tag = tag.replaceFirst("\\s+t=\"[^\"]*\"", " t=\"str\"");
            } else {
                tag = tag.replaceFirst("<c\\b", "<c t=\"str\"");
            }
            return tag;
        }
        if (tag.contains(" t=\"inlineStr\"") || tag.contains(" t=\"str\"")) {
            tag = tag.replace(" t=\"inlineStr\"", " t=\"n\"")
                    .replace(" t=\"str\"", " t=\"n\"");
        }
        return tag;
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
        Map<Integer, Integer> rowClose = buildRowCloseIndex(xml);
        int extra = fTags.size() * 96;
        List<RowInsert> inserts = new ArrayList<>();
        StringBuilder newRows = new StringBuilder(extra);
        for (Map.Entry<Integer, List<String>> rowEntry : byRow.entrySet()) {
            int rowNum = rowEntry.getKey();
            StringBuilder cells = new StringBuilder(rowEntry.getValue().size() * 64);
                for (String addr : rowEntry.getValue()) {
                    cells.append(withFormulaCellAttrs("<c r=\"" + addr + "\">"))
                            .append(fTags.get(addr))
                            .append(formulaCachedValue())
                            .append("</c>");
                }
            Integer closePos = rowClose.get(rowNum);
            if (closePos != null) {
                inserts.add(new RowInsert(closePos, cells.toString()));
                continue;
            }
            newRows.append("<row r=\"").append(rowNum).append("\">").append(cells).append("</row>");
        }
        String base = xml;
        if (!inserts.isEmpty()) {
            inserts.sort(Comparator.comparingInt(a -> a.pos));
            StringBuilder out = new StringBuilder(xml.length() + extra);
            int prev = 0;
            for (RowInsert ins : inserts) {
                out.append(xml, prev, ins.pos);
                out.append(ins.cells);
                prev = ins.pos;
            }
            out.append(xml, prev, xml.length());
            base = out.toString();
        }
        if (newRows.length() == 0) {
            return base;
        }
        int end = base.lastIndexOf("</sheetData>");
        if (end < 0) {
            return base;
        }
        return base.substring(0, end) + newRows + base.substring(end);
    }

    /** 单次扫描 {@code <row r="n">…</row>}，得到各行行号在 {@code </row>} 前的插入点。 */
    private static Map<Integer, Integer> buildRowCloseIndex(String xml) {
        Map<Integer, Integer> map = new HashMap<>();
        Matcher m = ROW_OPEN.matcher(xml);
        while (m.find()) {
            int rowNum = Integer.parseInt(m.group(1));
            int close = xml.indexOf("</row>", m.end());
            if (close >= 0) {
                map.put(rowNum, close);
            }
        }
        return map;
    }

    private static final class RowInsert {
        final int pos;
        final String cells;

        RowInsert(int pos, String cells) {
            this.pos = pos;
            this.cells = cells;
        }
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

}
