package com.pva.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * xlsx 样式表瘦身：**只删「没被任何单元格引用」的样式条目，显示效果完全不变**。
 *
 * <h2>为什么需要</h2>
 * <p>到料计划的 xlsx 被反复另存后，{@code styles.xml} 里堆了大量垃圾：
 * 实测一份 7.5MB 的表，{@code cellStyleXfs} 有 <b>55993</b> 条、{@code cellStyles}
 * 也有 <b>55993</b> 条，合计 <b>14.5MB</b>，而 {@code cellXfs} 真正引用的只有
 * <b>111</b> 个。ONLYOFFICE 打开/保存都要把这 14.5MB 全解析一遍 —— 这就是
 * 「表格打开慢、保存慢」的主因，跟 Sheet 数量关系不大。</p>
 *
 * <h2>为什么无损</h2>
 * <ul>
 *   <li>单元格用的是 {@code cellXfs} 里的下标（{@code <c s="123">}），
 *       这一组<b>原样保留、顺序不动</b>；</li>
 *   <li>只压缩 {@code cellStyleXfs}（命名样式的基底），并把 {@code cellXfs}
 *       里的 {@code xfId} 重映射到新下标；</li>
 *   <li>{@code cellStyles} 只是「样式库」里的命名项，没有任何单元格靠下标引用它，
 *       因此只留 {@code xfId} 仍有效的那些。</li>
 * </ul>
 * <p>结果：边框、底色、字体、数字格式、条件格式（{@code dxfs}）全部不动，
 * 只是把死数据删掉。</p>
 */
@Slf4j
@Service
public class XlsxStyleCompactor {

    /** 瘦身结果。 */
    public static final class Result {
        public final byte[] data;
        /** 原始 cellStyleXfs 条数 */
        public final int beforeXfs;
        /** 保留的 cellStyleXfs 条数 */
        public final int afterXfs;
        /** 原始 cellStyles 条数 */
        public final int beforeStyles;
        /** 保留的 cellStyles 条数 */
        public final int afterStyles;

        Result(byte[] data, int beforeXfs, int afterXfs, int beforeStyles, int afterStyles) {
            this.data = data;
            this.beforeXfs = beforeXfs;
            this.afterXfs = afterXfs;
            this.beforeStyles = beforeStyles;
            this.afterStyles = afterStyles;
        }
    }

