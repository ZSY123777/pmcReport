package com.pva.dataclean;

import org.apache.commons.compress.archivers.zip.ZipFile;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ZipOpenSmokeTest {

    @Test
    void rdDecryptedCopyOpensWithCommonsZip() throws Exception {
        Path p = Path.of("data/rd-consume/RD-2026-2-java.bin");
        if (!Files.isRegularFile(p)) {
            return;
        }
        try (ZipFile commons = new ZipFile(p.toFile())) {
            assertTrue(commons.getEntries().hasMoreElements());
        }
    }
}