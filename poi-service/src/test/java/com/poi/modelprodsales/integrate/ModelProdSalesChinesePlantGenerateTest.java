package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesIntegrateResult;
import com.poi.modelprodsales.ModelProdSalesPoiBootstrap;
import org.apache.poi.ss.usermodel.Cell;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 产销配置厂别为中文名时：项目要落到对应厂别表，页签按配置顺序。
 */
class ModelProdSalesChinesePlantGenerateTest {

    private static final String[] PLANTS = {"东莞厂", "深圳厂"};
    private static final YearMonth ANCHOR = YearMonth.of(2026, 11);
    private static final List<Integer> YEARS = Arrays.asList(2026);

    @AfterEach
    void clearOverride() {
        ModelProdSalesConstants.usePlantIdsForTest(null);
        ModelProdSalesLayout.clearPeriodAnchor();
    }

    @Test
    void parseChinesePlant_exactAndLongerWins() {
        ModelProdSalesConstants.usePlantIdsForTest(new String[]{"深圳", "深圳厂", "东莞厂"});
        assertEquals("深圳厂",
                ModelProdSalesConstants.parseExclusiveSalesForecastPlant("销售预测（深圳厂）"));
        assertEquals("深圳厂",
                ModelProdSalesConstants.parseExclusiveSalesForecastPlant("销售预测（厂区深圳厂）"));
        assertEquals("东莞厂",
                ModelProdSalesConstants.parseExclusiveSalesForecastPlant("销售预测（东莞厂）"));
        assertNull(ModelProdSalesConstants.parseExclusiveSalesForecastPlant("销售预测（需填写厂别）"));
        assertNull(ModelProdSalesConstants.parseExclusiveSalesForecastPlant("销售预测（深圳厂/东莞厂）"));
    }

    @Test
    void integrate_putsChineseProjectOntoMatchingPlantSheet() throws Exception {
        ModelProdSalesConstants.usePlantIdsForTest(PLANTS);
        byte[] bundle = buildBundle("深圳厂", "镜头项目A");
        ModelProdSalesLayout.setPeriodAnchor(ANCHOR);
        ModelProdSalesIntegrateResult result =
                new ModelProdSalesIntegrateEngine().integrate(bundle, true, YEARS, false);
        try (Workbook out = ModelProdSalesPoiBootstrap.openWorkbook(result.getWorkbookBytes(), "zh-plant")) {
            Sheet sz = out.getSheet("深圳厂");
            Sheet dg = out.getSheet("东莞厂");
            assertNotNull(sz, "应生成厂别表「深圳厂」");
            assertNotNull(dg, "应生成厂别表「东莞厂」");
            assertTrue(sheetContains(sz, "镜头项目A"), "深圳厂应写入项目号");
            assertFalse(sheetContains(dg, "镜头项目A"), "未命中的东莞厂不应写入该项目");

            int szIdx = out.getSheetIndex("深圳厂");
            int dgIdx = out.getSheetIndex("东莞厂");
            assertTrue(dgIdx >= 0 && szIdx > dgIdx, "页签应按配置顺序：东莞厂在深圳厂之前");

            Sheet project = out.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            assertNotNull(project);
            assertTrue(formulaContains(project, "'深圳厂'!"), "项目表公式应引用中文厂别表");
        }
    }

    private static boolean formulaContains(Sheet sheet, String token) {
        for (int r = 0; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (Cell cell : row) {
                if (cell == null) {
                    continue;
                }
                String f = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
                if (f != null && f.contains(token)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean sheetContains(Sheet sheet, String text) {
        for (int r = 0; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short last = row.getLastCellNum();
            for (int c = 0; c < last; c++) {
                String v = ModelProdSalesCellReader.read(sheet, r, c);
                if (text.equals(v)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static byte[] buildBundle(String salesPlant, String projectNo) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            XSSFSheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            int header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            for (int r = 0; r <= header0; r++) {
                if (sheet.getRow(r) == null) {
                    sheet.createRow(r);
                }
            }
            Row header = sheet.getRow(header0);
            String[] fixed = ModelProdSalesHeaderCatalog.fillFixedHeaders();
            int projectCol = -1;
            int bizCol = -1;
            for (int c = 0; c < fixed.length; c++) {
                header.createCell(c).setCellValue(fixed[c]);
                if ("项目号".equals(fixed[c])) {
                    projectCol = c;
                }
                if ("业务分类".equals(fixed[c])) {
                    bizCol = c;
                }
            }
            int weekCol = fixed.length;
            header.createCell(weekCol).setCellValue("26/11/1");
            String[] cats = ModelProdSalesConstants.activeDateTemplateBizCategories();
            int start = header0 + 1;
            for (int i = 0; i < cats.length; i++) {
                Row row = sheet.createRow(start + i);
                if (projectCol >= 0) {
                    row.createCell(projectCol).setCellValue(projectNo);
                }
                String biz = cats[i];
                if (ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                    biz = "销售预测（" + salesPlant + "）";
                    row.createCell(weekCol).setCellValue(120);
                }
                row.createCell(bizCol).setCellValue(biz);
            }
            wb.write(bos);
            return bos.toByteArray();
        }
    }
}
