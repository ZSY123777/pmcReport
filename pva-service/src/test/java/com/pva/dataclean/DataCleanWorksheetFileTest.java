package com.pva.dataclean;

import org.junit.jupiter.api.Test;

import java.io.BufferedInputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

class DataCleanWorksheetFileTest {

    @Test
    void cleanFromDecompressedXmlFile() throws Exception {
        Path src = Path.of("data/rd-consume/sheet1-decompressed.xml");
        if (!Files.isRegularFile(src)) {
            return;
        }
        long before = Files.size(src);
        DataCleanXlsxService svc = new DataCleanXlsxService();
        Method m = DataCleanXlsxService.class.getDeclaredMethod(
                "cleanWorksheet", InputStream.class, OutputStream.class, String.class, int[].class);
        m.setAccessible(true);
        Path out = Files.createTempFile("dc-file-", ".xml");
        byte[] srcBytes = Files.readAllBytes(src);
        int cellsBefore = DataCleanXlsxServiceRoundTripTest.cellCountInSheet(srcBytes);
        int valuesBefore = DataCleanXlsxServiceRoundTripTest.countToken(srcBytes, "<v>");
        try (InputStream in = new BufferedInputStream(Files.newInputStream(src), 262144);
             OutputStream os = Files.newOutputStream(out)) {
            m.invoke(svc, in, os, "sheet1", new int[]{0, 0, 0, 0, 0});
        }
        byte[] xml = Files.readAllBytes(out);
        assertTrue(xml.length < before, "cleaned sheet should shrink after stripping formulas");
        DataCleanXlsxServiceRoundTripTest.assertSheetXmlBytes(xml, cellsBefore, valuesBefore);
        Files.deleteIfExists(out);
    }
}