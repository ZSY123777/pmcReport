package com.pva.excel;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class LocalFileMagicTest {

    @Test
    void javaDirectReadMaySeeEncryptedWrapper() throws Exception {
        Path local = Paths.get("scripts", "_test_rd.xlsx");
        assumeTrue(local.toFile().isFile());
        byte[] data = Files.readAllBytes(local);
        System.out.println("java direct magic=" + hex(data, 8) + " size=" + data.length);
        // 企业加密环境下 Java 直读往往不是 PK，但 cmd copy 后可还原。
        assumeTrue(data.length > 4);
    }

    @Test
    void javaReadShellCopiedFile() throws Exception {
        Path copied = Paths.get("target", "import-tmp", "java-sim-copy.xlsx");
        assumeTrue(copied.toFile().isFile(), "run cmd copy first");
        byte[] data = Files.readAllBytes(copied);
        System.out.println("java read shell-copied magic=" + hex(data, 8));
        assertEquals('P', (char) data[0]);
        assertEquals('K', (char) data[1]);
    }

    private static String hex(byte[] data, int max) {
        StringBuilder sb = new StringBuilder();
        int limit = Math.min(max, data.length);
        for (int i = 0; i < limit; i++) {
            if (i > 0) sb.append(' ');
            sb.append(String.format("%02x", data[i]));
        }
        return sb.toString();
    }
}
