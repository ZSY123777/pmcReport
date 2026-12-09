package com.pva.dataclean;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** 用 JDK 的 ZipOutputStream 重打 zip，验证 Excel/OPC 是否接受。 */
class DataCleanJdkZipProbeTest {

    @Test
    void jdkZipStreamSmall() throws Exception {
        Path src = Path.of("data/rd-consume/202611.xlsx");
        if (!Files.isRegularFile(src)) {
            return;
        }
        Path out = Path.of("target/probe-jdk-small.xlsx");
        Files.deleteIfExists(out);
        copyViaJdk(src, out);
        System.out.println("jdk-small bytes=" + Files.size(out));
    }

    @Test
    void jdkZipStreamRd() throws Exception {
        Path src = Path.of("data/rd-consume/RD-2026-2-java.bin");
        if (!Files.isRegularFile(src)) {
            return;
        }
        Path out = Path.of("target/probe-jdk-rd.xlsx");
        Files.deleteIfExists(out);
        copyViaJdk(src, out);
        System.out.println("jdk-rd bytes=" + Files.size(out));
    }

    private static void copyViaJdk(Path src, Path out) throws Exception {
        try (ZipFile zf = new ZipFile(src.toFile());
             OutputStream fos = Files.newOutputStream(out);
             ZipOutputStream zos = new ZipOutputStream(new java.io.BufferedOutputStream(fos, 262144))) {
            zos.setLevel(1);
            Enumeration<ZipArchiveEntry> en = zf.getEntries();
            while (en.hasMoreElements()) {
                ZipArchiveEntry e = en.nextElement();
                if (e.isDirectory()) {
                    continue;
                }
                ZipEntry ne = new ZipEntry(e.getName());
                ne.setSize(e.getSize());
                zos.putNextEntry(ne);
                try (InputStream in = zf.getInputStream(e)) {
                    byte[] buf = new byte[262144];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        zos.write(buf, 0, n);
                    }
                }
                zos.closeEntry();
            }
        }
    }
}
