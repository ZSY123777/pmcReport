package com.pva.bottleneck;

import java.nio.charset.StandardCharsets;

/** 补齐 POI 写出 styles 时缺失的默认 xf 属性，减少 Excel 打开时的格式修复提示。 */
final class BnStylesXmlNormalizer {

    private BnStylesXmlNormalizer() {
    }

    private static final String CELL_STYLES =
            "<cellStyles count=\"1\">"
                    + "<cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/>"
                    + "</cellStyles>";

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
        if (!out.contains("<cellStyles")) {
            int end = out.lastIndexOf("</styleSheet>");
            if (end >= 0) {
                out = out.substring(0, end) + CELL_STYLES + out.substring(end);
            }
        }
        return out.equals(s) ? xml : out.getBytes(StandardCharsets.UTF_8);
    }
}
