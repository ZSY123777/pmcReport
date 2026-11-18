package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 销售预测括号厂别即使无投产厂别比例，也要在该厂出套。
 */
class ModelProdSalesBundleDrivenSalesPlantSuiteTest {

    @Test
    void salesForecastPlant_createsPlantSuite_evenWithoutRatioRows() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            int header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            String[] fixed = ModelProdSalesHeaderCatalog.fillFixedHeaders();
            Row header = sheet.createRow(header0);
            for (int c = 0; c < fixed.length; c++) {
                header.createCell(c).setCellValue(fixed[c]);
            }
            int weekCol = fixed.length;
            header.createCell(weekCol).setCellValue("26/11/1");

            int bizCol = -1;
            int majorCol = -1;
            int modelCol = -1;
            int customerCol = -1;
            int configCol = -1;
            for (int i = 0; i < fixed.length; i++) {
                if ("业务分类".equals(fixed[i])) {
                    bizCol = i;
                } else if ("大机种".equals(fixed[i]) || "机种".equals(fixed[i])) {
                    majorCol = i;
                } else if ("机种-DP/MRP".equals(fixed[i])) {
                    modelCol = i;
                } else if ("客户".equals(fixed[i])) {
                    customerCol = i;
                } else if ("配置".equals(fixed[i])) {
                    configCol = i;
                }
            }
            assertTrue(bizCol >= 0 && modelCol >= 0);

            String[] cats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES;
            int start = header0 + 1;
            for (int i = 0; i < cats.length; i++) {
                Row row = sheet.createRow(start + i);
                if (majorCol >= 0) {
                    row.createCell(majorCol).setCellValue("M1");
                }
                row.createCell(modelCol).setCellValue("DP1");
                if (customerCol >= 0) {
                    row.createCell(customerCol).setCellValue("C1");
                }
                if (configCol >= 0) {
                    row.createCell(configCol).setCellValue("CFG");
                }
                String biz = cats[i];
                if (ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                    biz = "销售预测（1000）";
                }
                row.createCell(bizCol).setCellValue(biz);
                // 仅给 2000 投产厂别比例写值；1000 比例为空
                if (biz != null && biz.contains("投产厂别") && biz.contains("2000")) {
                    row.createCell(weekCol).setCellValue(0.5);
                }
                if ("销售预测（1000）".equals(biz) || "瓶颈物料".equals(biz)) {
                    row.createCell(weekCol).setCellValue(1000);
                }
            }

            ModelProdSalesBundleDrivenSupport.Result result =
                    ModelProdSalesBundleDrivenSupport.build(sheet, Arrays.asList(2026));
            assertTrue(result.getPlantIds().contains("1000"), "销售预测括号 1000 应出厂: " + result.getPlantIds());
            assertTrue(result.getPlantIds().contains("2000"), "投产比例 2000 应出厂: " + result.getPlantIds());

            boolean has1000 = false;
            boolean has2000 = false;
            for (ModelProdSalesRecord r : result.getRecords()) {
                if ("1000".equals(r.getRatio())) {
                    has1000 = true;
                    assertEquals("1000", r.getSalesPlantId());
                }
                if ("2000".equals(r.getRatio())) {
                    has2000 = true;
                }
            }
            assertTrue(has1000, "应有产销1000 套");
            assertTrue(has2000, "应有产销2000 套");
        }
    }

    @Test
    void identicalProjectSuites_eachKeepAPlantBlock() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            int header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            String[] fixed = ModelProdSalesHeaderCatalog.fillFixedHeaders();
            Row header = sheet.createRow(header0);
            for (int c = 0; c < fixed.length; c++) {
                header.createCell(c).setCellValue(fixed[c]);
            }
            int weekCol = fixed.length;
            header.createCell(weekCol).setCellValue("26/11/1");
            int bizCol = -1;
            int modelCol = -1;
            int customerCol = -1;
            int configCol = -1;
            for (int i = 0; i < fixed.length; i++) {
                if ("业务分类".equals(fixed[i])) {
                    bizCol = i;
                } else if ("机种-DP/MRP".equals(fixed[i])) {
                    modelCol = i;
                } else if ("客户".equals(fixed[i])) {
                    customerCol = i;
                } else if ("配置".equals(fixed[i])) {
                    configCol = i;
                }
            }
            String[] cats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES;
            for (int suite = 0; suite < 2; suite++) {
                int start = header0 + 1 + suite * cats.length;
                for (int i = 0; i < cats.length; i++) {
                    Row row = sheet.createRow(start + i);
                    row.createCell(modelCol).setCellValue("DP1");
                    if (customerCol >= 0) {
                        row.createCell(customerCol).setCellValue("C1");
                    }
                    if (configCol >= 0) {
                        row.createCell(configCol).setCellValue("CFG");
                    }
                    String biz = cats[i];
                    if (ModelProdSalesConstants.isSalesForecastBizCategory(biz)) {
                        biz = "销售预测（1000）";
                    }
                    row.createCell(bizCol).setCellValue(biz);
                    if ("销售预测（1000）".equals(biz)) {
                        row.createCell(weekCol).setCellValue(1000);
                    }
                }
            }

            ModelProdSalesBundleDrivenSupport.Result result =
                    ModelProdSalesBundleDrivenSupport.build(sheet, Arrays.asList(2026));
            assertEquals(2, result.getProjectRecords().size(), "两套相同项目信息都要留下");
            int plant1000 = 0;
            for (ModelProdSalesRecord r : result.getRecords()) {
                if ("1000".equals(r.getRatio())) {
                    plant1000++;
                }
            }
            assertEquals(2, plant1000, "厂别 1000 应有两套");
            assertTrue(!result.getRecords().get(0).suiteInstanceId()
                    .equals(result.getRecords().get(1).suiteInstanceId()));
        }
    }
}
