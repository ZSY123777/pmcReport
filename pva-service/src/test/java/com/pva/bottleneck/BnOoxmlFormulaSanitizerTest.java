package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnOoxmlFormulaSanitizerTest {

    @Test
    void sanitizeWorksheetXmlSkipsConditionalFormattingFormulaTag() {
        String xml = "<worksheet><sheetData><row r=\"1\"><c r=\"A1\"><f>@AGGREGATE(1,2,A1)</f></c></row>"
                + "</sheetData><conditionalFormatting sqref=\"A1\">"
                + "<cfRule type=\"cellIs\" operator=\"lessThan\"><formula>A1&lt;0</formula></cfRule>"
                + "</conditionalFormatting></worksheet>";
        byte[] out = invokeSanitizeXml(xml.getBytes(StandardCharsets.UTF_8));
        String result = new String(out, StandardCharsets.UTF_8);
        assertTrue(result.contains("<formula>A1&lt;0</formula>"), result);
        assertFalse(result.contains("@AGGREGATE"), result);
        assertTrue(result.contains("_xlfn.") || result.contains("AGGREGATE"), result);
    }

    @Test
    void prepareForStoragePrefixesFilterForGapDays() {
        String raw = BnTailFormulaBuilder.gapDays(4, 8, 10);
        String stored = BnOoxmlFormulaSanitizer.prepareForStorage(raw);
        assertTrue(stored.contains("_xlfn.FILTER"), stored);
        assertTrue(stored.contains("_xlfn.LET"), stored);
        assertFalse(stored.contains("FILTER(") && !stored.contains("_xlfn.FILTER"), stored);
    }

    @Test
    void sanitizeZipFormulasDoesNotThrowWithConditionalFormatting() throws Exception {
        String sheet = "<worksheet><sheetData><row r=\"10\"><c r=\"S10\"><f>IFS(1,2)</f></c></row></sheetData>"
                + "<conditionalFormatting sqref=\"S10\"><cfRule><formula>S10&lt;0</formula></cfRule>"
                + "</conditionalFormatting></worksheet>";
        byte[] zip = zipOf("xl/worksheets/sheet1.xml", sheet.getBytes(StandardCharsets.UTF_8));
        byte[] out = BnOoxmlFormulaSanitizer.sanitizeZipFormulas(zip);
        assertTrue(out.length > 0);
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(out))) {
            ZipEntry e = zis.getNextEntry();
            String xml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(xml.contains("<formula>S10&lt;0</formula>"), xml);
            assertTrue(xml.contains("_xlfn.IFS"), xml);
        }
    }

    private static byte[] invokeSanitizeXml(byte[] xml) {
        try {
            java.lang.reflect.Method m = BnOoxmlFormulaSanitizer.class
                    .getDeclaredMethod("sanitizeWorksheetXml", byte[].class);
            m.setAccessible(true);
            return (byte[]) m.invoke(null, xml);
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError(ex);
        }
    }

    private static byte[] zipOf(String entry, byte[] data) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos)) {
            zos.putNextEntry(new ZipEntry(entry));
            zos.write(data);
            zos.closeEntry();
        }
        return bos.toByteArray();
    }
}
