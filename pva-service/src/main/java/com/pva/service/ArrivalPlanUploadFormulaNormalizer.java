package com.pva.service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 上传时处理公式：
 * <ul>
 *   <li>引用本工作簿其它 Sheet / 本表单元格的公式原样保留；</li>
 *   <li>引用本地或其它工作簿的外链公式，改成当时的缓存值。</li>
 * </ul>
 */
public final class ArrivalPlanUploadFormulaNormalizer {

    /**
     * 外链写法：{@code [1]Sheet1!A1}、{@code [Book.xlsx]Sheet1!A1}、
     * {@code 'C:\dir\[Book.xlsx]Sheet1'!A1}。
     * 不用单独的 {@code Table1[Col]} 当外链。
     */
    private static final Pattern EXTERNAL_FORMULA = Pattern.compile(
            "\\[[0-9]+\\]|\\[[^\\]]+\\.(xlsx|xlsm|xls|xlsb)\\]|'[^']*\\[[^\\]]+\\][^']*'!",
            Pattern.CASE_INSENSITIVE);

    private ArrivalPlanUploadFormulaNormalizer() {
    }

    public static byte[] normalize(byte[] xlsx) throws IOException {
        if (xlsx == null || xlsx.length == 0) {
            return xlsx;
        }
        // 直接在 OOXML 里把外链公式格换成缓存值，内部公式原字节保留。
        // 不要用 POI 整本重写：大表有几百万个单元格，上传会卡几十秒。
        byte[] patched = patchExternalFormulas(xlsx);
        // 公式转值后，workbook 里仍可能声明 externalLinks；不删掉的话
        // ONLYOFFICE/Excel 仍会按本地路径找源文件，在线报错的问题还在。
        return stripExternalLinks(patched);
    }

