package com.pva.dataclean;

import org.apache.commons.compress.archivers.zip.Zip64Mode;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;

/** RD 大表（含 8GB zip64 entry）逐条原样拷贝，验证重打 zip 是否破坏 OPC。 */
class DataCleanRdRawCopyProbeTest {

    private static Path rd() {
        Path p = Path.of("data/rd-consume/RD-2026-2-java.bin");
        return Files.isRegularFile(p) ? p : null;
    }

    private void rawCopy(Path out, Zip64Mode mode) throws Exception {
        Path src = rd();
        if (src == null) {
            return;
        }
        Files.deleteIfExists(out);
        try (ZipFile zf = new ZipFile(src.toFile());
             ZipArchiveOutputStream zos = new ZipArchiveOutputStream(out.toFile())) {
            zos.setLevel(java.util.zip.Deflater.BEST_SPEED);
            zos.setUseZip64(mode);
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
        System.out.println("out=" + out + " bytes=" + Files.size(out) + " mode=" + mode);
    }

    @Test
    void rawCopyAsNeeded() throws Exception {
        rawCopy(Path.of("target/probe-rd-raw-anneeded.xlsx"), Zip64Mode.AsNeeded);
    }

    @Test
    void rawCopyAlwaysWithCompatibility() throws Exception {
        rawCopy(Path.of("target/probe-rd-raw-compat.xlsx"), Zip64Mode.AlwaysWithCompatibility);
    }
}
