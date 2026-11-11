package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpExportTemplateTrimCommentTest {

    @Test
    void dataSheetsLoseTemplateComments() throws IOException {
        byte[] raw = getTemplateBytes();
        assertNotNull(raw, "template bin should exist");
        assertTrue(raw.length > 100_000, "template should not be empty");

        Map<String, byte[]> before = readZip(raw);
        Set<String> partsToDrop = collectCommentParts(before);
        assertFalse(partsToDrop.isEmpty(), "template should have comment/vml parts on data sheets");

        byte[] trimmed = PpExportTemplateTrim.trimDataSheets(raw, null, null, null);
        Map<String, byte[]> after = readZip(trimmed);
        Map<String, String> sheetNameByPart = mapSheets(after);

        for (String part : partsToDrop) {
            assertFalse(after.containsKey(part), "data sheet comment/vml part should be removed: " + part);
        }

        for (Map.Entry<String, String> e : sheetNameByPart.entrySet()) {
            String partPath = e.getKey();
            String name = e.getValue();
            if (!isDataSheet(name)) {
                continue;
            }
            String sheetXml = new String(after.get(partPath), StandardCharsets.UTF_8);
            assertFalse(sheetXml.contains("legacyDrawing"),
                    name + " should not contain legacyDrawing after trim");

            String base = partPath.substring(partPath.lastIndexOf('/') + 1);
            String relPath = "xl/worksheets/_rels/" + base + ".rels";
            if (after.containsKey(relPath)) {
                String rels = new String(after.get(relPath), StandardCharsets.UTF_8);
                assertFalse(rels.contains("/comments"),
                        name + " rels should not contain comments relationship");
                assertFalse(rels.contains("/vmlDrawing"),
                        name + " rels should not contain vmlDrawing relationship");
            }
        }
    }

    private static boolean isDataSheet(String name) {
        return name != null && (
                (name.contains("投产明细") && name.contains("填写"))
                        || name.contains("良率")
                        || name.contains("Beta")
                        || name.contains("Ramp")
        );
    }

    private static Set<String> collectCommentParts(Map<String, byte[]> zip) {
        Set<String> drop = new HashSet<>();
        Map<String, String> sheetNameByPart = mapSheets(zip);
        for (Map.Entry<String, String> e : sheetNameByPart.entrySet()) {
            if (!isDataSheet(e.getValue())) {
                continue;
            }
            String base = e.getKey().substring(e.getKey().lastIndexOf('/') + 1);
            String relPath = "xl/worksheets/_rels/" + base + ".rels";
            byte[] relsBytes = zip.get(relPath);
            if (relsBytes == null) {
                continue;
            }
            String rels = new String(relsBytes, StandardCharsets.UTF_8);
            Matcher m = Pattern.compile("<Relationship\\b([^>]*)/?>", Pattern.CASE_INSENSITIVE).matcher(rels);
            while (m.find()) {
                String attrs = m.group(1);
                String type = attr(attrs, "Type");
                if (type.endsWith("/comments") || type.endsWith("/vmlDrawing")) {
                    String target = attr(attrs, "Target");
                    String part = resolvePartName(e.getKey(), target);
                    if (part != null) {
                        drop.add(part);
                    }
                }
            }
        }
        return drop;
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

    private static byte[] getTemplateBytes() throws IOException {
        try (java.io.InputStream in = PpExportTemplateTrimCommentTest.class.getResourceAsStream("/excel/PP_ProdDemandPlan_template.bin")) {
            if (in == null) {
                return null;
            }
            return in.readAllBytes();
        }
    }

    private static Map<String, byte[]> readZip(byte[] xlsx) throws IOException {
        Map<String, byte[]> zip = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                zip.put(entry.getName(), zis.readAllBytes());
            }
        }
        return zip;
    }

    private static Map<String, String> mapSheets(Map<String, byte[]> zip) {
        Map<String, String> out = new HashMap<>();
        String wb = new String(zip.get("xl/workbook.xml"), StandardCharsets.UTF_8);
        String rels = new String(zip.get("xl/_rels/workbook.xml.rels"), StandardCharsets.UTF_8);
        Map<String, String> idToTarget = new HashMap<>();
        Matcher relMatcher = Pattern.compile("<Relationship\\b([^>]*)/?>", Pattern.CASE_INSENSITIVE).matcher(rels);
        while (relMatcher.find()) {
            String attrs = relMatcher.group(1);
            String id = attr(attrs, "Id");
            String target = attr(attrs, "Target");
            if (!id.isEmpty() && !target.isEmpty()) {
                idToTarget.put(id, target);
            }
        }
        Matcher sheetMatcher = Pattern.compile("<sheet\\b([^>]*)/?>", Pattern.CASE_INSENSITIVE).matcher(wb);
        while (sheetMatcher.find()) {
            String attrs = sheetMatcher.group(1);
            String name = attr(attrs, "name");
            String relId = attr(attrs, "r:id");
            String target = idToTarget.get(relId);
            if (target != null) {
                int slash = target.lastIndexOf('/');
                String file = slash >= 0 ? target.substring(slash + 1) : target;
                out.put("xl/worksheets/" + file, name);
            }
        }
        return out;
    }

    private static String attr(String attrs, String key) {
        Matcher m = Pattern.compile(key + "=\"([^\"]*)\"").matcher(attrs);
        return m.find() ? m.group(1) : "";
    }
}
