package com.pva.dataclean;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.Timeout;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用用户提供的 RD 总需求大表做端到端清洗（文件在 {@code D:/h/} 时需本机存在）。
 */
class DataCleanUserRdE2ETest {

    static Path rdSource() {
        Path decrypted = Path.of("data/rd-consume/RD-2026-2-java.bin");
        if (Files.isRegularFile(decrypted)) {
            return decrypted;
        }
        return null;
    }

    static boolean rdFilePresent() {
        return rdSource() != null;
    }

    @Test
    @EnabledIf("rdFilePresent")
    @Timeout(7200)
    void cleanUserRdWorkbook() throws Exception {
        Path src = rdSource();
        Path out = Path.of("target/e2e-cleaned.xlsx");
        Files.deleteIfExists(out);
        DataCleanXlsxService svc = new DataCleanXlsxService();
        DataCleanXlsxService.Result r = svc.cleanToFile(src, out);
        long outLen = Files.size(out);
        assertTrue(outLen > 1024 * 1024, "output too small: " + outLen);
        assertTrue(r.stats.formulaCells > 0, "expected formulas converted");
        try (ZipFile zf = new ZipFile(out.toFile())) {
            assertTrue(zf.size() > 10, "zip entries: " + zf.size());
        }
        DataCleanArchiveStore store = new DataCleanArchiveStore();
        java.lang.reflect.Field dir = DataCleanArchiveStore.class.getDeclaredField("directory");
        dir.setAccessible(true);
        dir.set(store, "target/data-clean-e2e");
        java.lang.reflect.Field days = DataCleanArchiveStore.class.getDeclaredField("retentionDays");
        days.setAccessible(true);
        days.set(store, Integer.valueOf(30));
        Path archived = Files.createTempFile("dc-arch-", ".xlsx");
        Files.copy(out, archived, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        store.saveFromFile("RD物料总需求--2026(2).xlsx", archived,
                r.stats.toMap(), "e2e");
    }
}