package com.pva.bottleneck;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 条件格式填充色：在 zip 后处理阶段直接改 OOXML。
 *
 * <p><b>为什么不用 POI</b>：SXSSF 导出时 {@code createFontFormatting()} /
 * {@code getPatternFormatting()} 都不会在 {@code styles.xml} 里写出可用的 {@code <dxfs>} 填充，
 * 条件格式规则只有 formula、没有 dxfId，Excel 打开就是「有文字没颜色」。</p>
 *
 * <p><b>OOXML 元素顺序（必须遵守）</b>：</p>
 * <pre>
 * numFmts → fonts → fills → borders → cellStyleXfs → cellXfs → cellStyles → dxfs → tableStyles → colors
 * </pre>
 * <p>{@code <dxfs>} 必须排在 {@code <cellStyles>} <b>之后</b>。插错位置（例如放在 cellStyles 前）
 * 会让 Excel 判定 styles.xml 非法，把整段样式丢掉 —— 表现是所有 sheet 边框和底色全部消失。</p>
 */
final class BnConditionalDxfPatcher {

    /** 关键字 → 填充 RGB（AARRGGBB）。顺序固定，dxfId = base + 该顺序。 */
    private static final Map<String, String> FILL_BY_LABEL = new LinkedHashMap<>();

    static {
        FILL_BY_LABEL.put("紧急停线风险", "FFFF0000");
        FILL_BY_LABEL.put("高风险预警", "FFFFFF00");
        FILL_BY_LABEL.put("潜在风险监控", "FF92D050");
        FILL_BY_LABEL.put("新物料/项目导入", "FF00B0F0");
        FILL_BY_LABEL.put(BnOrdGapRiskLabels.HIGH, "FFFF0000");
        FILL_BY_LABEL.put(BnOrdGapRiskLabels.MEDIUM, "FFFFFF00");
        FILL_BY_LABEL.put(BnOrdGapRiskLabels.LOW, "FF92D050");
    }

    private BnConditionalDxfPatcher() {
    }

    /** 同时兼容 {@code <dxfs count="0"/>} 自闭合 与 {@code <dxfs>...</dxfs>}。 */
    private static final Pattern DXFS =
            Pattern.compile("<dxfs\\b([^>]*?)(/>|>(.*?)</dxfs>)", Pattern.DOTALL);

    /**
     * 旧的错误写法：dxf 里只有 {@code fgColor}。
     * <p>条件格式的 dxf 与普通 fills 相反 —— 只有 {@code fgColor} 时 Excel 不渲染底色，
     * 必须写 {@code bgColor}。这里用于幂等迁移，把旧节点剔掉重写。</p>
     */
    private static final Pattern LEGACY_FILL_DXF = Pattern.compile(
            "<dxf><fill><patternFill patternType=\"solid\"><fgColor rgb=\"([^\"]+)\"/>"
                    + "</patternFill></fill></dxf>");

    /**
     * 单个风险色 dxf。
     * <p><b>必须用 {@code bgColor}</b>：Excel 自己在 condFormat 里就是写
     * {@code <fill><patternFill><bgColor rgb="..."/></patternFill></fill>}。
     * 只给 {@code fgColor}（或加 {@code patternType="solid"} 配 fgColor）时，
     * 条件格式命中也只有文字、没有底色。</p>
     */
    private static String fillDxf(String rgb) {
        return "<dxf><fill><patternFill><bgColor rgb=\"" + rgb + "\"/></patternFill></fill></dxf>";
    }

