package com.pva.service;

import com.pva.dto.ImportResult;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@SpringBootTest
class PvaImportFromPathNasTest {

    @Autowired
    private PvaImportService importService;

    @Test
    void importBomCatalogFromNas() {
        Path nas = Paths.get("\\\\sznas01\\MFGOA\\PMC\\PMC（物控组&RD物料组)\\RD需求汇总 26.9.07.xlsx");
        assumeTrue(nas.toFile().isFile(), "NAS file not reachable");
        ImportResult result = importService.importExcelFromPath("bomCatalog", nas);
        assertTrue(result.getInsertedRows() > 0, "expected inserted rows");
    }
}
