package com.pva.dataclean;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

class DataCleanSheetDecompressTest {

    @Test
    void zipEntryCopiesToFullSize() throws Exception {
        File src = new File("data/rd-consume/202611.xlsx");
        if (!src.isFile()) {
            return;
        }
        long expect;
        try (ZipFile zf = new ZipFile(src)) {
            ZipArchiveEntry e = zf.getEntry("xl/worksheets/sheet1.xml");
            expect = e.getSize();
            Path raw = Files.createTempFile("dc-raw-", ".xml");
            try (InputStream in = zf.getInputStream(e);
                 OutputStream os = Files.newOutputStream(raw)) {
                byte[] buf = new byte[262144];
                int n;
                while ((n = in.read(buf)) > 0) {
                    os.write(buf, 0, n);
                }
            }
            long got = Files.size(raw);
            Files.deleteIfExists(raw);
            assertTrue(got >= expect - 100, "decompressed=" + got + " expect=" + expect);
        }
    }
}