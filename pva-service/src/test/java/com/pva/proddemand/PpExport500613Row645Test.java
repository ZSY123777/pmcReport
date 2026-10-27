package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 诊断 500613-2 / 1000-XJY / Sian G-1 Plan Output 导出是否写回库值。 */
@SpringBootTest
class PpExport500613Row645Test {

    @Autowired
    private org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Autowired
    private PpUploadTemplateStore templateStore;

    @Autowired
    private PpBundledTemplate bundledTemplate;

    @Test
    void fullExport_writesPlanOutputQtyFor500613Xjy() throws Exception {
        PpProdDemandExporter exporter = new PpProdDemandExporter(jdbc, templateStore, bundledTemplate);
        assertPoRowHasContent(exporter.export("admin", "202610W4", null), "full");
    }

    @Test
    void pcExport_writesPlanOutputQtyFor500613Xjy() throws Exception {
        PpProdDemandExporter exporter = new PpProdDemandExporter(jdbc, templateStore, bundledTemplate);
        assertPoRowHasContent(
                exporter.exportPcDetail("admin", "202610W4", "婷婷", "test", "婷婷", null, false, null),
                "pc");
    }

    private static void assertPoRowHasContent(byte[] bytes, String mode) throws Exception {
        assertNotNull(bytes);
        assertTrue(bytes.length > 50_000);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet ws = wb.getSheet("投产明细（填写）");
            if (ws == null) {
                ws = wb.getSheet("投产明细");
            }
            assertNotNull(ws);
            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(ws.getRow(2));
            Map<LocalDate, Integer> dateCols = PpExportPeriodCols.fromPoi(ws, 3, layout.itemCol + 1);
            int sep1 = dateCols.getOrDefault(LocalDate.of(2026, 9, 1), -1);
            int oct1 = dateCols.getOrDefault(LocalDate.of(2026, 10, 1), -1);
            int aug15 = dateCols.getOrDefault(LocalDate.of(2026, 8, 15), -1);
            assertTrue(sep1 > 0 && oct1 > 0, mode + " missing 2026/9/1 or 2026/10/1 header");
            int codeCol = layout.projectCodeCol + 1;
            int batchCol = layout.batchQtyCol + 1;
            int lineCol = layout.lineTypeCol + 1;
            int stageCol = layout.processStageCol + 1;
            int itemCol = layout.itemCol + 1;
            int nameCol = layout.projectNameCol + 1;
            int hitRow = -1;
            for (int r = 3; r <= ws.getLastRowNum(); r++) {
                Row row = ws.getRow(r);
                if (row == null) {
                    continue;
                }
                if (!"500613-2".equals(text(row, codeCol))) {
                    continue;
                }
                if (!"1000-XJY".equals(text(row, batchCol))) {
                    continue;
                }
                if (!"Lab".equalsIgnoreCase(text(row, lineCol))) {
                    continue;
                }
                if (!text(row, stageCol).contains("光学")) {
                    continue;
                }
                if (!text(row, nameCol).contains("Sian G-1")) {
                    continue;
                }
                String item = text(row, itemCol);
                if ("Plan Input".equals(item) || "Real Input".equals(item)) {
                    assertEquals(35d, numeric(row, sep1), 0.001, mode + " " + item + " 2026/9/1 should be 35");
                    if (aug15 > 0) {
                        double shifted = numeric(row, aug15);
                        assertTrue(shifted != 35d, mode + " " + item + " 35 should not land on 2026/8/15");
                    }
                    continue;
                }
                if (!"Plan Output".equals(item)) {
                    continue;
                }
                hitRow = r + 1;
                int withValue = 0;
                double sum = 0;
                int weekFrom = layout.itemCol + 2;
                for (int c = weekFrom; c <= 120; c++) {
                    Cell cell = row.getCell(c - 1);
                    if (cell == null) {
                        continue;
                    }
                    if (cell.getCellType() == CellType.FORMULA) {
                        withValue++;
                    } else if (cell.getCellType() == CellType.NUMERIC) {
                        withValue++;
                        sum += cell.getNumericCellValue();
                    } else if (cell.getCellType() == CellType.STRING) {
                        String s = cell.getStringCellValue();
                        if (s != null && !s.isBlank() && !"-".equals(s.trim())) {
                            withValue++;
                        }
                    }
                }
                assertEquals(85d, numeric(row, oct1), 0.001, mode + " Plan Output 2026/10/1 should be DB 85");
                Cell octCell = row.getCell(oct1 - 1);
                assertTrue(octCell != null && octCell.getCellType() == CellType.NUMERIC,
                        mode + " Plan Output 2026/10/1 must be a written number, not a formula");
                System.out.println(mode + " PO excelRow=" + hitRow + " weekCellsWithContent=" + withValue
                        + " numericSum=" + sum);
                assertTrue(withValue > 5,
                        mode + " Plan Output should have db/formula content, got " + withValue + " at row " + hitRow);
                assertTrue(sum > 100, mode + " expected nonzero PO totals, sum=" + sum);
                org.apache.poi.ss.usermodel.FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
                int formulaOk = 0;
                for (int c = weekFrom; c <= 80; c++) {
                    Cell cell = row.getCell(c - 1);
                    if (cell == null || cell.getCellType() != CellType.FORMULA) {
                        continue;
                    }
                    org.apache.poi.ss.usermodel.CellValue cv = ev.evaluate(cell);
                    if (cv != null && cv.getCellType() == CellType.NUMERIC && cv.getNumberValue() != 0d) {
                        formulaOk++;
                    }
                }
                System.out.println(mode + " PO formulas with nonzero eval=" + formulaOk);
                return;
            }
            throw new AssertionError(mode + ": 500613-2 1000-XJY Sian G-1 Plan Output row not found");
        }
    }

    private static String text(Row row, int col1) {
        Cell cell = row.getCell(col1 - 1);
        if (cell == null) {
            return "";
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return BigDecimal.valueOf(cell.getNumericCellValue()).stripTrailingZeros().toPlainString();
        }
        return cell.getStringCellValue() == null ? "" : cell.getStringCellValue().trim();
    }

    private static double numeric(Row row, int col1) {
        if (row == null || col1 <= 0) {
            return Double.NaN;
        }
        Cell cell = row.getCell(col1 - 1);
        if (cell == null || cell.getCellType() != CellType.NUMERIC) {
            return Double.NaN;
        }
        return cell.getNumericCellValue();
    }
}
