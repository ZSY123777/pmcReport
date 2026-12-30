package com.pva.bottleneck;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * 把用户原件里的外部工作簿链接部件原样带入导出的 xlsx。
 *
 * <p>投产计划常见公式形如 {@code [1]光学投产汇总!A1:B2}。公式中的 {@code [1]}
 * 对应 workbook.xml 里 {@code externalReferences} 的第 1 项；若只复制公式而不复制
 * externalLinks 部件，Excel 会判定公式损坏并删除。</p>
 */
final class BnExternalLinksPreserver {

    private static final String WORKBOOK = "xl/workbook.xml";
    private static final String WORKBOOK_RELS = "xl/_rels/workbook.xml.rels";
    private static final String CONTENT_TYPES = "[Content_Types].xml";
    private static final String EXTERNAL_LINK_REL =
            "http://schemas.openxmlformats.org/officeDocument/2006/relationships/externalLink";
    private static final String EXTERNAL_LINK_CT =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.externalLink+xml";

    private static final Pattern EXTERNAL_REFS = Pattern.compile(
            "<externalReferences\\b[^>]*>.*?</externalReferences\\s*>", Pattern.DOTALL);
    private static final Pattern EXTERNAL_REF = Pattern.compile(
            "<externalReference\\b[^>]*\\s(?:[A-Za-z0-9_]+:)?id=\\\"([^\\\"]+)\\\"[^>]*/?>");
    private static final Pattern RELATIONSHIP = Pattern.compile(
            "<Relationship\\b[^>]*/?>", Pattern.DOTALL);
    private static final Pattern REL_ID = Pattern.compile("\\bId=\\\"rId(\\d+)\\\"");

    private BnExternalLinksPreserver() {
    }

    /** 原件是 xlsx 且确实声明了外部工作簿时，才可以保留外链公式。 */
    static boolean canPreserve(Path original) {
        if (original == null || !Files.isRegularFile(original)
                || !original.getFileName().toString().toLowerCase().endsWith(".xlsx")) {
            return false;
        }
        try (ZipFile zip = new ZipFile(original.toFile())) {
            return !readSourceLinks(zip).isEmpty();
        } catch (Exception ignored) {
            return false;
        }
    }

