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
    private static final String[] BLOCK_ITEMS = {
            "销售预测", "PMC回复出货", "投产计划-DP", "瓶颈投产-物料",
            "光学投入", "光学产出", "模块投入", "模块产出"
    };

    @Test
    void stacksDataModeSummaryAndPlantWithoutProjectDataSuites() throws Exception {
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("alice-data.xlsx",
                        dataWorkbook("Alice-Key", 10.0, "1000")),
                new ModelProdSalesRollupEngine.NamedBytes("bob-data.xlsx",
                        dataWorkbook("Bob-Key", 20.0, "1000"))),
                PERIOD, null, false);

        assertTrue(result.getWarnings().isEmpty(), String.valueOf(result.getWarnings()));
        Integer projectSets = result.getSetCounts().get(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
        assertTrue(projectSets == null || projectSets == 0, String.valueOf(projectSets));
        assertEquals(Integer.valueOf(2), result.getSetCounts().get(ModelProdSalesConstants.SUMMARY_SHEET_NAME));
        assertEquals(Integer.valueOf(2), result.getSetCounts().get("1000"));

        int data0 = ModelProdSalesLayout.ROW_DATA_START - 1;
        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            Sheet summary = output.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME);
            Sheet plant = output.getSheet("1000");
            // 两套 × 8
            assertEquals(data0 + 16 - 1, summary.getLastRowNum());
            assertEquals(data0 + 16 - 1, plant.getLastRowNum());

            assertSuiteValues(summary, data0, "Alice-Key", 10.0);
            assertSuiteValues(summary, data0 + 8, "Bob-Key", 20.0);
            assertSuiteValues(plant, data0, "Alice-Key", 10.0);
            assertSuiteValues(plant, data0 + 8, "Bob-Key", 20.0);

            // 同产品键也各叠各套（不去重）
            assertNoFormulaInDataArea(summary);
            assertNoFormulaInDataArea(plant);
        }
    }

    @Test
    void keepsSameProductKeyAsSeparateSuites() throws Exception {
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("a.xlsx", dataWorkbook("same-key", 1.5, "1000")),
                new ModelProdSalesRollupEngine.NamedBytes("b.xlsx", dataWorkbook("same-key", 2.5, "1000"))),
                PERIOD, null, false);

        int data0 = ModelProdSalesLayout.ROW_DATA_START - 1;
        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            Sheet plant = output.getSheet("1000");
            assertEquals("same-key", plant.getRow(data0).getCell(0).getStringCellValue());
            assertEquals("same-key", plant.getRow(data0 + 8).getCell(0).getStringCellValue());
            assertEquals(1.5, plant.getRow(data0).getCell(13).getNumericCellValue(), 1e-9);
            assertEquals(2.5, plant.getRow(data0 + 8).getCell(13).getNumericCellValue(), 1e-9);
            assertEquals("-", plant.getRow(data0).getCell(14).getStringCellValue());
            assertEquals("-", plant.getRow(data0 + 8).getCell(14).getStringCellValue());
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

        assertEquals(Integer.valueOf(2), result.getSetCounts().get(ModelProdSalesConstants.SUMMARY_SHEET_NAME));
        assertEquals(Integer.valueOf(1), result.getSetCounts().get("1000"));
        assertEquals(Integer.valueOf(1), result.getSetCounts().get("2000"));

        int data0 = ModelProdSalesLayout.ROW_DATA_START - 1;
        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            assertSuiteValues(output.getSheet("1000"), data0, "K1000", 100.0);
            assertSuiteValues(output.getSheet("2000"), data0, "K2000", 200.0);
            assertSuiteValues(output.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME), data0, "K1000", 100.0);
            assertSuiteValues(output.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME), data0 + 8, "K2000", 200.0);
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
        int data0 = ModelProdSalesLayout.ROW_DATA_START - 1;
        try (XSSFWorkbook output = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            Sheet plant = output.getSheet("1000");
            assertEquals(data0 + 16 - 1, plant.getLastRowNum());
            assertEquals("second", plant.getRow(data0 + 8).getCell(0).getStringCellValue());
            assertEquals(4.0, plant.getRow(data0 + 8).getCell(13).getNumericCellValue(), 1e-9);
        }
    }

    private static void assertSuiteValues(Sheet sheet, int startRow0, String key, double marker) {
        for (int i = 0; i < ModelProdSalesLayout.ROWS_PER_BLOCK; i++) {
            Row row = sheet.getRow(startRow0 + i);
            assertEquals(key, row.getCell(0).getStringCellValue(), "row " + (startRow0 + i));
            assertEquals(BLOCK_ITEMS[i], row.getCell(ModelProdSalesLayout.COL_ITEM).getStringCellValue());
            assertEquals(marker + i, row.getCell(13).getNumericCellValue(), 1e-9);
            assertEquals("-", row.getCell(14).getStringCellValue());
        }
    }

    private static void assertNoFormulaInDataArea(Sheet sheet) {
        for (int r = ModelProdSalesLayout.ROW_DATA_START - 1; r <= sheet.getLastRowNum(); r++) {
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
            writeDataPlantSheet(wb, ModelProdSalesConstants.SUMMARY_SHEET_NAME, key, marker);
            writeDataPlantSheet(wb, plantSheet, key, marker);
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static byte[] dataWorkbookWithTrailingEmptyRows(String key, double marker, String plantSheet,
                                                            int ghostLastRow0) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            writeMinimalProjectSummary(wb);
            writeDataPlantSheet(wb, ModelProdSalesConstants.SUMMARY_SHEET_NAME, key, marker);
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
        int headerRow0 = ModelProdSalesLayout.ROW_HEADER - 1;
        for (int r = 0; r <= headerRow0; r++) {
            sheet.createRow(r);
        }
        Row header = sheet.getRow(headerRow0);
        List<String> labels = ModelProdSalesRollupHeaderValidator.expectedPlantHeaders(PERIOD);
        for (int i = 0; i < labels.size(); i++) {
            header.createCell(i).setCellValue(labels.get(i));
        }
        int dataStart0 = ModelProdSalesLayout.ROW_DATA_START - 1;
        for (int i = 0; i < ModelProdSalesLayout.ROWS_PER_BLOCK; i++) {
            Row data = sheet.createRow(dataStart0 + i);
            data.createCell(0).setCellValue(key);
            data.createCell(ModelProdSalesLayout.COL_ITEM).setCellValue(BLOCK_ITEMS[i]);
            // 动态区第 1 列：数值；第 2 列：数据版常见的 "-"
            data.createCell(13).setCellValue(marker + i);
            data.createCell(14).setCellValue("-");
        }
        return sheet;
    }
}