    /**
     * 压缩 {@code xl/styles.xml}。没有可压缩内容时原样返回。
     */
    public Result compact(byte[] xlsx) throws IOException {
        if (xlsx == null || xlsx.length == 0) {
            throw new IOException("文件为空");
        }
        byte[] styles = readEntry(xlsx, "xl/styles.xml");
        if (styles == null) {
            return new Result(xlsx, 0, 0, 0, 0);
        }
        String xml = new String(styles, StandardCharsets.UTF_8);
        long t0 = System.currentTimeMillis();

        // 1) 切出三块（cellXfs 原样保留，只改 xfId）
        Block cxfs = block(xml, "cellXfs");
        Block csxfs = block(xml, "cellStyleXfs");
        Block cstyles = block(xml, "cellStyles");
        if (cxfs == null || csxfs == null) {
            return new Result(xlsx, 0, 0, 0, 0);
        }

        List<String> cxItems = items(csxfs.inner, "xf");
        List<String> cellXfItems = items(cxfs.inner, "xf");
        if (cxItems.isEmpty()) {
            return new Result(xlsx, 0, 0, 0, 0);
        }

        // 2) cellXfs 用到的 cellStyleXfs 下标
        Set<Integer> used = new HashSet<Integer>();
        used.add(0);
        for (String xf : cellXfItems) {
            Integer id = intAttr(xf, "xfId");
            if (id != null && id >= 0 && id < cxItems.size()) {
                used.add(id);
            }
        }
        // 3) 保留的被引用项，建立 旧下标 → 新下标
        Map<Integer, Integer> remap = new HashMap<Integer, Integer>();
        List<String> keptXfs = new ArrayList<String>();
        for (int i = 0; i < cxItems.size(); i++) {
            if (used.contains(i)) {
                remap.put(i, keptXfs.size());
                keptXfs.add(cxItems.get(i));
            }
        }
        if (keptXfs.isEmpty()) {
            return new Result(xlsx, cxItems.size(), cxItems.size(), 0, 0);
        }
        // 4) 重写 cellXfs 的 xfId（其它属性一个不动）
        List<String> newCellXfs = new ArrayList<String>(cellXfItems.size());
        for (String xf : cellXfItems) {
            Integer id = intAttr(xf, "xfId");
            if (id == null) {
                newCellXfs.add(xf);
                continue;
            }
            Integer to = remap.get(id);
            newCellXfs.add(to == null ? removeAttr(xf, "xfId") : setIntAttr(xf, "xfId", to));
        }
        // 5) cellStyles 只留 xfId 仍有效的（并重映射）
        List<String> styleItems = cstyles == null
                ? new ArrayList<String>() : items(cstyles.inner, "cellStyle");
        List<String> newStyles = new ArrayList<String>();
        for (String st : styleItems) {
            Integer id = intAttr(st, "xfId");
            if (id == null) {
                continue;
            }
            Integer to = remap.get(id);
            if (to != null) {
                newStyles.add(setIntAttr(st, "xfId", to));
            }
        }
        // 至少要留一条「常规」样式，否则 DS 认为样式表损坏
        if (newStyles.isEmpty()) {
            String def = keptXfs.isEmpty() ? "" : keptXfs.get(0);
            int zero = 0;
            for (Map.Entry<Integer, Integer> e : remap.entrySet()) {
                if (e.getKey() == 0) {
                    zero = e.getValue();
                }
            }
            newStyles.add("<cellStyle name=\"Normal\" xfId=\"" + zero + "\" builtinId=\"0\"/>");
            if (def == null) {
                newStyles.clear();
            }
        }

        if (keptXfs.size() == cxItems.size() && newStyles.size() == styleItems.size()) {
            // 没什么可省的
            return new Result(xlsx, cxItems.size(), cxItems.size(),
                    styleItems.size(), styleItems.size());
        }

        // 6) 拼回 styles.xml
        StringBuilder out = new StringBuilder(xml.length() / 6);
        out.append(xml, 0, csxfs.start);
        out.append("<cellStyleXfs count=\"").append(keptXfs.size()).append("\">");
        for (String s : keptXfs) {
            out.append(s);
        }
        out.append("</cellStyleXfs>");
        out.append(xml, csxfs.end, cxfs.start);
        out.append("<cellXfs count=\"").append(newCellXfs.size()).append("\">");
        for (String s : newCellXfs) {
            out.append(s);
        }
        out.append("</cellXfs>");
        if (cstyles != null) {
            out.append(xml, cxfs.end, cstyles.start);
            out.append("<cellStyles count=\"").append(newStyles.size()).append("\">");
            for (String s : newStyles) {
                out.append(s);
            }
            out.append("</cellStyles>");
            out.append(xml, cstyles.end, xml.length());
        } else {
            out.append(xml, cxfs.end, xml.length());
        }

        byte[] newStylesXml = out.toString().getBytes(StandardCharsets.UTF_8);
        byte[] packed = repack(xlsx, newStylesXml);
        log.info("样式表瘦身 {}KB→{}KB cellStyleXfs {}→{} cellStyles {}→{} 耗时={}ms",
                styles.length / 1024, newStylesXml.length / 1024,
                cxItems.size(), keptXfs.size(),
                styleItems.size(), newStyles.size(),
                System.currentTimeMillis() - t0);
        return new Result(packed, cxItems.size(), keptXfs.size(),
                styleItems.size(), newStyles.size());
    }

    // ── 工具 ────────────────────────────────────────────────

    private static final class Block {
        final int start;
        final int end;
        final String inner;

        Block(int start, int end, String inner) {
            this.start = start;
            this.end = end;
            this.inner = inner;
        }
    }

    /** 定位 {@code <tag …>inner</tag>}（也支持自闭合，inner 为空）。 */
    private static Block block(String xml, String tag) {
        int s = xml.indexOf("<" + tag);
        if (s < 0) {
            return null;
        }
        int gt = xml.indexOf('>', s);
        if (gt < 0) {
            return null;
        }
        if (xml.charAt(gt - 1) == '/') {
            return new Block(s, gt + 1, "");
        }
        int close = xml.indexOf("</" + tag + ">", gt);
        if (close < 0) {
            return null;
        }
        return new Block(s, close + ("</" + tag + ">").length(), xml.substring(gt + 1, close));
    }

