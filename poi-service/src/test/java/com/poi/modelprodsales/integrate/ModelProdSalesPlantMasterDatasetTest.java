package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesPlantMasterDatasetTest {

    @Test
    void plantMaster_dedupByFourKeysAndRatio_splitsByPlant() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER);
        writePlantHeader(sheet, 0);
        // Gen1.0 group: 总需求 + 1000 + 5000 + 7000
        writePlantRow(sheet, 1, "ELSFP", "ELSFP Gen1.0", "699", "Lumentum 30mw laser", "总需求");
        writePlantRow(sheet, 2, "ELSFP", "ELSFP Gen1.0", "699", "Lumentum 30mw laser", "1000");
        writePlantRow(sheet, 3, "ELSFP", "ELSFP Gen1.0", "699", "Lumentum 30mw laser", "5000");
        writePlantRow(sheet, 4, "ELSFP", "ELSFP Gen1.0", "699", "Lumentum 30mw laser", "7000");
        // Gen1.1 group
        writePlantRow(sheet, 5, "ELSFP", "ELSFP Gen1.1", "700", "Lumentum 31mw laser", "总需求");
        writePlantRow(sheet, 6, "ELSFP", "ELSFP Gen1.1", "700", "Lumentum 31mw laser", "1000");
        writePlantRow(sheet, 7, "ELSFP", "ELSFP Gen1.1", "700", "Lumentum 31mw laser", "5000");
        // duplicate 1000 row skipped
        writePlantRow(sheet, 8, "ELSFP", "ELSFP Gen1.1", "700", "Lumentum 31mw laser", "1000");

        List<Integer> years = Arrays.asList(2026);
        ModelProdSalesIntegrateLog log = new ModelProdSalesIntegrateLog();
        ModelProdSalesDatasetBuilder.BuildResult result =
                ModelProdSalesDatasetBuilder.build(wb, years, log);

        assertTrue(result.isPlantDriven());
        assertEquals(Arrays.asList("1000", "5000", "7000"), result.getPlantIds());
        assertEquals(5, result.getRecords().size());
        assertEquals(2, result.recordsForPlant("1000").size());
        assertEquals(2, result.recordsForPlant("5000").size());
        assertEquals(1, result.recordsForPlant("7000").size());
        assertTrue(result.getRecords().stream().allMatch(ModelProdSalesRecord::isCrossPlant));
        wb.close();
    }

    @Test
    void pmc_filtersByBizCategory() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet("销售预测");
        Row header = sheet.createRow(0);
        header.createCell(0).setCellValue("大机种");
        header.createCell(1).setCellValue("机种-DP/MRP");
        header.createCell(2).setCellValue("客户");
        header.createCell(3).setCellValue("配置");
        header.createCell(4).setCellValue("业务分类");
        header.createCell(5).setCellValue("Jan-26");
        Row r1 = sheet.createRow(1);
        r1.createCell(0).setCellValue("M1");
        r1.createCell(1).setCellValue("DP1");
        r1.createCell(2).setCellValue("C1");
        r1.createCell(3).setCellValue("CFG1");
        r1.createCell(4).setCellValue("计划回复");
        r1.createCell(5).setCellValue(100);
        Row r2 = sheet.createRow(2);
        r2.createCell(0).setCellValue("M1");
        r2.createCell(1).setCellValue("DP1");
        r2.createCell(2).setCellValue("C1");
        r2.createCell(3).setCellValue("CFG1");
        r2.createCell(4).setCellValue("其他");
        r2.createCell(5).setCellValue(200);

        ModelProdSalesSheetLayout layout = ModelProdSalesSheetHeaderScanner.scan(sheet, Arrays.asList(2026));
        ModelProdSalesRecord record = new ModelProdSalesRecord("M1", "DP1", "C1", "CFG1");
        List<Integer> pmcRows = ModelProdSalesSalesForecastLinker.resolvePmcMatchRows(
                sheet, layout, record, null);
        assertEquals(1, pmcRows.size());
        assertEquals(1, pmcRows.get(0).intValue());

        List<Integer> sfRows = ModelProdSalesSalesForecastLinker.resolveSalesForecastMatchRows(
                sheet, layout, record, null);
        assertEquals(1, sfRows.size());
        assertEquals(2, sfRows.get(0).intValue());
        wb.close();
    }

    @Test
    void bottleneckMaterial_formulaReferencesPlantMaster() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER);
        writePlantHeader(sheet, 0, "Jan-26", "26/1/1");
        writePlantRow(sheet, 1, "M1", "DP1", "C1", "CFG1", "1000", 100.0, 25.0);

        List<Integer> years = Arrays.asList(2026);
        ModelProdSalesDatasetBuilder.BuildResult dataset =
                ModelProdSalesDatasetBuilder.build(wb, years, new ModelProdSalesIntegrateLog());
        ModelProdSalesRecord record = dataset.getRecords().get(0);
        String monthF = ModelProdSalesPlantMasterLinker.monthFormula(
                dataset.getPlantMasterLayout(), "Jan-26", record, sheet, dataset.getPlantMasterIndex());
        String weekF = ModelProdSalesPlantMasterLinker.weekFormula(
                dataset.getPlantMasterLayout(), "26/1/1", record, sheet, dataset.getPlantMasterIndex());
        assertTrue(monthF.contains("'投产厂区'!"));
        assertTrue(weekF.contains("'投产厂区'!"));
        wb.close();
    }

    @Test
    void bottleneckMaterial_matchesRatioAndOptionalPlantArea() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER);
        Row header = sheet.createRow(0);
        header.createCell(0).setCellValue("大机种");
        header.createCell(1).setCellValue("机种-DP/MRP");
        header.createCell(2).setCellValue("客户");
        header.createCell(3).setCellValue("配置");
        header.createCell(4).setCellValue("比例");
        header.createCell(5).setCellValue("厂区");
        header.createCell(6).setCellValue("26/1/1");
        writePlantRowWithPlant(sheet, 1, "M1", "DP1", "C1", "CFG1", "1000", "1000", 11.0);
        writePlantRowWithPlant(sheet, 2, "M1", "DP1", "C1", "CFG1", "5000", "5000", 22.0);

        ModelProdSalesPlantMasterLayout layout = ModelProdSalesPlantMasterScanner.scan(
                sheet, Arrays.asList(2026));
        ModelProdSalesRecord r1000 = new ModelProdSalesRecord("M1", "DP1", "C1", "CFG1", "1000", null, 1);
        ModelProdSalesRecord r5000 = new ModelProdSalesRecord("M1", "DP1", "C1", "CFG1", "5000", null, 2);
        assertEquals(11.0, ModelProdSalesPlantMasterLinker.weekValue(
                layout, "26/1/1", r1000, sheet, ModelProdSalesPlantMasterIndex.empty()), 0.001);
        assertEquals(22.0, ModelProdSalesPlantMasterLinker.weekValue(
                layout, "26/1/1", r5000, sheet, ModelProdSalesPlantMasterIndex.empty()), 0.001);
        wb.close();
    }

    @Test
    void bottleneckMaterial_rollingTwoMonthWindow() throws Exception {
        ModelProdSalesBottleneckMaterialPeriod.setAnchorDateForTest(LocalDate.of(2026, 7, 3));
        assertTrue(ModelProdSalesBottleneckMaterialPeriod.usesWeekSource(2026, 7));
        assertTrue(ModelProdSalesBottleneckMaterialPeriod.usesWeekSource(2026, 8));
        assertFalse(ModelProdSalesBottleneckMaterialPeriod.usesWeekSource(2026, 6));

        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER);
        writePlantHeader(sheet, 0, "Jun-26", "Jul-26", "Aug-26", "Sep-26");
        writePlantRow(sheet, 1, "M1", "DP1", "C1", "CFG1", "1000", 60, 25);

        ModelProdSalesPlantMasterLayout layout = ModelProdSalesPlantMasterScanner.scan(
                sheet, Arrays.asList(2026));
        ModelProdSalesRecord record = new ModelProdSalesRecord(
                "M1", "DP1", "C1", "CFG1", "1000", null, 1);
        ModelProdSalesPlantMasterIndex.Builder indexBuilder = ModelProdSalesPlantMasterIndex.builder();
        indexBuilder.addRow(record, 1);
        ModelProdSalesPlantMasterIndex index = indexBuilder.build();

        String junF = ModelProdSalesPlantMasterLinker.monthFormula(
                layout, "Jun-26", record, sheet, index);
        String julF = ModelProdSalesPlantMasterLinker.monthFormula(
                layout, "Jul-26", record, sheet, index);
        assertNotNull(junF);
        assertNotNull(julF);
        assertTrue(junF.contains("投产厂区"));
        wb.close();
    }

    @Test
    void bottleneckMaterial_outputHasIfFormulasForAllMonths() throws Exception {
        ModelProdSalesBottleneckMaterialPeriod.setAnchorDateForTest(LocalDate.of(2026, 7, 3));

        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet plantSheet = wb.createSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER);
        writePlantHeader(plantSheet, 0, "Jun-26", "Jul-26", "26/6/1", "26/7/1");
        writePlantRow(plantSheet, 1, "M1", "DP1", "C1", "CFG1", "1000", 100, 25);

        List<Integer> years = Arrays.asList(2026);
        ModelProdSalesDatasetBuilder.BuildResult dataset =
                ModelProdSalesDatasetBuilder.build(wb, years, new ModelProdSalesIntegrateLog());
        ModelProdSalesRecord record = dataset.recordsForPlant("1000").get(0);

        ModelProdSalesSheetBuilder.buildOutputSheet(wb, "产销1000", years, false, true,
                Arrays.asList(record),
                null, null, ModelProdSalesSalesForecastIndex.empty(),
                dataset.getPlantMasterLayout(), plantSheet, dataset.getPlantMasterIndex(),
                null, null, ModelProdSalesYieldCycleIndex.empty());

        XSSFSheet out = wb.getSheet("产销1000");
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
        int materialRow = ModelProdSalesLayout.ROW_DATA_START - 1
                + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL;

        String junWeekFormula = out.getRow(materialRow).getCell(cols.weekCol(0, 6, 0)).getCellFormula();
        String julWeekFormula = out.getRow(materialRow).getCell(cols.weekCol(0, 7, 0)).getCellFormula();
        String junMonthFormula = out.getRow(materialRow).getCell(cols.monthCol(0, 6)).getCellFormula();

        assertTrue(junWeekFormula.contains("IF("));
        assertTrue(junWeekFormula.contains("/4"), "非当月/次月周格应均摊月数据");
        assertTrue(junWeekFormula.contains("YEAR(TODAY())"), "应为兼容 TODAY 的公式");
        assertTrue(julWeekFormula.contains("投产厂区"), "当月周格应引投产厂区");
        assertTrue(junMonthFormula.contains("SUM("), "当月月格应含 SUM(周)");
        wb.close();
    }

    private static void writePlantRowWithPlant(XSSFSheet sheet, int row0, String c0, String c1, String c2,
                                             String c3, String ratio, String plant, double weekVal) {
        Row row = sheet.createRow(row0);
        row.createCell(0).setCellValue(c0);
        row.createCell(1).setCellValue(c1);
        row.createCell(2).setCellValue(c2);
        row.createCell(3).setCellValue(c3);
        row.createCell(4).setCellValue(ratio);
        row.createCell(5).setCellValue(plant);
        row.createCell(6).setCellValue(weekVal);
    }

    private static void writePlantHeader(XSSFSheet sheet, int row0, String... extra) {
        Row row = sheet.createRow(row0);
        row.createCell(0).setCellValue("大机种");
        row.createCell(1).setCellValue("机种-DP/MRP");
        row.createCell(2).setCellValue("客户");
        row.createCell(3).setCellValue("配置");
        row.createCell(4).setCellValue("比例");
        for (int i = 0; i < extra.length; i++) {
            row.createCell(5 + i).setCellValue(extra[i]);
        }
    }

    private static void writePlantRow(XSSFSheet sheet, int row0, String c0, String c1, String c2,
                                      String c3, String ratio) {
        writePlantRow(sheet, row0, c0, c1, c2, c3, ratio, 0, 0);
    }

    private static void writePlantRow(XSSFSheet sheet, int row0, String c0, String c1, String c2,
                                      String c3, String ratio, double monthVal, double weekVal) {
        Row row = sheet.createRow(row0);
        row.createCell(0).setCellValue(c0);
        row.createCell(1).setCellValue(c1);
        row.createCell(2).setCellValue(c2);
        row.createCell(3).setCellValue(c3);
        row.createCell(4).setCellValue(ratio);
        row.createCell(5).setCellValue(monthVal);
        row.createCell(6).setCellValue(weekVal);
    }
}
