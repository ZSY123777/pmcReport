package com.pva.proddemand;

import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** 导出前裁掉模版里远多于 DB 的空白行，避免 POI 加载/写出整本超大 xlsx。 */
final class PpExportTemplateTrim {

    private static final int SLACK_ROWS = 55;
    private static final int DETAIL_DATA_START = PpPlanSheetRows.DATA_START_ROW_1;
    private static final int YIELD_DATA_START = PpPlanSheetRows.DATA_START_ROW_1;
    private static final int BETA_DATA_START = 2;
    /** 良率 / 投产明细：第 1 行为列名，导出裁剪时整行保留。 */
    private static final int YIELD_DETAIL_HEADER_ROWS = PpPlanSheetRows.DETAIL_YIELD_HEADER_ROWS;
    private static final int BETA_HEADER_ROWS = 1;

    private PpExportTemplateTrim() {
    }

    static byte[] trimDataSheets(byte[] xlsx, JdbcTemplate jdbc, String uploadUser, String versionNo)
            throws IOException {
        return trimDataSheets(xlsx, jdbc, uploadUser, versionNo, true);
    }

    private static byte[] trimDataSheets(byte[] xlsx, JdbcTemplate jdbc, String uploadUser, String versionNo,
                                         boolean stripComments)
            throws IOException {
        if (xlsx == null || xlsx.length == 0) {
            return xlsx;
        }
        int maxDetail = maxRowNo(jdbc, "PP_ProdDetail", uploadUser, versionNo);
        int maxYield = maxRowNo(jdbc, "PP_Yield", uploadUser, versionNo);
        int maxBeta = maxRowNo(jdbc, "PP_BetaRamp", uploadUser, versionNo);
        Map<String, byte[]> zip = readZip(xlsx);
        List<SheetRef> sheets = listSheets(zip);
        boolean changed = false;
        for (SheetRef ref : sheets) {
            if (!shouldTrimSheet(ref.name)) {
                continue;
            }
            int lastRow1 = lastRowForSheet(ref.name, maxDetail, maxYield, maxBeta);
            byte[] part = zip.get(ref.partPath);
            if (part == null) {
                continue;
            }
            byte[] trimmed = shrinkSheetXml(part, Math.max(lastRow1, 0), ref.name);
            if (trimmed != part) {
                zip.put(ref.partPath, trimmed);
                changed = true;
            }
            if (stripComments && stripDataSheetCommentsAndVml(zip, ref)) {
                changed = true;
            }
        }
        byte[] styles = zip.get("xl/styles.xml");
        if (styles != null) {
            byte[] shrunk = shrinkStyleTable(styles);
            if (shrunk != styles) {
                zip.put("xl/styles.xml", shrunk);
                changed = true;
            }
        }
        return changed ? writeZip(zip) : xlsx;
    }

    /** 个人导出：丢掉总结、透视和其它表，POI 只打开投产明细和良率。 */
    static byte[] keepPcSheets(byte[] xlsx) throws IOException {
        if (xlsx == null || xlsx.length == 0) {
            return xlsx;
        }
        Map<String, byte[]> zip = readZip(xlsx);
        List<SheetRef> sheets = listSheets(zip);
        java.util.Set<String> drop = new java.util.HashSet<>();
        String wb = new String(zip.get("xl/workbook.xml"), StandardCharsets.UTF_8);
        String rels = new String(zip.get("xl/_rels/workbook.xml.rels"), StandardCharsets.UTF_8);
        for (SheetRef sheet : sheets) {
            boolean keep = (sheet.name.contains("投产明细") && sheet.name.contains("填写"))
                    || sheet.name.contains("良率");
            if (keep) {
                continue;
            }
            drop.add(sheet.partPath);
            String file = sheet.partPath.substring(sheet.partPath.lastIndexOf('/') + 1);
            wb = wb.replaceAll("<sheet\\b[^>]*name=\"" + Pattern.quote(sheet.name) + "\"[^>]*/>", "");
            rels = rels.replaceAll("<Relationship\\b[^>]*Target=\"[^\"]*" + Pattern.quote(file) + "\"[^>]*/>", "");
            zip.remove(sheet.partPath);
        }
        zip.put("xl/workbook.xml", wb.getBytes(StandardCharsets.UTF_8));
        zip.put("xl/_rels/workbook.xml.rels", rels.getBytes(StandardCharsets.UTF_8));
        removePivotChartsAndExtras(zip, drop);
        patchContentTypesDrop(zip, drop);
        stripDataSheetEmbeddings(zip);
        return writeZip(zip);
    }