    /** 从 inner 里逐个取出 {@code <name …/>} 或 {@code <name …>…</name>}。 */
    private static List<String> items(String inner, String name) {
        List<String> out = new ArrayList<String>();
        if (inner == null || inner.isEmpty()) {
            return out;
        }
        String open = "<" + name;
        String closeTag = "</" + name + ">";
        int idx = 0;
        while (true) {
            int s = inner.indexOf(open, idx);
            if (s < 0) {
                break;
            }
            int gt = inner.indexOf('>', s);
            if (gt < 0) {
                break;
            }
            if (inner.charAt(gt - 1) == '/') {
                out.add(inner.substring(s, gt + 1));
                idx = gt + 1;
                continue;
            }
            int c = inner.indexOf(closeTag, gt);
            if (c < 0) {
                break;
            }
            out.add(inner.substring(s, c + closeTag.length()));
            idx = c + closeTag.length();
        }
        return out;
    }

    private static Integer intAttr(String tag, String key) {
        String v = strAttr(tag, key);
        if (v == null) {
            return null;
        }
        try {
            return Integer.valueOf(v.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String strAttr(String tag, String key) {
        String p = " " + key + "=\"";
        int i = tag.indexOf(p);
        if (i < 0) {
            return null;
        }
        int q = i + p.length();
        int e = tag.indexOf('"', q);
        return e < 0 ? null : tag.substring(q, e);
    }

    private static String setIntAttr(String tag, String key, int value) {
        String p = " " + key + "=\"";
        int i = tag.indexOf(p);
        if (i < 0) {
            return tag;
        }
        int q = i + p.length();
        int e = tag.indexOf('"', q);
        if (e < 0) {
            return tag;
        }
        return tag.substring(0, q) + value + tag.substring(e);
    }

    private static String removeAttr(String tag, String key) {
        String p = " " + key + "=\"";
        int i = tag.indexOf(p);
        if (i < 0) {
            return tag;
        }
        int q = i + p.length();
        int e = tag.indexOf('"', q);
        if (e < 0) {
            return tag;
        }
        return tag.substring(0, i) + tag.substring(e + 1);
    }

    private static byte[] readEntry(byte[] zipBytes, String name) throws IOException {
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (!name.equals(e.getName())) {
                    continue;
                }
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[65536];
                int n;
                while ((n = zin.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
                return out.toByteArray();
            }
        }
        return null;
    }

    private static byte[] repack(byte[] xlsx, byte[] newStylesXml) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(xlsx.length);
        byte[] buf = new byte[65536];
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(xlsx));
             ZipOutputStream zout = new ZipOutputStream(out)) {
            zout.setLevel(Deflater.BEST_SPEED);
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                String name = entry.getName();
                zout.putNextEntry(new ZipEntry(name));
                if ("xl/styles.xml".equals(name)) {
                    zout.write(newStylesXml);
                } else {
                    int n;
                    while ((n = zin.read(buf)) > 0) {
                        zout.write(buf, 0, n);
                    }
                }
                zout.closeEntry();
            }
        }
        return out.toByteArray();
    }

    /** 供调试：统计条目数，不做修改。 */
    public Map<String, Integer> stats(byte[] xlsx) throws IOException {
        Map<String, Integer> out = new LinkedHashMap<String, Integer>();
        byte[] styles = readEntry(xlsx, "xl/styles.xml");
        if (styles == null) {
            return out;
        }
        String xml = new String(styles, StandardCharsets.UTF_8);
        out.put("stylesBytes", styles.length);
        Block cxfs = block(xml, "cellXfs");
        Block csxfs = block(xml, "cellStyleXfs");
        Block cstyles = block(xml, "cellStyles");
        out.put("cellXfs", cxfs == null ? 0 : items(cxfs.inner, "xf").size());
        out.put("cellStyleXfs", csxfs == null ? 0 : items(csxfs.inner, "xf").size());
        out.put("cellStyles", cstyles == null ? 0 : items(cstyles.inner, "cellStyle").size());
        return out;
    }
}
