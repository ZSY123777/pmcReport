package com.poi.modelprodsales.rollup;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesColumnMap;
import com.poi.modelprodsales.integrate.ModelProdSalesGroupSummarySupport;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesMonthTotalFormulaWarnSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesRecord;
import com.poi.modelprodsales.integrate.ModelProdSalesSheetBuilder;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 产销汇总叠多人：套按人往下排，不补集团汇总，分厂上部保持空。手改上传仍按套检查。
 */
class ModelProdSalesRollupSuiteAlignTest {

    @Test
    void rollup_twoFiles_sameKey_stacksSuitesWithoutGroup() throws Exception {
        YearMonth period = YearMonth.of(2026, 6);
        byte[] a = workbookBytes(period, true);
        byte[] b = workbookBytes(period, true);
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("生成甲", a),
                new ModelProdSalesRollupEngine.NamedBytes("手改乙", b)),
                period, null, true);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            assertStackedPlant(wb, period, 4);
        }
    }

    @Test
    void rollup_sourceWithoutGroup_keepsPlantSuitesOnly() throws Exception {
        YearMonth period = YearMonth.of(2026, 6);
        byte[] bytes = workbookBytes(period, false);
        ModelProdSalesRollupResult result = ModelProdSalesRollupEngine.rollup(Arrays.asList(
                new ModelProdSalesRollupEngine.NamedBytes("只有厂别", bytes)),
                period, null, true);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(result.getBytes()))) {
            assertStackedPlant(wb, period, 2);
        }
    }

    @Test
    void handEditScan_chinesePlantAndGroup_seesSecondSuiteConstant() throws Exception {
        YearMonth period = YearMonth.of(2026, 6);
        YearMonth prev = ModelProdSalesLayout.periodAnchor();
        ModelProdSalesLayout.setPeriodAnchor(period);
        try (XSSFWorkbook wb = buildWorkbook(period, true)) {
            List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(period);
            ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(years);
            int plantData = ModelProdSalesLayout.rowDataStart() - 1;
            int plantSuite2 = plantData + ModelProdSalesLayout.ROWS_PER_BLOCK;
            int plantExcel2 = plantSuite2 + 1;
            putNumber(wb.getSheet("深圳厂").getRow(plantSuite2), cols.monthCol(0, 6), 99);

            int groupData = ModelProdSalesLayout.groupSummaryDataStartRow0();
            int groupSuite2 = groupData + ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
            int groupExcel2 = groupSuite2 + 1;
            putNumber(wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME).getRow(groupSuite2),
                    cols.monthCol(0, 6), 88);

            String tips = String.join("\n", ModelProdSalesMonthTotalFormulaWarnSupport.scanWorkbook(wb, "手改"));
            assertTrue(tips.contains("深圳厂"), tips);
            assertTrue(tips.contains("第" + plantExcel2 + "行"), tips);
            assertTrue(tips.contains("集团汇总"), tips);
            assertTrue(tips.contains("第" + groupExcel2 + "行"), tips);
            assertFalse(tips.contains("第" + (plantData + 1) + "行"), tips);
        } finally {
            if (prev != null) {
                ModelProdSalesLayout.setPeriodAnchor(prev);
            } else {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
        }
    }

    private static void assertStackedPlant(XSSFWorkbook wb, YearMonth period, int suites) {
        assertTrue(wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME) == null,
                "多人汇总不补集团汇总");
        Sheet plant = wb.getSheet("深圳厂");
        Cell top = plant.getRow(1) == null ? null : plant.getRow(1).getCell(1);
        if (top != null && top.getCellType() == CellType.STRING) {
            assertFalse(top.getStringCellValue().startsWith("Total"), top.getStringCellValue());
        }
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(period);
        ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, period);
        int plantData = ModelProdSalesLayout.rowDataStart() - 1;
        int monthCol = cols.monthCol(0, 6);
        int suiteRows = ModelProdSalesLayout.ROWS_PER_BLOCK;
        assertEquals(plantData + suiteRows * suites - 1, plant.getLastRowNum());
        for (int i = 0; i < suites; i++) {
            int plantRow0 = plantData + i * suiteRows;
            assertEquals(CellType.FORMULA, plant.getRow(plantRow0).getCell(monthCol).getCellType());
            assertEquals(CellType.FORMULA, plant.getRow(plantRow0).getCell(cols.bridgeTotalCol()).getCellType());
        }
    }

    private static byte[] workbookBytes(YearMonth period, boolean withGroup) throws Exception {
        try (XSSFWorkbook wb = buildWorkbook(period, withGroup);
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    private static XSSFWorkbook buildWorkbook(YearMonth period, boolean withGroup) {
        YearMonth prev = ModelProdSalesLayout.periodAnchor();
        ModelProdSalesLayout.setPeriodAnchor(period);
        try {
            XSSFWorkbook wb = new XSSFWorkbook();
            Map<String, String> fixed = new LinkedHashMap<String, String>();
            fixed.put("部门", "光学");
            fixed.put("量产PC", "深圳");
            fixed.put("客户", "客户甲");
            fixed.put("配置", "标准");
            fixed.put("大机种", "机种甲");
            fixed.put("机种-DP/MRP", "DP-甲");
            List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(period);
            ModelProdSalesRecord first = new ModelProdSalesRecord(
                    "机种甲", "DP-甲", "客户甲", "标准", "深圳厂",
                    null, null, null, false, fixed);
            ModelProdSalesRecord second = new ModelProdSalesRecord(
                    "机种甲", "DP-甲", "客户甲", "标准", "深圳厂",
                    null, null, null, false, fixed);
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int headerRow = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            for (int r = 0; r < headerRow; r++) {
                project.createRow(r);
            }
            org.apache.poi.ss.usermodel.Row header = project.createRow(headerRow);
            List<String> labels = ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(period);
            for (int i = 0; i < labels.size(); i++) {
                header.createCell(i).setCellValue(labels.get(i));
            }
            project.createRow(headerRow + 1).createCell(0).setCellValue("项目");
            ModelProdSalesSheetBuilder.buildOutputSheet(
                    wb, "深圳厂", years, false, true,
                    Arrays.asList(first, second),
                    null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null);
            if (withGroup) {
                ModelProdSalesGroupSummarySupport.buildFromPlants(
                        wb, years, Arrays.asList(first, second),
                        Arrays.asList("深圳厂"), null, null);
            }
            return wb;
        } finally {
            if (prev != null) {
                ModelProdSalesLayout.setPeriodAnchor(prev);
            } else {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
        }
    }

    private static void putNumber(org.apache.poi.ss.usermodel.Row row, int col, double value) {
        org.apache.poi.ss.usermodel.Cell old = row.getCell(col);
        if (old != null) {
            row.removeCell(old);
        }
        row.createCell(col).setCellValue(value);
    }

}