    /** POI 写盘后：只保留投产明细（填写）、良率与隐藏 _PVA，去掉透视/图表等多余部件。 */
    static byte[] finalizePcExport(byte[] xlsx) throws IOException {
        if (xlsx == null || xlsx.length == 0) {
            return xlsx;
        }
        Map<String, byte[]> zip = readZip(xlsx);
        java.util.Set<String> drop = new java.util.HashSet<>();
        String wb = new String(zip.get("xl/workbook.xml"), StandardCharsets.UTF_8);
        String rels = new String(zip.get("xl/_rels/workbook.xml.rels"), StandardCharsets.UTF_8);
        for (SheetRef sheet : listSheets(zip)) {
            if (keepPcWorkbookSheet(sheet.name)) {
                continue;
            }
            drop.add(sheet.partPath);
            String file = sheet.partPath.substring(sheet.partPath.lastIndexOf('/') + 1);
            wb = wb.replaceAll("<sheet\\b[^>]*name=\"" + Pattern.quote(sheet.name) + "\"[^>]*/>", "");
            rels = rels.replaceAll("<Relationship\\b[^>]*Target=\"[^\"]*" + Pattern.quote(file) + "\"[^>]*/>", "");
            zip.remove(sheet.partPath);
        }
        zip.put("xl/workbook.xml", wb.getBytes(StandardCharsets.UTF_8));
        zip.put("xl/_rels/workbook.xml.rels", rels.getBytes(StandardCharsets.UTF_8));
        removePivotChartsAndExtras(zip, drop);
        patchContentTypesDrop(zip, drop);
        stripDataSheetEmbeddings(zip);
        return writeZip(zip);
    }

    /** POI 写盘后再次保证第 1 行（填写说明）隐藏。 */
    private static void hideInstructionRowsOnDataSheets(Map<String, byte[]> zip) {
        for (SheetRef ref : listSheets(zip)) {
            if (!isPcDataSheetName(ref.name)) {
                continue;
            }
            byte[] part = zip.get(ref.partPath);
            if (part == null) {
                continue;
            }
            byte[] patched = hideFirstRowInSheetXml(part);
            if (patched != part) {
                zip.put(ref.partPath, patched);
            }
        }
    }

    private static byte[] hideFirstRowInSheetXml(byte[] sheetXml) {
        String xml = new String(sheetXml, StandardCharsets.UTF_8);
        String out = xml.replaceAll("(<row\\b[^>]*\\br=\"1\")((?![^>]*\\bhidden=)[^>]*)>",
                "$1 hidden=\"1\" customHeight=\"1\" ht=\"0.1\"$2>");
        return out.equals(xml) ? sheetXml : out.getBytes(StandardCharsets.UTF_8);
    }

    private static boolean keepPcWorkbookSheet(String name) {
        if (name == null) {
            return false;
        }
        if (PpPlanScope.META_SHEET.equals(name)) {
            return true;
        }
        return (name.contains("投产明细") && name.contains("填写")) || name.contains("良率");
    }

