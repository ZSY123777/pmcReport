package com.pva.proddemand;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 导出 xlsx 收尾：在 worksheet XML 上写出列大纲。
 * POI {@code groupColumn} 打开后经常没有「+」，这里按 Excel 认识的 OOXML 写 hidden + outlineLevel。
 */
final class PpExportWeekOutline {

    private static final Logger log = LoggerFactory.getLogger(PpExportWeekOutline.class);
    private static final int HEADER_ROW = PpPlanSheetRows.HEADER_ROW_1;
    private static final Pattern SHEET_PR_EMPTY = Pattern.compile("<sheetPr\\b([^>]*?)/>");
    private static final Pattern SHEET_PR_OPEN = Pattern.compile("<sheetPr\\b([^>]*?)>");
    private static final Pattern OUTLINE_PR_TAG = Pattern.compile("<outlinePr\\b[^>]*?/?>");
    private static final Pattern SHEET_FORMAT_EMPTY = Pattern.compile("<sheetFormatPr\\b([^>]*?)/>");
    private static final Pattern SHEET_FORMAT_OPEN = Pattern.compile("<sheetFormatPr\\b([^>]*)>");
    private static final Pattern SHEET_NAME_RID = Pattern.compile(
            "<sheet\\b([^>]*?)/>");
    private static final Pattern NAME_ATTR = Pattern.compile("name=\"([^\"]+)\"");
    private static final Pattern RID_ATTR = Pattern.compile("r:id=\"([^\"]+)\"");
    private static final Pattern REL = Pattern.compile(
            "<Relationship\\b([^>]*?)/>");
    private static final Pattern ID_ATTR = Pattern.compile("Id=\"([^\"]+)\"");
    private static final Pattern TARGET_ATTR = Pattern.compile("Target=\"([^\"]+)\"");
    private static final Pattern COLS_BLOCK = Pattern.compile("<cols>(.*?)</cols>", Pattern.DOTALL);
    private static final Pattern COL_TAG = Pattern.compile("<col\\b([^>/]*)/>");
    private static final Pattern ROW_BLOCK = Pattern.compile(
            "<row\\b[^>]*r=\"" + HEADER_ROW + "\"[^>]*>(.*?)</row>", Pattern.DOTALL);
    private static final Pattern CELL = Pattern.compile(
            "<c\\b([^>]*?)>(.*?)</c>", Pattern.DOTALL);
    private static final Pattern CELL_REF = Pattern.compile("r=\"([A-Z]+)" + HEADER_ROW + "\"");
    private static final Pattern CELL_T = Pattern.compile("t=\"([^\"]+)\"");
    private static final Pattern V_TAG = Pattern.compile("<v>([^<]*)</v>");
    private static final Pattern T_TAG = Pattern.compile("<t[^>]*>([^<]*)</t>");
    private static final Pattern SI = Pattern.compile("<si>(.*?)</si>", Pattern.DOTALL);

    private PpExportWeekOutline() {
    }

