package com.pva.dataclean;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ZipMagicTest {

    @Test
    void rdCopyStartsWithPk() throws Exception {
        Path p = Path.of("data/rd-consume/RD-2026-2-java.bin").toAbsolutePath();
        if (!Files.isRegularFile(p)) {
            return;
        }
        byte[] h = new byte[4];
        try (java.io.InputStream in = Files.newInputStream(p)) {
            int n = in.read(h);
            if (n < 4) {
                throw new AssertionError("short read " + n);
            }
        }
        System.out.println("path=" + p + " size=" + Files.size(p));
        System.out.println(String.format("magic=%02X %02X %02X %02X", h[0], h[1], h[2], h[3]));
        assertEquals((byte) 'P', h[0]);
        assertEquals((byte) 'K', h[1]);
    }
}