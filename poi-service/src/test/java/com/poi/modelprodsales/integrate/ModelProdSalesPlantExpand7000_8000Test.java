package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesIntegrateResult;
import com.poi.modelprodsales.ModelProdSalesPoiBootstrap;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 扩厂 7000/8000：常量、模板、括号解析、空表补齐、销售落厂、公式汇总、旧 14 行套兼容。
 */
class ModelProdSalesPlantExpand7000_8000Test {

    private static final YearMonth ANCHOR = YearMonth.of(2026, 11);
    private static final List<Integer> YEARS = Arrays.asList(2026);

    @AfterEach
    void clearAnchor() {
        ModelProdSalesLayout.clearPeriodAnchor();
    }

    @Test
    void constants_include7000And8000_andTemplateRows() {
        List<String> plants = Arrays.asList(ModelProdSalesConstants.SALES_FORECAST_PLANT_IDS);
        assertTrue(plants.contains("7000"));
        assertTrue(plants.contains("8000"));
        assertEquals(6, plants.size());
        assertEquals(27, ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length);
        assertEquals(18, ModelProdSalesConstants.PRIOR_DATE_TEMPLATE_BIZ_CATEGORIES.length);
        assertEquals(14, ModelProdSalesConstants.LEGACY_DATE_TEMPLATE_BIZ_CATEGORIES.length);
        assertEquals("投产-光学差异", ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES[5]);
        assertEquals("投产-模块差异", ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES[8]);
        assertEquals("瓶颈物料", ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES[10]);
        assertTrue(Arrays.asList(ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES)
                .contains(ModelProdSalesConstants.opticsPlantRatioBiz("7000")));
        assertTrue(Arrays.asList(ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES)
                .contains(ModelProdSalesConstants.modulePlantRatioBiz("8000")));
        assertArrayEquals(ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES,
                ModelProdSalesConstants.resolveDateTemplateBizCategoriesForDataCount(54));
        assertArrayEquals(ModelProdSalesConstants.PRIOR_DATE_TEMPLATE_BIZ_CATEGORIES,
                ModelProdSalesConstants.resolveDateTemplateBizCategoriesForDataCount(36));
        assertArrayEquals(ModelProdSalesConstants.LEGACY_DATE_TEMPLATE_BIZ_CATEGORIES,
                ModelProdSalesConstants.resolveDateTemplateBizCategoriesForDataCount(28));
        assertNull(ModelProdSalesConstants.resolveDateTemplateBizCategoriesForDataCount(15));
    }

    @Test
    void parseSalesPlant_7000_8000_andRejectAmbiguous() {
        assertEquals("7000",
                ModelProdSalesConstants.parseExclusiveSalesForecastPlant("销售预测（7000）"));
        assertEquals("8000",
                ModelProdSalesConstants.parseExclusiveSalesForecastPlant("销售预测（厂区8000-TH）"));
        assertNull(ModelProdSalesConstants.parseExclusiveSalesForecastPlant("销售预测（7000/8000）"));
        assertNull(ModelProdSalesConstants.parseExclusiveSalesForecastPlant("销售预测（需填写厂别）"));
    }

