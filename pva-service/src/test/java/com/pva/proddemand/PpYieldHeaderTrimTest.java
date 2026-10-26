package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class PpYieldHeaderTrimTest {

    @Test
    void yieldHeaderSurvivesTrim() throws Exception {
        Path file = Path.of("data/pp-upload/admin/202610W3.xlsx");
        if (!Files.isRegularFile(file)) {
            file = Path.of("data/pp-upload/pp-live-test/202610W3.xlsx");
        }
        assumeTrue(Files.isRegularFile(file), "sample upload missing");
        byte[] raw = Files.readAllBytes(file);
        byte[] trimmed = PpExportTemplateTrim.trimDataSheets(raw, null, null, null);
        String yieldXml = yieldSheetXml(trimmed);
        assertTrue(yieldXml.contains("填写规则") || yieldXml.contains("E1:N2"),
                "yield rules row or E1:N2 merge should remain");
        assertTrue(Pattern.compile("mergeCell ref=\"E1:N2\"").matcher(yieldXml).find(),
                "E1:N2 merge for 填写规则");
        assertTrue(yieldXml.contains(">Item<") || yieldXml.contains("Item</t>"),
                "row3 Item header");
        assertTrue(yieldXml.contains(">AVG<") || yieldXml.contains("AVG</t>"),
                "row3 AVG header");
    }

    private static String yieldSheetXml(byte[] xlsx) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new java.io.ByteArrayInputStream(xlsx))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (!entry.getName().startsWith("xl/worksheets/sheet") || !entry.getName().endsWith(".xml")) {
                    continue;
                }
                String xml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                if (xml.contains("填写规则") || xml.contains(">Item<")) {
                    return xml;
                }
            }
        }
        return "";
    }
}
