package com.pva.dataclean;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * 从整本 RD 总需求里抽出单张工作表，给原来的 POI 比对/导入用。
 *
 * <p>比对算法仍走 {@code XSSFWorkbook}，但不再把 BOM/透视等大表一起载入堆。</p>
 */
final class DataCleanSlimWorkbook {

    private static final Pattern REL_TAG = Pattern.compile("(?is)<Relationship\\b[^>]*/>");
    private static final Pattern SHEET_TAG = Pattern.compile("(?is)<sheet\\b[^>]*/>");
    private static final Pattern ATTR = Pattern.compile("([\\w:]+)=\"([^\"]*)\"");
    private static final Pattern OVERRIDE = Pattern.compile("(?is)<Override\\b[^>]*/>");
    private static final Pattern SI_TAG = Pattern.compile("(?is)<si\\b[^>]*>.*?</si>|<si\\b[^>]*/>");
    private static final Pattern XF_TAG = Pattern.compile("(?is)<xf\\b[^>]*/>|<xf\\b[^>]*>.*?</xf>");

    private DataCleanSlimWorkbook() {
    }

    static void extractSheet(Path src, String sheetName, Path dest) throws IOException {
        Map<String, String> names = readSheetNames(src);
        String sheetPath = null;
        String actualName = null;
        for (Map.Entry<String, String> e : names.entrySet()) {
            if (sheetName.equals(e.getValue())
                    || normalize(sheetName).equals(normalize(e.getValue()))) {
                sheetPath = e.getKey();
                actualName = e.getValue();
                break;
            }
        }
        if (sheetPath == null) {
            throw new IOException("工作簿里没有「" + sheetName + "」");
        }

        Set<String> keep = new LinkedHashSet<String>();
        keep.add("[Content_Types].xml");
        keep.add("_rels/.rels");
        keep.add("xl/workbook.xml");
        keep.add("xl/_rels/workbook.xml.rels");
        keep.add("xl/styles.xml");
        keep.add("xl/sharedStrings.xml");
        keep.add("xl/theme/theme1.xml");
        keep.add(sheetPath);
        String sheetRels = sheetRelsPath(sheetPath);
        keep.add(sheetRels);

        try (ZipFile zf = new ZipFile(src.toFile())) {
            if (zf.getEntry(sheetRels) != null) {
                String rels = readZipText(zf, sheetRels, 4 << 20);
                Matcher rm = REL_TAG.matcher(rels);
                while (rm.find()) {
                    String target = attr(rm.group(), "Target");
                    if (target != null) {
                        keep.add(resolveFrom(sheetPath, target));
                    }
                }
            }

            String wb = readZipText(zf, "xl/workbook.xml", 16 << 20);
            String rels = readZipText(zf, "xl/_rels/workbook.xml.rels", 4 << 20);
            String sheetTag = findSheetTag(wb, actualName);
            String rid = attr(sheetTag, "r:id");
            if (rid == null) {
                rid = attr(sheetTag, "id");
            }
            String slimWb = wb.replaceFirst("(?s)<sheets>.*?</sheets>",
                    "<sheets>" + sheetTag + "</sheets>");
            slimWb = slimWb.replaceAll("(?s)<definedNames\\b[^>]*>.*?</definedNames>", "");
            String slimRels = pruneWorkbookRels(rels, rid);

            Path tmpDir = dest.getParent() == null ? dest.toAbsolutePath().getParent() : dest.getParent();
            Files.createDirectories(tmpDir);
            try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(dest))) {
                Enumeration<ZipArchiveEntry> en = zf.getEntries();
                while (en.hasMoreElements()) {
                    ZipArchiveEntry e = en.nextElement();
                    String name = e.getName();
                    if (!keep.contains(name) || e.isDirectory()) {
                        continue;
                    }
                    zos.putNextEntry(new ZipEntry(name));
                    if ("xl/workbook.xml".equals(name)) {
                        zos.write(slimWb.getBytes(StandardCharsets.UTF_8));
                    } else if ("xl/_rels/workbook.xml.rels".equals(name)) {
                        zos.write(slimRels.getBytes(StandardCharsets.UTF_8));
                    } else if ("[Content_Types].xml".equals(name)) {
                        String ct = readZipText(zf, name, 4 << 20);
                        zos.write(pruneContentTypes(ct, keep).getBytes(StandardCharsets.UTF_8));
                    } else {
                        copy(zf.getInputStream(e), zos);
                    }
                    zos.closeEntry();
                }
            }
        }
    }

    /**
     * 把 slim 结果里的「光学投产汇总变更」插回整本清洗档，其它 sheet 字节不动。
     */
    static void mergeChangeSheet(Path fullWorkbook, Path slimWithChange, String demandSheet,
                                 String changeSheet, Path dest) throws IOException {
        Map<String, String> slimNames = readSheetNames(slimWithChange);
        String slimChangePath = null;
        for (Map.Entry<String, String> e : slimNames.entrySet()) {
            if (changeSheet.equals(e.getValue())) {
                slimChangePath = e.getKey();
                break;
            }
        }
        if (slimChangePath == null) {
            throw new IOException("slim 结果里没有「" + changeSheet + "」");
        }

        Path work = Files.createTempDirectory("dc-merge-");
        try {
            Map<String, Path> replaced = new LinkedHashMap<String, Path>();
            Map<String, Path> added = new LinkedHashMap<String, Path>();
            Set<String> skip = new LinkedHashSet<String>();
            skipOldChangeSheetParts(fullWorkbook, changeSheet, skip);

            String newSheetPath = nextSheetPath(fullWorkbook);
            Path changeXml = work.resolve("change-sheet.xml");
            extractTo(slimWithChange, slimChangePath, changeXml);
            // POI 写出的变更表用 slim 自己的共享字符串下标；整本档的 sst 不能直接套用，否则 Excel 会删单元格
            inlineSharedStrings(changeXml, slimWithChange);
            added.put(newSheetPath, changeXml);

            String slimRelsPath = sheetRelsPath(slimChangePath);
            try (ZipFile slim = new ZipFile(slimWithChange.toFile())) {
                if (slim.getEntry(slimRelsPath) != null) {
                    String rels = readZipText(slim, slimRelsPath, 4 << 20);
                    StringBuilder relsOut = new StringBuilder(rels);
                    Matcher rm = REL_TAG.matcher(rels);
                    int extra = 1;
                    while (rm.find()) {
                        String target = attr(rm.group(), "Target");
                        if (target == null) {
                            continue;
                        }
                        String srcPart = resolveFrom(slimChangePath, target);
                        String newPart = remapRelatedPart(srcPart, extra++);
                        extractTo(slimWithChange, srcPart, work.resolve("rel-" + extra));
                        added.put(newPart, work.resolve("rel-" + extra));
                        String oldTarget = target;
                        String newTarget = relativeTarget(newSheetPath, newPart);
                        relsOut = new StringBuilder(relsOut.toString().replace(oldTarget, newTarget));
                    }
                    Path relsFile = work.resolve("change-sheet.xml.rels");
                    Files.write(relsFile, relsOut.toString().getBytes(StandardCharsets.UTF_8));
                    added.put(sheetRelsPath(newSheetPath), relsFile);
                }

                Path styles = work.resolve("styles.xml");
                mergeStyles(fullWorkbook, slimWithChange, styles);
                replaced.put("xl/styles.xml", styles);

                // 变更表已改成 inlineStr，整本档继续用原来的 sharedStrings，避免其它 sheet 下标错位
            }

            String wb;
            String rels;
            String ct;
            try (ZipFile full = new ZipFile(fullWorkbook.toFile())) {
                wb = readZipText(full, "xl/workbook.xml", 16 << 20);
                rels = readZipText(full, "xl/_rels/workbook.xml.rels", 4 << 20);
                ct = readZipText(full, "[Content_Types].xml", 4 << 20);
            }
            wb = removeSheetTag(wb, changeSheet);
            rels = removeChangeSheetRel(rels, fullWorkbook, changeSheet);
            String newRid = nextRid(rels);
            int sheetId = nextSheetId(wb);
            String sheetTag = "<sheet name=\"" + changeSheet + "\" sheetId=\"" + sheetId
                    + "\" r:id=\"" + newRid + "\"/>";
            wb = insertSheetAfter(wb, demandSheet, sheetTag);
            String target = newSheetPath.startsWith("xl/") ? newSheetPath.substring(3) : newSheetPath;
            String relTag = "<Relationship Id=\"" + newRid
                    + "\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\""
                    + " Target=\"" + target + "\"/>";
            rels = rels.replace("</Relationships>", relTag + "</Relationships>");
            ct = ensureOverride(ct, "/" + newSheetPath,
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml");
            for (String part : added.keySet()) {
                if (part.endsWith(".xml") && part.contains("comments")) {
                    ct = ensureOverride(ct, "/" + part,
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.comments+xml");
                }
                if (part.contains("/drawings/drawing") && part.endsWith(".xml")) {
                    ct = ensureOverride(ct, "/" + part,
                            "application/vnd.openxmlformats-officedocument.drawing+xml");
                }
                if (part.endsWith(".vml")) {
                    ct = ensureDefault(ct, "vml",
                            "application/vnd.openxmlformats-officedocument.vmlDrawing");
                }
            }

            Path wbFile = work.resolve("workbook.xml");
            Path relsFile = work.resolve("workbook.xml.rels");
            Path ctFile = work.resolve("Content_Types.xml");
            Files.write(wbFile, wb.getBytes(StandardCharsets.UTF_8));
            Files.write(relsFile, rels.getBytes(StandardCharsets.UTF_8));
            Files.write(ctFile, ct.getBytes(StandardCharsets.UTF_8));
            replaced.put("xl/workbook.xml", wbFile);
            replaced.put("xl/_rels/workbook.xml.rels", relsFile);
            replaced.put("[Content_Types].xml", ctFile);

            DataCleanZipWriter.rewrite(fullWorkbook, dest, replaced, skip, added);
        } finally {
            deleteTree(work);
        }
    }

    private static void mergeStyles(Path full, Path slim, Path dest) throws IOException {
        String a = readZipText(full, "xl/styles.xml", 32 << 20);
        String b = readZipText(slim, "xl/styles.xml", 32 << 20);
        String aXfs = inner(a, "cellXfs");
        String bXfs = inner(b, "cellXfs");
        if (aXfs != null && bXfs != null && bXfs.startsWith(aXfs)) {
            Files.write(dest, b.getBytes(StandardCharsets.UTF_8));
            return;
        }
        if (aXfs != null && bXfs != null) {
            java.util.List<String> oldXf = tags(aXfs, XF_TAG);
            java.util.List<String> newXf = tags(bXfs, XF_TAG);
            if (newXf.size() >= oldXf.size() && newXf.subList(0, oldXf.size()).equals(oldXf)) {
                Files.write(dest, b.getBytes(StandardCharsets.UTF_8));
                return;
            }
        }
        Files.write(dest, b.getBytes(StandardCharsets.UTF_8));
    }

    private static void inlineSharedStrings(Path sheetXml, Path slimWorkbook) throws IOException {
        if (!zipHas(slimWorkbook, "xl/sharedStrings.xml")) {
            return;
        }
        java.util.List<String> sst = loadSharedStrings(slimWorkbook);
        String xml = new String(Files.readAllBytes(sheetXml), StandardCharsets.UTF_8);
        Pattern cell = Pattern.compile("(?is)<c\\b([^>]*)\\bt=\"s\"([^>]*)>\\s*<v>(\\d+)</v>\\s*</c>");
        Matcher m = cell.matcher(xml);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            int idx = Integer.parseInt(m.group(3));
            String text = idx >= 0 && idx < sst.size() ? sst.get(idx) : "";
            String repl = "<c" + m.group(1) + " t=\"inlineStr\"" + m.group(2) + "><is><t"
                    + (needsPreserve(text) ? " xml:space=\"preserve\"" : "")
                    + ">" + xmlEscape(text) + "</t></is></c>";
            m.appendReplacement(sb, Matcher.quoteReplacement(repl));
        }
        m.appendTail(sb);
        Files.write(sheetXml, sb.toString().getBytes(StandardCharsets.UTF_8));
    }

    private static java.util.List<String> loadSharedStrings(Path xlsx) throws IOException {
        String xml = readZipText(xlsx, "xl/sharedStrings.xml", 64 << 20);
        java.util.List<String> out = new java.util.ArrayList<String>();
        Matcher si = SI_TAG.matcher(xml);
        Pattern tTag = Pattern.compile("(?is)<t\\b[^>]*>(.*?)</t>");
        while (si.find()) {
            String block = si.group();
            StringBuilder text = new StringBuilder();
            Matcher tm = tTag.matcher(block);
            while (tm.find()) {
                text.append(xmlUnescape(tm.group(1)));
            }
            out.add(text.toString());
        }
        return out;
    }

    private static boolean needsPreserve(String text) {
        return text != null && (text.startsWith(" ") || text.endsWith(" ")
                || text.contains("\n") || text.contains("\t"));
    }

    private static String xmlEscape(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String xmlUnescape(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        return s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"")
                .replace("&apos;", "'").replace("&amp;", "&");
    }

    private static void mergeSharedStrings(Path full, Path slim, Path dest) throws IOException {
        String a = readZipText(full, "xl/sharedStrings.xml", 64 << 20);
        String b = readZipText(slim, "xl/sharedStrings.xml", 64 << 20);
        java.util.List<String> oldSi = tags(a, SI_TAG);
        java.util.List<String> newSi = tags(b, SI_TAG);
        if (newSi.size() >= oldSi.size() && newSi.subList(0, oldSi.size()).equals(oldSi)) {
            Files.write(dest, b.getBytes(StandardCharsets.UTF_8));
            return;
        }
        Files.write(dest, a.getBytes(StandardCharsets.UTF_8));
    }

    private static String pruneWorkbookRels(String rels, String keepRid) {
        StringBuilder out = new StringBuilder();
        int last = 0;
        Matcher m = REL_TAG.matcher(rels);
        while (m.find()) {
            out.append(rels, last, m.start());
            String tag = m.group();
            String type = attr(tag, "Type");
            String id = attr(tag, "Id");
            boolean worksheet = type != null && type.endsWith("/worksheet");
            boolean keepOther = type != null && (type.endsWith("/styles")
                    || type.endsWith("/sharedStrings")
                    || type.endsWith("/theme")
                    || type.endsWith("/calcChain"));
            if ((worksheet && keepRid != null && keepRid.equals(id)) || keepOther) {
                out.append(tag);
            }
            last = m.end();
        }
        out.append(rels.substring(last));
        return out.toString();
    }

    private static String pruneContentTypes(String xml, Set<String> keep) {
        StringBuilder out = new StringBuilder();
        int last = 0;
        Matcher m = OVERRIDE.matcher(xml);
        while (m.find()) {
            out.append(xml, last, m.start());
            String tag = m.group();
            String part = attr(tag, "PartName");
            if (part != null && part.startsWith("/")) {
                part = part.substring(1);
            }
            if (part == null || keep.contains(part) || !part.startsWith("xl/worksheets/")) {
                if (part == null || keep.contains(part)
                        || !(part.startsWith("xl/worksheets/")
                        || part.startsWith("xl/pivot")
                        || part.startsWith("xl/charts/")
                        || part.startsWith("xl/drawings/")
                        || part.startsWith("xl/comments"))) {
                    out.append(tag);
                } else if (keep.contains(part)) {
                    out.append(tag);
                }
            }
            last = m.end();
        }
        out.append(xml.substring(last));
        return out.toString();
    }

    private static Map<String, String> readSheetNames(Path xlsx) throws IOException {
        Map<String, String> out = new LinkedHashMap<String, String>();
        try (ZipFile zf = new ZipFile(xlsx.toFile())) {
            if (zf.getEntry("xl/workbook.xml") == null || zf.getEntry("xl/_rels/workbook.xml.rels") == null) {
                return out;
            }
            String wb = readZipText(zf, "xl/workbook.xml", 16 << 20);
            String rels = readZipText(zf, "xl/_rels/workbook.xml.rels", 4 << 20);
            Map<String, String> targetById = new LinkedHashMap<String, String>();
            Matcher rm = REL_TAG.matcher(rels);
            while (rm.find()) {
                String tag = rm.group();
                String id = attr(tag, "Id");
                String target = attr(tag, "Target");
                if (id != null && target != null) {
                    targetById.put(id, normalizeTarget(target));
                }
            }
            Matcher sm = SHEET_TAG.matcher(wb);
            while (sm.find()) {
                String tag = sm.group();
                String name = attr(tag, "name");
                String rid = attr(tag, "r:id");
                if (rid == null) {
                    rid = attr(tag, "id");
                }
                if (name == null || rid == null) {
                    continue;
                }
                String target = targetById.get(rid);
                if (target != null) {
                    out.put(target, name);
                }
            }
        }
        return out;
    }

    private static String findSheetTag(String wb, String sheetName) throws IOException {
        Matcher sm = SHEET_TAG.matcher(wb);
        while (sm.find()) {
            String tag = sm.group();
            if (sheetName.equals(attr(tag, "name"))) {
                return tag;
            }
        }
        throw new IOException("workbook.xml 里没有「" + sheetName + "」");
    }

    private static String insertSheetAfter(String wb, String afterName, String newTag) {
        Matcher sm = SHEET_TAG.matcher(wb);
        while (sm.find()) {
            String tag = sm.group();
            if (afterName.equals(attr(tag, "name"))) {
                return wb.substring(0, sm.end()) + newTag + wb.substring(sm.end());
            }
        }
        return wb.replace("</sheets>", newTag + "</sheets>");
    }

    private static String removeSheetTag(String wb, String sheetName) {
        Matcher sm = SHEET_TAG.matcher(wb);
        StringBuffer sb = new StringBuffer();
        while (sm.find()) {
            String tag = sm.group();
            if (sheetName.equals(attr(tag, "name"))) {
                sm.appendReplacement(sb, "");
            } else {
                sm.appendReplacement(sb, Matcher.quoteReplacement(tag));
            }
        }
        sm.appendTail(sb);
        return sb.toString();
    }

    private static String removeChangeSheetRel(String rels, Path full, String changeSheet)
            throws IOException {
        Map<String, String> names = readSheetNames(full);
        String dropRid = null;
        try (ZipFile zf = new ZipFile(full.toFile())) {
            String wb = readZipText(zf, "xl/workbook.xml", 16 << 20);
            Matcher sm = SHEET_TAG.matcher(wb);
            while (sm.find()) {
                if (changeSheet.equals(attr(sm.group(), "name"))) {
                    dropRid = attr(sm.group(), "r:id");
                    break;
                }
            }
        }
        if (dropRid == null) {
            return rels;
        }
        return rels.replaceAll("(?is)<Relationship\\b[^>]*\\bId=\"" + dropRid + "\"[^>]*/>", "");
    }

    private static void skipOldChangeSheetParts(Path full, String changeSheet, Set<String> skip)
            throws IOException {
        Map<String, String> names = readSheetNames(full);
        String oldPath = null;
        for (Map.Entry<String, String> e : names.entrySet()) {
            if (changeSheet.equals(e.getValue())) {
                oldPath = e.getKey();
                break;
            }
        }
        if (oldPath == null) {
            return;
        }
        skip.add(oldPath);
        String relsPath = sheetRelsPath(oldPath);
        skip.add(relsPath);
        try (ZipFile zf = new ZipFile(full.toFile())) {
            if (zf.getEntry(relsPath) == null) {
                return;
            }
            String rels = readZipText(zf, relsPath, 4 << 20);
            Matcher rm = REL_TAG.matcher(rels);
            while (rm.find()) {
                String target = attr(rm.group(), "Target");
                if (target != null) {
                    skip.add(resolveFrom(oldPath, target));
                }
            }
        }
    }

    private static String nextSheetPath(Path full) throws IOException {
        int max = 0;
        try (ZipFile zf = new ZipFile(full.toFile())) {
            Enumeration<ZipArchiveEntry> en = zf.getEntries();
            while (en.hasMoreElements()) {
                String n = en.nextElement().getName();
                Matcher m = Pattern.compile("xl/worksheets/sheet(\\d+)\\.xml").matcher(n);
                if (m.matches()) {
                    max = Math.max(max, Integer.parseInt(m.group(1)));
                }
            }
        }
        return "xl/worksheets/sheet" + (max + 1) + ".xml";
    }

    private static String nextRid(String rels) {
        int max = 0;
        Matcher m = Pattern.compile("rId(\\d+)").matcher(rels);
        while (m.find()) {
            max = Math.max(max, Integer.parseInt(m.group(1)));
        }
        return "rId" + (max + 1);
    }

    private static int nextSheetId(String wb) {
        int max = 0;
        Matcher m = Pattern.compile("sheetId=\"(\\d+)\"").matcher(wb);
        while (m.find()) {
            max = Math.max(max, Integer.parseInt(m.group(1)));
        }
        return max + 1;
    }

    private static String remapRelatedPart(String srcPart, int extra) {
        if (srcPart.contains("comments")) {
            return "xl/comments-dc-change-" + extra + ".xml";
        }
        if (srcPart.endsWith(".vml")) {
            return "xl/drawings/vmlDrawing-dc-change-" + extra + ".vml";
        }
        if (srcPart.contains("drawing")) {
            return "xl/drawings/drawing-dc-change-" + extra + ".xml";
        }
        int slash = srcPart.lastIndexOf('/');
        String base = slash >= 0 ? srcPart.substring(slash + 1) : srcPart;
        return "xl/drawings/" + base;
    }

    private static String relativeTarget(String fromPart, String toPart) {
        // sheet rels live in xl/worksheets/_rels/, targets are relative to xl/worksheets/
        if (toPart.startsWith("xl/")) {
            return "../" + toPart.substring(3);
        }
        return toPart;
    }

    private static String ensureOverride(String ct, String partName, String type) {
        if (ct.contains("PartName=\"" + partName + "\"")) {
            return ct;
        }
        String tag = "<Override PartName=\"" + partName + "\" ContentType=\"" + type + "\"/>";
        return ct.replace("</Types>", tag + "</Types>");
    }

    private static String ensureDefault(String ct, String ext, String type) {
        if (ct.contains("Extension=\"" + ext + "\"")) {
            return ct;
        }
        String tag = "<Default Extension=\"" + ext + "\" ContentType=\"" + type + "\"/>";
        return ct.replace("</Types>", tag + "</Types>");
    }

    private static String inner(String xml, String tag) {
        Matcher m = Pattern.compile("(?is)<" + tag + "\\b[^>]*>(.*)</" + tag + ">").matcher(xml);
        return m.find() ? m.group(1) : null;
    }

    private static java.util.List<String> tags(String xml, Pattern p) {
        java.util.List<String> out = new java.util.ArrayList<String>();
        Matcher m = p.matcher(xml);
        while (m.find()) {
            out.add(m.group());
        }
        return out;
    }

    private static boolean zipHas(Path xlsx, String name) throws IOException {
        try (ZipFile zf = new ZipFile(xlsx.toFile())) {
            return zf.getEntry(name) != null;
        }
    }

    private static void extractTo(Path xlsx, String name, Path dest) throws IOException {
        try (ZipFile zf = new ZipFile(xlsx.toFile());
             InputStream in = zf.getInputStream(zf.getEntry(name));
             OutputStream out = Files.newOutputStream(dest)) {
            copy(in, out);
        }
    }

    private static String readZipText(Path xlsx, String name, int max) throws IOException {
        try (ZipFile zf = new ZipFile(xlsx.toFile())) {
            return readZipText(zf, name, max);
        }
    }

    private static String readZipText(ZipFile zf, String name, int max) throws IOException {
        ZipArchiveEntry e = zf.getEntry(name);
        if (e == null) {
            throw new IOException("缺少部件 " + name);
        }
        try (InputStream in = zf.getInputStream(e)) {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int total = 0;
            int n;
            while ((n = in.read(buf)) > 0 && total < max) {
                int take = Math.min(n, max - total);
                bos.write(buf, 0, take);
                total += take;
            }
            return bos.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
    }

    private static String sheetRelsPath(String sheetPath) {
        int slash = sheetPath.lastIndexOf('/');
        String dir = slash >= 0 ? sheetPath.substring(0, slash) : "";
        String file = slash >= 0 ? sheetPath.substring(slash + 1) : sheetPath;
        return dir + "/_rels/" + file + ".rels";
    }

    private static String resolveFrom(String sheetPath, String target) {
        String t = target.replace('\\', '/');
        if (t.startsWith("/")) {
            return t.substring(1);
        }
        if (t.startsWith("../")) {
            return "xl/" + t.substring(3);
        }
        int slash = sheetPath.lastIndexOf('/');
        String dir = slash >= 0 ? sheetPath.substring(0, slash + 1) : "";
        return dir + t;
    }

    private static String normalizeTarget(String target) {
        String t = target == null ? "" : target.trim();
        if (t.startsWith("/")) {
            t = t.substring(1);
        }
        if (!t.startsWith("xl/")) {
            t = "xl/" + t.replaceFirst("^/", "");
        }
        return t;
    }

    private static String attr(String tag, String key) {
        Matcher m = ATTR.matcher(tag);
        while (m.find()) {
            if (key.equals(m.group(1))) {
                return m.group(2);
            }
        }
        return null;
    }

    private static String normalize(String s) {
        return s == null ? "" : s.replace("&amp;", "&").trim();
    }

    private static void deleteTree(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try {
            Files.walk(dir)
                    .sorted(java.util.Comparator.reverseOrder())
                    .forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException ignore) {
                            // ignore
                        }
                    });
        } catch (IOException ignore) {
            // ignore
        }
    }
}
