package com.pva.bottleneck;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 直接改 worksheet.xml：展开共享公式、清洗公式 OOXML（不经 POI 读回工作簿）。
 */
public final class BnWorksheetFormulaFixer {

    private static final Pattern SI_ATTR = Pattern.compile("\\ssi=\"(\\d+)\"");
    private static final Pattern REF_ATTR = Pattern.compile("\\sref=\"([^\"]+)\"");

    private BnWorksheetFormulaFixer() {
    }

    public static byte[] fix(byte[] xml) {
        return fix(xml, false);
    }

    /** 登记公式 zip 注入后：保留 {@code <v>}，仅展开共享公式等结构修复。 */
    public static byte[] fixInjected(byte[] xml) {
        return fix(xml, true);
    }

    /**
     * @param keepCachedValues true 时保留公式格的 {@code <v>} 缓存值
     *                         （投产需求计划导出要打开即见数，不能让 POI 吞掉缓存）
     */
    public static byte[] fix(byte[] xml, boolean keepCachedValues) {
        if (xml == null || xml.length == 0) {
            return xml;
        }
        String s = new String(xml, StandardCharsets.UTF_8);
        if (!s.contains("<f")) {
            return xml;
        }
        String stripped = keepCachedValues ? s : stripCachedValuesFromFormulaCells(s);
        if (!s.contains("si=\"")) {
            return stripped.equals(s) ? xml : stripped.getBytes(StandardCharsets.UTF_8);
        }
        Map<Integer, SharedMaster> masters = new HashMap<>();
        collectSharedMasters(stripped, masters);
        if (masters.isEmpty()) {
            return stripped.equals(s) ? xml : stripped.getBytes(StandardCharsets.UTF_8);
        }
        String fixed = rewriteFormulas(stripped, masters);
        if (!keepCachedValues) {
            fixed = stripCachedValuesFromFormulaCells(fixed);
        }
        return fixed.equals(s) ? xml : fixed.getBytes(StandardCharsets.UTF_8);
    }

    /** 公式格同时带 {@code <v>} 会导致 Excel 打开时删公式。 */
    private static String stripCachedValuesFromFormulaCells(String xml) {
        StringBuilder out = new StringBuilder(xml.length());
        int i = 0;
        while (i < xml.length()) {
            int cStart = xml.indexOf("<c ", i);
            if (cStart < 0) {
                out.append(xml.substring(i));
                break;
            }
            out.append(xml, i, cStart);
            int cEnd = xml.indexOf("</c>", cStart);
            if (cEnd < 0) {
                out.append(xml.substring(cStart));
                break;
            }
            String cellBlock = xml.substring(cStart, cEnd + 4);
            if (cellBlock.contains("<f") && cellBlock.contains("<v")) {
                cellBlock = stripTag(cellBlock, "v");
            }
            out.append(cellBlock);
            i = cEnd + 4;
        }
        return out.toString();
    }

    private static String stripTag(String cellBlock, String tag) {
        String open = "<" + tag;
        while (true) {
            int p = cellBlock.indexOf(open);
            if (p < 0) {
                return cellBlock;
            }
            if (p + open.length() < cellBlock.length() && cellBlock.charAt(p + open.length()) == '>') {
                int end = cellBlock.indexOf("</" + tag + ">", p);
                if (end < 0) {
                    return cellBlock;
                }
                cellBlock = cellBlock.substring(0, p) + cellBlock.substring(end + tag.length() + 3);
                continue;
            }
            if (cellBlock.regionMatches(p, open + "/>", 0, open.length() + 2)) {
                cellBlock = cellBlock.substring(0, p) + cellBlock.substring(p + open.length() + 2);
                continue;
            }
            int gt = cellBlock.indexOf('>', p);
            if (gt < 0) {
                return cellBlock;
            }
            if (cellBlock.charAt(gt - 1) == '/') {
                cellBlock = cellBlock.substring(0, p) + cellBlock.substring(gt + 1);
                continue;
            }
            int end = cellBlock.indexOf("</" + tag + ">", gt);
            if (end < 0) {
                return cellBlock;
            }
            cellBlock = cellBlock.substring(0, p) + cellBlock.substring(end + tag.length() + 3);
        }
    }

    private static void collectSharedMasters(String xml, Map<Integer, SharedMaster> masters) {
        int i = 0;
        while (i < xml.length()) {
            int cStart = xml.indexOf("<c ", i);
            if (cStart < 0) {
                break;
            }
            int cEnd = xml.indexOf("</c>", cStart);
            if (cEnd < 0) {
                break;
            }
            String cellBlock = xml.substring(cStart, cEnd + 4);
            String addr = cellAddress(cellBlock);
            int fStart = nextCellFormulaTag(cellBlock, 0);
            if (fStart >= 0 && addr != null) {
                ParsedFormula pf = parseFormulaTag(cellBlock, fStart);
                if (pf != null && pf.si >= 0 && pf.body != null && !pf.body.isEmpty()) {
                    int[] cr = BnFormulaRefShift.parseCell(addr);
                    masters.put(pf.si, new SharedMaster(pf.body, cr[0], cr[1]));
                }
            }
            i = cEnd + 4;
        }
    }

