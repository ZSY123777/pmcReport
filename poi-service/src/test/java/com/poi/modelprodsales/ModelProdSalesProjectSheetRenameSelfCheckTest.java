package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesFinalWorkbookTrimSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesIntegrateEngine;
import com.poi.modelprodsales.integrate.ModelProdSalesIntegrateLog;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 自测：产销生成后 Sheet「项目」、厂别/汇总公式直链「项目」、含当月前历史周。
 */
class ModelProdSalesProjectSheetRenameSelfCheckTest {

    private static final YearMonth PERIOD = YearMonth.of(2026, 11);

    @Test
    void integrate_sheetNamedProject_formulasLinkProject_historyWeeksPresent() throws Exception {
        byte[] bundle = oneSuiteBundle(PERIOD);
        List<Integer> years = List.of(2026, 2027);
        byte[] adapted = ModelProdSalesBundleSourceAdapter.adapt(bundle, years);

        ModelProdSalesIntegrateResult result;
        ModelProdSalesLayout.setPeriodAnchor(PERIOD);
        try {
            result = new ModelProdSalesIntegrateEngine().integrate(adapted, true, years, false);
        } finally {
            ModelProdSalesLayout.clearPeriodAnchor();
        }

        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(result.getWorkbookBytes(), "self")) {
            assertNotNull(wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME));
            assertNull(wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME_LEGACY));
            assertNull(wb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA));

            Sheet project = wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            ModelProdSalesPersonalDateTemplateSupport.DateCols cols =
                    ModelProdSalesPersonalDateTemplateSupport.DateCols.of(PERIOD);
            assertTrue(cols.historyCount > 0);
            int hr = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            String firstHistory = ModelProdSalesLayout.weekHeaderText(
                    cols.historyWeeks.get(0).getYear(),
                    cols.historyWeeks.get(0).getMonthValue(),
                    0);
            Row header = project.getRow(hr);
            assertNotNull(header);
            Cell hist = header.getCell(cols.historyStart);
            assertNotNull(hist, "缺历史周首列");
            assertTrue(firstHistory.equals(hist.getStringCellValue()),
                    "历史周首列 expected=" + firstHistory + " actual=" + hist.getStringCellValue());

            boolean plantLinked = false;
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sheet = wb.getSheetAt(i);
                String name = sheet.getSheetName();
                if (!(ModelProdSalesConstants.isPlantOutputSheetName(name)
                        || ModelProdSalesConstants.isSummarySheetName(name))) {
                    continue;
                }
                for (int r = 0; r <= sheet.getLastRowNum(); r++) {
                    Row row = sheet.getRow(r);
                    if (row == null) {
                        continue;
                    }
                    short last = row.getLastCellNum();
                    for (int c = 0; c < last; c++) {
                        Cell cell = row.getCell(c);
                        if (cell == null || cell.getCellType() != CellType.FORMULA) {
                            continue;
                        }
                        String f = cell.getCellFormula();
                        assertFalse(f.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME_LEGACY),
                                name + " 仍引用旧名: " + f);
                        if (f.contains(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME)) {
                            plantLinked = true;
                        }
                    }
                }
            }
            assertTrue(plantLinked, "厂别/汇总公式应引用「项目」");
        }
    }

    @Test
    void trim_renamesLegacyToProject() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME_LEGACY);
            ModelProdSalesLayout.setPeriodAnchor(PERIOD);
            try {
                ModelProdSalesFinalWorkbookTrimSupport.trimToProdSalesAndOutputs(
                        wb, true, new ModelProdSalesIntegrateLog());
            } finally {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
            assertNotNull(wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME));
            assertNull(wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME_LEGACY));
        }
    }

    @Test
    void trim_ordersPlantsByNumericIdAnd5001Last() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            wb.createSheet("8000");
            wb.createSheet("5000");
            wb.createSheet("2000");
            wb.createSheet(ModelProdSalesConstants.SHEET_PUBLIC_5001);
            wb.createSheet("7000");
            wb.createSheet("6000");
            wb.createSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME);
            wb.createSheet("1000");
            wb.createSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            ModelProdSalesLayout.setPeriodAnchor(PERIOD);
            try {
                ModelProdSalesFinalWorkbookTrimSupport.trimToProdSalesAndOutputs(
                        wb, true, new ModelProdSalesIntegrateLog());
            } finally {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
            assertNotNull(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME), "裁剪应留下汇总");
            assertEquals(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME, wb.getSheetName(0));
            assertEquals(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME, wb.getSheetName(1));
            assertEquals(ModelProdSalesConstants.SUMMARY_SHEET_NAME, wb.getSheetName(2));
            assertEquals("1000", wb.getSheetName(3));
            assertEquals("2000", wb.getSheetName(4));
            assertEquals("5000", wb.getSheetName(5));
            assertEquals("6000", wb.getSheetName(6));
            assertEquals("7000", wb.getSheetName(7));
            assertEquals("8000", wb.getSheetName(8));
            assertEquals(ModelProdSalesConstants.SHEET_PUBLIC_5001, wb.getSheetName(9));
        }
    }

    private static byte[] oneSuiteBundle(YearMonth ym) throws Exception {
        String[] fixed = ModelProdSalesHeaderCatalog.fillFixedHeaders();
        ModelProdSalesPersonalDateTemplateSupport.DateCols cols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(ym);
        int bizCol = ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
        String[] cats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES;
        java.util.ArrayList<String[]> rows = new java.util.ArrayList<>();
        for (String cat : cats) {
            String[] row = new String[cols.totalCols];
            java.util.Arrays.fill(row, "");
            for (int c = 0; c < fixed.length && c < cols.fixedCount; c++) {
                if ("大机种".equals(fixed[c]) || "机种-DP/MRP".equals(fixed[c])) {
                    row[c] = "M1";
                } else if ("客户".equals(fixed[c])) {
                    row[c] = "C1";
                } else if ("配置".equals(fixed[c])) {
                    row[c] = "CFG";
                } else if ("量产PC".equals(fixed[c])) {
                    row[c] = "1000";
                }
            }
            row[bizCol] = cat.contains("销售预测") ? "销售预测（1000）" : cat;
            if (cat.contains("投产厂别 (1000)") || cat.contains("良率")) {
                row[cols.weekStart] = "100%";
            }
            rows.add(row);
        }
        return ModelProdSalesPersonalDateTemplateSupport.buildStyledFromDataRows(ym, rows);
    }
}