    @Test
    void salesBracket_7000_createsPlantSuite_withoutRatio() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            fillOneSuite(sheet, "7000", false);
            ModelProdSalesBundleDrivenSupport.Result result =
                    ModelProdSalesBundleDrivenSupport.build(sheet, YEARS);
            assertTrue(result.getPlantIds().contains("7000"), String.valueOf(result.getPlantIds()));
            boolean found = false;
            for (ModelProdSalesRecord r : result.getRecords()) {
                if ("7000".equals(r.getRatio())) {
                    found = true;
                    assertEquals("7000", r.getSalesPlantId());
                }
            }
            assertTrue(found, "销售括号 7000 应出厂套");
        }
    }

    @Test
    void integrate_ensuresEmptyPlantSheets_7000_8000_andGroupSumRefs() throws Exception {
        byte[] bundle = buildProdSalesBundle("8000", true);
        ModelProdSalesLayout.setPeriodAnchor(ANCHOR);
        ModelProdSalesIntegrateResult result;
        try {
            result = new ModelProdSalesIntegrateEngine().integrate(bundle, true, YEARS, false);
        } finally {
            ModelProdSalesLayout.clearPeriodAnchor();
        }
        try (Workbook out = ModelProdSalesPoiBootstrap.openWorkbook(result.getWorkbookBytes(), "expand")) {
            for (String p : ModelProdSalesConstants.SALES_FORECAST_PLANT_IDS) {
                assertNotNull(out.getSheet(p), "应有厂别表 " + p);
            }
            assertNotNull(out.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME));
            assertNotNull(out.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME));
            assertNull(out.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME), "汇总由宏生成，代码不再写出");

            Sheet plant8000 = out.getSheet("8000");
            assertTrue(plant8000.getLastRowNum() >= ModelProdSalesLayout.rowDataStart(),
                    "销售厂 8000 应有数据块");

            Sheet project = out.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            boolean saw8000 = false;
            for (int r = 0; r <= project.getLastRowNum(); r++) {
                Row row = project.getRow(r);
                if (row == null) {
                    continue;
                }
                for (Cell cell : row) {
                    if (cell == null || cell.getCellType() != CellType.FORMULA) {
                        continue;
                    }
                    String f = cell.getCellFormula();
                    if (f != null && f.contains("'8000'!")) {
                        saw8000 = true;
                    }
                }
            }
            // 项目瓶颈 SUM：有数据套的销售厂应进公式
            assertTrue(saw8000, "项目表公式应引用销售厂 8000");

            Sheet group = out.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            boolean groupRefsPlant = false;
            for (int r = 0; r <= group.getLastRowNum(); r++) {
                Row row = group.getRow(r);
                if (row == null) {
                    continue;
                }
                for (Cell cell : row) {
                    if (cell == null || cell.getCellType() != CellType.FORMULA) {
                        continue;
                    }
                    String f = cell.getCellFormula();
                    if (f != null && (f.contains("'8000'!") || f.contains("8000!"))) {
                        groupRefsPlant = true;
                        break;
                    }
                }
                if (groupRefsPlant) {
                    break;
                }
            }
            assertTrue(groupRefsPlant, "集团汇总应 SUM 到厂别 8000");
            assertNotNull(out.getSheet("7000"), "无数据的 7000 也应补空表");
        }
    }

    @Test
    void suiteWalk_legacy14ThenCurrent18_doesNotSkip() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            int header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            writeHeader(sheet, header0);
            int start = header0 + 1;
            start = writeSuiteCats(sheet, start, ModelProdSalesConstants.LEGACY_DATE_TEMPLATE_BIZ_CATEGORIES,
                    "1000");
            writeSuiteCats(sheet, start, ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES, "7000");

            int bizCol = ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
            int last = sheet.getLastRowNum();
            int len1 = ModelProdSalesBizSuiteWalkSupport.suiteLengthAt(sheet, header0 + 1, bizCol, last);
            assertEquals(14, len1);
            int len2 = ModelProdSalesBizSuiteWalkSupport.suiteLengthAt(
                    sheet, header0 + 1 + 14, bizCol, last);
            assertEquals(ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length, len2);

            ModelProdSalesBundleDrivenSupport.Result result =
                    ModelProdSalesBundleDrivenSupport.build(sheet, YEARS);
            assertTrue(result.getPlantIds().contains("1000"));
            assertTrue(result.getPlantIds().contains("7000"));
        }
    }

    private static byte[] buildProdSalesBundle(String salesPlant, boolean withOpticsRatio)
            throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            XSSFSheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            fillOneSuite(sheet, salesPlant, withOpticsRatio);
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    private static void fillOneSuite(XSSFSheet sheet, String salesPlant, boolean withOpticsRatio) {
        int header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        writeHeader(sheet, header0);
        writeSuiteCats(sheet, header0 + 1, ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES, salesPlant);
        int firstDyn = ModelProdSalesHeaderCatalog.fillFixedCount();
        int start = header0 + 1;
        int weekCol = firstDyn;
        sheet.getRow(header0).createCell(weekCol).setCellValue("26/11/1");
        sheet.getRow(start).createCell(weekCol).setCellValue(1000);
        sheet.getRow(start + ModelProdSalesConstants.dateTemplateBizOffset("瓶颈物料"))
                .createCell(weekCol).setCellValue(1000);
        sheet.getRow(start + ModelProdSalesConstants.dateTemplateBizOffset("Optics良率"))
                .createCell(weekCol).setCellValue(0.9);
        sheet.getRow(start + ModelProdSalesConstants.dateTemplateBizOffset("Module 良率"))
                .createCell(weekCol).setCellValue(0.8);
        sheet.getRow(start + ModelProdSalesConstants.dateTemplateBizOffset("Optics 周期"))
                .createCell(weekCol).setCellValue(1);
        sheet.getRow(start + ModelProdSalesConstants.dateTemplateBizOffset("Module 周期"))
                .createCell(weekCol).setCellValue(1);
        if (withOpticsRatio) {
            int o = start + ModelProdSalesConstants.dateTemplateBizOffset(
                    ModelProdSalesConstants.opticsPlantRatioBiz(salesPlant));
            int m = start + ModelProdSalesConstants.dateTemplateBizOffset(
                    ModelProdSalesConstants.modulePlantRatioBiz(salesPlant));
            sheet.getRow(o).createCell(weekCol).setCellValue(1.0);
            sheet.getRow(m).createCell(weekCol).setCellValue(1.0);
        }
    }

    private static void writeHeader(Sheet sheet, int header0) {
        for (int r = 0; r <= header0; r++) {
            if (sheet.getRow(r) == null) {
                sheet.createRow(r);
            }
        }
        Row header = sheet.getRow(header0);
        String[] fixed = ModelProdSalesHeaderCatalog.fillFixedHeaders();
        for (int c = 0; c < fixed.length; c++) {
            header.createCell(c).setCellValue(fixed[c]);
        }
    }

    /** @return next free row after suite */
    private static int writeSuiteCats(Sheet sheet, int start, String[] cats, String salesPlant) {
        int bizCol = ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
        int majorCol = -1;
        int modelCol = -1;
        int customerCol = -1;
        int configCol = -1;
        String[] fixed = ModelProdSalesHeaderCatalog.fillFixedHeaders();
        for (int i = 0; i < fixed.length; i++) {
            if ("大机种".equals(fixed[i]) || "机种".equals(fixed[i])) {
                majorCol = i;
            } else if ("机种-DP/MRP".equals(fixed[i])) {
                modelCol = i;
            } else if ("客户".equals(fixed[i])) {
                customerCol = i;
            } else if ("配置".equals(fixed[i])) {
                configCol = i;
            }
        }
        for (int i = 0; i < cats.length; i++) {
            Row row = sheet.getRow(start + i);
            if (row == null) {
                row = sheet.createRow(start + i);
            }
            if (majorCol >= 0) {
                row.createCell(majorCol).setCellValue("M-" + salesPlant);
            }
            if (modelCol >= 0) {
                row.createCell(modelCol).setCellValue("DP-" + salesPlant);
            }
            if (customerCol >= 0) {
                row.createCell(customerCol).setCellValue("C1");
            }
            if (configCol >= 0) {
                row.createCell(configCol).setCellValue("CFG");
            }
            String biz = cats[i];
            if (ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                biz = "销售预测（" + salesPlant + "）";
            }
            row.createCell(bizCol).setCellValue(biz);
        }
        return start + cats.length;
    }
}