    private static String rewriteFormulas(String xml, Map<Integer, SharedMaster> masters) {
        StringBuilder out = new StringBuilder(xml.length() + 4096);
        int i = 0;
        while (i < xml.length()) {
            int cStart = xml.indexOf("<c ", i);
            if (cStart < 0) {
                out.append(xml.substring(i));
                break;
            }
            out.append(xml, i, cStart);
            int cEnd = xml.indexOf("</c>", cStart);
            if (cEnd < 0) {
                out.append(xml.substring(cStart));
                break;
            }
            String cellBlock = xml.substring(cStart, cEnd + 4);
            out.append(rewriteCellFormulas(cellBlock, masters));
            i = cEnd + 4;
        }
        return out.toString();
    }

    private static String rewriteCellFormulas(String cellBlock, Map<Integer, SharedMaster> masters) {
        int fStart = nextCellFormulaTag(cellBlock, 0);
        if (fStart < 0) {
            return cellBlock;
        }
        String addr = cellAddress(cellBlock);
        StringBuilder cell = new StringBuilder();
        cell.append(cellBlock, 0, fStart);
        int pos = fStart;
        while (pos < cellBlock.length()) {
            int tagStart = nextCellFormulaTag(cellBlock, pos);
            if (tagStart < 0) {
                cell.append(cellBlock.substring(pos));
                break;
            }
            if (tagStart > pos) {
                cell.append(cellBlock, pos, tagStart);
            }
            ParsedFormula pf = parseFormulaTag(cellBlock, tagStart);
            if (pf == null) {
                cell.append(cellBlock.substring(tagStart));
                break;
            }
            String body = pf.body;
            if ((body == null || body.isEmpty()) && pf.si >= 0) {
                SharedMaster master = masters.get(pf.si);
                if (master != null && addr != null) {
                    int[] cr = BnFormulaRefShift.parseCell(addr);
                    body = BnFormulaRefShift.shift(master.formula, cr[0] - master.col, cr[1] - master.row);
                }
            }
            if (body == null || body.isEmpty()) {
                body = "\"\"";
            }
            String encoded = BnOoxmlFormulaSanitizer.formatFormulaBodyForXmlStorage(body);
            cell.append(BnOoxmlFormulaSanitizer.formulaElementOpenTag(
                    addr != null ? addr : "A1", false, encoded));
            cell.append(encoded).append("</f>");
            pos = pf.endIndex;
        }
        return cell.toString();
    }

    private static String cellAddress(String cellBlock) {
        int r = cellBlock.indexOf("r=\"");
        if (r < 0) {
            return null;
        }
        int start = r + 3;
        int end = cellBlock.indexOf('"', start);
        return end > start ? cellBlock.substring(start, end) : null;
    }

    private static ParsedFormula parseFormulaTag(String xml, int fStart) {
        int gt = xml.indexOf('>', fStart);
        if (gt < 0) {
            return null;
        }
        String prefix = xml.substring(fStart, gt + 1);
        int si = -1;
        Matcher siM = SI_ATTR.matcher(prefix);
        if (siM.find()) {
            si = Integer.parseInt(siM.group(1));
        }
        if (prefix.endsWith("/>")) {
            return new ParsedFormula(si, null, gt + 1);
        }
        int fEnd = xml.indexOf("</f>", gt + 1);
        if (fEnd < 0) {
            return null;
        }
        String body = xml.substring(gt + 1, fEnd);
        return new ParsedFormula(si, body, fEnd + 4);
    }

    static int nextCellFormulaTag(String s, int from) {
        int idx = from;
        while (idx < s.length()) {
            int p = s.indexOf("<f", idx);
            if (p < 0) {
                return -1;
            }
            if (p + 2 < s.length() && s.charAt(p + 2) == 'o') {
                idx = p + 2;
                continue;
            }
            if (p + 2 >= s.length()) {
                return p;
            }
            char c = s.charAt(p + 2);
            if (c == '>' || c == ' ' || c == '/' || c == '\t' || c == '\n' || c == '\r') {
                return p;
            }
            idx = p + 2;
        }
        return -1;
    }

    private static final class SharedMaster {
        final String formula;
        final int col;
        final int row;

        SharedMaster(String formula, int col, int row) {
            this.formula = formula;
            this.col = col;
            this.row = row;
        }
    }

    private static final class ParsedFormula {
        final int si;
        final String body;
        final int endIndex;

        ParsedFormula(int si, String body, int endIndex) {
            this.si = si;
            this.body = body;
            this.endIndex = endIndex;
        }
    }
}
