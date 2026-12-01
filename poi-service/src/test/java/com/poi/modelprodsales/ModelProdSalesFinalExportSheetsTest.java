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
import java.util.ArrayList;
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
            assertNull(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME), "汇总由宏生成，代码不再写出");
            assertNull(wb.getSheet(ModelProdSalesConstants.SHEET_PCS_DP_DETAIL), "终表不应再有 PCS_DP_DETAIL");
            assertNotNull(wb.getSheet(ModelProdSalesConstants.plantOutputSheetName("1000")));
            assertNull(wb.getSheet("产销"));
            assertNull(wb.getSheet("产销+厂别"));
            assertNull(wb.getSheet(ModelProdSalesConstants.SHEET_SALES_FORECAST));
            assertNull(wb.getSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER));
            assertNull(wb.getSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE));
            assertEquals(0, wb.getSheetIndex(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME));
            assertTrue(result.getOutputSheetNames().contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME));
            assertFalse(result.getOutputSheetNames().contains(ModelProdSalesConstants.SUMMARY_SHEET_NAME));
            assertTrue(result.getOutputSheetNames().contains(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME),
                    "outputSheets 应上报「集团汇总」避免 UI 漏报");
            assertNotNull(wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME));
            assertNotNull(wb.getSheet(ModelProdSalesConstants.plantOutputSheetName("2000")));
            assertNotNull(wb.getSheet(ModelProdSalesConstants.plantOutputSheetName("5000")));
            assertNotNull(wb.getSheet(ModelProdSalesConstants.plantOutputSheetName("6000")));
            assertEquals(9, wb.getNumberOfSheets());
            assertEquals(ModelProdSalesConstants.SHEET_SORT_MAP,
                    wb.getSheetName(wb.getNumberOfSheets() - 1));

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

            Row dataRow = plant.getRow(ModelProdSalesLayout.rowDataStart() - 1);
            assertNotNull(dataRow);
            assertEquals("1000", dataRow.getCell(ModelProdSalesLayout.COL_MASS_PC).getStringCellValue());
            assertEquals("客户A", dataRow.getCell(ModelProdSalesLayout.COL_CUSTOMER).getStringCellValue());
            assertEquals("大机种A", dataRow.getCell(ModelProdSalesLayout.COL_MAJOR_MODEL).getStringCellValue());
            assertEquals("配置A", dataRow.getCell(ModelProdSalesLayout.COL_CONFIG).getStringCellValue());
            assertEquals("P001", dataRow.getCell(ModelProdSalesLayout.COL_PROJECT_NO).getStringCellValue());

            Sheet project = wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            assertTrue(project.getNumMergedRegions() > 0);

            Sheet group = wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
            int groupBnRow = ModelProdSalesLayout.groupSummaryDataStartRow0()
                    + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL;
            org.apache.poi.ss.usermodel.Cell groupBn =
                    group.getRow(groupBnRow).getCell(cols.monthCol(0, 7));
            assertEquals(CellType.FORMULA, groupBn.getCellType());
            assertTrue(groupBn.getCellFormula().contains("1000"),
                    "集团汇总瓶颈月应 SUM 厂别月: " + groupBn.getCellFormula());
            int groupSales = ModelProdSalesLayout.groupSummaryDataStartRow0()
                    + ModelProdSalesLayout.ITEM_SALES_FORECAST;
            String groupSalesF = group.getRow(groupSales).getCell(cols.monthCol(0, 7)).getCellFormula();
            assertTrue(groupSalesF.contains("1000"),
                    "集团汇总销售月应 SUM 厂别月: " + groupSalesF);
            Row plantHeader = plant.getRow(ModelProdSalesLayout.rowHeader() - 1);
            assertEquals(ModelProdSalesLayout.monthHeaderText(2026, 1),
                    plantHeader.getCell(cols.monthStart()).getStringCellValue());
            assertEquals("Total", plantHeader.getCell(cols.bridgeTotalCol()).getStringCellValue());

            int salesRow0 = ModelProdSalesLayout.rowDataStart() - 1 + ModelProdSalesLayout.ITEM_SALES_FORECAST;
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
            assertTrue(julSalesMonthF.startsWith("SUM("), julSalesMonthF);
            assertFalse(julSalesMonthF.contains("IF("), "销售预测月应是四周 SUM，不要按周是否有数改成 0 或「-」: " + julSalesMonthF);
            assertTrue(octSalesMonthF.startsWith("SUM("), "远窗月=SUM(四周): " + octSalesMonthF);
            assertFalse(octSalesMonthF.contains("IF("), octSalesMonthF);
            assertTrue(octSalesWeek0F.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), octSalesWeek0F);
            assertFalse(octSalesWeek0F.contains("/4") || octSalesWeek0F.contains("/ 4"),
                    "项目表全是周列，周事实应直引周格: " + octSalesWeek0F);
            assertFalse(octSalesWeek0F.contains("*1"),
                    "数值源表后远窗不必 *1: " + octSalesWeek0F);

            int dpRow0 = ModelProdSalesLayout.rowDataStart() - 1 + ModelProdSalesLayout.ITEM_DP_PLAN;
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

            int moduleInRow0 = ModelProdSalesLayout.rowDataStart() - 1 + ModelProdSalesLayout.ITEM_MODULE_INPUT;
            String modInF = plant.getRow(moduleInRow0).getCell(augW0).getCellFormula();
            // 近窗：模块投入先周后月，周公式应直链项目汇总周/月回退，禁止「本表月格/4」倒拆
            assertTrue(modInF.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), modInF);
            assertFalse(modInF.contains(ModelProdSalesExcelUtils.cellRef(
                    cols.monthCol(0, 8),
                    ModelProdSalesLayout.rowDataStart() + ModelProdSalesLayout.ITEM_MODULE_INPUT)
                    + "/4"),
                    "近窗模块投入周不应本表月÷4: " + modInF);

            int moduleOutRow0 = ModelProdSalesLayout.rowDataStart() - 1 + ModelProdSalesLayout.ITEM_MODULE_OUTPUT;
            int moduleInExcelRow = ModelProdSalesLayout.rowDataStart() + ModelProdSalesLayout.ITEM_MODULE_INPUT;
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
            assertNull(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME), "汇总由宏生成，代码不再写出");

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

            int salesRow0 = ModelProdSalesLayout.rowDataStart() - 1
                    + ModelProdSalesLayout.ITEM_SALES_FORECAST;
            String mayF = plant.getRow(salesRow0).getCell(mayW0).getCellFormula();
            assertTrue(mayF.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), mayF);
            // 直链项目汇总周格（展开后可见过期周数据；相对引用，不含 $）
            assertFalse(mayF.contains("$"), mayF);
        }
    }

    @Test
    void remoteWeekModuleInputUsesProjectWeekNotMonthSplit() throws Exception {
        byte[] bundle = buildBundleWithOctWeekBottleneck(80);
        List<Integer> years = List.of(2026, 2027);
        byte[] adapted = ModelProdSalesBundleSourceAdapter.adapt(bundle, years);

        ModelProdSalesIntegrateEngine engine = new ModelProdSalesIntegrateEngine();
        ModelProdSalesIntegrateResult result = engine.integrate(adapted, true, years, false);

        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(result.getWorkbookBytes(), "final")) {
            Sheet plant = wb.getSheet(ModelProdSalesConstants.plantOutputSheetName("1000"));
            assertNotNull(plant);

            int octMonthCol = findHeaderCol(plant, ModelProdSalesLayout.rowHeader() - 1,
                    ModelProdSalesLayout.monthHeaderText(2026, 10));
            int octWeekCol = findHeaderCol(plant, ModelProdSalesLayout.rowHeader() - 1,
                    ModelProdSalesLayout.weekHeaderText(2026, 10, 0));
            assertTrue(octMonthCol >= 0, "产销xxxx 应含 10 月月列");
            assertTrue(octWeekCol >= 0, "产销xxxx 应含 10 月周列");
            int moduleInputRow0 = ModelProdSalesLayout.rowDataStart() - 1 + ModelProdSalesLayout.ITEM_MODULE_INPUT;
            int plantBnRow = ModelProdSalesLayout.rowDataStart() - 1 + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL;
            org.apache.poi.ss.usermodel.Cell moduleInputMonth = plant.getRow(moduleInputRow0).getCell(octMonthCol);
            org.apache.poi.ss.usermodel.Cell moduleInputWeek = plant.getRow(moduleInputRow0).getCell(octWeekCol);
            org.apache.poi.ss.usermodel.Cell plantBn = plant.getRow(plantBnRow).getCell(octWeekCol);
            String monthF = moduleInputMonth.getCellFormula();
            String weekF = moduleInputWeek.getCellFormula();
            assertEquals(CellType.NUMERIC, plantBn.getCellType());
            assertEquals(80.0, plantBn.getNumericCellValue(), 0.01, "分厂瓶颈投产-物料应为填写值×光学比例");
            assertTrue(monthF.contains("SUM("), monthF);
            assertFalse(weekF.contains("/4") || weekF.contains("/ 4"), weekF);
            assertTrue(weekF.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), weekF);

            Sheet project = wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int projOct = findHeaderCol(project, ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1,
                    ModelProdSalesLayout.weekHeaderText(2026, 10, 0));
            org.apache.poi.ss.usermodel.Cell projBn = project.getRow(
                    ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW + 1).getCell(projOct);
            assertEquals(CellType.FORMULA, projBn.getCellType());
            String projF = projBn.getCellFormula();
            assertTrue(projF.contains("1000"), projF);
            assertFalse(projF.contains("/4") || projF.contains("/ 4"), projF);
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

    /** 远窗（10 月）瓶颈写在周列，模块投入引用该周，不再月÷4。 */
    private static byte[] buildBundleWithOctWeekBottleneck(double octWeekBottleneck) throws Exception {
        byte[] base = buildBundle(true);
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(base, "oct-week");
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            int octMonthCol = findHeaderCol(sheet, headerRow0,
                    ModelProdSalesLayout.weekHeaderText(2026, 10, 0));
            assertTrue(octMonthCol >= 0, "个人模板应含 10 月周列");
            assertTrue(findHeaderCol(sheet, headerRow0, ModelProdSalesLayout.monthHeaderText(2026, 10)) < 0,
                    "个人模板不应再有 10 月月列");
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
            sheet.getRow(dataStart + 1).createCell(octMonthCol).setCellValue(octWeekBottleneck);
            sheet.getRow(dataStart + 2).createCell(octMonthCol).setCellValue(0.95);
            // 分厂瓶颈投产-物料 = 项目瓶颈 × 光学厂别比例；比例空则按 0，项目汇总后模块投入也会变成 0
            sheet.getRow(dataStart + 6).createCell(octMonthCol).setCellValue(1);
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
            assertNull(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME), "汇总由宏生成，代码不再写出");
            assertNotNull(wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME));
            ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
            int bnRow = ModelProdSalesLayout.rowDataStart() - 1 + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL;
            org.apache.poi.ss.usermodel.Cell bottleneck1000 = wb.getSheet(
                    ModelProdSalesConstants.plantOutputSheetName("1000"))
                    .getRow(bnRow).getCell(cols.weekCol(0, 7, 0));
            org.apache.poi.ss.usermodel.Cell bottleneck5000 = wb.getSheet(
                    ModelProdSalesConstants.plantOutputSheetName("5000"))
                    .getRow(bnRow).getCell(cols.weekCol(0, 7, 0));
            assertEquals(CellType.NUMERIC, bottleneck1000.getCellType());
            assertEquals(CellType.NUMERIC, bottleneck5000.getCellType());
            assertTrue(bottleneck1000.getNumericCellValue() > 0);
            assertTrue(bottleneck5000.getNumericCellValue() > 0);

            int groupBnRow = ModelProdSalesLayout.groupSummaryDataStartRow0()
                    + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL;
            String groupBnF = wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME)
                    .getRow(groupBnRow).getCell(cols.monthCol(0, 7)).getCellFormula();
            assertTrue(groupBnF.contains("1000") && groupBnF.contains("5000"),
                    "集团汇总瓶颈月应 SUM 各厂别表: " + groupBnF);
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
                int r = ModelProdSalesLayout.rowDataStart() - 1 + item;
                org.apache.poi.ss.usermodel.Cell fWeek = formulaSheet.getRow(r).getCell(weekCol);
                org.apache.poi.ss.usermodel.Cell dWeek = dataSheet.getRow(r).getCell(weekCol);
                assertTrue(dWeek.getCellType() != CellType.FORMULA, "数据版周格应固化");
                assertEquals(displayOf(fWeek, ev), displayOf(dWeek, null));
                // 月格刻意保留 SUM(四周)
                org.apache.poi.ss.usermodel.Cell fMonth = formulaSheet.getRow(r).getCell(monthCol);
                org.apache.poi.ss.usermodel.Cell dMonth = dataSheet.getRow(r).getCell(monthCol);
                assertEquals(CellType.FORMULA, dMonth.getCellType(), "数据版月格应保留公式");
                assertEquals(fMonth.getCellFormula(), dMonth.getCellFormula());
            }
            // 数据版只固化厂别表；汇总与集团汇总保留公式，汇总页签隐藏
            assertNull(dataWb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME), "汇总由宏生成，代码不再写出");
            assertNull(formulaWb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME), "汇总由宏生成，代码不再写出");

            Sheet dataGroup = dataWb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            Sheet formulaGroup = formulaWb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            assertNotNull(dataGroup);
            assertNotNull(formulaGroup);
            // 集团套内：光学差异=+5，模块差异=+8（八项 + 两行差异）
            int moduleDiffRow = ModelProdSalesLayout.groupSummaryDataStartRow0() + 8;
            org.apache.poi.ss.usermodel.Cell dataDiff = dataGroup.getRow(moduleDiffRow).getCell(monthCol);
            org.apache.poi.ss.usermodel.Cell formulaDiff = formulaGroup.getRow(moduleDiffRow).getCell(monthCol);
            assertEquals(CellType.FORMULA, dataDiff.getCellType(), "数据版集团汇总模块差异行应保留公式");
            assertEquals(formulaDiff.getCellFormula(), dataDiff.getCellFormula());
            assertTrue(dataDiff.getCellFormula().contains("IFERROR")
                            || dataDiff.getCellFormula().contains("-"),
                    dataDiff.getCellFormula());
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
            Sheet emptyPlant = wb.getSheet(ModelProdSalesConstants.plantOutputSheetName("1000"));
            assertNotNull(emptyPlant, "无数据厂别仍应有空表");
            org.apache.poi.ss.usermodel.Cell topSales = emptyPlant.getRow(1).getCell(
                    ModelProdSalesHeaderCatalog.plantFixedCount());
            assertEquals(CellType.FORMULA, topSales.getCellType(), "空厂别顶部汇总仍应是 SUMIF");
            assertTrue(topSales.getCellFormula().contains("SUMIF"), topSales.getCellFormula());
            assertNull(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME), "汇总由宏生成，代码不再写出");
            assertNotNull(wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME));
            assertNotNull(wb.getSheet(ModelProdSalesConstants.plantOutputSheetName("2000")));
            assertNotNull(wb.getSheet(ModelProdSalesConstants.plantOutputSheetName("6000")));
            assertEquals(9, wb.getNumberOfSheets());
            assertEquals(ModelProdSalesConstants.SHEET_SORT_MAP,
                    wb.getSheetName(wb.getNumberOfSheets() - 1));
        }
    }

    private static String displayOf(org.apache.poi.ss.usermodel.Cell cell,
                                   org.apache.poi.ss.usermodel.FormulaEvaluator ev) {
        if (cell == null) {
            return "-";
        }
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

    @Test
    void dataAndFormulaSummarySheetsMatchCellForCell() throws Exception {
        byte[] onePlant = buildMinimalBundle();
        byte[] twoPlants = buildBundle(true, true, "1000");
        assertSummaryPairIdentical(onePlant, "单厂 1000");
        assertSummaryPairIdentical(twoPlants, "双厂 1000+5000");
    }

    private static void assertSummaryPairIdentical(byte[] bundle, String label) throws Exception {
        List<Integer> years = List.of(2026, 2027);
        byte[] adapted = ModelProdSalesBundleSourceAdapter.adapt(bundle, years);
        ModelProdSalesIntegrateEngine engine = new ModelProdSalesIntegrateEngine();
        ModelProdSalesIntegrateResult formulaResult = engine.integrate(adapted, true, years, false);
        ModelProdSalesIntegrateResult dataResult = engine.integrate(adapted, false, years, false);
        try (Workbook formulaWb = ModelProdSalesPoiBootstrap.openWorkbook(formulaResult.getWorkbookBytes(), "f");
             Workbook dataWb = ModelProdSalesPoiBootstrap.openWorkbook(dataResult.getWorkbookBytes(), "d")) {
            org.apache.poi.ss.usermodel.FormulaEvaluator formulaEv =
                    formulaWb.getCreationHelper().createFormulaEvaluator();
            org.apache.poi.ss.usermodel.FormulaEvaluator dataEv =
                    dataWb.getCreationHelper().createFormulaEvaluator();
            assertNull(formulaWb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME), label);
            assertNull(dataWb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME), label);
            compareLogicSheet(formulaWb, dataWb, formulaEv, dataEv,
                    ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME, label);
        }
    }

    private static void compareLogicSheet(Workbook formulaWb, Workbook dataWb,
                                          org.apache.poi.ss.usermodel.FormulaEvaluator formulaEv,
                                          org.apache.poi.ss.usermodel.FormulaEvaluator dataEv,
                                          String sheetName, String label) {
        Sheet formulaSheet = formulaWb.getSheet(sheetName);
        Sheet dataSheet = dataWb.getSheet(sheetName);
        assertNotNull(formulaSheet, label + " 公式版缺 " + sheetName);
        assertNotNull(dataSheet, label + " 数据版缺 " + sheetName);
        assertEquals(mergeKeys(formulaSheet), mergeKeys(dataSheet),
                label + "「" + sheetName + "」合并区不一致");

        int lastRow = Math.max(formulaSheet.getLastRowNum(), dataSheet.getLastRowNum());
        int formulaCells = 0;
        int literalCells = 0;
        List<String> diffs = new ArrayList<String>();
        for (int r = 0; r <= lastRow; r++) {
            Row formulaRow = formulaSheet.getRow(r);
            Row dataRow = dataSheet.getRow(r);
            int lastCol = Math.max(lastCell(formulaRow), lastCell(dataRow));
            for (int c = 0; c <= lastCol; c++) {
                org.apache.poi.ss.usermodel.Cell formulaCell = formulaRow == null ? null : formulaRow.getCell(c);
                org.apache.poi.ss.usermodel.Cell dataCell = dataRow == null ? null : dataRow.getCell(c);
                String formulaLogic = logicOf(formulaCell);
                String dataLogic = logicOf(dataCell);
                if ("FORMULA".equals(kindOf(formulaCell))) {
                    formulaCells++;
                } else if (!formulaLogic.isEmpty()) {
                    literalCells++;
                }
                if (!formulaLogic.equals(dataLogic)) {
                    if (diffs.size() < 12) {
                        diffs.add(sheetName + " " + cellRef(r, c)
                                + " 公式版=[" + formulaLogic + "] 数据版=[" + dataLogic + "]");
                    }
                    continue;
                }
                String formulaValue = displayOf(formulaCell, formulaEv);
                String dataValue = displayOf(dataCell, dataEv);
                if (!formulaValue.equals(dataValue) && diffs.size() < 12) {
                    diffs.add(sheetName + " " + cellRef(r, c)
                            + " 公式相同但求值不同 公式版=" + formulaValue + " 数据版=" + dataValue
                            + " 式=" + formulaLogic);
                }
            }
        }
        assertTrue(formulaCells > 0, label + "「" + sheetName + "」应有公式格");
        assertTrue(diffs.isEmpty(),
                label + "「" + sheetName + "」不一致，公式格 " + formulaCells
                        + "，字面格 " + literalCells + "\n" + String.join("\n", diffs));
    }

    private static String kindOf(org.apache.poi.ss.usermodel.Cell cell) {
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return "BLANK";
        }
        return cell.getCellType().name();
    }

    /** 公式格记公式文本，其余格记显示值。空白记空串。 */
    private static String logicOf(org.apache.poi.ss.usermodel.Cell cell) {
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return "";
        }
        if (cell.getCellType() == CellType.FORMULA) {
            return cell.getCellFormula();
        }
        return displayOf(cell, null);
    }

    private static int lastCell(Row row) {
        if (row == null || row.getLastCellNum() < 0) {
            return -1;
        }
        return row.getLastCellNum() - 1;
    }

    private static String cellRef(int row0, int col0) {
        return org.apache.poi.ss.util.CellReference.convertNumToColString(col0) + (row0 + 1);
    }

    private static java.util.Set<String> mergeKeys(Sheet sheet) {
        java.util.Set<String> keys = new java.util.TreeSet<String>();
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            org.apache.poi.ss.util.CellRangeAddress region = sheet.getMergedRegion(i);
            keys.add(region.formatAsString());
        }
        return keys;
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