    /** 原件没有可复制的外链部件时原样返回。 */
    static byte[] preserve(byte[] xlsx, Path original) throws IOException {
        if (xlsx == null || xlsx.length == 0 || original == null
                || !Files.isRegularFile(original)
                || !original.getFileName().toString().toLowerCase().endsWith(".xlsx")) {
            return xlsx;
        }
        Path in = Files.createTempFile("bn-external-target-", ".xlsx");
        Path tmp = Files.createTempFile("bn-external-links-", ".xlsx");
        try (ZipFile source = new ZipFile(original.toFile())) {
            List<SourceLink> links = readSourceLinks(source);
            if (links.isEmpty()) {
                return xlsx;
            }
            Files.write(in, xlsx);
            try (ZipFile target = new ZipFile(in.toFile());
                 ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(tmp))) {
                writeMerged(source, target, links, out);
            }
            return Files.readAllBytes(tmp);
        } finally {
            Files.deleteIfExists(in);
            Files.deleteIfExists(tmp);
        }
    }

    private static void writeMerged(ZipFile source, ZipFile target, List<SourceLink> links,
                                    ZipOutputStream out) throws IOException {
        String workbook = readEntryText(target, WORKBOOK);
        String rels = readEntryText(target, WORKBOOK_RELS);
        String contentTypes = readEntryText(target, CONTENT_TYPES);
        if (workbook == null || rels == null || contentTypes == null) {
            throw new IOException("导出工作簿缺少必要的 OOXML 部件");
        }

        Set<String> names = new HashSet<>();
        Enumeration<? extends ZipEntry> en = target.entries();
        while (en.hasMoreElements()) {
            names.add(en.nextElement().getName());
        }

        int nextRelId = maxRelId(rels) + 1;
        StringBuilder refsXml = new StringBuilder();
        StringBuilder relsXml = new StringBuilder();
        StringBuilder overrides = new StringBuilder();
        List<ZipEntry> extraEntries = new ArrayList<>();
        List<byte[]> extraData = new ArrayList<>();

        for (SourceLink link : links) {
            String targetPath = uniquePath(names, link.path);
            String targetName = targetPath.substring(targetPath.lastIndexOf('/') + 1);
            String targetRels = "xl/externalLinks/_rels/" + targetName + ".rels";

            String relId = "rId" + nextRelId++;
            refsXml.append("<externalReference r:id=\"").append(relId).append("\"/>");
            relsXml.append("<Relationship Id=\"").append(relId).append("\" Type=\"")
                    .append(EXTERNAL_LINK_REL).append("\" Target=\"externalLinks/")
                    .append(targetName).append("\"/>");
            overrides.append("<Override PartName=\"/").append(targetPath)
                    .append("\" ContentType=\"").append(EXTERNAL_LINK_CT).append("\"/>");

            extraEntries.add(new ZipEntry(targetPath));
            extraData.add(link.data);
            if (link.relsData != null) {
                extraEntries.add(new ZipEntry(targetRels));
                extraData.add(link.relsData);
            }
        }

        workbook = addExternalReferences(workbook, refsXml.toString());
        rels = addBeforeClose(rels, "Relationships", relsXml.toString());
        contentTypes = addBeforeClose(contentTypes, "Types", overrides.toString());

        en = target.entries();
        while (en.hasMoreElements()) {
            ZipEntry entry = en.nextElement();
            String name = entry.getName();
            byte[] data = null;
            if (WORKBOOK.equals(name)) {
                data = workbook.getBytes(StandardCharsets.UTF_8);
            } else if (WORKBOOK_RELS.equals(name)) {
                data = rels.getBytes(StandardCharsets.UTF_8);
            } else if (CONTENT_TYPES.equals(name)) {
                data = contentTypes.getBytes(StandardCharsets.UTF_8);
            }
            out.putNextEntry(new ZipEntry(name));
            if (data != null) {
                out.write(data);
            } else {
                copy(target, entry, out);
            }
            out.closeEntry();
        }
        for (int i = 0; i < extraEntries.size(); i++) {
            out.putNextEntry(extraEntries.get(i));
            out.write(extraData.get(i));
            out.closeEntry();
        }
    }

    private static List<SourceLink> readSourceLinks(ZipFile source) throws IOException {
        List<SourceLink> out = new ArrayList<>();
        String workbook = readEntryText(source, WORKBOOK);
        String rels = readEntryText(source, WORKBOOK_RELS);
        if (workbook == null || rels == null) {
            return out;
        }
        Matcher refs = EXTERNAL_REFS.matcher(workbook);
        if (!refs.find()) {
            return out;
        }
        Map<String, String> targets = new HashMap<>();
        Matcher rm = RELATIONSHIP.matcher(rels);
        while (rm.find()) {
            String tag = rm.group();
            if (!EXTERNAL_LINK_REL.equals(attr(tag, "Type"))) {
                continue;
            }
            String id = attr(tag, "Id");
            String target = attr(tag, "Target");
            if (id != null && target != null) {
                targets.put(id, target);
            }
        }
        Matcher em = EXTERNAL_REF.matcher(refs.group());
        while (em.find()) {
            String target = targets.get(em.group(1));
            if (target == null) {
                continue;
            }
            String path = resolvePart(target);
            ZipEntry entry = source.getEntry(path);
            if (entry == null) {
                continue;
            }
            String name = path.substring(path.lastIndexOf('/') + 1);
            String relsPath = "xl/externalLinks/_rels/" + name + ".rels";
            ZipEntry relsEntry = source.getEntry(relsPath);
            out.add(new SourceLink(path, readEntry(source, entry),
                    relsEntry == null ? null : readEntry(source, relsEntry)));
        }
        return out;
    }

    private static String resolvePart(String target) {
        String t = target.replace('\\', '/');
        if (t.startsWith("/")) {
            return t.substring(1);
        }
        if (t.startsWith("xl/")) {
            return t;
        }
        return "xl/" + t;
    }

    private static String uniquePath(Set<String> names, String sourcePath) {
        String base = sourcePath.substring(sourcePath.lastIndexOf('/') + 1);
        String candidate = "xl/externalLinks/" + base;
        int n = 2;
        while (names.contains(candidate)) {
            int dot = base.lastIndexOf('.');
            String stem = dot < 0 ? base : base.substring(0, dot);
            String ext = dot < 0 ? "" : base.substring(dot);
            candidate = "xl/externalLinks/" + stem + "_" + n++ + ext;
        }
        names.add(candidate);
        return candidate;
    }

    private static String addExternalReferences(String workbook, String refs) {
        Matcher existing = EXTERNAL_REFS.matcher(workbook);
        if (existing.find()) {
            String block = existing.group();
            String merged = block.substring(0, block.lastIndexOf("</externalReferences>"))
                    + refs + "</externalReferences>";
            return workbook.substring(0, existing.start()) + merged + workbook.substring(existing.end());
        }
        int sheetsEnd = workbook.indexOf("</sheets>");
        if (sheetsEnd < 0) {
            throw new IllegalStateException("workbook.xml 缺少 sheets");
        }
        int at = sheetsEnd + "</sheets>".length();
        return workbook.substring(0, at) + "<externalReferences>" + refs
                + "</externalReferences>" + workbook.substring(at);
    }

    private static String addBeforeClose(String xml, String tag, String addition) {
        String close = "</" + tag + ">";
        int at = xml.lastIndexOf(close);
        if (at < 0) {
            throw new IllegalStateException("缺少 " + close);
        }
        return xml.substring(0, at) + addition + xml.substring(at);
    }

    private static int maxRelId(String rels) {
        int max = 0;
        Matcher m = REL_ID.matcher(rels);
        while (m.find()) {
            max = Math.max(max, Integer.parseInt(m.group(1)));
        }
        return max;
    }

    private static String attr(String tag, String name) {
        Matcher m = Pattern.compile("\\b" + name + "=\\\"([^\\\"]*)\\\"").matcher(tag);
        return m.find() ? m.group(1) : null;
    }

    private static String readEntryText(ZipFile zip, String name) throws IOException {
        byte[] data = readEntry(zip, name);
        return data == null ? null : new String(data, StandardCharsets.UTF_8);
    }

    private static byte[] readEntry(ZipFile zip, String name) throws IOException {
        ZipEntry entry = zip.getEntry(name);
        return entry == null ? null : readEntry(zip, entry);
    }

    private static byte[] readEntry(ZipFile zip, ZipEntry entry) throws IOException {
        try (InputStream in = zip.getInputStream(entry)) {
            return in.readAllBytes();
        }
    }

    private static void copy(ZipFile zip, ZipEntry entry, ZipOutputStream out) throws IOException {
        try (InputStream in = zip.getInputStream(entry)) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) {
                if (n > 0) {
                    out.write(buf, 0, n);
                }
            }
        }
    }

    private static final class SourceLink {
        final String path;
        final byte[] data;
        final byte[] relsData;

        SourceLink(String path, byte[] data, byte[] relsData) {
            this.path = path;
            this.data = data;
            this.relsData = relsData;
        }
    }
}
