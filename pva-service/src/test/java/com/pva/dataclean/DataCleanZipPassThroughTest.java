package com.pva.dataclean;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.Deflater;

import static org.junit.jupiter.api.Assertions.assertTrue;

class DataCleanZipPassThroughTest {

    @Test
    void passThroughWorksheetPreservesSize() throws Exception {
        File src = new File("data/rd-consume/202611.xlsx");
        if (!src.isFile()) {
            return;
        }
        long before;
        try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(src)) {
            before = zf.getEntry("xl/worksheets/sheet1.xml").getSize();
        }
        Path out = Files.createTempFile("dc-pt-", ".xlsx");
        try (org.apache.commons.compress.archivers.zip.ZipFile zf =
                     new org.apache.commons.compress.archivers.zip.ZipFile(src);
             ZipArchiveOutputStream zos = new ZipArchiveOutputStream(out.toFile())) {
            zos.setLevel(Deflater.BEST_SPEED);
            ZipArchiveEntry e = zf.getEntry("xl/worksheets/sheet1.xml");
            zos.putArchiveEntry(new ZipArchiveEntry(e.getName()));
            try (InputStream in = zf.getInputStream(e)) {
                byte[] buf = new byte[262144];
                int n;
                while ((n = in.read(buf)) > 0) {
                    zos.write(buf, 0, n);
                }
            }
            zos.closeArchiveEntry();
            zos.finish();
        }
        long after;
        try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(out.toFile())) {
            after = zf.getEntry("xl/worksheets/sheet1.xml").getSize();
        }
        assertTrue(after >= before - 100);
    }
}