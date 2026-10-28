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
    void keepPcSheetsStripsPivotAndExtraSheets() throws Exception {
        Path file = Path.of("data/pp-upload/pp-live-test/202610W3.xlsx");
        assumeTrue(Files.isRegularFile(file), "sample upload missing");
        byte[] pc = PpExportTemplateTrim.finalizePcExport(PpExportTemplateTrim.keepPcSheets(Files.readAllBytes(file)));
        try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(new ByteArrayInputStream(pc))) {
            java.util.zip.ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                String n = e.getName();
                assertFalse(n.startsWith("xl/pivotTables/"), n);
                assertFalse(n.startsWith("xl/pivotCache/"), n);
            }
        }
        String wb = new String(readZipEntry(pc, "xl/workbook.xml"), java.nio.charset.StandardCharsets.UTF_8);
        assertFalse(wb.contains("总结"), wb);
        assertFalse(wb.contains("pivotCaches"), wb);
    }

    private static byte[] readZipEntry(byte[] xlsx, String name) throws Exception {
        try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(new ByteArrayInputStream(xlsx))) {
            java.util.zip.ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (name.equals(e.getName())) {
                    return zis.readAllBytes();
                }
            }
        }
        throw new AssertionError("missing " + name);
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
            assertFalse(sheetHasFormula(detail));
            assertFalse(sheetHasFormula(yield));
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
