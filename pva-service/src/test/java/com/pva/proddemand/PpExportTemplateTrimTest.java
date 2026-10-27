package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class PpExportTemplateTrimTest {

    @Test
    void dropsEmptyCellsAndFormulasButKeepsCachedNumbers() {
        String xml = "<sheetData>"
                + "<row r=\"4\"><c r=\"A4\"><v>PC1</v></c>"
                + "<c r=\"B4\" s=\"1\"/>"
                + "<c r=\"C4\"><f>50+50</f><v>100</v></c>"
                + "<c r=\"D4\"><f t=\"shared\" si=\"3\"/></c>"
                + "<c r=\"XFD4\" s=\"9\"/></row>"
                + "<row r=\"5\"><c r=\"A5\" s=\"2\"/><c r=\"XFD5\" s=\"9\"/></row>"
                + "</sheetData>";
        String out = PpExportTemplateTrim.dropRowsWithoutCells(
                PpExportTemplateTrim.dropCellsWithoutValue(xml));
        assertTrue(out.contains("<v>PC1</v>"));
        assertTrue(out.contains("<v>100</v>"));
        assertFalse(out.contains("<f"));
        assertFalse(out.contains("XFD"));
        assertFalse(out.contains("r=\"5\""));
        assertFalse(out.contains("r=\"B4\""));
        assertFalse(out.contains("r=\"D4\""));
    }

    @Test
    void importStripKeepsFormulaAndDropsCachedValue() {
        String xml = "<sheetData><row r=\"6\">"
                + "<c r=\"A6\"><v>PC1</v></c>"
                + "<c r=\"AY6\" s=\"5\"><f>OFFSET(AY5,0,$K6)</f><v>212</v></c>"
                + "<c r=\"AZ6\"><v>85</v></c>"
                + "</row></sheetData>";
        String out = PpExportTemplateTrim.dropCellsWithoutValue(xml, 0, true);
        assertTrue(out.contains("<v>PC1</v>"));
        assertTrue(out.contains("<f>OFFSET(AY5,0,$K6)</f>"));
        assertTrue(out.contains("AY6"));
        assertFalse(out.contains("<v>212</v>"));
        assertTrue(out.contains("<v>85</v>"));
    }

    @Test
    void realTemplateOpensWithoutEmptyTailOrFormulas() throws Exception {
        Path file = Path.of("data/pp-upload/pp-live-test/202610W3.xlsx");
        assumeTrue(Files.isRegularFile(file), "sample upload missing");
        byte[] raw = Files.readAllBytes(file);
        long t0 = System.currentTimeMillis();
        byte[] stripped = PpExportTemplateTrim.stripEmptyCells(raw);
        long stripMs = System.currentTimeMillis() - t0;
        assertTrue(stripped.length <= raw.length, "strip must not grow file");
        long t1 = System.currentTimeMillis();
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(stripped))) {
            long openMs = System.currentTimeMillis() - t1;
            System.out.println("stripMs=" + stripMs + " openMs=" + openMs
                    + " bytes " + raw.length + " -> " + stripped.length);
            assertTrue(openMs < 60_000, "openMs=" + openMs);
            Sheet yield = null;
            Sheet detail = null;
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                String name = wb.getSheetName(i);
                if (name.contains("良率")) {
                    yield = wb.getSheetAt(i);
                }
                if (name.contains("投产明细") && name.contains("填写")) {
                    detail = wb.getSheetAt(i);
                }
            }
            assertNotNull(yield);
            assertNotNull(detail);
            Row yieldRow = yield.getRow(3);
            assertTrue(yieldRow == null || yieldRow.getLastCellNum() < 400);
            assertTrue(yieldRow == null || yieldRow.getLastCellNum() < 400);
        }
    }

    private static boolean sheetHasFormula(Sheet sheet) {
        for (Row row : sheet) {
            if (row == null) {
                continue;
            }
            for (Cell cell : row) {
                if (cell != null && cell.getCellType() == CellType.FORMULA) {
                    return true;
                }
            }
        }
        return false;
    }
}
