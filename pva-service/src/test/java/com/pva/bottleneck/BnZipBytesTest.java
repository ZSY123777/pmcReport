package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

class BnZipBytesTest {

    @Test
    void roundTripPreservesEntries() throws Exception {
        byte[] zip = normalZip();
        Map<String, byte[]> read = BnZipBytes.readAllEntries(zip);
        byte[] out = BnZipBytes.writeAllEntries(read);
        Map<String, byte[]> again = BnZipBytes.readAllEntries(out);
        assertEquals(read.size(), again.size());
        for (Map.Entry<String, byte[]> en : read.entrySet()) {
            assertArrayEquals(en.getValue(), again.get(en.getKey()), en.getKey());
        }
    }

    private static byte[] normalZip() throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(bos)) {
            zos.putNextEntry(new ZipEntry("[Content_Types].xml"));
            zos.write("<Types/>".getBytes(StandardCharsets.UTF_8));
            zos.closeEntry();
        }
        return bos.toByteArray();
    }
}