    /**
     * 读 styles.xml 现有的 dxf 数量。
     * 条件格式规则的 dxfId 必须从这个数开始，否则会指向已有的字体色 dxf。
     */
    static int readExistingDxfCount(java.nio.file.Path zipPath) {
        try (org.apache.commons.compress.archivers.zip.ZipFile zf =
                     new org.apache.commons.compress.archivers.zip.ZipFile(zipPath.toFile())) {
            org.apache.commons.compress.archivers.zip.ZipArchiveEntry e = zf.getEntry("xl/styles.xml");
            if (e == null) {
                return 0;
            }
            try (java.io.InputStream in = zf.getInputStream(e)) {
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream(64 * 1024);
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) >= 0) {
                    if (n > 0) {
                        bos.write(buf, 0, n);
                    }
                }
                return existingDxfCount(new String(bos.toByteArray(), StandardCharsets.UTF_8));
            }
        } catch (Exception ex) {
            return 0;
        }
    }

    /** 解析 styles.xml 里 dxf 数量（自闭合为 0）。 */
    static int existingDxfCount(String stylesXml) {
        if (stylesXml == null || stylesXml.isEmpty()) {
            return 0;
        }
        Matcher m = DXFS.matcher(stylesXml);
        if (!m.find()) {
            return 0;
        }
        String inner = m.group(3);
        if (inner == null || inner.isEmpty()) {
            return 0;
        }
        return countDxf(inner);
    }

    /**
     * 往 styles.xml 追加风险色 dxfs。
     * <p>位置固定在 {@code </cellStyles>} 之后（没有则退回 {@code </styleSheet>} 前），
     * 保证符合 OOXML 的元素顺序。</p>
     */
    static byte[] patchStyles(byte[] xml) {
        if (xml == null || xml.length == 0) {
            return xml;
        }
        String s = new String(xml, StandardCharsets.UTF_8);
        // 先把历史遗留的「只有 fgColor」旧节点迁成 bgColor 写法（幂等）
        String migrated = LEGACY_FILL_DXF.matcher(s).replaceAll(
                mr -> Matcher.quoteReplacement(fillDxf(mr.group(1))));
        boolean changed = !migrated.equals(s);
        s = migrated;
        // 幂等：已按新写法写过风险填充就直接返回
        if (s.contains("FF92D050\"") && s.contains("<bgColor rgb=\"FF92D050\"/>")) {
            return changed ? s.getBytes(StandardCharsets.UTF_8) : xml;
        }
        StringBuilder dxf = new StringBuilder();
        for (String rgb : FILL_BY_LABEL.values()) {
            dxf.append(fillDxf(rgb));
        }
        String out;
        Matcher m = DXFS.matcher(s);
        if (m.find()) {
            int newCount = existingDxfCount(s) + FILL_BY_LABEL.size();
            String oldInner = m.group(3) == null ? "" : m.group(3);
            String replaced = "<dxfs count=\"" + newCount + "\">" + oldInner + dxf + "</dxfs>";
            out = s.substring(0, m.start()) + replaced + s.substring(m.end());
        } else {
            String block = "<dxfs count=\"" + FILL_BY_LABEL.size() + "\">" + dxf + "</dxfs>";
            // dxfs 在 OOXML 里排在 cellStyles 之后、tableStyles 之前。
            int at = BnStylesXmlNormalizer.indexAfter(s, "</cellStyles>");
            if (at < 0) {
                at = BnStylesXmlNormalizer.firstOf(s, "<tableStyles", "</styleSheet>");
            }
            if (at < 0) {
                return xml;
            }
            out = s.substring(0, at) + block + s.substring(at);
        }
        return out.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * 给 worksheet 里的 {@code <cfRule>} 按公式中的文字把 dxfId 改到填充色那一段。
     * <p>已有 dxfId 也要覆盖：POI 写的是字体色 dxf 索引，不是我们的填充色。</p>
     */
    static byte[] patchWorksheet(byte[] xml, int base) {
        if (xml == null || xml.length == 0) {
            return xml;
        }
        String s = new String(xml, StandardCharsets.UTF_8);
        if (!s.contains("<cfRule") || !s.contains("风险")) {
            return xml;
        }
        Matcher m = Pattern.compile("<cfRule\\b([^>]*)>(.*?)</cfRule>", Pattern.DOTALL).matcher(s);
        StringBuilder out = new StringBuilder(s.length() + 256);
        int last = 0;
        boolean changed = false;
        while (m.find()) {
            String attrs = m.group(1);
            String body = m.group(2);
            int dxfId = dxfIdFor(body, base);
            if (dxfId < 0) {
                continue;
            }
            String newAttrs = attrs.replaceAll("\\s+dxfId=\"\\d+\"", "");
            out.append(s, last, m.start());
            out.append("<cfRule").append(newAttrs).append(" dxfId=\"").append(dxfId).append("\">")
                    .append(body).append("</cfRule>");
            last = m.end();
            changed = true;
        }
        if (!changed) {
            return xml;
        }
        out.append(s.substring(last));
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static int dxfIdFor(String ruleBody, int base) {
        int i = 0;
        for (String label : FILL_BY_LABEL.keySet()) {
            if (ruleBody.contains(label)) {
                return base + i;
            }
            i++;
        }
        return -1;
    }

    private static int countDxf(String inner) {
        int n = 0;
        int i = 0;
        while ((i = inner.indexOf("<dxf>", i)) >= 0) {
            n++;
            i += 5;
        }
        return n;
    }
}
