package com.pva.dataclean;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;

/** 只把源包逐条原样拷贝（不做任何清洗），用于定位 OPC 校验失败到底来自哪一步。 */
class DataCleanZipRebuildProbeTest {

    @Test
    void rawCopyOnly() throws Exception {
        Path src = Path.of("data/rd-consume/202611.xlsx");
        if (!Files.isRegularFile(src)) {
            return;
        }
        Path out = Path.of("target/probe-rawcopy.xlsx");
        Files.deleteIfExists(out);
        try (ZipFile zf = new ZipFile(src.toFile());
             ZipArchiveOutputStream zos = new ZipArchiveOutputStream(out.toFile())) {
            zos.setLevel(java.util.zip.Deflater.BEST_SPEED);
            Enumeration<ZipArchiveEntry> en = zf.getEntries();
            while (en.hasMoreElements()) {
                ZipArchiveEntry e = en.nextElement();
                if (e.isDirectory()) {
                    continue;
                }
                zos.addRawArchiveEntry(e, zf.getRawInputStream(e));
            }
            zos.finish();
        }
        System.out.println("rawcopy bytes=" + Files.size(out));
    }

    @Test
    void rawCopyOnlyNoZip64() throws Exception {
        Path src = Path.of("data/rd-consume/202611.xlsx");
        if (!Files.isRegularFile(src)) {
            return;
        }
        Path out = Path.of("target/probe-rawcopy-nz64.xlsx");
        Files.deleteIfExists(out);
        try (ZipFile zf = new ZipFile(src.toFile());
             ZipArchiveOutputStream zos = new ZipArchiveOutputStream(out.toFile())) {
            zos.setLevel(java.util.zip.Deflater.BEST_SPEED);
            zos.setUseZip64(org.apache.commons.compress.archivers.zip.Zip64Mode.AsNeeded);
            Enumeration<ZipArchiveEntry> en = zf.getEntries();
            while (en.hasMoreElements()) {
                ZipArchiveEntry e = en.nextElement();
                if (e.isDirectory()) {
                    continue;
                }
                zos.addRawArchiveEntry(e, zf.getRawInputStream(e));
            }
            zos.finish();
        }
        System.out.println("rawcopy-nz64 bytes=" + Files.size(out));
    }

    /** 只清洗 sheet，其余原样；用当前生产逻辑（保留产物便于做 OPC 校验）。 */
    @Test
    void cleanToProbeFile() throws Exception {
        Path src = Path.of("data/rd-consume/202611.xlsx");
        if (!Files.isRegularFile(src)) {
            return;
        }
        Path out = Path.of("target/probe-clean.xlsx");
        Files.deleteIfExists(out);
        DataCleanXlsxService svc = new DataCleanXlsxService();
        svc.cleanToFile(src, out);
        System.out.println("clean bytes=" + Files.size(out));
    }

    @Test
    void rewriteEveryEntryWithBytes() throws Exception {
        Path src = Path.of("data/rd-consume/202611.xlsx");
        if (!Files.isRegularFile(src)) {
            return;
        }
        Path out = Path.of("target/probe-rewrite.xlsx");
        Files.deleteIfExists(out);
        try (ZipFile zf = new ZipFile(src.toFile());
             ZipArchiveOutputStream zos = new ZipArchiveOutputStream(out.toFile())) {
            zos.setLevel(java.util.zip.Deflater.BEST_SPEED);
            zos.setUseZip64(org.apache.commons.compress.archivers.zip.Zip64Mode.AsNeeded);
            Enumeration<ZipArchiveEntry> en = zf.getEntries();
            while (en.hasMoreElements()) {
                ZipArchiveEntry e = en.nextElement();
                if (e.isDirectory()) {
                    continue;
                }
                ZipArchiveEntry ne = new ZipArchiveEntry(e.getName());
                ne.setSize(e.getSize());
                zos.putArchiveEntry(ne);
                try (InputStream in = zf.getInputStream(e)) {
                    byte[] buf = new byte[262144];
                    int n;
                    while ((n = in.read(buf)) > 0) {
                        zos.write(buf, 0, n);
                    }
                }
                zos.closeArchiveEntry();
            }
            zos.finish();
        }
        System.out.println("rewrite bytes=" + Files.size(out));
    }
}
