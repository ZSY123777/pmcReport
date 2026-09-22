package com.pva.bottleneck;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * xlsx(zip) 读写：POI 写出部分条目用 data descriptor，{@link ZipInputStream} 会报
 * invalid entry size；优先 {@link ZipFile}，失败再回退流式读。
 */
final class BnZipBytes {

    private BnZipBytes() {
    }

    static Map<String, byte[]> readAllEntries(byte[] zipBytes) throws IOException {
        if (zipBytes == null || zipBytes.length < 4) {
            return new LinkedHashMap<>();
        }
        try {
            return readWithZipFile(zipBytes);
        } catch (IOException zipFileFailed) {
            try {
                return readWithZipInputStream(zipBytes);
            } catch (IOException streamFailed) {
                IOException ex = new IOException(zipFileFailed.getMessage(), zipFileFailed);
                ex.addSuppressed(streamFailed);
                throw ex;
            }
        }
    }

    static byte[] writeAllEntries(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos)) {
            zos.setLevel(Deflater.BEST_SPEED);
            for (Map.Entry<String, byte[]> en : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(en.getKey()));
                zos.write(en.getValue());
                zos.closeEntry();
            }
        }
        return bos.toByteArray();
    }

    private static Map<String, byte[]> readWithZipFile(byte[] zipBytes) throws IOException {
        Path tmp = Files.createTempFile("bn-xlsx-", ".zip");
        try {
            Files.write(tmp, zipBytes);
            Map<String, byte[]> entries = new LinkedHashMap<>();
            try (ZipFile zf = new ZipFile(tmp.toFile())) {
                java.util.Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry entry = en.nextElement();
                    try (InputStream in = zf.getInputStream(entry)) {
                        entries.put(entry.getName(), readAll(in));
                    }
                }
            }
            return entries;
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private static Map<String, byte[]> readWithZipInputStream(byte[] zipBytes) throws IOException {
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                entries.put(e.getName(), readAll(zis));
            }
        }
        return entries;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) >= 0) {
            if (n > 0) {
                bos.write(buf, 0, n);
            }
        }
        return bos.toByteArray();
    }
}
