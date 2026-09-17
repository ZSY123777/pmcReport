package com.pva.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@SpringBootTest
class PvaAutoFetchRunNasTest {

    @Autowired
    private PvaAutoFetchService autoFetchService;

    @Test
    void runManualBomCatalogFromNas() {
        Path nas = Paths.get("\\\\sznas01\\MFGOA\\PMC\\PMC（物控组&RD物料组)\\RD需求汇总 26.9.07.xlsx");
        assumeTrue(Files.isRegularFile(nas), "NAS file not reachable");
        Map<String, Object> result = autoFetchService.runManual("bom-catalog", "test-user");
        assertEquals("SUCCESS", result.get("status"));
    }
}
