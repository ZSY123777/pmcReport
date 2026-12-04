package com.poi.modelprodsales.rollup;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 纯数据模式产销汇总：无活公式，数值/"-" 按勾选顺序纵向叠套。
 */
class ModelProdSalesRollupDataModeTest {
    private static final YearMonth PERIOD = YearMonth.of(2026, 7);
    @Test
    void stacksDataModeSummaryAndPlantWithoutProjectDataSuites() throws Exception {
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("alice-data.xlsx",
                        dataWorkbook("Alice-Key", 10.0, "1000")),
                new ModelProdSalesRollupEngine.NamedBytes("bob-data.xlsx",
                        dataWorkbook("Bob-Key", 20.0, "1000"))),
                PERIOD, null, false);

        // 最终汇总暂时关闭「集团汇总」（2026-12-03）：不再期待补建警告
        assertTrue(result.getWarnings().stream().noneMatch(w -> w.contains("集团汇总")),
                String.valueOf(result.getWarnings()));
        Integer projectSets = result.getSetCounts().get(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
        assertTrue(projectSets == null || projectSets == 0, String.valueOf(projectSets));
        assertNull(result.getSetCounts().get(ModelProdSalesConstants.SUMMARY_SHEET_NAME));
        assertEquals(Integer.valueOf(2), result.getSetCounts().get("1000"));

        int data0 = ModelProdSalesLayout.rowDataStart() - 1;
        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            assertNull(output.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME));
            Sheet plant = output.getSheet("1000");
            // 两套 × ROWS_PER_BLOCK
            assertEquals(data0 + ModelProdSalesLayout.ROWS_PER_BLOCK * 2 - 1 + 2, plant.getLastRowNum());

            assertSuiteValues(plant, data0, "Alice-Key", 10.0);
            assertSuiteValues(plant, data0 + ModelProdSalesLayout.ROWS_PER_BLOCK, "Bob-Key", 20.0);

            // 叠进去的套数据保持数值。套外的 RD 返修行是公式，不在这一段里。
            assertNoFormulaInDataArea(plant, data0 + ModelProdSalesLayout.ROWS_PER_BLOCK * 2 - 1);
        }
    }

    @Test
    void keepsSameProductKeyAsSeparateSuites() throws Exception {
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("a.xlsx", dataWorkbook("same-key", 1.5, "1000")),
                new ModelProdSalesRollupEngine.NamedBytes("b.xlsx", dataWorkbook("same-key", 2.5, "1000"))),
                PERIOD, null, false);

        int data0 = ModelProdSalesLayout.rowDataStart() - 1;
        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            Sheet plant = output.getSheet("1000");
            assertEquals("same-key", plant.getRow(data0).getCell(0).getStringCellValue());
            int suite = ModelProdSalesLayout.ROWS_PER_BLOCK;
            assertEquals("same-key", plant.getRow(data0 + suite).getCell(0).getStringCellValue());
            int qty = ModelProdSalesLayout.FIXED_COL_COUNT;
            assertEquals(1.5, plant.getRow(data0).getCell(qty).getNumericCellValue(), 1e-9);
            assertEquals(2.5, plant.getRow(data0 + suite).getCell(qty).getNumericCellValue(), 1e-9);
            assertEquals("-", plant.getRow(data0).getCell(qty + 1).getStringCellValue());
            assertEquals("-", plant.getRow(data0 + suite).getCell(qty + 1).getStringCellValue());
        }
    }

    @Test
    void mergesDifferentPlantSheetsFromDataFiles() throws Exception {
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("p1000.xlsx",
                        dataWorkbook("K1000", 100.0, "1000")),
                new ModelProdSalesRollupEngine.NamedBytes("p2000.xlsx",
                        dataWorkbook("K2000", 200.0, "2000"))),
                PERIOD, null, false);

        assertNull(result.getSetCounts().get(ModelProdSalesConstants.SUMMARY_SHEET_NAME));
        assertEquals(Integer.valueOf(1), result.getSetCounts().get("1000"));
        assertEquals(Integer.valueOf(1), result.getSetCounts().get("2000"));

        int data0 = ModelProdSalesLayout.rowDataStart() - 1;
        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            assertNull(output.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME));
            assertSuiteValues(output.getSheet("1000"), data0, "K1000", 100.0);
            assertSuiteValues(output.getSheet("2000"), data0, "K2000", 200.0);
        }
    }

    @Test
    void ignoresTrailingEmptyRowsWhenStackingDataSuites() throws Exception {
        byte[] first = dataWorkbook("first", 3.0, "1000");
        byte[] secondWithGhost = dataWorkbookWithTrailingEmptyRows("second", 4.0, "1000", 20);

        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("first.xlsx", first),
                new ModelProdSalesRollupEngine.NamedBytes("ghost.xlsx", secondWithGhost)),
                PERIOD, null, false);

        assertEquals(Integer.valueOf(2), result.getSetCounts().get("1000"));
        int data0 = ModelProdSalesLayout.rowDataStart() - 1;
        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            Sheet plant = output.getSheet("1000");
            int suite = ModelProdSalesLayout.ROWS_PER_BLOCK;
            assertEquals(data0 + suite * 2 - 1 + 2, plant.getLastRowNum());
            assertEquals("second", plant.getRow(data0 + suite).getCell(0).getStringCellValue());
            assertEquals(4.0, plant.getRow(data0 + suite).getCell(ModelProdSalesLayout.FIXED_COL_COUNT)
                    .getNumericCellValue(), 1e-9);
        }
    }

    private static void assertSuiteValues(Sheet sheet, int startRow0, String key, double marker) {
        for (int i = 0; i < ModelProdSalesLayout.ROWS_PER_BLOCK; i++) {
            Row row = sheet.getRow(startRow0 + i);
            if (i == 0) {
                assertEquals(key, row.getCell(0).getStringCellValue(), "row " + (startRow0 + i));
            }
            assertEquals(ModelProdSalesLayout.ITEM_LABELS[i],
                    row.getCell(ModelProdSalesLayout.COL_ITEM).getStringCellValue());
            int qty = ModelProdSalesLayout.FIXED_COL_COUNT;
            assertEquals(marker + i, row.getCell(qty).getNumericCellValue(), 1e-9);
            assertEquals("-", row.getCell(qty + 1).getStringCellValue());
        }
    }

    private static void assertNoFormulaInDataArea(Sheet sheet, int lastRow0) {
        for (int r = ModelProdSalesLayout.rowDataStart() - 1; r <= lastRow0; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = 0; c < row.getLastCellNum(); c++) {
                Cell cell = row.getCell(c);
                if (cell != null) {
                    assertTrue(cell.getCellType() != CellType.FORMULA,
                            sheet.getSheetName() + " R" + (r + 1) + "C" + (c + 1));
                }
            }
        }
    }

    private static byte[] dataWorkbook(String key, double marker, String plantSheet) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            writeMinimalProjectSummary(wb);
            writeDataPlantSheet(wb, plantSheet, key, marker);
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static byte[] dataWorkbookWithTrailingEmptyRows(String key, double marker, String plantSheet,
                                                            int ghostLastRow0) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            writeMinimalProjectSummary(wb);
            Sheet plant = writeDataPlantSheet(wb, plantSheet, key, marker);
            plant.createRow(ghostLastRow0);
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static void writeMinimalProjectSummary(XSSFWorkbook wb) {
        Sheet sheet = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
        int headerRow = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        for (int r = 0; r < headerRow; r++) {
            sheet.createRow(r);
        }
        Row header = sheet.createRow(headerRow);
        List<String> labels = ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(PERIOD);
        for (int i = 0; i < labels.size(); i++) {
            header.createCell(i).setCellValue(labels.get(i));
        }
    }

    private static Sheet writeDataPlantSheet(XSSFWorkbook wb, String name, String key, double marker) {
        Sheet sheet = wb.createSheet(name);
        int headerRow0 = ModelProdSalesLayout.rowHeader() - 1;
        for (int r = 0; r <= headerRow0; r++) {
            sheet.createRow(r);
        }
        Row header = sheet.getRow(headerRow0);
        List<String> labels = ModelProdSalesRollupHeaderValidator.expectedPlantHeaders(PERIOD);
        for (int i = 0; i < labels.size(); i++) {
            header.createCell(i).setCellValue(labels.get(i));
        }
        int dataStart0 = ModelProdSalesLayout.rowDataStart() - 1;
        for (int i = 0; i < ModelProdSalesLayout.ROWS_PER_BLOCK; i++) {
            Row data = sheet.createRow(dataStart0 + i);
            data.createCell(0).setCellValue(key);
            data.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue(ModelProdSalesLayout.ITEM_LABELS[i]);
            // 固定列之后的第一列是数量，第二列是数据版常见的 "-"
            int qty = ModelProdSalesLayout.FIXED_COL_COUNT;
            data.createCell(qty).setCellValue(marker + i);
            data.createCell(qty + 1).setCellValue("-");
        }
        return sheet;
    }
}