    static int countCollapsedTargets(byte[] xlsx) throws java.io.IOException {
        if (xlsx == null) {
            return 0;
        }
        Map<String, byte[]> zip = new LinkedHashMap<>();
        try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(new ByteArrayInputStream(xlsx))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                zip.put(entry.getName(), zis.readAllBytes());
            }
        }
        int n = 0;
        for (SheetPath sheet : listedSheets(zip)) {
            if (!isTargetSheet(sheet.name)) {
                continue;
            }
            byte[] xml = zip.get(sheet.path);
            if (xml == null) {
                continue;
            }
            String s = new String(xml, StandardCharsets.UTF_8);
            if (s.contains("outlineLevel=\"1\"") && s.contains("hidden=\"1\"")) {
                n++;
            }
        }
        return n;
    }

    static void apply(Map<String, byte[]> zip) {
        apply(zip, PpWeekWindow.editableFrom(PpWeekWindow.today()));
    }

    /** 与页面一致：按版本周界折叠历史周列（W1/W2 不折叠）。 */
    static void applyForVersion(Map<String, byte[]> zip, String versionNo) {
        if (zip == null || zip.isEmpty()) {
            return;
        }
        if (versionNo == null || versionNo.isBlank()) {
            apply(zip, PpWeekWindow.editableFrom(PpWeekWindow.today()));
            return;
        }
        PpVersionPeriodLayout.Context ctx = PpVersionPeriodLayout.fromVersion(versionNo);
        if (!ctx.periodFoldEnabled()) {
            return;
        }
        // 与页面 periodFoldCutMs 一致：取「今天」的可填起点，不是版本日，否则边界会差一周。
        LocalDate keepFrom = PpWeekWindow.editableFrom(PpWeekWindow.today());
        if (keepFrom == null) {
            keepFrom = ctx.periodFoldFrom();
        }
        if (keepFrom == null) {
            return;
        }
        apply(zip, keepFrom, ctx.periodFoldEnabled());
    }

    static void apply(Map<String, byte[]> zip, LocalDate keepFrom) {
        apply(zip, keepFrom, true);
    }

    /**
     * @param foldWeeks false 时只清掉旧大纲，不折叠（W1/W2 页面本来就不折叠）。
     */
    static void apply(Map<String, byte[]> zip, LocalDate keepFrom, boolean foldWeeks) {
        if (zip == null || zip.isEmpty() || keepFrom == null) {
            return;
        }
        List<String> shared = parseSharedStrings(zip.get("xl/sharedStrings.xml"));
        for (SheetPath sheet : listedSheets(zip)) {
            if (!isTargetSheet(sheet.name)) {
                continue;
            }
            byte[] xml = zip.get(sheet.path);
            if (xml == null) {
                continue;
            }
            String s = new String(xml, StandardCharsets.UTF_8);
            if (!foldWeeks) {
                zip.put(sheet.path, clearOutline(s).getBytes(StandardCharsets.UTF_8));
                continue;
            }
            Range range = plan(s, shared, keepFrom);
            if (range == null) {
                log.info("pp export week outline skip {} keepFrom={} dates={}", sheet.name, keepFrom,
                        headerDates(s, shared).size());
                continue;
            }
            byte[] patched = rewrite(s, range, 0);
            zip.put(sheet.path, patched);
            log.info("pp export week outline {} hideCols={}..{} keepCol={} keepFrom={}",
                    sheet.name, range.fromCol1, range.toCol1, range.keepCol1, keepFrom);
        }
    }

    static byte[] patchSheet(byte[] xml, List<String> shared, LocalDate keepFrom) {
        if (xml == null || xml.length == 0 || keepFrom == null) {
            return xml;
        }
        String s = new String(xml, StandardCharsets.UTF_8);
        Range range = plan(s, shared, keepFrom);
        if (range == null) {
            return xml;
        }
        return rewrite(s, range, 0);
    }

    private static byte[] rewrite(String s, Range range, int helperKeepCol1) {
        String out = ensureOutlinePr(s);
        out = ensureOutlineLevelCol(out);
        out = rewriteCols(out, range.fromCol1, range.toCol1, range.keepCol1, helperKeepCol1);
        return out.getBytes(StandardCharsets.UTF_8);
    }

    /** 清掉模版自带的列大纲（W1/W2 页面不折叠，导出也不该有「+」）。 */
    static String clearOutline(String xml) {
        if (xml == null || !xml.contains("<cols>")) {
            return xml;
        }
        Matcher block = COLS_BLOCK.matcher(xml);
        if (!block.find()) {
            return xml;
        }
        String inner = block.group(1)
                .replaceAll("\\s+outlineLevel=\"\\d+\"", "")
                .replaceAll("\\s+collapsed=\"1\"", "");
        String rebuilt = "<cols>" + inner + "</cols>";
        return COLS_BLOCK.matcher(xml).replaceFirst(Matcher.quoteReplacement(rebuilt));
    }

    static Range plan(String sheetXml, List<String> shared, LocalDate keepFrom) {
        Map<Integer, LocalDate> dates = headerDates(sheetXml, shared);
        if (dates.isEmpty() || keepFrom == null) {
            return null;
        }
        int firstDate = -1;
        int firstKeep = -1;
        List<Integer> cols = new ArrayList<>(dates.keySet());
        cols.sort(Integer::compareTo);
        for (int col1 : cols) {
            LocalDate d = dates.get(col1);
            if (d == null) {
                continue;
            }
            if (firstDate < 0) {
                firstDate = col1;
            }
            if (!d.isBefore(keepFrom) && firstKeep < 0) {
                firstKeep = col1;
            }
        }
        if (firstDate < 0 || firstKeep <= firstDate) {
            return null;
        }
        return new Range(firstDate, firstKeep - 1, firstKeep);
    }

    static Map<Integer, LocalDate> headerDates(String sheetXml, List<String> shared) {
        Map<Integer, LocalDate> out = new LinkedHashMap<>();
        Matcher row = ROW_BLOCK.matcher(sheetXml);
        if (!row.find()) {
            return out;
        }
        Matcher cell = CELL.matcher(row.group(1));
        while (cell.find()) {
            Matcher ref = CELL_REF.matcher(cell.group(1));
            if (!ref.find()) {
                continue;
            }
            int col1 = colIndex(ref.group(1));
            if (col1 <= 0) {
                continue;
            }
            LocalDate d = parseCellDate(cell.group(1), cell.group(2), shared);
            if (d != null) {
                out.put(col1, d);
            }
        }
        return out;
    }

    private static LocalDate parseCellDate(String attrs, String inner, List<String> shared) {
        Matcher t = CELL_T.matcher(attrs);
        String type = t.find() ? t.group(1) : "";
        String text;
        if ("s".equals(type)) {
            Matcher v = V_TAG.matcher(inner);
            if (!v.find() || shared == null) {
                return null;
            }
            int idx;
            try {
                idx = Integer.parseInt(v.group(1).trim());
            } catch (NumberFormatException ex) {
                return null;
            }
            text = idx >= 0 && idx < shared.size() ? shared.get(idx) : "";
        } else if ("inlineStr".equals(type) || inner.contains("<is>")) {
            text = joinT(inner);
        } else if ("str".equals(type)) {
            Matcher v = V_TAG.matcher(inner);
            text = v.find() ? v.group(1) : "";
        } else if ("d".equals(type)) {
            Matcher v = V_TAG.matcher(inner);
            String raw = v.find() ? v.group(1).trim() : "";
            if (raw.length() >= 10) {
                return anchorOrNull(PpSummaryFormulas.parseLooseDate(raw.substring(0, 10), null));
            }
            text = raw;
        } else {
            Matcher v = V_TAG.matcher(inner);
            if (!v.find()) {
                return null;
            }
            String raw = v.group(1).trim();
            try {
                double n = Double.parseDouble(raw);
                if (n >= 20000 && n <= 80000) {
                    LocalDate d = LocalDate.of(1899, 12, 30).plusDays((long) n);
                    return isWeekAnchorDay(d) ? d : null;
                }
            } catch (NumberFormatException ignored) {
                // fall through
            }
            text = raw;
        }
        return anchorOrNull(PpSummaryFormulas.parseLooseDate(text == null ? "" : text.replace("//", "/"), null));
    }

    private static LocalDate anchorOrNull(LocalDate d) {
        return isWeekAnchorDay(d) ? d : null;
    }

    private static boolean isWeekAnchorDay(LocalDate d) {
        if (d == null) {
            return false;
        }
        int dom = d.getDayOfMonth();
        return dom == 1 || dom == 8 || dom == 15 || dom == 22;
    }

    private static List<String> parseSharedStrings(byte[] xml) {
        List<String> out = new ArrayList<>();
        if (xml == null || xml.length == 0) {
            return out;
        }
        Matcher si = SI.matcher(new String(xml, StandardCharsets.UTF_8));
        while (si.find()) {
            out.add(joinT(si.group(1)));
        }
        return out;
    }

    private static String joinT(String xml) {
        if (xml == null || xml.isEmpty()) {
            return "";
        }
        Matcher t = T_TAG.matcher(xml);
        StringBuilder sb = new StringBuilder();
        while (t.find()) {
            sb.append(t.group(1));
        }
        return sb.toString();
    }

    private static List<SheetPath> listedSheets(Map<String, byte[]> zip) {
        List<SheetPath> out = new ArrayList<>();
        byte[] wb = zip.get("xl/workbook.xml");
        byte[] rels = zip.get("xl/_rels/workbook.xml.rels");
        if (wb == null || rels == null) {
            return out;
        }
        String relXml = new String(rels, StandardCharsets.UTF_8);
        Matcher sheet = SHEET_NAME_RID.matcher(new String(wb, StandardCharsets.UTF_8));
        while (sheet.find()) {
            String attrs = sheet.group(1);
            Matcher name = NAME_ATTR.matcher(attrs);
            Matcher rid = RID_ATTR.matcher(attrs);
            if (!name.find() || !rid.find()) {
                continue;
            }
            String path = relTarget(relXml, rid.group(1));
            if (path != null) {
                out.add(new SheetPath(name.group(1), path));
            }
        }
        return out;
    }

    private static String relTarget(String rels, String rid) {
        Matcher m = REL.matcher(rels);
        while (m.find()) {
            String attrs = m.group(1);
            Matcher id = ID_ATTR.matcher(attrs);
            Matcher target = TARGET_ATTR.matcher(attrs);
            if (!id.find() || !target.find()) {
                continue;
            }
            if (!rid.equals(id.group(1))) {
                continue;
            }
            String t = target.group(1);
            if (t.startsWith("/")) {
                return t.substring(1);
            }
            if (t.startsWith("xl/")) {
                return t;
            }
            return "xl/" + t;
        }
        return null;
    }

    private static boolean isTargetSheet(String name) {
        if (name == null) {
            return false;
        }
        if (name.contains("\u826f\u7387")) {
            return true;
        }
        return isDetailFillSheet(name);
    }

    private static boolean isDetailFillSheet(String name) {
        return name != null && name.contains("\u6295\u4ea7\u660e\u7ec6");
    }

    private static String ensureOutlinePr(String xml) {
        String tag = "<outlinePr summaryRight=\"1\" applyStyles=\"0\"/>";
        if (OUTLINE_PR_TAG.matcher(xml).find()) {
            return OUTLINE_PR_TAG.matcher(xml).replaceFirst(Matcher.quoteReplacement(tag));
        }
        Matcher empty = SHEET_PR_EMPTY.matcher(xml);
        if (empty.find()) {
            return empty.replaceFirst("<sheetPr$1>" + Matcher.quoteReplacement(tag) + "</sheetPr>");
        }
        Matcher open = SHEET_PR_OPEN.matcher(xml);
        if (open.find()) {
            // tabColor 必须在 outlinePr 前面，否则 Excel 整表判定 XML 错误并换成空白表。
            return xml.replaceFirst("</sheetPr>", Matcher.quoteReplacement(tag) + "</sheetPr>");
        }
        return xml.replaceFirst("(<worksheet\\b[^>]*>)",
                "$1<sheetPr>" + Matcher.quoteReplacement(tag) + "</sheetPr>");
    }

    private static String ensureOutlineLevelCol(String xml) {
        if (xml.contains("outlineLevelCol=\"")) {
            return xml.replaceAll("outlineLevelCol=\"0\"", "outlineLevelCol=\"1\"");
        }
        Matcher fmt = SHEET_FORMAT_EMPTY.matcher(xml);
        if (fmt.find()) {
            return fmt.replaceFirst("<sheetFormatPr$1 outlineLevelCol=\"1\"/>");
        }
        Matcher fmtOpen = SHEET_FORMAT_OPEN.matcher(xml);
        if (fmtOpen.find()) {
            return fmtOpen.replaceFirst("<sheetFormatPr$1 outlineLevelCol=\"1\">");
        }
        Matcher sheetPr = Pattern.compile("<sheetPr\\b[\\s\\S]*?</sheetPr>|<sheetPr\\b[^>]*/>").matcher(xml);
        if (sheetPr.find()) {
            int end = sheetPr.end();
            return xml.substring(0, end)
                    + "<sheetFormatPr defaultRowHeight=\"15\" outlineLevelCol=\"1\"/>"
                    + xml.substring(end);
        }
        return xml.replaceFirst("(<worksheet\\b[^>]*>)",
                "$1<sheetFormatPr defaultRowHeight=\"15\" outlineLevelCol=\"1\"/>");
    }

    private static String rewriteCols(String xml, int fromCol1, int toCol1, int keepCol1, int helperKeepCol1) {
        Matcher block = COLS_BLOCK.matcher(xml);
        String inner = block.find() ? block.group(1) : "";
        int max = Math.max(Math.max(keepCol1, toCol1), helperKeepCol1);
        Matcher scan = COL_TAG.matcher(inner);
        while (scan.find()) {
            Integer mx = intAttr(scan.group(1), "max");
            if (mx != null) {
                max = Math.max(max, mx);
            }
        }
        ColProps[] cols = new ColProps[max + 1];
        Matcher tag = COL_TAG.matcher(inner);
        while (tag.find()) {
            applyExisting(cols, tag.group(1), max);
        }
        for (int c = 1; c <= max; c++) {
            if (cols[c] == null) {
                continue;
            }
            ColProps clear = copy(cols[c]);
            clear.outlineLevel = null;
            clear.collapsed = false;
            cols[c] = clear;
        }
        // 折叠区间必须在最后确认：先放开左侧非折叠列，再隐藏折叠列，
        // 否则「保持可见」的循环会把刚隐藏的周列又显示出来（表现为折叠自动展开）。
        ColProps keep = copy(cols[keepCol1]);
        keep.collapsed = true;
        keep.hidden = false;
        keep.outlineLevel = null;
        cols[keepCol1] = keep;
        for (int c = 1; c < fromCol1; c++) {
            ColProps vis = copy(cols[c]);
            vis.hidden = false;
            vis.collapsed = false;
            vis.outlineLevel = null;
            cols[c] = vis;
        }
        for (int c = fromCol1; c <= toCol1; c++) {
            ColProps p = copy(cols[c]);
            p.hidden = true;
            p.outlineLevel = 1;
            p.collapsed = false;
            cols[c] = p;
        }
        if (helperKeepCol1 > 0) {
            for (int c = 1; c <= helperKeepCol1; c++) {
                ColProps hide = copy(cols[c]);
                hide.hidden = true;
                hide.outlineLevel = null;
                hide.collapsed = false;
                cols[c] = hide;
            }
        }
        String rebuilt = buildCols(cols, max);
        Matcher replace = COLS_BLOCK.matcher(xml);
        if (replace.find()) {
            return replace.replaceFirst(Matcher.quoteReplacement(rebuilt));
        }
        Matcher after = Pattern.compile(
                "<sheetFormatPr\\b[^>]*/>|<sheetFormatPr\\b[\\s\\S]*?</sheetFormatPr>|<sheetPr\\b[\\s\\S]*?</sheetPr>|<sheetPr\\b[^>]*/>")
                .matcher(xml);
        if (after.find()) {
            int end = after.end();
            return xml.substring(0, end) + rebuilt + xml.substring(end);
        }
        return xml.replaceFirst("(<worksheet\\b[^>]*>)", "$1" + rebuilt);
    }

    private static void applyExisting(ColProps[] cols, String attrs, int max) {
        Integer min = intAttr(attrs, "min");
        Integer mx = intAttr(attrs, "max");
        if (min == null || mx == null || min <= 0 || mx < min) {
            return;
        }
        ColProps p = new ColProps();
        p.width = dblAttr(attrs, "width");
        p.customWidth = boolish(attrs, "customWidth");
        p.hidden = boolish(attrs, "hidden");
        p.outlineLevel = intAttr(attrs, "outlineLevel");
        p.collapsed = boolish(attrs, "collapsed");
        p.style = intAttr(attrs, "style");
        p.bestFit = boolish(attrs, "bestFit");
        int hi = Math.min(mx, max);
        for (int c = min; c <= hi; c++) {
            cols[c] = copy(p);
        }
    }

    private static ColProps copy(ColProps src) {
        ColProps p = new ColProps();
        if (src == null) {
            return p;
        }
        p.width = src.width;
        p.customWidth = src.customWidth;
        p.hidden = src.hidden;
        p.outlineLevel = src.outlineLevel;
        p.collapsed = src.collapsed;
        p.style = src.style;
        p.bestFit = src.bestFit;
        return p;
    }

    private static String buildCols(ColProps[] cols, int maxCol) {
        StringBuilder sb = new StringBuilder(2048);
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
            while (c <= maxCol && same(cols[c], p)) {
                c++;
            }
            sb.append("<col min=\"").append(start).append("\" max=\"").append(c - 1).append("\"");
            if (p.width != null) {
                sb.append(" width=\"").append(p.width).append("\"");
            }
            if (p.style != null) {
                sb.append(" style=\"").append(p.style).append("\"");
            }
            if (Boolean.TRUE.equals(p.customWidth)) {
                sb.append(" customWidth=\"1\"");
            }
            if (Boolean.TRUE.equals(p.bestFit)) {
                sb.append(" bestFit=\"1\"");
            }
            if (Boolean.TRUE.equals(p.hidden)) {
                sb.append(" hidden=\"1\"");
            }
            if (p.outlineLevel != null && p.outlineLevel > 0) {
                sb.append(" outlineLevel=\"").append(p.outlineLevel).append("\"");
            }
            if (Boolean.TRUE.equals(p.collapsed)) {
                sb.append(" collapsed=\"1\"");
            }
            sb.append("/>");
        }
        sb.append("</cols>");
        return sb.toString();
    }

    private static boolean same(ColProps a, ColProps b) {
        if (a == null || b == null) {
            return a == b;
        }
        return eq(a.width, b.width) && eq(a.customWidth, b.customWidth) && eq(a.hidden, b.hidden)
                && eq(a.outlineLevel, b.outlineLevel) && eq(a.collapsed, b.collapsed)
                && eq(a.style, b.style) && eq(a.bestFit, b.bestFit);
    }

    private static boolean eq(Object x, Object y) {
        return x == null ? y == null : x.equals(y);
    }

    private static Integer intAttr(String attrs, String name) {
        Matcher m = Pattern.compile("\\b" + name + "=\"(-?\\d+)\"").matcher(attrs);
        return m.find() ? Integer.parseInt(m.group(1)) : null;
    }

    private static Double dblAttr(String attrs, String name) {
        Matcher m = Pattern.compile("\\b" + name + "=\"([0-9.]+)\"").matcher(attrs);
        return m.find() ? Double.parseDouble(m.group(1)) : null;
    }

    private static Boolean boolish(String attrs, String name) {
        Matcher m = Pattern.compile("\\b" + name + "=\"(true|false|1|0)\"").matcher(attrs);
        if (!m.find()) {
            return null;
        }
        String v = m.group(1);
        return "true".equals(v) || "1".equals(v);
    }

    static int colIndex(String letters) {
        int n = 0;
        for (int i = 0; i < letters.length(); i++) {
            char ch = letters.charAt(i);
            if (ch < 'A' || ch > 'Z') {
                return -1;
            }
            n = n * 26 + (ch - 'A' + 1);
        }
        return n;
    }

    static final class Range {
        final int fromCol1;
        final int toCol1;
        final int keepCol1;

        Range(int fromCol1, int toCol1, int keepCol1) {
            this.fromCol1 = fromCol1;
            this.toCol1 = toCol1;
            this.keepCol1 = keepCol1;
        }
    }

    private static final class SheetPath {
        final String name;
        final String path;

        SheetPath(String name, String path) {
            this.name = name;
            this.path = path;
        }
    }

    private static final class ColProps {
        Double width;
        Boolean customWidth;
        Boolean hidden;
        Integer outlineLevel;
        Boolean collapsed;
        Integer style;
        Boolean bestFit;
    }
}
