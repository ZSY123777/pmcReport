package com.pva.excel;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class PvaBomCatalogTempCopyTest {

    @Test
    void parseAfterCopyToTemp() throws Exception {
        Path local = Paths.get("scripts", "_test_rd.xlsx");
        assumeTrue(local.toFile().isFile(), "run scripts/_test_copy_rd.py first");
        parseCopied(local);
    }

    @Test
    void parseAfterCopyFromNas() throws Exception {
        Path nas = Paths.get("\\\\sznas01\\MFGOA\\PMC\\PMC（物控组&RD物料组)\\RD需求汇总 26.9.07.xlsx");
        assumeTrue(nas.toFile().isFile(), "NAS file not reachable");
        parseCopied(nas);
    }

    private static void parseCopied(Path source) throws Exception {
        File tmp = File.createTempFile("pva-import-", ".xlsx");
        try {
            Files.copy(source, tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
            assertEquals(source.toFile().length(), tmp.length());
            TableSpec spec = PvaTableRegistry.require("bomCatalog");
            List<Object[]> rows = PvaBomCatalogSheetParser.parse(tmp, spec, "202609");
            assertFalse(rows.isEmpty());
        } finally {
            tmp.delete();
        }
    }
}
