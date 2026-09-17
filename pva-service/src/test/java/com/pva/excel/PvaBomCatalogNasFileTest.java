package com.pva.excel;

import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class PvaBomCatalogNasFileTest {

    @Test
    void parseCopiedRdDemandFile() throws Exception {
        Path local = Paths.get("scripts", "_test_rd.xlsx");
        assumeTrue(local.toFile().isFile(), "run scripts/_test_copy_rd.py first");
        File file = local.toFile();
        try (Workbook wb = WorkbookFactory.create(file)) {
            assertFalse(wb.getNumberOfSheets() == 0);
        }
        TableSpec spec = PvaTableRegistry.require("bomCatalog");
        List<Object[]> rows = PvaBomCatalogSheetParser.parse(file, spec, "202609");
        assertFalse(rows.isEmpty(), "expected bom rows");
    }
}
