package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesDatasetBuilderTest {

    @Test
    void unionFourKeyRowsFromMultipleSheets() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet s1 = wb.createSheet("SheetA");
        writeHeader(s1, 1, "大机种", "机种-DP/MRP", "客户", "配置", "Jan-26", "Feb-26");
        writeRow(s1, 2, "M1", "DP1", "C1", "CFG1", 100, 200);
        writeRow(s1, 3, "M2", "DP2", "C2", "CFG2", 10, 20);

        XSSFSheet s2 = wb.createSheet("SheetB");
        writeHeader(s2, 0, "大机种", "机种-DP/MRP", "客户", "配置");
        writeRow(s2, 1, "M1", "DP1", "C1", "CFG1", 1, 2);
        writeRow(s2, 2, "M3", "DP3", "C3", "CFG3", 5, 6);

        List<Integer> years = Arrays.asList(2026);
        ModelProdSalesIntegrateLog log = new ModelProdSalesIntegrateLog();
        ModelProdSalesDatasetBuilder.BuildResult result = ModelProdSalesDatasetBuilder.build(wb, years, log);
        assertEquals(3, result.getRecords().size());
        assertEquals("M1", result.getRecords().get(0).getMajorModel());
        assertEquals("M3", result.getRecords().get(2).getMajorModel());
        wb.close();
    }

    @Test
    void scanSalesForecastMonthHeaders() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("销售预测");
        writeHeader(sheet, 2, "大机种", "机种-DP/MRP", "客户", "配置", "Jan-26", "Feb-26");
        List<Integer> years = Arrays.asList(2026);
        ModelProdSalesSheetLayout layout = ModelProdSalesSheetHeaderScanner.scan(sheet, years);
        assertEquals(2, layout.getHeaderRow0());
        assertNotNull(layout.monthCol("Jan-26"));
        assertNotNull(layout.monthCol("Feb-26"));
        wb.close();
    }

    @Test
    void salesForecastFormulaUsesDirectCellRef() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("销售预测");
        writeHeader(sheet, 0, "大机种", "机种-DP/MRP", "客户", "配置", "Jan-26", "Feb-26");
        writeRow(sheet, 1, "M1", "DP1", "C1", "CFG1", 100, 200);
        List<Integer> years = Arrays.asList(2026);
        ModelProdSalesSheetLayout layout = ModelProdSalesSheetHeaderScanner.scan(sheet, years);
        ModelProdSalesRecord record = new ModelProdSalesRecord("M1", "DP1", "C1", "CFG1", 1);
        String f = ModelProdSalesSalesForecastLinker.monthFormula(layout, "Jan-26", record, sheet);
        assertNotNull(f);
        assertTrue(f.contains("'销售预测'!E2"));
        assertFalse(f.contains("$"));
        assertFalse(f.contains("SUMIFS"));
        assertFalse(f.contains("1048576"));
        wb.close();
    }

    @Test
    void salesForecastFormulaResolvesRowWhenSourceRowMissing() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("销售预测");
        writeHeader(sheet, 0, "大机种", "机种-DP/MRP", "客户", "配置", "Jan-26");
        writeRow(sheet, 1, "M1", "DP1", "C1", "CFG1", 100);
        ModelProdSalesSheetLayout layout = ModelProdSalesSheetHeaderScanner.scan(sheet, Arrays.asList(2026));
        ModelProdSalesRecord record = new ModelProdSalesRecord("M1", "DP1", "C1", "CFG1");
        String f = ModelProdSalesSalesForecastLinker.monthFormula(layout, "Jan-26", record, sheet);
        assertNotNull(f);
        assertTrue(f.contains("E2"));
        assertFalse(f.contains("$"));
        wb.close();
    }

    @Test
    void salesForecastIndexBuiltDuringDatasetScan() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("销售预测");
        writeHeader(sheet, 0, "大机种", "机种-DP/MRP", "客户", "配置", "Jan-26");
        writeRow(sheet, 1, "M1", "DP1", "C1", "CFG1", 100);
        writeRow(sheet, 2, "M2", "DP2", "C2", "CFG2", 200);

        ModelProdSalesIntegrateLog log = new ModelProdSalesIntegrateLog();
        ModelProdSalesDatasetBuilder.BuildResult result =
                ModelProdSalesDatasetBuilder.build(wb, Arrays.asList(2026), log);
        assertFalse(result.getSalesForecastIndex().isEmpty());

        ModelProdSalesRecord fromOtherSheet = new ModelProdSalesRecord("M2", "DP2", "C2", "CFG2");
        ModelProdSalesSheetLayout layout = result.salesForecastLayout();
        List<Integer> rows = ModelProdSalesSalesForecastLinker.findMatchingRows(
                sheet, layout, fromOtherSheet, result.getSalesForecastIndex());
        assertEquals(1, rows.size());
        assertEquals(2, rows.get(0).intValue());
        wb.close();
    }

    @Test
    void duplicateHeadersUseFirstOccurrence() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("Dup");
        Row row = sheet.createRow(0);
        row.createCell(0).setCellValue("大机种");
        row.createCell(1).setCellValue("机种-DP/MRP");
        row.createCell(2).setCellValue("客户");
        row.createCell(3).setCellValue("配置");
        row.createCell(4).setCellValue("Jan-26");
        row.createCell(5).setCellValue("Feb-26");
        row.createCell(6).setCellValue("Jan-26");
        row.createCell(7).setCellValue("大机种");

        ModelProdSalesSheetLayout layout = ModelProdSalesSheetHeaderScanner.scan(sheet, Arrays.asList(2026));
        assertEquals(0, layout.keyCol("大机种"));
        assertEquals(4, layout.monthCol("Jan-26").intValue());
        wb.close();
    }

    private static void writeHeader(XSSFSheet sheet, int row0, String... headers) {
        Row row = sheet.createRow(row0);
        for (int i = 0; i < headers.length; i++) {
            row.createCell(i).setCellValue(headers[i]);
        }
    }

    private static void writeRow(XSSFSheet sheet, int row0, String c0, String c1, String c2, String c3,
                                 double... nums) {
        Row row = sheet.createRow(row0);
        row.createCell(0).setCellValue(c0);
        row.createCell(1).setCellValue(c1);
        row.createCell(2).setCellValue(c2);
        row.createCell(3).setCellValue(c3);
        for (int i = 0; i < nums.length; i++) {
            row.createCell(4 + i).setCellValue(nums[i]);
        }
    }
}
