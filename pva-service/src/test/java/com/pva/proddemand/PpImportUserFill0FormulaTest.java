package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class PpImportUserFill0FormulaTest {

    private static final Path FILE = Path.of(System.getProperty("user.home"), "Downloads",
            "2026投产需求计划10.22_填0.xlsx");

    @Test
    @Timeout(value = 3, unit = TimeUnit.MINUTES)
    void importStripKeepsFormulaMarkDropsCache() throws Exception {
        assumeTrue(Files.isRegularFile(FILE), "missing " + FILE);
        byte[] raw = PpExportTemplateTrim.stripEmptyCells(Files.readAllBytes(FILE));
        try (Workbook wb = WorkbookFactory.create(new java.io.ByteArrayInputStream(raw))) {
            Sheet detail = null;
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                String n = wb.getSheetName(i);
                if (n != null && n.contains("投产明细") && n.contains("填写")) {
                    detail = wb.getSheetAt(i);
                    break;
                }
            }
            assumeTrue(detail != null);
            Row row = detail.getRow(5);
            assumeTrue(row != null);
            int numericWeeks = 0;
            int formulaWeeks = 0;
            for (int col0 = 14; col0 <= 62; col0++) {
                Cell cell = row.getCell(col0);
                if (cell == null) {
                    continue;
                }
                if (cell.getCellType() == CellType.FORMULA) {
                    formulaWeeks++;
                } else if (cell.getCellType() == CellType.NUMERIC) {
                    numericWeeks++;
                }
            }
            System.out.println("row6 formulaWeeks=" + formulaWeeks + " numericOrCached=" + numericWeeks);
            assertTrue(formulaWeeks > 0, "formula cells must stay marked, got " + formulaWeeks);
            assertFalse(numericWeeks > 0, "formula cache must not remain as numbers, got " + numericWeeks);
        }
    }
}
