package com.pva.mrp.mps;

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

/** 重打 xlsx/xlsm zip（修复中央目录/data descriptor 导致 POI UNKNOWN）。 */
final class MpsXlsxZipRepack {

    private MpsXlsxZipRepack() {
    }

    static byte[] repack(byte[] zipBytes) throws IOException {
        Map<String, byte[]> entries = readAllEntries(zipBytes);
        if (entries.isEmpty()) {
            throw new IOException("zip 无条目");
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream(Math.max(64 * 1024, zipBytes.length));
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

    private static Map<String, byte[]> readAllEntries(byte[] zipBytes) throws IOException {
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

    private static Map<String, byte[]> readWithZipFile(byte[] zipBytes) throws IOException {
        Path tmp = Files.createTempFile("mps-xlsx-", ".zip");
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