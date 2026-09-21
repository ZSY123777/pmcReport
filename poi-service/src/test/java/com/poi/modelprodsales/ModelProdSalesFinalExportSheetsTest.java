package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesBundleDrivenSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesColumnMap;
import com.poi.modelprodsales.integrate.ModelProdSalesExcelFormula;
import com.poi.modelprodsales.integrate.ModelProdSalesIntegrateEngine;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesFinalExportSheetsTest {

    @Test
    void finalWorkbookKeepsOnlyProdSalesAndPlantSheets() throws Exception {
        byte[] bundle = buildMinimalBundle();
        List<Integer> years = List.of(2026, 2027);
        byte[] adapted = ModelProdSalesBundleSourceAdapter.adapt(bundle, years);

        ModelProdSalesIntegrateEngine engine = new ModelProdSalesIntegrateEngine();
        ModelProdSalesIntegrateResult result;
        try {
            ModelProdSalesLayout.setPeriodAnchor(YearMonth.of(2026, 7));
            result = engine.integrate(adapted, true, years, false);
        } finally {
            ModelProdSalesLayout.clearPeriodAnchor();
        }

        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(result.getWorkbookBytes(), "final")) {
            assertNotNull(wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME));
            assertNull(wb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA));
            assertNotNull(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME));
            assertNotNull(wb.getSheet(ModelProdSalesConstants.plantOutputSheetName("1000")));
            assertNull(wb.getSheet("产销"));
            assertNull(wb.getSheet("产销+厂别"));
            assertNull(wb.getSheet(ModelProdSalesConstants.SHEET_SALES_FORECAST));
            assertNull(wb.getSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER));
            assertNull(wb.getSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE));
            assertEquals(0, wb.getSheetIndex(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME));
            assertTrue(result.getOutputSheetNames().contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME));
            assertTrue(result.getOutputSheetNames().contains(ModelProdSalesConstants.SUMMARY_SHEET_NAME));
            assertNotNull(wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME));
            assertEquals(4, wb.getNumberOfSheets());

            Sheet plant = wb.getSheet(ModelProdSalesConstants.plantOutputSheetName("1000"));
            boolean linked = false;
            for (Row row : plant) {
                if (row == null) {
                    continue;
                }
                for (org.apache.poi.ss.usermodel.Cell cell : row) {
                    if (cell != null && cell.getCellType() == CellType.FORMULA) {
                        String f = cell.getCellFormula();
                        if (f != null && f.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME)) {
                            linked = true;
                            break;
                        }
                    }
                }
                if (linked) {
                    break;
                }
            }
            assertTrue(linked, "plant sheet should link 项目汇总");

            Row dataRow = plant.getRow(ModelProdSalesLayout.ROW_DATA_START - 1);
            assertNotNull(dataRow);
            assertEquals("1000", dataRow.getCell(ModelProdSalesLayout.COL_MASS_PC).getStringCellValue());
            assertEquals("客户A", dataRow.getCell(ModelProdSalesLayout.COL_CUSTOMER).getStringCellValue());
            assertEquals("大机种A", dataRow.getCell(ModelProdSalesLayout.COL_MAJOR_MODEL).getStringCellValue());
            assertEquals("配置A", dataRow.getCell(ModelProdSalesLayout.COL_CONFIG).getStringCellValue());
            assertEquals("P001", dataRow.getCell(ModelProdSalesLayout.COL_PROJECT_NO).getStringCellValue());

            Sheet project = wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            assertTrue(project.getNumMergedRegions() > 0);

            Sheet rollup = wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME);
            ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
            int bnRow = ModelProdSalesLayout.ROW_DATA_START - 1 + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL;
            org.apache.poi.ss.usermodel.Cell rollupBn = rollup.getRow(bnRow).getCell(cols.weekCol(0, 7, 0));
            assertEquals(CellType.FORMULA, rollupBn.getCellType());
            // 产销汇总各项 = SUM(产销xxxx)，不再直链项目汇总
            assertTrue(rollupBn.getCellFormula().contains("1000"),
                    "产销汇总瓶颈应 SUM 厂别表: " + rollupBn.getCellFormula());
            assertFalse(rollupBn.getCellFormula().contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME),
                    rollupBn.getCellFormula());

            int rollupModIn = ModelProdSalesLayout.ROW_DATA_START - 1 + ModelProdSalesLayout.ITEM_MODULE_INPUT;
            String rollupModInF = rollup.getRow(rollupModIn).getCell(cols.weekCol(0, 7, 0)).getCellFormula();
            assertTrue(rollupModInF.contains("1000"),
                    "产销汇总模块投入应 SUM 厂别表: " + rollupModInF);
            int rollupSales = ModelProdSalesLayout.ROW_DATA_START - 1 + ModelProdSalesLayout.ITEM_SALES_FORECAST;
            String rollupSalesF = rollup.getRow(rollupSales).getCell(cols.weekCol(0, 7, 0)).getCellFormula();
            assertTrue(rollupSalesF.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME),
                    "产销汇总销售应直链项目汇总: " + rollupSalesF);
            assertFalse(rollupSalesF.contains("'1000'!") || rollupSalesF.contains("1000!"),
                    "产销汇总销售不应 SUM 厂别表: " + rollupSalesF);
            int rollupDp = ModelProdSalesLayout.ROW_DATA_START - 1 + ModelProdSalesLayout.ITEM_DP_PLAN;
            String rollupDpF = rollup.getRow(rollupDp).getCell(cols.weekCol(0, 7, 0)).getCellFormula();
            assertTrue(rollupDpF.contains("1000"),
                    "产销汇总投产计划-DP 应 SUM 厂别表: " + rollupDpF);
            assertFalse(rollupDpF.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME),
                    "产销汇总 DP 不应再直链项目汇总算式: " + rollupDpF);
            Row plantHeader = plant.getRow(ModelProdSalesLayout.ROW_HEADER - 1);
            assertEquals(ModelProdSalesLayout.monthHeaderText(2026, 1),
                    plantHeader.getCell(cols.monthStart()).getStringCellValue());
            assertEquals("Total", plantHeader.getCell(cols.bridgeTotalCol()).getStringCellValue());

            int salesRow0 = ModelProdSalesLayout.ROW_DATA_START - 1 + ModelProdSalesLayout.ITEM_SALES_FORECAST;
            org.apache.poi.ss.usermodel.Cell julSalesWeek0 = plant.getRow(salesRow0).getCell(cols.weekCol(0, 7, 0));
            org.apache.poi.ss.usermodel.Cell julSalesMonth = plant.getRow(salesRow0).getCell(cols.monthCol(0, 7));
            org.apache.poi.ss.usermodel.Cell octSalesMonth = plant.getRow(salesRow0).getCell(cols.monthCol(0, 10));
            org.apache.poi.ss.usermodel.Cell octSalesWeek0 = plant.getRow(salesRow0).getCell(cols.weekCol(0, 10, 0));
            String julSalesWeek0F = julSalesWeek0.getCellFormula();
            String julSalesMonthF = julSalesMonth.getCellFormula();
            String octSalesMonthF = octSalesMonth.getCellFormula();
            String octSalesWeek0F = octSalesWeek0.getCellFormula();
            assertTrue(julSalesWeek0F.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), julSalesWeek0F);
            assertFalse(julSalesWeek0F.contains("投产厂别"),
                    "厂别销售预测应按括号厂别整额落位，不再乘光学投产比例: " + julSalesWeek0F);
            // 近窗有周列：直引周格，禁止 SUM(周)/4 或 prefer 摊到空周
            assertFalse(julSalesWeek0F.contains("/4"), "近窗周不应月÷4摊开: " + julSalesWeek0F);
            org.apache.poi.ss.usermodel.Cell julSalesWeek1 = plant.getRow(salesRow0).getCell(cols.weekCol(0, 7, 1));
            String julSalesWeek1F = julSalesWeek1.getCellFormula();
            assertTrue(julSalesWeek1F.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), julSalesWeek1F);
            assertFalse(julSalesWeek1F.contains("/4"), "近窗空周也不应摊成月/4: " + julSalesWeek1F);
            assertTrue(julSalesMonthF.contains("SUM("), julSalesMonthF);
            assertTrue(octSalesMonthF.contains("SUM("), "远窗月=SUM(四周): " + octSalesMonthF);
            assertTrue(octSalesWeek0F.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), octSalesWeek0F);
            assertTrue(octSalesWeek0F.contains("/4") || octSalesWeek0F.contains("/ 4"),
                    "远窗周事实=源月/4: " + octSalesWeek0F);
            assertFalse(octSalesWeek0F.contains("*1"),
                    "数值源表后远窗不必 *1: " + octSalesWeek0F);

            int dpRow0 = ModelProdSalesLayout.ROW_DATA_START - 1 + ModelProdSalesLayout.ITEM_DP_PLAN;
            int junW3 = cols.weekCol(0, 6, 3);
            int julW3 = cols.weekCol(0, 7, 3);
            int augW0 = cols.weekCol(0, 8, 0);
            // Optics=-4、Module=0 → lead=4；销售 26/7/22 → DP 填入 26/6/22
            String dpJunW3F = plant.getRow(dpRow0).getCell(junW3).getCellFormula();
            // 厂别 DP 销售=项目汇总「销售预测」，再 × 光学厂别比例（不经产销汇总、不用本表已过滤销售）
            String dpWithoutProject = dpJunW3F.replace(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME, "");
            assertFalse(dpWithoutProject.contains(ModelProdSalesConstants.SUMMARY_SHEET_NAME),
                    "厂别投产计划-DP 销售不应再链产销汇总: " + dpJunW3F);
            assertTrue(dpJunW3F.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME),
                    "厂别 DP 销售/良率/比例应取自项目汇总: " + dpJunW3F);
            assertTrue(dpJunW3F.contains("ROUND")
                            && (dpJunW3F.contains("/ (") || dpJunW3F.contains("/(")
                            || dpJunW3F.contains("\n  / ")),
                    "周公式应为 销售/(光学良率*模块良率): " + dpJunW3F);
            // 比例空/"-" → 0 时公式会含 ="-"；属 factorOrZero 护栏，不是旧版销售判 "-"
            assertTrue(dpJunW3F.contains("=\"\"") || dpJunW3F.contains("OR("),
                    "比例应有空值护栏: " + dpJunW3F);
            assertFalse(dpJunW3F.contains("*1"), "DP 不应再 *1: " + dpJunW3F);
            String dpAugMonthF = plant.getRow(dpRow0).getCell(cols.monthCol(0, 8)).getCellFormula();
            assertTrue(dpAugMonthF.contains("SUM("), "月=SUM(四周): " + dpAugMonthF);

            int moduleInRow0 = ModelProdSalesLayout.ROW_DATA_START - 1 + ModelProdSalesLayout.ITEM_MODULE_INPUT;
            String modInF = plant.getRow(moduleInRow0).getCell(augW0).getCellFormula();
            // 近窗：模块投入先周后月，周公式应直链项目汇总周/月回退，禁止「本表月格/4」倒拆
            assertTrue(modInF.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), modInF);
            assertFalse(modInF.contains(ModelProdSalesExcelUtils.cellRef(
                    cols.monthCol(0, 8),
                    ModelProdSalesLayout.ROW_DATA_START + ModelProdSalesLayout.ITEM_MODULE_INPUT)
                    + "/4"),
                    "近窗模块投入周不应本表月÷4: " + modInF);

            int moduleOutRow0 = ModelProdSalesLayout.ROW_DATA_START - 1 + ModelProdSalesLayout.ITEM_MODULE_OUTPUT;
            int moduleInExcelRow = ModelProdSalesLayout.ROW_DATA_START + ModelProdSalesLayout.ITEM_MODULE_INPUT;
            String modOutF = plant.getRow(moduleOutRow0).getCell(augW0).getCellFormula();
            assertTrue(modOutF.contains("ROUND") && modOutF.contains(String.valueOf(moduleInExcelRow)), modOutF);
            assertTrue(modOutF.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), modOutF);
        }
    }

    @Test
    void plantSheetHidesHistoryWeeksBeforeAnchor() throws Exception {
        byte[] bundle = buildBundleWithHistoryMayWeekSales(88);
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(
                YearMonth.of(2026, 7));
        byte[] adapted = ModelProdSalesBundleSourceAdapter.adapt(bundle, years);
        ModelProdSalesIntegrateEngine engine = new ModelProdSalesIntegrateEngine();
        ModelProdSalesIntegrateResult result;
        try {
            ModelProdSalesLayout.setPeriodAnchor(YearMonth.of(2026, 7));
            result = engine.integrate(adapted, true, years, false);
        } finally {
            ModelProdSalesLayout.clearPeriodAnchor();
        }
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(result.getWorkbookBytes(), "final")) {
            Sheet project = wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            assertNotNull(project);
            Sheet plant = wb.getSheet(ModelProdSalesConstants.plantOutputSheetName("1000"));
            assertNotNull(plant);
            Sheet rollup = wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME);
            assertNotNull(rollup);

            // 项目汇总：个人区 5 月周列仍在，且默认隐藏
            int projectMayWeek = findHeaderCol(project,
                    ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1,
                    ModelProdSalesLayout.weekHeaderText(2026, 5, 0));
            assertTrue(projectMayWeek >= 0, "项目汇总应保留 5 月周列");
            assertTrue(project.isColumnHidden(projectMayWeek), "项目汇总 5 月周列应默认隐藏");

            ModelProdSalesColumnMap cols;
            try {
                ModelProdSalesLayout.setPeriodAnchor(YearMonth.of(2026, 7));
                cols = ModelProdSalesLayout.columnMap(years);
            } finally {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
            int yearIdx2026 = years.indexOf(2026);
            assertTrue(yearIdx2026 >= 0);
            int mayW0 = cols.weekCol(yearIdx2026, 5, 0);
            int julW0 = cols.weekCol(yearIdx2026, 7, 0);
            assertTrue(plant.isColumnHidden(mayW0), "产销xxxx 5 月周列应默认隐藏");
            assertFalse(plant.isColumnHidden(julW0), "产销xxxx 7 月周列应可见");
            assertTrue(rollup.isColumnHidden(mayW0), "产销汇总 5 月周列应默认隐藏");

            int salesRow0 = ModelProdSalesLayout.ROW_DATA_START - 1
                    + ModelProdSalesLayout.ITEM_SALES_FORECAST;
            String mayF = plant.getRow(salesRow0).getCell(mayW0).getCellFormula();
            assertTrue(mayF.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), mayF);
            // 直链项目汇总周格（展开后可见过期周数据；相对引用，不含 $）
            assertFalse(mayF.contains("$"), mayF);
        }
    }

    @Test
    void remoteMonthModuleInputFallsBackToMonthDividedWeeks() throws Exception {
        byte[] bundle = buildBundleWithOctMonthBottleneckOnly(80);
        List<Integer> years = List.of(2026, 2027);
        byte[] adapted = ModelProdSalesBundleSourceAdapter.adapt(bundle, years);

        ModelProdSalesIntegrateEngine engine = new ModelProdSalesIntegrateEngine();
        ModelProdSalesIntegrateResult result = engine.integrate(adapted, true, years, false);

        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(result.getWorkbookBytes(), "final")) {
            Sheet plant = wb.getSheet(ModelProdSalesConstants.plantOutputSheetName("1000"));
            assertNotNull(plant);

            int octMonthCol = findHeaderCol(plant, ModelProdSalesLayout.ROW_HEADER - 1,
                    ModelProdSalesLayout.monthHeaderText(2026, 10));
            assertTrue(octMonthCol >= 0, "产销xxxx 应含 10 月月列");
            int moduleInputRow0 = ModelProdSalesLayout.ROW_DATA_START - 1 + ModelProdSalesLayout.ITEM_MODULE_INPUT;
            org.apache.poi.ss.usermodel.Cell moduleInputCell = plant.getRow(moduleInputRow0).getCell(octMonthCol);
            String moduleInputF = moduleInputCell.getCellFormula();
            double moduleInputV = wb.getCreationHelper().createFormulaEvaluator()
                    .evaluate(moduleInputCell).getNumberValue();

            assertEquals(76.0, moduleInputV, 0.0001, "value=" + moduleInputV + ", formula=" + moduleInputF);
            assertFalse(moduleInputF.equals(ModelProdSalesExcelFormula.unlinkedDashFormula()), moduleInputF);
        }
    }

    /** 在个人模板 5 月第一周写入销售预测，模拟过期近窗按周填写。 */
    private static byte[] buildBundleWithHistoryMayWeekSales(double mayWeekSales) throws Exception {
        byte[] base = buildBundle(true);
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(base, "hist");
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            int mayCol = findHeaderCol(sheet, headerRow0,
                    ModelProdSalesLayout.weekHeaderText(2026, 5, 0));
            assertTrue(mayCol >= 0, "个人模板应含 5 月历史周列");
            int dataStart = headerRow0 + 1;
            sheet.getRow(dataStart).createCell(mayCol).setCellValue(mayWeekSales);
            wb.write(out);
            return out.toByteArray();
        }
    }

    /** 远窗（10 月）仅填月瓶颈物料，模块投入周公式应回退到该月 ÷ 4。 */
    private static byte[] buildBundleWithOctMonthBottleneckOnly(double octMonthBottleneck) throws Exception {
        byte[] base = buildBundle(true);
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(base, "oct-month");
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            int octMonthCol = findHeaderCol(sheet, headerRow0,
                    ModelProdSalesLayout.monthHeaderText(2026, 10));
            assertTrue(octMonthCol >= 0, "个人模板应含 10 月月列");
            int dataStart = headerRow0 + 1;
            // 清掉近窗周里的 Optics 周期（基座是 -4），避免远窗周回溯后落到空近窗周
            Row cycleRow = sheet.getRow(dataStart + 4);
            if (cycleRow != null) {
                short last = cycleRow.getLastCellNum();
                for (int c = 0; c < last; c++) {
                    org.apache.poi.ss.usermodel.Cell cell = cycleRow.getCell(c);
                    if (cell != null) {
                        cycleRow.removeCell(cell);
                    }
                }
            }
            sheet.getRow(dataStart + 1).createCell(octMonthCol).setCellValue(octMonthBottleneck);
            sheet.getRow(dataStart + 2).createCell(octMonthCol).setCellValue(0.95);
            sheet.getRow(dataStart + 10).createCell(octMonthCol).setCellValue(1);
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static int findHeaderCol(Sheet sheet, int headerRow0, String label) {
        Row header = sheet.getRow(headerRow0);
        if (header == null || label == null) {
            return -1;
        }
        for (int c = 0; c < header.getLastCellNum(); c++) {
            if (header.getCell(c) == null) {
                continue;
            }
            if (label.equals(header.getCell(c).getStringCellValue())) {
                return c;
            }
        }
        return -1;
    }

    @Test
    void salesUsesPlantDpMatchBottleneckUsesOpticsPlantRatio() throws Exception {
        byte[] bundle = buildBundle(true, true, "1000-SZ");
        List<Integer> years = List.of(2026, 2027);
        byte[] adapted = ModelProdSalesBundleSourceAdapter.adapt(bundle, years);

        try (Workbook adaptedWb = ModelProdSalesPoiBootstrap.openWorkbook(adapted, "adapt")) {
            ModelProdSalesBundleDrivenSupport.Result driven =
                    ModelProdSalesBundleDrivenSupport.build(
                            adaptedWb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA), years);
            assertEquals(2, driven.getRecords().size());
            assertEquals("1000", driven.getRecords().get(0).getRatio());
            assertEquals("5000", driven.getRecords().get(1).getRatio());
        }

        ModelProdSalesIntegrateEngine engine = new ModelProdSalesIntegrateEngine();
        ModelProdSalesIntegrateResult result = engine.integrate(adapted, true, years, false);
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(result.getWorkbookBytes(), "final")) {
            assertNotNull(wb.getSheet(ModelProdSalesConstants.plantOutputSheetName("1000")));
            assertNotNull(wb.getSheet(ModelProdSalesConstants.plantOutputSheetName("5000")));
            assertNotNull(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME));
            ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
            int bnRow = ModelProdSalesLayout.ROW_DATA_START - 1 + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL;
            String bottleneck1000 = wb.getSheet(ModelProdSalesConstants.plantOutputSheetName("1000"))
                    .getRow(bnRow).getCell(cols.weekCol(0, 7, 0)).getCellFormula();
            String bottleneck5000 = wb.getSheet(ModelProdSalesConstants.plantOutputSheetName("5000"))
                    .getRow(bnRow).getCell(cols.weekCol(0, 7, 0)).getCellFormula();
            assertTrue(bottleneck1000.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), bottleneck1000);
            assertTrue(bottleneck5000.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), bottleneck5000);
            assertFalse(bottleneck1000.equals(bottleneck5000));

            String rollupF = wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME)
                    .getRow(bnRow).getCell(cols.weekCol(0, 7, 0)).getCellFormula();
            assertTrue(rollupF.contains("1000") && rollupF.contains("5000"),
                    "产销汇总瓶颈应 SUM 各厂别表: " + rollupF);
            assertFalse(rollupF.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), rollupF);
        }
    }

    @Test
    void dataModePlantSheetMatchesFormulaModeEvaluatedValues() throws Exception {
        byte[] bundle = buildMinimalBundle();
        List<Integer> years = List.of(2026, 2027);
        byte[] adapted = ModelProdSalesBundleSourceAdapter.adapt(bundle, years);
        ModelProdSalesIntegrateEngine engine = new ModelProdSalesIntegrateEngine();

        ModelProdSalesIntegrateResult formulaResult = engine.integrate(adapted, true, years, false);
        ModelProdSalesIntegrateResult dataResult = engine.integrate(adapted, false, years, false);

        try (Workbook formulaWb = ModelProdSalesPoiBootstrap.openWorkbook(formulaResult.getWorkbookBytes(), "f");
             Workbook dataWb = ModelProdSalesPoiBootstrap.openWorkbook(dataResult.getWorkbookBytes(), "d")) {
            Sheet formulaSheet = formulaWb.getSheet(ModelProdSalesConstants.plantOutputSheetName("1000"));
            Sheet dataSheet = dataWb.getSheet(ModelProdSalesConstants.plantOutputSheetName("1000"));
            assertNotNull(formulaSheet);
            assertNotNull(dataSheet);
            org.apache.poi.ss.usermodel.FormulaEvaluator ev =
                    formulaWb.getCreationHelper().createFormulaEvaluator();
            ev.evaluateAll();
            ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
            int[] itemRows = {
                    ModelProdSalesLayout.ITEM_SALES_FORECAST,
                    ModelProdSalesLayout.ITEM_DP_PLAN,
                    ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL,
                    ModelProdSalesLayout.ITEM_MODULE_INPUT,
                    ModelProdSalesLayout.ITEM_MODULE_OUTPUT
            };
            int weekCol = cols.weekCol(0, 8, 0);
            int monthCol = cols.monthCol(0, 8);
            for (int item : itemRows) {
                int r = ModelProdSalesLayout.ROW_DATA_START - 1 + item;
                for (int c : new int[]{weekCol, monthCol}) {
                    org.apache.poi.ss.usermodel.Cell fCell = formulaSheet.getRow(r).getCell(c);
                    org.apache.poi.ss.usermodel.Cell dCell = dataSheet.getRow(r).getCell(c);
                    assertTrue(dCell.getCellType() != CellType.FORMULA);
                    assertEquals(displayOf(fCell, ev), displayOf(dCell, null));
                }
            }
            // 数据版产销汇总亦固化为数值（与厂别表同口径，无活公式）
            Sheet dataSummary = dataWb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME);
            assertNotNull(dataSummary);
            int salesRow = ModelProdSalesLayout.ROW_DATA_START - 1 + ModelProdSalesLayout.ITEM_SALES_FORECAST;
            org.apache.poi.ss.usermodel.Cell sumCell = dataSummary.getRow(salesRow).getCell(weekCol);
            assertTrue(sumCell.getCellType() != CellType.FORMULA,
                    "数据版汇总不应保留 SUM 公式");
            Sheet formulaSummary = formulaWb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME);
            org.apache.poi.ss.usermodel.Cell formulaSumCell =
                    formulaSummary.getRow(salesRow).getCell(weekCol);
            assertEquals(CellType.FORMULA, formulaSumCell.getCellType());
            String sumF = formulaSumCell.getCellFormula();
            assertTrue(sumF.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), sumF);
            assertFalse(sumF.contains(ModelProdSalesConstants.plantOutputSheetName("1000") + "!"), sumF);
            assertEquals(displayOf(formulaSumCell, ev), displayOf(sumCell, null));
        }
    }

    @Test
    void noPlantBizDataMeansProjectSummaryAndRollupNoPlantSheets() throws Exception {
        byte[] bundle = buildBundleWithoutPlantBiz();
        List<Integer> years = List.of(2026, 2027);
        byte[] adapted = ModelProdSalesBundleSourceAdapter.adapt(bundle, years);
        ModelProdSalesIntegrateEngine engine = new ModelProdSalesIntegrateEngine();
        ModelProdSalesIntegrateResult result = engine.integrate(adapted, true, years, false);
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(result.getWorkbookBytes(), "final")) {
            assertNotNull(wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME));
            assertNull(wb.getSheet(ModelProdSalesConstants.plantOutputSheetName("1000")));
            // 无厂别套仍生成产销汇总（直链项目汇总）
            Sheet rollup = wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME);
            assertNotNull(rollup);
            ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
            int salesRow = ModelProdSalesLayout.ROW_DATA_START - 1 + ModelProdSalesLayout.ITEM_SALES_FORECAST;
            String f = rollup.getRow(salesRow).getCell(cols.weekCol(0, 7, 0)).getCellFormula();
            assertTrue(f.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), f);
            assertNotNull(wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME));
            assertEquals(3, wb.getNumberOfSheets());
        }
    }

    private static String displayOf(org.apache.poi.ss.usermodel.Cell cell,
                                   org.apache.poi.ss.usermodel.FormulaEvaluator ev) {
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA && ev != null) {
            org.apache.poi.ss.usermodel.CellValue cv = ev.evaluate(cell);
            if (cv == null) {
                return "-";
            }
            type = cv.getCellType();
            if (type == CellType.NUMERIC) {
                return formatNum(cv.getNumberValue());
            }
            if (type == CellType.STRING) {
                String s = cv.getStringValue();
                return s == null || s.isEmpty() ? "-" : s;
            }
            if (type == CellType.ERROR) {
                return "-";
            }
            return "-";
        }
        if (type == CellType.NUMERIC) {
            return formatNum(cell.getNumericCellValue());
        }
        if (type == CellType.STRING) {
            String s = cell.getStringCellValue();
            return s == null || s.isEmpty() ? "-" : s;
        }
        if (type == CellType.BLANK) {
            return "-";
        }
        if (type == CellType.ERROR) {
            return "-";
        }
        return String.valueOf(type);
    }

    private static String formatNum(double v) {
        if (Double.isNaN(v)) {
            return "-";
        }
        if (Math.abs(v - Math.rint(v)) < 1e-9) {
            return String.valueOf((long) Math.rint(v));
        }
        return String.valueOf(v);
    }

    private static byte[] buildMinimalBundle() throws Exception {
        return buildBundle(true);
    }

    private static byte[] buildBundleWithoutPlantBiz() throws Exception {
        return buildBundle(false);
    }

    private static byte[] buildBundle(boolean withPlant1000) throws Exception {
        return buildBundle(withPlant1000, false, withPlant1000 ? "1000" : "厂区A");
    }

    private static byte[] buildBundle(boolean withPlant1000, boolean withPlant5000, String plantDp)
            throws Exception {
        YearMonth ym = YearMonth.of(2026, 7);
        String[][] rows = new String[ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length][];
        String[] cats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES;
        for (int i = 0; i < cats.length; i++) {
            String[] row = new String[ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length];
            // 图3：部门/速率/量产PC/项目号/RD/机种-DP/MRP/客户/配置/…/PIC版本/业务分类
            row[2] = plantDp;
            row[3] = "P001";
            row[7] = "大机种A";
            row[8] = "大机种A";
            row[9] = "客户A";
            row[10] = "配置A";
            row[17] = "PIC";
            row[18] = cats[i];
            rows[i] = row;
        }
        byte[] styled = ModelProdSalesPersonalDateTemplateSupport.buildStyledFromDataRows(ym, List.of(rows));
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(styled, "fill");
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row header = sheet.getRow(headerRow0);
            int firstDyn = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
            int weekColJul1 = -1;
            int weekColJul22 = -1;
            for (int c = firstDyn; c < header.getLastCellNum(); c++) {
                String h = header.getCell(c).getStringCellValue();
                if (ModelProdSalesLayout.weekHeaderText(2026, 7, 0).equals(h)) {
                    weekColJul1 = c;
                }
                if (ModelProdSalesLayout.weekHeaderText(2026, 7, 3).equals(h)) {
                    weekColJul22 = c;
                }
            }
            assertTrue(weekColJul1 > 0);
            assertTrue(weekColJul22 > 0);
            int dataStart = headerRow0 + 1;
            String salesPlant = withPlant1000 ? "1000" : (withPlant5000 ? "5000" : "1000");
            org.apache.poi.ss.usermodel.Cell salesBiz =
                    sheet.getRow(dataStart).getCell(ModelProdSalesHeaderCatalog.fillBizCategoryColIndex());
            if (salesBiz == null) {
                salesBiz = sheet.getRow(dataStart).createCell(
                        ModelProdSalesHeaderCatalog.fillBizCategoryColIndex());
            }
            salesBiz.setCellValue("销售预测（" + salesPlant + "）");
            // 销量放在 26/7/22，配合 Optics 周期 -4、Module 0 → DP 落在 26/6/22
            fillWeekFacts(sheet, dataStart, weekColJul22, withPlant1000, withPlant5000);
            // 近窗其它周也铺良率/周期/比例，避免空窗
            fillWeekFacts(sheet, dataStart, weekColJul1, withPlant1000, withPlant5000);
            sheet.getRow(dataStart).getCell(weekColJul1).setCellValue(0);
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static void fillWeekFacts(Sheet sheet, int dataStart, int weekCol,
                                      boolean withPlant1000, boolean withPlant5000) {
        sheet.getRow(dataStart).createCell(weekCol).setCellValue(40);
        sheet.getRow(dataStart + 1).createCell(weekCol).setCellValue(10);
        sheet.getRow(dataStart + 2).createCell(weekCol).setCellValue(0.9);
        sheet.getRow(dataStart + 3).createCell(weekCol).setCellValue(0.95);
        sheet.getRow(dataStart + 4).createCell(weekCol).setCellValue(-4);
        sheet.getRow(dataStart + 5).createCell(weekCol).setCellValue(0);
        if (withPlant1000) {
            sheet.getRow(dataStart + 6).createCell(weekCol).setCellValue(1);
            sheet.getRow(dataStart + 10).createCell(weekCol).setCellValue(1);
        }
        if (withPlant5000) {
            sheet.getRow(dataStart + 8).createCell(weekCol).setCellValue(1);
            sheet.getRow(dataStart + 12).createCell(weekCol).setCellValue(1);
        }
    }
}
