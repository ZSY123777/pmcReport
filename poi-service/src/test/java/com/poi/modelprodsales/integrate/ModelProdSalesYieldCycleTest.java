package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesYieldCycleTest {

    @Test
    void dpPlanWeekFormulaDividesSalesForecastByYieldSheetWeek() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet yieldSheet = wb.createSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE);
        writeYieldHeader(yieldSheet, 0, "2026/1/1", "2026/1/8");
        writeYieldRow(yieldSheet, 1, "ELSFP", "ELSFP Gen1.0", "699", "Lumentum 30mw laser",
                "1000", "80%");

        List<Integer> years = Arrays.asList(2026);
        ModelProdSalesYieldCycleLayout layout = ModelProdSalesYieldCycleScanner.scan(yieldSheet, years);
        ModelProdSalesYieldCycleIndex index = ModelProdSalesYieldCycleIndex.build(yieldSheet, layout);
        ModelProdSalesRecord record = new ModelProdSalesRecord(
                "ELSFP", "ELSFP Gen1.0", "699", "Lumentum 30mw laser", "1000", null, null, null, false);

        String ref = ModelProdSalesYieldCycleLinker.weekCellRef(
                layout, "26/1/1", record, yieldSheet, index);
        assertNotNull(ref);
        assertTrue(ref.contains("'良率+生产周期'!"));
        assertFalse(ref.contains("$"));
        assertEquals(0.8, ModelProdSalesYieldCycleLinker.weekValue(
                layout, "26/1/1", record, yieldSheet, index), 0.001);
        wb.close();
    }

    @Test
    void yieldSheetAcceptsMajorSeriesAlias() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet yieldSheet = wb.createSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE);
        Row header = yieldSheet.createRow(0);
        header.createCell(0).setCellValue("大系列");
        header.createCell(1).setCellValue("机种-DP/MRP");
        header.createCell(2).setCellValue("客户");
        header.createCell(3).setCellValue("配置");
        header.createCell(4).setCellValue("Item");
        header.createCell(5).setCellValue("2026/1/1");
        writeYieldRow(yieldSheet, 1, "M1", "DP1", "C1", "CFG1", null, "0.9");

        ModelProdSalesYieldCycleLayout layout = ModelProdSalesYieldCycleScanner.scan(
                yieldSheet, Arrays.asList(2026));
        assertNotNull(layout.weekCol("26/1/1"));
        wb.close();
    }

    @Test
    void opticalProcessRowMatchesFourKeysAndWeekYield() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet yieldSheet = wb.createSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE);
        Row header = yieldSheet.createRow(0);
        header.createCell(0).setCellValue("大机种");
        header.createCell(1).setCellValue("机种-DP/MRP");
        header.createCell(2).setCellValue("客户");
        header.createCell(3).setCellValue("配置");
        header.createCell(4).setCellValue("Item");
        header.createCell(5).setCellValue("制程");
        header.createCell(6).setCellValue("制程周期");
        header.createCell(7).setCellValue("2026/6/1");
        header.createCell(8).setCellValue("2026/7/1");
        Row data = yieldSheet.createRow(1);
        data.createCell(0).setCellValue("M1");
        data.createCell(1).setCellValue("DP1");
        data.createCell(2).setCellValue("C1");
        data.createCell(3).setCellValue("CFG1");
        data.createCell(4).setCellValue(ModelProdSalesConstants.YIELD_ITEM_LABEL);
        data.createCell(5).setCellValue(ModelProdSalesConstants.PROCESS_OPTICAL);
        data.createCell(6).setCellValue(-4);
        data.createCell(7).setCellValue(0.9);
        data.createCell(8).setCellValue(0.85);

        List<Integer> years = Arrays.asList(2026);
        ModelProdSalesYieldCycleLayout layout = ModelProdSalesYieldCycleScanner.scan(yieldSheet, years);
        ModelProdSalesYieldCycleProcessIndex processIndex =
                ModelProdSalesYieldCycleProcessIndex.build(yieldSheet, layout);
        ModelProdSalesRecord record = new ModelProdSalesRecord("M1", "DP1", "C1", "CFG1");

        assertEquals(-4, ModelProdSalesYieldCycleLinker.processCycleWeeks(
                layout, ModelProdSalesConstants.PROCESS_OPTICAL, record, yieldSheet, processIndex));
        String junRef = ModelProdSalesYieldCycleLinker.processWeekCellRef(
                layout, "26/6/1", ModelProdSalesConstants.PROCESS_OPTICAL,
                record, yieldSheet, processIndex);
        assertNotNull(junRef);
        assertTrue(junRef.contains("'良率+生产周期'!"));
        wb.close();
    }

    @Test
    void moduleInputWeekFormulaUsesShiftedMaterialAndOpticalYield() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet plantSheet = wb.createSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER);
        Row plantHeader = plantSheet.createRow(0);
        plantHeader.createCell(0).setCellValue("大机种");
        plantHeader.createCell(1).setCellValue("机种-DP/MRP");
        plantHeader.createCell(2).setCellValue("客户");
        plantHeader.createCell(3).setCellValue("配置");
        plantHeader.createCell(4).setCellValue("比例");
        plantHeader.createCell(5).setCellValue("26/7/1");
        Row plantRow = plantSheet.createRow(1);
        plantRow.createCell(0).setCellValue("M1");
        plantRow.createCell(1).setCellValue("DP1");
        plantRow.createCell(2).setCellValue("C1");
        plantRow.createCell(3).setCellValue("CFG1");
        plantRow.createCell(4).setCellValue("1000");
        plantRow.createCell(5).setCellValue(100);

        XSSFSheet yieldSheet = wb.createSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE);
        Row yieldHeader = yieldSheet.createRow(0);
        yieldHeader.createCell(0).setCellValue("大机种");
        yieldHeader.createCell(1).setCellValue("机种-DP/MRP");
        yieldHeader.createCell(2).setCellValue("客户");
        yieldHeader.createCell(3).setCellValue("配置");
        yieldHeader.createCell(4).setCellValue("Item");
        yieldHeader.createCell(5).setCellValue("制程");
        yieldHeader.createCell(6).setCellValue("制程周期");
        yieldHeader.createCell(7).setCellValue("2026/6/1");
        yieldHeader.createCell(8).setCellValue("2026/7/1");
        Row yieldRow = yieldSheet.createRow(1);
        yieldRow.createCell(0).setCellValue("M1");
        yieldRow.createCell(1).setCellValue("DP1");
        yieldRow.createCell(2).setCellValue("C1");
        yieldRow.createCell(3).setCellValue("CFG1");
        yieldRow.createCell(4).setCellValue(ModelProdSalesConstants.YIELD_ITEM_LABEL);
        yieldRow.createCell(5).setCellValue(ModelProdSalesConstants.PROCESS_OPTICAL);
        yieldRow.createCell(6).setCellValue(-4);
        yieldRow.createCell(7).setCellValue(0.9);
        yieldRow.createCell(8).setCellValue(0.85);

        List<Integer> years = Arrays.asList(2026);
        ModelProdSalesDatasetBuilder.BuildResult dataset =
                ModelProdSalesDatasetBuilder.build(wb, years, new ModelProdSalesIntegrateLog());
        ModelProdSalesRecord record = dataset.recordsForPlant("1000").get(0);

        ModelProdSalesSheetBuilder.buildOutputSheet(wb, "产销1000", years, false, true,
                Arrays.asList(record),
                null, null, ModelProdSalesSalesForecastIndex.empty(),
                dataset.getPlantMasterLayout(), plantSheet, dataset.getPlantMasterIndex(),
                dataset.getYieldCycleLayout(), yieldSheet, dataset.getYieldCycleIndex(),
                dataset.getYieldProcessIndex());

        XSSFSheet out = wb.getSheet("产销1000");
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
        int moduleInputRow = ModelProdSalesLayout.ROW_DATA_START - 1
                + ModelProdSalesLayout.ITEM_MODULE_INPUT + 1;
        int materialRow = ModelProdSalesLayout.ROW_DATA_START - 1
                + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL + 1;
        int julWeekCol = cols.weekCol(0, 7, 0);
        int junWeekCol = cols.weekCol(0, 6, 0);
        String formula = out.getRow(moduleInputRow - 1).getCell(julWeekCol).getCellFormula();

        assertTrue(formula.contains("良率+生产周期"), "应引用良率表光学良率");
        assertTrue(formula.contains(ModelProdSalesExcelUtils.cellRef(junWeekCol, materialRow)),
                "制程周期-4：7/1 周应乘 6/1 周瓶颈物料");
        wb.close();
    }

    @Test
    void moduleOutputWeekFormulaUsesShiftedModuleInputAndModuleYield() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet plantSheet = wb.createSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER);
        Row plantHeader = plantSheet.createRow(0);
        plantHeader.createCell(0).setCellValue("大机种");
        plantHeader.createCell(1).setCellValue("机种-DP/MRP");
        plantHeader.createCell(2).setCellValue("客户");
        plantHeader.createCell(3).setCellValue("配置");
        plantHeader.createCell(4).setCellValue("比例");
        plantHeader.createCell(5).setCellValue("26/7/1");
        Row plantRow = plantSheet.createRow(1);
        plantRow.createCell(0).setCellValue("M1");
        plantRow.createCell(1).setCellValue("DP1");
        plantRow.createCell(2).setCellValue("C1");
        plantRow.createCell(3).setCellValue("CFG1");
        plantRow.createCell(4).setCellValue("1000");
        plantRow.createCell(5).setCellValue(100);

        XSSFSheet yieldSheet = wb.createSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE);
        Row yieldHeader = yieldSheet.createRow(0);
        yieldHeader.createCell(0).setCellValue("大机种");
        yieldHeader.createCell(1).setCellValue("机种-DP/MRP");
        yieldHeader.createCell(2).setCellValue("客户");
        yieldHeader.createCell(3).setCellValue("配置");
        yieldHeader.createCell(4).setCellValue("Item");
        yieldHeader.createCell(5).setCellValue("制程");
        yieldHeader.createCell(6).setCellValue("制程周期");
        yieldHeader.createCell(7).setCellValue("2026/6/1");
        yieldHeader.createCell(8).setCellValue("2026/7/1");
        Row opticalRow = yieldSheet.createRow(1);
        opticalRow.createCell(0).setCellValue("M1");
        opticalRow.createCell(1).setCellValue("DP1");
        opticalRow.createCell(2).setCellValue("C1");
        opticalRow.createCell(3).setCellValue("CFG1");
        opticalRow.createCell(4).setCellValue(ModelProdSalesConstants.YIELD_ITEM_LABEL);
        opticalRow.createCell(5).setCellValue(ModelProdSalesConstants.PROCESS_OPTICAL);
        opticalRow.createCell(6).setCellValue(-4);
        opticalRow.createCell(7).setCellValue(0.9);
        opticalRow.createCell(8).setCellValue(0.85);
        Row moduleRow = yieldSheet.createRow(2);
        moduleRow.createCell(0).setCellValue("M1");
        moduleRow.createCell(1).setCellValue("DP1");
        moduleRow.createCell(2).setCellValue("C1");
        moduleRow.createCell(3).setCellValue("CFG1");
        moduleRow.createCell(4).setCellValue(ModelProdSalesConstants.YIELD_ITEM_LABEL);
        moduleRow.createCell(5).setCellValue("模块");
        moduleRow.createCell(6).setCellValue(-4);
        moduleRow.createCell(7).setCellValue(0.8);
        moduleRow.createCell(8).setCellValue(0.75);

        List<Integer> years = Arrays.asList(2026);
        ModelProdSalesDatasetBuilder.BuildResult dataset =
                ModelProdSalesDatasetBuilder.build(wb, years, new ModelProdSalesIntegrateLog());
        ModelProdSalesRecord record = dataset.recordsForPlant("1000").get(0);

        ModelProdSalesSheetBuilder.buildOutputSheet(wb, "产销1000", years, false, true,
                Arrays.asList(record),
                null, null, ModelProdSalesSalesForecastIndex.empty(),
                dataset.getPlantMasterLayout(), plantSheet, dataset.getPlantMasterIndex(),
                dataset.getYieldCycleLayout(), yieldSheet, dataset.getYieldCycleIndex(),
                dataset.getYieldProcessIndex());

        XSSFSheet out = wb.getSheet("产销1000");
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
        int moduleInputRow = ModelProdSalesLayout.ROW_DATA_START - 1
                + ModelProdSalesLayout.ITEM_MODULE_INPUT + 1;
        int materialRow = ModelProdSalesLayout.ROW_DATA_START - 1
                + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL + 1;
        int moduleOutputRow = ModelProdSalesLayout.ROW_DATA_START - 1
                + ModelProdSalesLayout.ITEM_MODULE_OUTPUT + 1;
        int julWeekCol = cols.weekCol(0, 7, 0);
        int junWeekCol = cols.weekCol(0, 6, 0);

        String inputFormula = out.getRow(moduleInputRow - 1).getCell(julWeekCol).getCellFormula();
        assertTrue(inputFormula.contains(ModelProdSalesExcelUtils.cellRef(junWeekCol, materialRow)),
                "模块投入 7/1 周应回溯 6/1 周瓶颈物料，实际：" + inputFormula);

        String outputFormula = out.getRow(moduleOutputRow - 1).getCell(julWeekCol).getCellFormula();
        assertTrue(outputFormula.contains(ModelProdSalesExcelUtils.cellRef(junWeekCol, moduleInputRow)),
                "模块产出 7/1 周应回溯 6/1 周模块投入，实际：" + outputFormula);
        assertTrue(outputFormula.contains("良率+生产周期"), "应引用模块良率");
        wb.close();
    }

    @Test
    void moduleOutputFallsBackToOpticalCycleWhenModuleRowHasNoCycle() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet plantSheet = wb.createSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER);
        Row plantHeader = plantSheet.createRow(0);
        plantHeader.createCell(0).setCellValue("大机种");
        plantHeader.createCell(1).setCellValue("机种-DP/MRP");
        plantHeader.createCell(2).setCellValue("客户");
        plantHeader.createCell(3).setCellValue("配置");
        plantHeader.createCell(4).setCellValue("比例");
        plantHeader.createCell(5).setCellValue("26/7/1");
        Row plantRow = plantSheet.createRow(1);
        plantRow.createCell(0).setCellValue("M1");
        plantRow.createCell(1).setCellValue("DP1");
        plantRow.createCell(2).setCellValue("C1");
        plantRow.createCell(3).setCellValue("CFG1");
        plantRow.createCell(4).setCellValue("1000");
        plantRow.createCell(5).setCellValue(100);

        XSSFSheet yieldSheet = wb.createSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE);
        Row yieldHeader = yieldSheet.createRow(0);
        yieldHeader.createCell(0).setCellValue("大机种");
        yieldHeader.createCell(1).setCellValue("机种-DP/MRP");
        yieldHeader.createCell(2).setCellValue("客户");
        yieldHeader.createCell(3).setCellValue("配置");
        yieldHeader.createCell(4).setCellValue("Item");
        yieldHeader.createCell(5).setCellValue("制程");
        yieldHeader.createCell(6).setCellValue("制程周期");
        yieldHeader.createCell(7).setCellValue("2026/6/1");
        yieldHeader.createCell(8).setCellValue("2026/7/1");
        Row opticalRow = yieldSheet.createRow(1);
        opticalRow.createCell(0).setCellValue("M1");
        opticalRow.createCell(1).setCellValue("DP1");
        opticalRow.createCell(2).setCellValue("C1");
        opticalRow.createCell(3).setCellValue("CFG1");
        opticalRow.createCell(4).setCellValue(ModelProdSalesConstants.YIELD_ITEM_LABEL);
        opticalRow.createCell(5).setCellValue(ModelProdSalesConstants.PROCESS_OPTICAL);
        opticalRow.createCell(6).setCellValue(-4);
        opticalRow.createCell(7).setCellValue(0.9);
        opticalRow.createCell(8).setCellValue(0.85);
        Row moduleRow = yieldSheet.createRow(2);
        moduleRow.createCell(0).setCellValue("M1");
        moduleRow.createCell(1).setCellValue("DP1");
        moduleRow.createCell(2).setCellValue("C1");
        moduleRow.createCell(3).setCellValue("CFG1");
        moduleRow.createCell(4).setCellValue(ModelProdSalesConstants.YIELD_ITEM_LABEL);
        moduleRow.createCell(5).setCellValue("Module");
        moduleRow.createCell(7).setCellValue(0.8);
        moduleRow.createCell(8).setCellValue(0.75);

        List<Integer> years = Arrays.asList(2026);
        ModelProdSalesDatasetBuilder.BuildResult dataset =
                ModelProdSalesDatasetBuilder.build(wb, years, new ModelProdSalesIntegrateLog());
        ModelProdSalesRecord record = dataset.recordsForPlant("1000").get(0);

        ModelProdSalesSheetBuilder.buildOutputSheet(wb, "产销1000", years, false, true,
                Arrays.asList(record),
                null, null, ModelProdSalesSalesForecastIndex.empty(),
                dataset.getPlantMasterLayout(), plantSheet, dataset.getPlantMasterIndex(),
                dataset.getYieldCycleLayout(), yieldSheet, dataset.getYieldCycleIndex(),
                dataset.getYieldProcessIndex());

        XSSFSheet out = wb.getSheet("产销1000");
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
        int moduleInputRow = ModelProdSalesLayout.ROW_DATA_START - 1
                + ModelProdSalesLayout.ITEM_MODULE_INPUT + 1;
        int moduleOutputRow = ModelProdSalesLayout.ROW_DATA_START - 1
                + ModelProdSalesLayout.ITEM_MODULE_OUTPUT + 1;
        int julWeekCol = cols.weekCol(0, 7, 0);
        int junWeekCol = cols.weekCol(0, 6, 0);

        String outputFormula = out.getRow(moduleOutputRow - 1).getCell(julWeekCol).getCellFormula();
        assertTrue(outputFormula.contains(ModelProdSalesExcelUtils.cellRef(junWeekCol, moduleInputRow)),
                "模块行无制程周期时应回退光学 -4，7/1 周应乘 6/1 周模块投入，实际：" + outputFormula);
        wb.close();
    }

    @Test
    void moduleInputFallsBackToYieldItemRowWhenNoOpticalProcessRow() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet plantSheet = wb.createSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER);
        Row plantHeader = plantSheet.createRow(0);
        plantHeader.createCell(0).setCellValue("大机种");
        plantHeader.createCell(1).setCellValue("机种-DP/MRP");
        plantHeader.createCell(2).setCellValue("客户");
        plantHeader.createCell(3).setCellValue("配置");
        plantHeader.createCell(4).setCellValue("比例");
        plantHeader.createCell(5).setCellValue("26/5/1");
        Row plantRow = plantSheet.createRow(1);
        plantRow.createCell(0).setCellValue("M1");
        plantRow.createCell(1).setCellValue("DP1");
        plantRow.createCell(2).setCellValue("C1");
        plantRow.createCell(3).setCellValue("CFG1");
        plantRow.createCell(4).setCellValue("1000");
        plantRow.createCell(5).setCellValue(100);

        XSSFSheet yieldSheet = wb.createSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE);
        Row yieldHeader = yieldSheet.createRow(0);
        yieldHeader.createCell(0).setCellValue("大机种");
        yieldHeader.createCell(1).setCellValue("机种-DP/MRP");
        yieldHeader.createCell(2).setCellValue("客户");
        yieldHeader.createCell(3).setCellValue("配置");
        yieldHeader.createCell(4).setCellValue("厂区");
        yieldHeader.createCell(5).setCellValue("Item");
        yieldHeader.createCell(6).setCellValue("2026/5/1");
        Row yieldRow = yieldSheet.createRow(1);
        yieldRow.createCell(0).setCellValue("M1");
        yieldRow.createCell(1).setCellValue("DP1");
        yieldRow.createCell(2).setCellValue("C1");
        yieldRow.createCell(3).setCellValue("CFG1");
        yieldRow.createCell(4).setCellValue("");
        yieldRow.createCell(5).setCellValue(ModelProdSalesConstants.YIELD_ITEM_LABEL);
        yieldRow.createCell(6).setCellValue(0.88);

        List<Integer> years = Arrays.asList(2026);
        ModelProdSalesDatasetBuilder.BuildResult dataset =
                ModelProdSalesDatasetBuilder.build(wb, years, new ModelProdSalesIntegrateLog());
        ModelProdSalesRecord record = dataset.recordsForPlant("1000").get(0);

        ModelProdSalesSheetBuilder.buildOutputSheet(wb, "产销1000", years, false, true,
                Arrays.asList(record),
                null, null, ModelProdSalesSalesForecastIndex.empty(),
                dataset.getPlantMasterLayout(), plantSheet, dataset.getPlantMasterIndex(),
                dataset.getYieldCycleLayout(), yieldSheet, dataset.getYieldCycleIndex(),
                dataset.getYieldProcessIndex());

        XSSFSheet out = wb.getSheet("产销1000");
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
        int moduleInputRow = ModelProdSalesLayout.ROW_DATA_START
                + ModelProdSalesLayout.ITEM_MODULE_INPUT;
        int mayWeekCol = cols.weekCol(0, 5, 0);
        String formula = out.getRow(moduleInputRow - 1).getCell(mayWeekCol).getCellFormula();

        assertTrue(formula.contains("良率+生产周期"), "无制程=光学行时应回退 Item=良率");
        assertTrue(formula.contains("ROUND"), "应为物料×良率公式");
        assertFalse(formula.equals("\"-\""), "不应整格为 -");
        assertTrue(formula.contains("ROUND"), "应含 ROUND 公式");
        assertTrue(formula.contains("ROUND") || formula.contains("*"),
                "模块产出应为 投入×良率: " + formula);
        wb.close();
    }

    private static void writeYieldHeader(XSSFSheet sheet, int row0, String... weekHeaders) {
        Row row = sheet.createRow(row0);
        row.createCell(0).setCellValue("大机种");
        row.createCell(1).setCellValue("机种-DP/MRP");
        row.createCell(2).setCellValue("客户");
        row.createCell(3).setCellValue("配置");
        row.createCell(4).setCellValue("厂区");
        row.createCell(5).setCellValue("Item");
        for (int i = 0; i < weekHeaders.length; i++) {
            row.createCell(6 + i).setCellValue(weekHeaders[i]);
        }
    }

    @Test
    void yieldSheetWeekColumnsScannedBeyondFixedKeyRegion() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet yieldSheet = wb.createSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE);
        Row header = yieldSheet.createRow(0);
        header.createCell(0).setCellValue("大机种");
        header.createCell(1).setCellValue("机种-DP/MRP");
        header.createCell(2).setCellValue("客户");
        header.createCell(3).setCellValue("配置");
        header.createCell(4).setCellValue("Item");
        int farWeekCol = 85;
        header.createCell(farWeekCol).setCellValue("2027/1/1");
        writeYieldRow(yieldSheet, 1, "M1", "DP1", "C1", "CFG1", null, "0.8", farWeekCol);

        ModelProdSalesYieldCycleLayout layout = ModelProdSalesYieldCycleScanner.scan(
                yieldSheet, Arrays.asList(2026, 2027));
        assertNotNull(layout.weekCol("27/1/1"));
        assertEquals(farWeekCol, (int) layout.weekCol("27/1/1"));

        ModelProdSalesRecord record = new ModelProdSalesRecord(
                "M1", "DP1", "C1", "CFG1");
        String ref = ModelProdSalesYieldCycleLinker.weekCellRef(
                layout, "27/1/1", record, yieldSheet,
                ModelProdSalesYieldCycleIndex.build(yieldSheet, layout));
        assertNotNull(ref);
        wb.close();
    }

    @Test
    void dpPlanUsesAvgWhenWeekColumnMissing() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        XSSFSheet yieldSheet = wb.createSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE);
        Row header = yieldSheet.createRow(0);
        header.createCell(0).setCellValue("大机种");
        header.createCell(1).setCellValue("机种-DP/MRP");
        header.createCell(2).setCellValue("客户");
        header.createCell(3).setCellValue("配置");
        header.createCell(4).setCellValue("Item");
        header.createCell(5).setCellValue("AVG");
        header.createCell(6).setCellValue("2026/1/1");
        Row data = yieldSheet.createRow(1);
        data.createCell(0).setCellValue("M1");
        data.createCell(1).setCellValue("DP1");
        data.createCell(2).setCellValue("C1");
        data.createCell(3).setCellValue("CFG1");
        data.createCell(4).setCellValue(ModelProdSalesConstants.YIELD_ITEM_LABEL);
        data.createCell(5).setCellValue("0.75");
        data.createCell(6).setCellValue("0.8");

        ModelProdSalesYieldCycleLayout layout = ModelProdSalesYieldCycleScanner.scan(
                yieldSheet, Arrays.asList(2026, 2027));
        ModelProdSalesRecord record = new ModelProdSalesRecord(
                "M1", "DP1", "C1", "CFG1");
        String ref = ModelProdSalesYieldCycleLinker.divisorCellRef(
                layout, "27/1/1", record, yieldSheet,
                ModelProdSalesYieldCycleIndex.build(yieldSheet, layout));
        assertNotNull(ref);
        assertTrue(ref.contains("F2"), "应回退 AVG 列 F2");
        assertFalse(ref.contains("$"), ref);
        wb.close();
    }

    private static void writeYieldRow(XSSFSheet sheet, int row0, String major, String model,
                                      String customer, String config, String plant, String yield,
                                      int yieldCol) {
        Row row = sheet.createRow(row0);
        row.createCell(0).setCellValue(major);
        row.createCell(1).setCellValue(model);
        row.createCell(2).setCellValue(customer);
        row.createCell(3).setCellValue(config);
        int itemCol = 4;
        if (plant != null) {
            row.createCell(4).setCellValue(plant);
            itemCol = 5;
        }
        row.createCell(itemCol).setCellValue(ModelProdSalesConstants.YIELD_ITEM_LABEL);
        row.createCell(yieldCol).setCellValue(yield);
    }

    private static void writeYieldRow(XSSFSheet sheet, int row0, String major, String model,
                                      String customer, String config, String plant, String yield) {
        Row row = sheet.createRow(row0);
        row.createCell(0).setCellValue(major);
        row.createCell(1).setCellValue(model);
        row.createCell(2).setCellValue(customer);
        row.createCell(3).setCellValue(config);
        if (plant != null) {
            row.createCell(4).setCellValue(plant);
        }
        row.createCell(5).setCellValue(ModelProdSalesConstants.YIELD_ITEM_LABEL);
        row.createCell(6).setCellValue(yield);
    }
}
