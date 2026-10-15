package com.pva.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** 远程 Linux：/mnt/pmc_rd 与 Windows UNC 等价，走同一套 BOM 清册抓取逻辑。 */
@SpringBootTest
class PvaAutoFetchRunLinuxMountTest {

    @Autowired
    private PvaAutoFetchService autoFetchService;

    @Test
    void runManualBomCatalogFromLinuxMount() {
        Path mount = Paths.get("/mnt/pmc_rd");
        assumeTrue(Files.isDirectory(mount), "/mnt/pmc_rd not mounted on this host");
        Map<String, Object> result = autoFetchService.runManual("bom-catalog", "admin");
        String status = String.valueOf(result.get("status"));
        assertTrue("SUCCESS".equals(status) || "SKIPPED".equals(status),
                "unexpected status: " + status + " " + result);
        assertTrue(String.valueOf(result.get("watchDir")).contains("pmc_rd"));
    }
}