    private static void removePivotChartsAndExtras(Map<String, byte[]> zip, java.util.Set<String> drop) {
        String wb = new String(zip.get("xl/workbook.xml"), StandardCharsets.UTF_8);
        wb = wb.replaceAll("(?s)<pivotCaches>.*?</pivotCaches>", "");
        wb = wb.replaceAll("(?s)<definedNames>.*?</definedNames>", "");
        wb = wb.replaceAll("(?s)<slicerCaches[\\s\\S]*?</slicerCaches>", "");
        wb = wb.replaceAll("(?s)<x14:slicerCaches[\\s\\S]*?</x14:slicerCaches>", "");
        zip.put("xl/workbook.xml", wb.getBytes(StandardCharsets.UTF_8));
        String rels = new String(zip.get("xl/_rels/workbook.xml.rels"), StandardCharsets.UTF_8);
        java.util.List<String> gone = new java.util.ArrayList<>();
        for (String name : zip.keySet()) {
            if (isPcExtraPart(name)) {
                gone.add(name);
            }
        }
        for (String name : gone) {
            String file = name.substring(name.lastIndexOf('/') + 1);
            rels = rels.replaceAll("<Relationship\\b[^>]*Target=\"[^\"]*" + Pattern.quote(file) + "\"[^>]*/>", "");
            zip.remove(name);
            drop.add(name);
        }
        zip.put("xl/_rels/workbook.xml.rels", rels.getBytes(StandardCharsets.UTF_8));
        for (String name : new java.util.ArrayList<>(zip.keySet())) {
            if (!name.endsWith(".rels")) {
                continue;
            }
            String text = new String(zip.get(name), StandardCharsets.UTF_8);
            // vmlDrawing / comments 是批注，导出时新写的要保留
            String cleaned = text.replaceAll(
                    "<Relationship\\b(?=[^>]*Type=\"[^\"]*(?:/pivotTable|/chart|/slicer|/drawing)\")[^>]*/>",
                    "");
            if (!cleaned.equals(text)) {
                zip.put(name, cleaned.getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    private static boolean isPcExtraPart(String name) {
        if (name.startsWith("xl/drawings/vmlDrawing")) {
            return false;
        }
        return name.startsWith("xl/pivotCache/") || name.startsWith("xl/pivotTables/")
                || name.startsWith("xl/slicerCaches/") || name.startsWith("xl/slicers/")
                || name.startsWith("xl/charts/") || name.startsWith("xl/drawings/")
                || name.startsWith("xl/externalLinks/") || "xl/connections.xml".equals(name)
                || "xl/calcChain.xml".equals(name);
    }

    private static void patchContentTypesDrop(Map<String, byte[]> zip, java.util.Set<String> drop) {
        byte[] types = zip.get("[Content_Types].xml");
        if (types == null || drop.isEmpty()) {
            return;
        }
        String ct = new String(types, StandardCharsets.UTF_8);
        for (String part : drop) {
            String partName = part.startsWith("/") ? part : "/" + part;
            ct = ct.replaceAll("<Override\\b[^>]*PartName=\"" + Pattern.quote(partName) + "\"[^>]*/>", "");
        }
        zip.put("[Content_Types].xml", ct.getBytes(StandardCharsets.UTF_8));
    }

    private static void stripDataSheetEmbeddings(Map<String, byte[]> zip) {
        for (SheetRef ref : listSheets(zip)) {
            if (!isPcDataSheetName(ref.name)) {
                continue;
            }
            byte[] part = zip.get(ref.partPath);
            if (part == null) {
                continue;
            }
            byte[] cleaned = stripWorksheetEmbeddings(part);
            if (cleaned != part) {
                zip.put(ref.partPath, cleaned);
            }
            cleanSheetPartRels(zip, ref.partPath);
        }
    }

    private static boolean isPcDataSheetName(String name) {
        return name != null && ((name.contains("投产明细") && name.contains("填写")) || name.contains("良率"));
    }

    private static byte[] stripWorksheetEmbeddings(byte[] sheetXml) {
        String xml = new String(sheetXml, StandardCharsets.UTF_8);
        String out = xml;
        out = out.replaceAll("(?s)<tableParts>.*?</tableParts>", "");
        out = out.replaceAll("<tableParts\\b[^>]*/>", "");
        out = out.replaceAll("<drawing\\b[^>]*/>", "");
        // legacyDrawing 是批注图形引用，导出时新写的批注要靠它显示，不能删
        out = out.replaceAll("<legacyDrawingHF\\b[^>]*/>", "");
        return out.equals(xml) ? sheetXml : out.getBytes(StandardCharsets.UTF_8);
    }

    private static void cleanSheetPartRels(Map<String, byte[]> zip, String sheetPartPath) {
        String base = sheetPartPath.substring(sheetPartPath.lastIndexOf('/') + 1);
        String relPath = "xl/worksheets/_rels/" + base + ".rels";
        byte[] rels = zip.get(relPath);
        if (rels == null) {
            return;
        }
        String text = new String(rels, StandardCharsets.UTF_8);
        // 只删透视/图表/切片/普通 DrawingML；批注的 comments / vmlDrawing 关系保留
        String cleaned = text.replaceAll(
                "<Relationship\\b(?=[^>]*Type=\"[^\"]*(?:/pivotTable|/chart|/slicer|/drawing)\")[^>]*/>",
                "");
        if (!cleaned.equals(text)) {
            zip.put(relPath, cleaned.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** 去掉数据表自带的 comments / vmlDrawing 批注部件，避免 POI 把模板旧批注重新写出。 */
    private static boolean stripDataSheetCommentsAndVml(Map<String, byte[]> zip, SheetRef ref) {
        boolean changed = false;
        byte[] sheetXml = zip.get(ref.partPath);
        if (sheetXml != null) {
            String xml = new String(sheetXml, StandardCharsets.UTF_8);
            String cleaned = xml.replaceAll("<legacyDrawing\\b[^>]*/>", "");
            if (!cleaned.equals(xml)) {
                zip.put(ref.partPath, cleaned.getBytes(StandardCharsets.UTF_8));
                changed = true;
            }
        }
        String base = ref.partPath.substring(ref.partPath.lastIndexOf('/') + 1);
        String relPath = "xl/worksheets/_rels/" + base + ".rels";
        byte[] relsBytes = zip.get(relPath);
        if (relsBytes == null) {
            return changed;
        }
        String rels = new String(relsBytes, StandardCharsets.UTF_8);
        java.util.List<String> relIds = new java.util.ArrayList<>();
        java.util.Set<String> drop = new java.util.HashSet<>();
        Matcher m = Pattern.compile("<Relationship\\b([^>]*)/?>").matcher(rels);
        while (m.find()) {
            String attrs = m.group(1);
            String type = attr(attrs, "Type");
            if (type == null || type.isEmpty()) {
                continue;
            }
            boolean isComments = type.endsWith("/comments");
            boolean isVml = type.endsWith("/vmlDrawing");
            if (!isComments && !isVml) {
                continue;
            }
            String id = attr(attrs, "Id");
            String target = attr(attrs, "Target");
            if (id.isEmpty() || target.isEmpty()) {
                continue;
            }
            relIds.add(id);
            String part = resolvePartName(ref.partPath, target);
            if (part != null) {
                drop.add(part);
                if (isVml) {
                    drop.add("xl/drawings/_rels/" + part.substring(part.lastIndexOf('/') + 1) + ".rels");
                }
            }
        }
        if (relIds.isEmpty()) {
            return changed;
        }
        changed = true;
        String cleanedRels = rels;
        for (String id : relIds) {
            cleanedRels = cleanedRels.replaceAll(
                    "<Relationship\\b[^>]*Id=\"" + Pattern.quote(id) + "\"[^>]*/>", "");
        }
        zip.put(relPath, cleanedRels.getBytes(StandardCharsets.UTF_8));
        for (String part : drop) {
            zip.remove(part);
        }
        if (!drop.isEmpty()) {
            patchContentTypesDrop(zip, drop);
        }
        return changed;
    }

    private static String resolvePartName(String fromPartPath, String target) {
        if (target == null || target.isEmpty()) {
            return null;
        }
        if (target.startsWith("/")) {
            return target.substring(1);
        }
        if (target.startsWith("../")) {
            return "xl/" + target.substring(3);
        }
        return "xl/worksheets/" + target;
    }

    static byte[] shrinkPcSheets(byte[] xlsx, int detailLastRow1, int yieldLastRow1) throws IOException {
        if (xlsx == null || xlsx.length == 0) {
            return xlsx;
        }
        Map<String, byte[]> zip = readZip(xlsx);
        boolean changed = false;
        for (SheetRef sheet : listSheets(zip)) {
            int last = 0;
            if (sheet.name.contains("投产明细") && sheet.name.contains("填写")) {
                last = detailLastRow1;
            } else if (sheet.name.contains("良率")) {
                last = yieldLastRow1;
            }
            if (last <= 0) {
                continue;
            }
            byte[] part = zip.get(sheet.partPath);
            if (part == null) {
                continue;
            }
            byte[] trimmed = shrinkSheetXml(part, last, sheet.name);
            if (trimmed != part) {
                zip.put(sheet.partPath, trimmed);
                changed = true;
            }
        }
        return changed ? writeZip(zip) : xlsx;
    }

    static void trimStoredTemplate(Path xlsx, JdbcTemplate jdbc, String uploadUser, String versionNo)
            throws IOException {
        if (xlsx == null || !Files.isRegularFile(xlsx)) {
            return;
        }
        byte[] raw = Files.readAllBytes(xlsx);
        byte[] trimmed = trimDataSheets(raw, jdbc, uploadUser, versionNo);
        persistIfSmaller(xlsx, trimmed, raw.length);
    }

    static void persistIfSmaller(Path xlsx, byte[] trimmed) throws IOException {
        if (xlsx == null || trimmed == null || !Files.isRegularFile(xlsx)) {
            return;
        }
        persistIfSmaller(xlsx, trimmed, Files.size(xlsx));
    }

    private static void persistIfSmaller(Path xlsx, byte[] trimmed, long previousSize) throws IOException {
        if (trimmed.length > 0 && trimmed.length < previousSize) {
            Files.write(xlsx, trimmed);
        }
    }

    /** 总结、透视汇总、差异对比等只保留上传模版原样，不做空白格裁剪。 */
    static boolean shouldTrimSheet(String sheetName) {
        if (sheetName == null) {
            return false;
        }
        String n = sheetName;
        if (n.contains("总结") || n.contains("投产汇总") || n.contains("项目投产汇总")) {
            return false;
        }
        if (n.contains("较上一版") || n.contains("变动对比") || n.contains("变动差异")) {
            return false;
        }
        if (n.contains("参考代码") || n.toLowerCase().contains("moduleoutput")) {
            return false;
        }
        if (n.contains("投产明细") && n.contains("填写")) {
            return true;
        }
        if (n.contains("良率")) {
            return true;
        }
        if (n.contains("Beta") || n.contains("Ramp")) {
            return true;
        }
        return !n.contains("汇总");
    }

    private static int lastRowForSheet(String sheetName, int maxDetail, int maxYield, int maxBeta) {
        if (sheetName == null) {
            return 0;
        }
        String n = sheetName;
        if (n.contains("投产明细")) {
            return maxDetail <= 0 ? 0 : DETAIL_DATA_START + maxDetail - 1 + SLACK_ROWS;
        }
        if (n.contains("良率")) {
            return maxYield <= 0 ? 0 : YIELD_DATA_START + maxYield - 1 + SLACK_ROWS;
        }
        if (n.contains("Beta") || n.contains("Ramp")) {
            return maxBeta <= 0 ? 0 : BETA_DATA_START + maxBeta - 1 + SLACK_ROWS;
        }
        return 0;
    }

    private static int maxRowNo(JdbcTemplate jdbc, String table, String user, String version) {
        try {
            Integer n = jdbc.queryForObject(
                    "SELECT MAX(RowNo) FROM dbo." + table + " WHERE UploadUser=? AND VersionNo=?",
                    Integer.class, user, version);
            return n == null ? 0 : n;
        } catch (Exception e) {
            return 0;
        }
    }

    /** 导入/导出前去掉没有值的格子，并丢掉因此变空的行。 */
    static byte[] stripEmptyCells(byte[] xlsx) throws IOException {
        if (!isZip(xlsx)) {
            return xlsx;
        }
        return trimDataSheets(xlsx, null, null, null, false);
    }

    private static boolean isZip(byte[] xlsx) {
        return xlsx != null && xlsx.length >= 4 && xlsx[0] == 'P' && xlsx[1] == 'K';
    }

    private static byte[] shrinkSheetXml(byte[] sheetXml, int lastExcelRow1, String sheetName) {
        String xml = new String(sheetXml, StandardCharsets.UTF_8);
        int preserveHeaderRows = preserveHeaderRowsForSheet(sheetName);
        String out = dropCellsWithoutValue(xml, preserveHeaderRows);
        out = dropRowsWithoutCells(out);
        if (lastExcelRow1 > 0) {
            out = PpTemplateExporter.dropRowElementsAfter(out, lastExcelRow1);
            out = PpTemplateExporter.trimMergeRefs(out, lastExcelRow1);
        }
        int[] bounds = contentBounds(out);
        int[] head = preserveHeaderRows > 0 ? contentBoundsThroughRow(out, preserveHeaderRows) : bounds;
        int maxCol = Math.max(Math.max(bounds[0], head[0]), 1);
        int rowCap = lastExcelRow1 > 0 ? lastExcelRow1 : bounds[1];
        out = clampMergeColumns(out, maxCol);
        out = clampDimension(out, rowCap, maxCol);
        out = clampSpans(out, maxCol);
        out = clampColTags(out, maxCol);
        if (out == xml) {
            return sheetXml;
        }
        return out.getBytes(StandardCharsets.UTF_8);
    }

    /** 没有 &lt;v&gt;/公式/内联字符串的格子不导入、不导出（良率表里铺到 XFD 的空样式格）。 */
    static String dropCellsWithoutValue(String xml) {
        return dropCellsWithoutValue(xml, 0);
    }

    /**
     * @param preserveThroughRow1 表头行（含）：不删格、不去公式，保留合并区占位与月份带公式。
     */
    static String dropCellsWithoutValue(String xml, int preserveThroughRow1) {
        if (xml.indexOf("<c ") < 0) {
            return xml;
        }
        StringBuilder out = new StringBuilder(Math.min(xml.length(), 4_000_000));
        boolean dropped = false;
        int i = 0;
        while (i < xml.length()) {
            int at = xml.indexOf("<c ", i);
            if (at < 0) {
                out.append(xml, i, xml.length());
                break;
            }
            out.append(xml, i, at);
            int tagEnd = xml.indexOf('>', at);
            if (tagEnd < 0) {
                out.append(xml, at, xml.length());
                break;
            }
            String open = xml.substring(at, tagEnd + 1);
            int end;
            if (open.endsWith("/>")) {
                end = tagEnd + 1;
            } else {
                int close = xml.indexOf("</c>", tagEnd);
                if (close < 0) {
                    out.append(xml, at, xml.length());
                    break;
                }
                end = close + 4;
            }
            String cell = xml.substring(at, end);
            int row = cellRowFromRef(cell);
            if (preserveThroughRow1 > 0 && row > 0 && row <= preserveThroughRow1) {
                out.append(cell);
                i = end;
                continue;
            }
            if (cell.indexOf("<f") >= 0) {
                cell = stripFormulaMarkup(cell);
                dropped = true;
            }
            String body = cell.endsWith("/>") ? null : innerBody(cell);
            if (!cellHasValue(body)) {
                dropped = true;
            } else {
                out.append(cell);
            }
            i = end;
        }
        return dropped ? out.toString() : xml;
    }

    private static int preserveHeaderRowsForSheet(String sheetName) {
        if (sheetName == null) {
            return 0;
        }
        String n = sheetName;
        if (n.contains("良率") || (n.contains("投产明细") && n.contains("填写"))) {
            return YIELD_DETAIL_HEADER_ROWS;
        }
        if (n.contains("Beta") || n.contains("Ramp") || n.contains("项目")) {
            return BETA_HEADER_ROWS;
        }
        return 0;
    }

    private static int cellRowFromRef(String cell) {
        Matcher m = Pattern.compile(" r=\"([A-Z]+)(\\d+)\"").matcher(cell);
        if (!m.find()) {
            return -1;
        }
        try {
            return Integer.parseInt(m.group(2));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static int[] contentBoundsThroughRow(String xml, int maxRow1) {
        int maxCol = 1;
        int maxRow = 1;
        int i = 0;
        while (i < xml.length()) {
            int at = xml.indexOf(" r=\"", i);
            if (at < 0) {
                break;
            }
            int start = at + 4;
            int end = start;
            while (end < xml.length()) {
                char ch = xml.charAt(end);
                if (ch < 'A' || ch > 'Z') {
                    break;
                }
                end++;
            }
            if (end == start) {
                i = start;
                continue;
            }
            int col = columnIndex(xml.substring(start, end));
            int rowEnd = end;
            while (rowEnd < xml.length() && Character.isDigit(xml.charAt(rowEnd))) {
                rowEnd++;
            }
            if (rowEnd > end) {
                int row = Integer.parseInt(xml.substring(end, rowEnd));
                if (row <= maxRow1) {
                    if (col > maxCol) {
                        maxCol = col;
                    }
                    if (row > maxRow) {
                        maxRow = row;
                    }
                }
            }
            i = rowEnd;
        }
        return new int[] {maxCol, maxRow};
    }

    /** 去掉公式，只留缓存值。没有缓存值的公式格直接丢弃，导出时再按月/年规则重算。 */
    private static String stripFormulaMarkup(String cell) {
        StringBuilder sb = new StringBuilder(cell.length());
        int i = 0;
        while (i < cell.length()) {
            int f = cell.indexOf("<f", i);
            if (f < 0) {
                sb.append(cell, i, cell.length());
                break;
            }
            int next = f + 2;
            if (next < cell.length()) {
                char ch = cell.charAt(next);
                if (ch != ' ' && ch != '>' && ch != '/') {
                    sb.append(cell, i, next);
                    i = next;
                    continue;
                }
            }
            sb.append(cell, i, f);
            int tagEnd = cell.indexOf('>', f);
            if (tagEnd < 0) {
                break;
            }
            if (cell.charAt(tagEnd - 1) == '/') {
                i = tagEnd + 1;
            } else {
                int close = cell.indexOf("</f>", tagEnd);
                if (close < 0) {
                    break;
                }
                i = close + 4;
            }
        }
        return sb.toString();
    }

    private static String innerBody(String cell) {
        int tagEnd = cell.indexOf('>');
        if (tagEnd < 0 || cell.endsWith("/>")) {
            return null;
        }
        int close = cell.lastIndexOf("</c>");
        if (close <= tagEnd) {
            return null;
        }
        return cell.substring(tagEnd + 1, close);
    }

    private static boolean cellHasValue(String body) {
        if (body == null || body.isEmpty()) {
            return false;
        }
        if (body.indexOf("<f") >= 0 || body.indexOf("<is") >= 0) {
            return true;
        }
        int from = 0;
        while (from < body.length()) {
            int v = body.indexOf("<v>", from);
            if (v < 0) {
                return false;
            }
            int end = body.indexOf("</v>", v + 3);
            if (end < 0) {
                return true;
            }
            for (int i = v + 3; i < end; i++) {
                if (!Character.isWhitespace(body.charAt(i))) {
                    return true;
                }
            }
            from = end + 4;
        }
        return false;
    }

    /** 整行没有任何单元格（值已被去掉）则不保留。 */
    static String dropRowsWithoutCells(String xml) {
        StringBuilder out = new StringBuilder(xml.length());
        boolean dropped = false;
        int i = 0;
        while (i < xml.length()) {
            int at = xml.indexOf("<row", i);
            if (at < 0) {
                out.append(xml, i, xml.length());
                break;
            }
            out.append(xml, i, at);
            int tagEnd = xml.indexOf('>', at);
            if (tagEnd < 0) {
                out.append(xml, at, xml.length());
                break;
            }
            int end;
            if (xml.charAt(tagEnd - 1) == '/') {
                end = tagEnd + 1;
            } else {
                int close = xml.indexOf("</row>", tagEnd);
                if (close < 0) {
                    out.append(xml, at, xml.length());
                    break;
                }
                end = close + "</row>".length();
            }
            String chunk = xml.substring(at, end);
            if (chunk.indexOf("<c ") < 0) {
                dropped = true;
            } else {
                out.append(chunk);
            }
            i = end;
        }
        return dropped ? out.toString() : xml;
    }

    private static int[] contentBounds(String xml) {
        int maxCol = 1;
        int maxRow = 1;
        int i = 0;
        while (i < xml.length()) {
            int at = xml.indexOf(" r=\"", i);
            if (at < 0) {
                break;
            }
            int start = at + 4;
            int end = start;
            while (end < xml.length()) {
                char ch = xml.charAt(end);
                if (ch < 'A' || ch > 'Z') {
                    break;
                }
                end++;
            }
            if (end == start) {
                i = start;
                continue;
            }
            int col = columnIndex(xml.substring(start, end));
            int rowEnd = end;
            while (rowEnd < xml.length() && Character.isDigit(xml.charAt(rowEnd))) {
                rowEnd++;
            }
            if (rowEnd > end) {
                int row = Integer.parseInt(xml.substring(end, rowEnd));
                if (col > maxCol) {
                    maxCol = col;
                }
                if (row > maxRow) {
                    maxRow = row;
                }
            }
            i = Math.max(rowEnd, start + 1);
        }
        return new int[] {maxCol, maxRow};
    }

    private static int cellColumn(String openTag) {
        int at = openTag.indexOf(" r=\"");
        if (at < 0) {
            return 0;
        }
        int start = at + 4;
        int end = start;
        while (end < openTag.length()) {
            char ch = openTag.charAt(end);
            if (ch < 'A' || ch > 'Z') {
                break;
            }
            end++;
        }
        if (end == start) {
            return 0;
        }
        return columnIndex(openTag.substring(start, end));
    }

    static int columnIndex(String letters) {
        int n = 0;
        for (int i = 0; i < letters.length(); i++) {
            char ch = letters.charAt(i);
            if (ch < 'A' || ch > 'Z') {
                break;
            }
            n = n * 26 + (ch - 'A' + 1);
        }
        return n;
    }

    static String columnName(int col) {
        StringBuilder sb = new StringBuilder();
        int n = col;
        while (n > 0) {
            int rem = (n - 1) % 26;
            sb.append((char) ('A' + rem));
            n = (n - 1) / 26;
        }
        return sb.reverse().toString();
    }

    private static String clampMergeColumns(String xml, int maxCol) {
        Matcher matcher = Pattern.compile("<mergeCell ref=\"([A-Z]+)(\\d+):([A-Z]+)(\\d+)\"/>").matcher(xml);
        StringBuffer sb = new StringBuffer();
        boolean changed = false;
        while (matcher.find()) {
            int c1 = columnIndex(matcher.group(1));
            int c2 = columnIndex(matcher.group(3));
            if (c1 > maxCol) {
                matcher.appendReplacement(sb, "");
                changed = true;
            } else if (c2 > maxCol) {
                matcher.appendReplacement(sb, "<mergeCell ref=\"" + matcher.group(1) + matcher.group(2) + ":"
                        + columnName(maxCol) + matcher.group(4) + "\"/>");
                changed = true;
            } else {
                matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(0)));
            }
        }
        if (!changed) {
            return xml;
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private static String clampDimension(String xml, int lastRowCap, int maxCol) {
        Matcher matcher = Pattern.compile("(<dimension ref=\")([A-Z]+)(\\d+):([A-Z]+)(\\d+)(\")").matcher(xml);
        if (!matcher.find()) {
            return xml;
        }
        int c2 = columnIndex(matcher.group(4));
        int r2 = Integer.parseInt(matcher.group(5));
        boolean changed = false;
        if (c2 > maxCol) {
            c2 = maxCol;
            changed = true;
        }
        if (lastRowCap > 0 && r2 > lastRowCap) {
            r2 = lastRowCap;
            changed = true;
        }
        if (!changed) {
            return xml;
        }
        String neu = matcher.group(1) + matcher.group(2) + matcher.group(3) + ":"
                + columnName(c2) + r2 + matcher.group(6);
        return xml.substring(0, matcher.start()) + neu + xml.substring(matcher.end());
    }

    private static String clampSpans(String xml, int maxCol) {
        Matcher matcher = Pattern.compile("spans=\"(\\d+):(\\d+)\"").matcher(xml);
        StringBuffer sb = new StringBuffer();
        boolean changed = false;
        while (matcher.find()) {
            int end = Integer.parseInt(matcher.group(2));
            if (end > maxCol) {
                matcher.appendReplacement(sb, "spans=\"" + matcher.group(1) + ":" + maxCol + "\"");
                changed = true;
            } else {
                matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(0)));
            }
        }
        if (!changed) {
            return xml;
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private static String clampColTags(String xml, int maxCol) {
        int colsAt = xml.indexOf("<cols>");
        if (colsAt < 0) {
            return xml;
        }
        int colsEnd = xml.indexOf("</cols>", colsAt);
        if (colsEnd < 0) {
            return xml;
        }
        String cols = xml.substring(colsAt, colsEnd + "</cols>".length());
        Matcher matcher = Pattern.compile("<col\\b([^>]*)/?>").matcher(cols);
        StringBuffer sb = new StringBuffer();
        boolean changed = false;
        while (matcher.find()) {
            String attrs = matcher.group(1);
            int min = intAttr(attrs, "min");
            int max = intAttr(attrs, "max");
            if (min > maxCol) {
                matcher.appendReplacement(sb, "");
                changed = true;
            } else if (max > maxCol) {
                String neu = matcher.group(0).replace("max=\"" + max + "\"", "max=\"" + maxCol + "\"");
                matcher.appendReplacement(sb, Matcher.quoteReplacement(neu));
                changed = true;
            } else {
                matcher.appendReplacement(sb, Matcher.quoteReplacement(matcher.group(0)));
            }
        }
        if (!changed) {
            return xml;
        }
        matcher.appendTail(sb);
        return xml.substring(0, colsAt) + sb + xml.substring(colsEnd + "</cols>".length());
    }

    private static int intAttr(String attrs, String key) {
        Matcher m = Pattern.compile(key + "=\"(\\d+)\"").matcher(attrs);
        return m.find() ? Integer.parseInt(m.group(1)) : 0;
    }

    /**
     * 上传模版的 cellStyleXfs / cellStyles 有近 6 万条（正常只有几百条 cellXfs）。
     * 单元格只用 cellXfs，这里只保留被引用的命名样式。
     */
    static byte[] shrinkStyleTable(byte[] stylesXml) {
        String xml = new String(stylesXml, StandardCharsets.UTF_8);
        int[] styleXfSpan = elementSpan(xml, "cellStyleXfs");
        int[] cellXfSpan = elementSpan(xml, "cellXfs");
        if (styleXfSpan == null || cellXfSpan == null) {
            return stylesXml;
        }
        String styleXfXml = xml.substring(styleXfSpan[0], styleXfSpan[1]);
        if (styleXfXml.length() < 500_000) {
            return stylesXml;
        }
        java.util.List<String> styleXfs = childElements(styleXfXml, "xf");
        String cellXfXml = xml.substring(cellXfSpan[0], cellXfSpan[1]);
        java.util.TreeSet<Integer> needed = new java.util.TreeSet<>();
        needed.add(0);
        Matcher idMatcher = Pattern.compile("xfId=\"(\\d+)\"").matcher(cellXfXml);
        while (idMatcher.find()) {
            needed.add(Integer.parseInt(idMatcher.group(1)));
        }
        java.util.Map<Integer, Integer> remap = new java.util.HashMap<>();
        StringBuilder kept = new StringBuilder();
        int neu = 0;
        for (int old : needed) {
            if (old < 0 || old >= styleXfs.size()) {
                continue;
            }
            remap.put(old, neu);
            kept.append(styleXfs.get(old));
            neu++;
        }
        if (neu == 0) {
            kept.append("<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/>");
            remap.put(0, 0);
            neu = 1;
        }
        String newStyleXfs = "<cellStyleXfs count=\"" + neu + "\">" + kept + "</cellStyleXfs>";
        String newCellXfs = remapXfIds(cellXfXml, remap);
        xml = xml.substring(0, styleXfSpan[0]) + newStyleXfs
                + xml.substring(styleXfSpan[1], cellXfSpan[0]) + newCellXfs
                + xml.substring(cellXfSpan[1]);
        int[] namedSpan = elementSpan(xml, "cellStyles");
        if (namedSpan != null) {
            String named = xml.substring(namedSpan[0], namedSpan[1]);
            StringBuilder keptNamed = new StringBuilder();
            int namedCount = 0;
            for (String tag : childElements(named, "cellStyle")) {
                Matcher xfId = Pattern.compile("xfId=\"(\\d+)\"").matcher(tag);
                if (!xfId.find()) {
                    continue;
                }
                Integer mapped = remap.get(Integer.parseInt(xfId.group(1)));
                if (mapped == null) {
                    continue;
                }
                keptNamed.append(tag.substring(0, xfId.start())).append("xfId=\"").append(mapped)
                        .append('"').append(tag.substring(xfId.end()));
                namedCount++;
            }
            if (namedCount == 0) {
                keptNamed.append("<cellStyle name=\"Normal\" xfId=\"0\"/>");
                namedCount = 1;
            }
            String newNamed = "<cellStyles count=\"" + namedCount + "\">" + keptNamed + "</cellStyles>";
            xml = xml.substring(0, namedSpan[0]) + newNamed + xml.substring(namedSpan[1]);
        }
        return xml.getBytes(StandardCharsets.UTF_8);
    }

    private static String remapXfIds(String xml, java.util.Map<Integer, Integer> remap) {
        Matcher matcher = Pattern.compile("xfId=\"(\\d+)\"").matcher(xml);
        StringBuffer sb = new StringBuffer();
        while (matcher.find()) {
            Integer mapped = remap.get(Integer.parseInt(matcher.group(1)));
            int id = mapped == null ? 0 : mapped;
            matcher.appendReplacement(sb, "xfId=\"" + id + "\"");
        }
        matcher.appendTail(sb);
        return sb.toString();
    }

    private static int[] elementSpan(String xml, String tag) {
        int start = xml.indexOf("<" + tag);
        if (start < 0) {
            return null;
        }
        String close = "</" + tag + ">";
        int end = xml.indexOf(close, start);
        if (end < 0) {
            return null;
        }
        return new int[] {start, end + close.length()};
    }

    private static java.util.List<String> childElements(String xml, String tag) {
        java.util.ArrayList<String> out = new java.util.ArrayList<>();
        String openPrefix = "<" + tag;
        int i = 0;
        while (i < xml.length()) {
            int at = xml.indexOf(openPrefix, i);
            if (at < 0) {
                break;
            }
            int next = at + openPrefix.length();
            if (next < xml.length()) {
                char ch = xml.charAt(next);
                if (ch != ' ' && ch != '>' && ch != '/') {
                    i = next;
                    continue;
                }
            }
            int tagEnd = xml.indexOf('>', at);
            if (tagEnd < 0) {
                break;
            }
            if (xml.charAt(tagEnd - 1) == '/') {
                out.add(xml.substring(at, tagEnd + 1));
                i = tagEnd + 1;
                continue;
            }
            String close = "</" + tag + ">";
            int closeAt = xml.indexOf(close, tagEnd);
            if (closeAt < 0) {
                break;
            }
            int end = closeAt + close.length();
            out.add(xml.substring(at, end));
            i = end;
        }
        return out;
    }

    private static Map<String, byte[]> readZip(byte[] xlsx) throws IOException {
        Map<String, byte[]> zip = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                zip.put(entry.getName(), zis.readAllBytes());
            }
        }
        return zip;
    }

    private static byte[] writeZip(Map<String, byte[]> zip) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos)) {
            zos.setLevel(Deflater.BEST_SPEED);
            for (Map.Entry<String, byte[]> e : zip.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
        return bos.toByteArray();
    }

    private static List<SheetRef> listSheets(Map<String, byte[]> zip) {
        byte[] wbBytes = zip.get("xl/workbook.xml");
        byte[] relsBytes = zip.get("xl/_rels/workbook.xml.rels");
        java.util.ArrayList<SheetRef> out = new java.util.ArrayList<>();
        if (wbBytes == null || relsBytes == null) {
            return out;
        }
        String wb = new String(wbBytes, StandardCharsets.UTF_8);
        String rels = new String(relsBytes, StandardCharsets.UTF_8);
        Map<String, String> relIdToTarget = new LinkedHashMap<>();
        Matcher relMatcher = Pattern.compile("<Relationship\\b([^>]*)/?>", Pattern.CASE_INSENSITIVE).matcher(rels);
        while (relMatcher.find()) {
            String attrs = relMatcher.group(1);
            String id = attr(attrs, "Id");
            String target = attr(attrs, "Target");
            if (!id.isEmpty() && !target.isEmpty()) {
                relIdToTarget.put(id, target);
            }
        }
        Matcher sheetMatcher = Pattern.compile("<sheet\\b([^>]*)/?>", Pattern.CASE_INSENSITIVE).matcher(wb);
        while (sheetMatcher.find()) {
            String attrs = sheetMatcher.group(1);
            String name = attr(attrs, "name");
            String relId = attr(attrs, "r:id");
            if (name.isEmpty() || relId.isEmpty()) {
                continue;
            }
            String target = relIdToTarget.get(relId);
            if (target == null) {
                continue;
            }
            int slash = target.lastIndexOf('/');
            String file = slash >= 0 ? target.substring(slash + 1) : target;
            if (!file.startsWith("sheet") || !file.endsWith(".xml")) {
                continue;
            }
            out.add(new SheetRef(name, "xl/worksheets/" + file));
        }
        return out;
    }

    private static String attr(String attrs, String key) {
        Matcher m = Pattern.compile(key + "=\"([^\"]*)\"").matcher(attrs);
        return m.find() ? m.group(1) : "";
    }

    private static final class SheetRef {
        final String name;
        final String partPath;

        SheetRef(String name, String partPath) {
            this.name = name;
            this.partPath = partPath;
        }
    }
}
