package com.pva.bottleneck;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * SXSSF 从零建簿时常缺 theme；删 calcChain 须同步改 rels / [Content_Types]，否则 Excel 直接报「工作簿已损坏」。
 */
public final class BnOfficeOpenXmlPackaging {

    public static final String THEME_ENTRY = "xl/theme/theme1.xml";
    public static final String CALC_CHAIN_ENTRY = "xl/calcChain.xml";
    public static final String CONTENT_TYPES = "[Content_Types].xml";
    public static final String WORKBOOK_RELS = "xl/_rels/workbook.xml.rels";

    private static final String THEME_CLASSPATH = "bottleneck/ooxml/theme1.xml";
    private static final String THEME_REL =
            "<Relationship Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme\""
                    + " Target=\"theme/theme1.xml\" Id=\"";
    private static final String THEME_OVERRIDE =
            "<Override PartName=\"/xl/theme/theme1.xml\""
                    + " ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>";
    private static final Pattern REL_ID = Pattern.compile("Id=\"rId(\\d+)\"");
    private static final Pattern CALC_CHAIN_REL = Pattern.compile(
            "<Relationship\\b[^>]*Target=\"calcChain\\.xml\"[^>]*/>");
    private static final Pattern CALC_CHAIN_OVERRIDE = Pattern.compile(
            "<Override\\b[^>]*/xl/calcChain\\.xml\"[^>]*/>");

    private static byte[] themeBytes;

    private BnOfficeOpenXmlPackaging() {
    }

    static byte[] themePartBytes() {
        if (themeBytes != null) {
            return themeBytes;
        }
        try (InputStream in = BnOfficeOpenXmlPackaging.class.getClassLoader().getResourceAsStream(THEME_CLASSPATH)) {
            if (in == null) {
                throw new IllegalStateException("missing classpath " + THEME_CLASSPATH);
            }
            themeBytes = in.readAllBytes();
            return themeBytes;
        } catch (IOException ex) {
            throw new IllegalStateException("read theme failed", ex);
        }
    }

    public static byte[] patchContentTypes(byte[] xml, boolean injectTheme, boolean dropCalcChain) {
        if (xml == null || xml.length == 0 || (!injectTheme && !dropCalcChain)) {
            return null;
        }
        String s = new String(xml, StandardCharsets.UTF_8);
        String out = s;
        if (dropCalcChain) {
            out = CALC_CHAIN_OVERRIDE.matcher(out).replaceAll("");
        }
        if (injectTheme && !out.contains("/xl/theme/theme1.xml")) {
            int end = out.lastIndexOf("</Types>");
            if (end < 0) {
                throw new IllegalStateException("invalid [Content_Types].xml: missing </Types>");
            }
            out = out.substring(0, end) + THEME_OVERRIDE + out.substring(end);
        }
        return out.equals(s) ? null : out.getBytes(StandardCharsets.UTF_8);
    }

    public static byte[] patchWorkbookRels(byte[] xml, boolean injectTheme, boolean dropCalcChain) {
        if (xml == null || xml.length == 0 || (!injectTheme && !dropCalcChain)) {
            return null;
        }
        String s = new String(xml, StandardCharsets.UTF_8);
        String out = s;
        if (dropCalcChain) {
            out = CALC_CHAIN_REL.matcher(out).replaceAll("");
        }
        if (injectTheme && !out.contains("theme/theme1.xml")) {
            int end = out.lastIndexOf("</Relationships>");
            if (end < 0) {
                throw new IllegalStateException("invalid workbook.xml.rels");
            }
            String id = "rId" + (maxRelId(out) + 1);
            out = out.substring(0, end) + THEME_REL + id + "\"/>" + out.substring(end);
        }
        return out.equals(s) ? null : out.getBytes(StandardCharsets.UTF_8);
    }

    private static int maxRelId(String relsXml) {
        int max = 0;
        Matcher m = REL_ID.matcher(relsXml);
        while (m.find()) {
            max = Math.max(max, Integer.parseInt(m.group(1)));
        }
        return max;
    }
}
