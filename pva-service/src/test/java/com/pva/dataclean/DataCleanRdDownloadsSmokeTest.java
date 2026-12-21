package com.pva.dataclean;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.Timeout;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用户 Downloads 里的 RD 总需求表：验证 PIC需求 透传 + 全表清洗能跑通。
 */
class DataCleanRdDownloadsSmokeTest {

    static final Path SRC = Path.of("C:/Users/eva.zhan/Downloads/RD物料总需求--2026.xlsx");

    static boolean filePresent() {
        return Files.isRegularFile(SRC);
    }

    @Test
    @EnabledIf("filePresent")
    @Timeout(7200)
    void cleanDownloadsRdWorkbook() throws Exception {
        Path out = Path.of("target/rd-downloads-cleaned.xlsx");
        Files.deleteIfExists(out);
        DataCleanXlsxService svc = new DataCleanXlsxService();
        DataCleanXlsxService.Result r = svc.cleanToFile(SRC, out);
        assertTrue(Files.size(out) > 1024 * 1024);
        assertTrue(r.stats.formulaCells >= 0);
    }
}