    /** 删除 OOXML 里的外部工作簿链接声明、关系与部件。 */
    static byte[] stripExternalLinks(byte[] xlsx) throws IOException {
        final Pattern externalRefs = Pattern.compile(
                "<(?:[A-Za-z0-9_]+:)?externalReferences\\b[^>]*>.*?</(?:[A-Za-z0-9_]+:)?externalReferences\\s*>",
                Pattern.DOTALL);
        final Pattern externalRel = Pattern.compile(
                "<Relationship\\b[^>]*Type=\"[^\"]*/externalLink\"[^>]*/>", Pattern.CASE_INSENSITIVE);
        final Pattern externalOverride = Pattern.compile(
                "<Override\\b[^>]*PartName=\"/xl/externalLinks/[^\"]*\"[^>]*/>", Pattern.CASE_INSENSITIVE);
        boolean changed = false;
        ByteArrayOutputStream out = new ByteArrayOutputStream(xlsx.length);
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(xlsx));
             ZipOutputStream zout = new ZipOutputStream(out)) {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                String name = entry.getName();
                if (name.startsWith("xl/externalLinks/")) {
                    changed = true;
                    continue;
                }
                byte[] data = readEntry(zin);
                if ("xl/workbook.xml".equals(name)) {
                    String text = new String(data, StandardCharsets.UTF_8);
                    String next = externalRefs.matcher(text).replaceAll("");
                    if (!next.equals(text)) {
                        changed = true;
                        data = next.getBytes(StandardCharsets.UTF_8);
                    }
                } else if ("xl/_rels/workbook.xml.rels".equals(name)) {
                    String text = new String(data, StandardCharsets.UTF_8);
                    String next = externalRel.matcher(text).replaceAll("");
                    if (!next.equals(text)) {
                        changed = true;
                        data = next.getBytes(StandardCharsets.UTF_8);
                    }
                } else if ("[Content_Types].xml".equals(name)) {
                    String text = new String(data, StandardCharsets.UTF_8);
                    String next = externalOverride.matcher(text).replaceAll("");
                    if (!next.equals(text)) {
                        changed = true;
                        data = next.getBytes(StandardCharsets.UTF_8);
                    }
                }
                zout.putNextEntry(new ZipEntry(name));
                zout.write(data);
                zout.closeEntry();
            }
        }
        return changed ? out.toByteArray() : xlsx;
    }

    private static byte[] readEntry(ZipInputStream zin) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = zin.read(buf)) >= 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    public static boolean isExternalFormula(String formula) {
        if (formula == null || formula.isEmpty()) {
            return false;
        }
        if (EXTERNAL_FORMULA.matcher(formula).find()) {
            return true;
        }
        // POI 读出来的外链一定带 [Book] 或 [1]，并且通常跟 Sheet!
        int lb = formula.indexOf('[');
        int rb = formula.indexOf(']');
        return lb >= 0 && rb > lb && (formula.indexOf('!', rb) > rb
                || formula.substring(lb + 1, rb).matches("[0-9]+")
                || formula.substring(lb + 1, rb).toLowerCase(java.util.Locale.ROOT).contains(".xls"));
    }

    private static final Pattern CELL_XML = Pattern.compile(
            "<c\\b([^>]*)>(.*?)</c>", Pattern.DOTALL);
    private static final Pattern FORMULA_XML = Pattern.compile(
            "<f\\b([^>]*)>(.*?)</f>|<f\\b([^>]*)/>", Pattern.DOTALL);
    private static final Pattern SI_ATTR = Pattern.compile("\\bsi=\"([^\"]*)\"");
    private static final Pattern T_ATTR = Pattern.compile("\\bt=\"([^\"]*)\"");

    /** 遍历所有 worksheet XML，把外链公式格替换成原缓存值；内部公式字节不动。 */
    private static byte[] patchExternalFormulas(byte[] xlsx) throws IOException {
        int[] converted = new int[]{0};
        ByteArrayOutputStream out = new ByteArrayOutputStream(xlsx.length);
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(xlsx));
             ZipOutputStream zout = new ZipOutputStream(out)) {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                String name = entry.getName();
                byte[] data = readEntry(zin);
                if (name.startsWith("xl/worksheets/") && name.endsWith(".xml")) {
                    data = patchWorksheetExternalFormulas(data, converted);
                }
                zout.putNextEntry(new ZipEntry(name));
                zout.write(data);
                zout.closeEntry();
            }
        }
        return converted[0] > 0 ? out.toByteArray() : xlsx;
    }

    private static byte[] patchWorksheetExternalFormulas(byte[] xml, int[] converted) {
        String sheet = new String(xml, StandardCharsets.UTF_8);
        if (sheet.indexOf("<f") < 0) {
            return xml;
        }
        // 共享公式：master 决定整组是否外链，follower 自己没有公式文本。
        Map<String, Boolean> sharedExternal = new HashMap<String, Boolean>();
        Matcher cells = CELL_XML.matcher(sheet);
        while (cells.find()) {
            String body = cells.group(2);
            if (body.indexOf("<f") < 0) {
                continue;
            }
            Matcher formulas = FORMULA_XML.matcher(body);
            while (formulas.find()) {
                String attrs = formulaAttrs(formulas);
                String text = formulaText(formulas);
                String si = attr(attrs, SI_ATTR);
                if (si != null && !text.isEmpty() && isShared(attrs)) {
                    sharedExternal.put(si, isExternalFormula(decodeXml(text)));
                }
            }
        }

        cells.reset();
        StringBuffer out = new StringBuffer(sheet.length());
        boolean changed = false;
        while (cells.find()) {
            String attrs = cells.group(1);
            String body = cells.group(2);
            if (body.indexOf("<f") < 0) {
                cells.appendReplacement(out, Matcher.quoteReplacement(cells.group(0)));
                continue;
            }
            Matcher formulas = FORMULA_XML.matcher(body);
            StringBuffer bodyOut = new StringBuffer(body.length());
            boolean cellChanged = false;
            while (formulas.find()) {
                String fAttrs = formulaAttrs(formulas);
                String fText = formulaText(formulas);
                boolean external;
                if (isShared(fAttrs)) {
                    String si = attr(fAttrs, SI_ATTR);
                    external = fText.isEmpty()
                            ? Boolean.TRUE.equals(sharedExternal.get(si))
                            : isExternalFormula(decodeXml(fText));
                } else {
                    external = isExternalFormula(decodeXml(fText));
                }
                if (external) {
                    // 只删 <f>，保留 <v> 缓存值、样式和单元格类型。
                    formulas.appendReplacement(bodyOut, "");
                    cellChanged = true;
                } else {
                    formulas.appendReplacement(bodyOut,
                            Matcher.quoteReplacement(formulas.group(0)));
                }
            }
            formulas.appendTail(bodyOut);
            if (cellChanged) {
                converted[0]++;
                String replacement = "<c" + attrs + ">" + bodyOut + "</c>";
                cells.appendReplacement(out, Matcher.quoteReplacement(replacement));
                changed = true;
            } else {
                cells.appendReplacement(out, Matcher.quoteReplacement(cells.group(0)));
            }
        }
        cells.appendTail(out);
        return changed ? out.toString().getBytes(StandardCharsets.UTF_8) : xml;
    }

    private static String formulaAttrs(Matcher m) {
        return m.group(1) != null ? m.group(1) : (m.group(3) == null ? "" : m.group(3));
    }

    private static String formulaText(Matcher m) {
        return m.group(2) == null ? "" : m.group(2);
    }

    private static boolean isShared(String attrs) {
        return "shared".equals(attr(attrs, T_ATTR));
    }

    private static String attr(String attrs, Pattern pattern) {
        if (attrs == null) {
            return null;
        }
        Matcher m = pattern.matcher(attrs);
        return m.find() ? m.group(1) : null;
    }

    private static String decodeXml(String text) {
        if (text == null || text.indexOf('&') < 0) {
            return text;
        }
        return text.replace("&lt;", "<").replace("&gt;", ">")
                .replace("&quot;", "\"").replace("&apos;", "'")
                .replace("&amp;", "&");
    }
}
