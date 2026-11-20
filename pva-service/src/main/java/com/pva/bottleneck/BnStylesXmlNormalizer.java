package com.pva.bottleneck;

import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 补齐 POI 写出 styles 时缺失的默认 xf 属性，并保证 OOXML 顶层元素顺序合法。
 *
 * <p><b>为什么必须管顺序</b>：{@code styles.xml} 的顶层子元素是 sequence，
 * 顺序错了 Excel 会判定文件非法，直接把整段样式丢掉 —— 表现就是所有 sheet
 * 边框和底色全部消失，并提示「已删除的部件：/xl/styles.xml」。</p>
 *
 * <p>合法顺序：</p>
 * <pre>numFmts → fonts → fills → borders → cellStyleXfs → cellXfs → cellStyles → dxfs → tableStyles</pre>
 *
 * <p><b>踩过的坑</b>：POI 会写出 {@code <cellStyles>}，但位置在 {@code <dxfs>} 之后
 * （即已经是非法顺序）。只判断「有没有 cellStyles」然后跳过是不够的，
 * 必须把已有的 cellStyles <b>搬</b> 到 {@code </cellXfs>} 紧后面。</p>
 */
final class BnStylesXmlNormalizer {

    private BnStylesXmlNormalizer() {
    }

    private static final String CELL_STYLES =
            "<cellStyles count=\"1\">"
                    + "<cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/>"
                    + "</cellStyles>";

    /** 已有 cellStyles：带内容或自闭合两种写法。 */
    private static final Pattern EXISTING_CELL_STYLES =
            Pattern.compile("<cellStyles\\b[^>]*?(?:/>|>.*?</cellStyles>)", Pattern.DOTALL);

    static byte[] normalize(byte[] xml) {
        if (xml == null || xml.length == 0) {
            return xml;
        }
        String s = new String(xml, StandardCharsets.UTF_8);
        String out = s;
        if (!out.contains("pivotButton")) {
            out = out.replace(
                    "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>",
                    "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" "
                            + "pivotButton=\"0\" quotePrefix=\"0\" xfId=\"0\"/>");
            out = out.replace(
                    "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/>",
                    "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" "
                            + "pivotButton=\"0\" quotePrefix=\"0\"/>");
        }
        out = relocateCellStyles(out);
        return out.equals(s) ? xml : out.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * 把 cellStyles 统一放到 {@code </cellXfs>} 之后（dxfs / tableStyles 之前）。
     * <p>已有就搬，没有就补一个默认的。</p>
     */
    static String relocateCellStyles(String s) {
        Matcher m = EXISTING_CELL_STYLES.matcher(s);
        String block = CELL_STYLES;
        String rest = s;
        if (m.find()) {
            block = m.group();
            rest = s.substring(0, m.start()) + s.substring(m.end());
        }
        int insertAt = indexAfter(rest, "</cellXfs>");
        if (insertAt < 0) {
            // 没有 cellXfs 的极端情况：退到 dxfs / tableStyles / styleSheet 之前
            insertAt = firstOf(rest, "<dxfs", "<tableStyles", "</styleSheet>");
        }
        if (insertAt < 0) {
            return s;
        }
        if (rest.startsWith(block, insertAt)) {
            // 已经在正确位置
            return s;
        }
        return rest.substring(0, insertAt) + block + rest.substring(insertAt);
    }

    /** {@code needle} 结束后的位置；找不到返回 -1。 */
    static int indexAfter(String s, String needle) {
        int i = s.indexOf(needle);
        return i < 0 ? -1 : i + needle.length();
    }

    /** 多个候选标签里最早出现的起始位置；都不存在返回 -1。 */
    static int firstOf(String s, String... needles) {
        int best = -1;
        for (String n : needles) {
            int i = s.indexOf(n);
            if (i >= 0 && (best < 0 || i < best)) {
                best = i;
            }
        }
        return best;
    }
}
