package com.pva.bottleneck;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 上传模板只保留 {@link BnSheetNames#rawSheets()} 对应 part，不重写 worksheet（避免 POI 破坏公式）。
 */
public final class BnImportTemplatePruner {

    private static final Pattern SHEET_TAG = Pattern.compile("<sheet\\b[^>]*\\bname=\"([^\"]+)\"[^>]*/>");
    private static final Pattern RID_ATTR = Pattern.compile("\\br:id=\"(rId\\d+)\"");
    private static final Pattern WORKSHEET_REL = Pattern.compile(
            "<Relationship\\b[^>]*\\bId=\"(rId\\d+)\"[^>]*\\bTarget=\"([^\"]+)\"[^>]*/>");

    private BnImportTemplatePruner() {
    }

    public static byte[] toUploadTemplate(byte[] xlsxZip) throws IOException {
        Map<String, byte[]> entries = BnZipBytes.readAllEntries(xlsxZip);
        byte[] wb = entries.get("xl/workbook.xml");
        byte[] rels = entries.get("xl/_rels/workbook.xml.rels");
        if (wb == null || rels == null) {
            throw new IllegalStateException("invalid bottleneck import template: missing workbook parts");
        }
        String wbXml = new String(wb, StandardCharsets.UTF_8);
        String relsXml = new String(rels, StandardCharsets.UTF_8);

        Set<String> keepNames = new LinkedHashSet<>(BnSheetNames.rawSheets());
        Set<String> dropRids = new LinkedHashSet<>();
        List<String> keptSheetTags = new ArrayList<>();
        for (Matcher m = SHEET_TAG.matcher(wbXml); m.find(); ) {
            String tag = m.group(0);
            String name = m.group(1);
            if (keepNames.contains(name)) {
                keptSheetTags.add(tag);
            } else {
                Matcher rid = RID_ATTR.matcher(tag);
                if (rid.find()) {
                    dropRids.add(rid.group(1));
                }
            }
        }

        Set<String> dropParts = new LinkedHashSet<>();
        StringBuilder relsOut = new StringBuilder();
        int relLast = 0;
        for (Matcher m = WORKSHEET_REL.matcher(relsXml); m.find(); ) {
            relsOut.append(relsXml, relLast, m.start());
            String rid = m.group(1);
            String target = m.group(2);
            if (dropRids.contains(rid)) {
                String part = "xl/" + target.replaceFirst("^/", "");
                dropParts.add(part.replace('\\', '/'));
            } else {
                relsOut.append(m.group(0));
            }
            relLast = m.end();
        }
        relsOut.append(relsXml.substring(relLast));

        StringBuilder sheetsInner = new StringBuilder();
        for (String tag : keptSheetTags) {
            sheetsInner.append(tag);
        }
        String wbOut = wbXml.replaceFirst(
                "(?s)<sheets>.*?</sheets>",
                "<sheets>" + sheetsInner + "</sheets>");

        Map<String, byte[]> out = new LinkedHashMap<>();
        for (Map.Entry<String, byte[]> en : entries.entrySet()) {
            String path = en.getKey().replace('\\', '/');
            if (dropParts.contains(path)) {
                continue;
            }
            if ("xl/workbook.xml".equals(path)) {
                out.put(path, wbOut.getBytes(StandardCharsets.UTF_8));
                continue;
            }
            if ("xl/_rels/workbook.xml.rels".equals(path)) {
                out.put(path, relsOut.toString().getBytes(StandardCharsets.UTF_8));
                continue;
            }
            out.put(en.getKey(), en.getValue());
        }
        return BnZipBytes.writeAllEntries(out);
    }
}