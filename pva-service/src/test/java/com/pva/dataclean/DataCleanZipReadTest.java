package com.pva.dataclean;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** 确认 ZipFile 能读完整张 worksheet（排除「源文件读不全」误判）。 */
class DataCleanZipReadTest {

    @Test
    void firstReadSize() throws Exception {
        File f = new File("data/rd-consume/202611.xlsx");
        if (!f.isFile()) {
            return;
        }
        try (org.apache.commons.compress.archivers.zip.ZipFile zf =
                     new org.apache.commons.compress.archivers.zip.ZipFile(f)) {
            org.apache.commons.compress.archivers.zip.ZipArchiveEntry e =
                    zf.getEntry("xl/worksheets/sheet1.xml");
            try (InputStream in = zf.getInputStream(e)) {
                byte[] buf = new byte[1 << 20];
                long total = 0;
                int n;
                while ((n = in.read(buf)) > 0) {
                    total += n;
                }
                assertTrue(total >= e.getSize() - 100, "total=" + total + " expect=" + e.getSize());
            }
        }
    }

    @Test
    void readFullSheetEntry() throws Exception {
        File f = new File("data/rd-consume/202611.xlsx");
        if (!f.isFile()) {
            return;
        }
        try (ZipFile zf = new ZipFile(f)) {
            ZipArchiveEntry e = zf.getEntry("xl/worksheets/sheet1.xml");
            long expect = e.getSize();
            try (InputStream in = zf.getInputStream(e)) {
                long n = 0;
                byte[] buf = new byte[262144];
                int r;
                while ((r = in.read(buf)) > 0) {
                    n += r;
                }
                assertTrue(n >= expect - 100, "read=" + n + " expect=" + expect);
            }
        }
    }
}