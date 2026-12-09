package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesDatasetBuilder;
import com.poi.modelprodsales.integrate.ModelProdSalesIntegrateLog;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesBundleSourceAdapterTest {

    @Test
    void adaptSynthesizesLegacySheetsFromProdSalesBundle() throws Exception {
        byte[] bundle = buildMinimalBundle();
        List<Integer> years = List.of(2026, 2027);
        byte[] adapted = ModelProdSalesBundleSourceAdapter.adapt(bundle, years);

        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(adapted, "适配结果")) {
            assertNotNull(wb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA));
            assertNotNull(wb.getSheet(ModelProdSalesConstants.SHEET_SALES_FORECAST));
            assertNotNull(wb.getSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER));
            assertNotNull(wb.getSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE));

            Sheet sales = wb.getSheet(ModelProdSalesConstants.SHEET_SALES_FORECAST);
            assertEquals("大机种", sales.getRow(0).getCell(0).getStringCellValue());
            assertEquals("机种-DP/MRP", sales.getRow(0).getCell(1).getStringCellValue());
            assertTrue(sales.getLastRowNum() >= 1);

            Sheet plant = wb.getSheet(ModelProdSalesConstants.SHEET_PLANT_MASTER);
            assertEquals("比例", plant.getRow(0).getCell(4).getStringCellValue());
            assertTrue(plant.getLastRowNum() >= 1);
            assertEquals("1000", plant.getRow(1).getCell(4).getStringCellValue());

            Sheet yield = wb.getSheet(ModelProdSalesConstants.SHEET_YIELD_CYCLE);
            assertEquals("Item", yield.getRow(0).getCell(4).getStringCellValue());
            assertTrue(yield.getLastRowNum() >= 2);

            ModelProdSalesIntegrateLog log = new ModelProdSalesIntegrateLog();
            ModelProdSalesDatasetBuilder.BuildResult built =
                    ModelProdSalesDatasetBuilder.build(wb, years, log);
            assertFalse(built.getRecords().isEmpty());
            assertNotNull(built.getSalesForecastIndex());
            assertFalse(built.getSalesForecastIndex().isEmpty());
            assertNotNull(built.getPlantMasterLayout());
            assertNotNull(built.getYieldCycleLayout());
            assertFalse(built.getPlantIds().isEmpty());

            // 产销数据应保留模板样式与合并区
            Sheet prod = wb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            assertTrue(prod.getNumMergedRegions() > 0, "应保留固定列合并区");
            int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            assertNotNull(prod.getRow(headerRow0));
            assertNotNull(prod.getRow(headerRow0).getCell(0).getCellStyle());
            assertTrue(prod.getRow(headerRow0).getCell(0).getCellStyle().getFillPattern()
                    != org.apache.poi.ss.usermodel.FillPatternType.NO_FILL,
                    "表头应保留填充色");
        }
    }

    @Test
    void adaptAcceptsLegacyHeaderNames() throws Exception {
        byte[] bundle = buildMinimalBundle();
        // 表头仍写旧名：机种-DP/MRP → 机种，业务分类 → 类别
        byte[] renamed;
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(bundle, "改名");
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            Row header = sheet.getRow(ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1);
            for (int c = 0; c < header.getLastCellNum(); c++) {
                String text = header.getCell(c) == null ? null : header.getCell(c).getStringCellValue();
                if ("机种-DP/MRP".equals(text)) {
                    header.getCell(c).setCellValue("机种");
                } else if ("业务分类".equals(text)) {
                    header.getCell(c).setCellValue("类别");
                }
            }
            wb.write(out);
            renamed = out.toByteArray();
        }

        byte[] adapted = ModelProdSalesBundleSourceAdapter.adapt(renamed, List.of(2026, 2027));
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(adapted, "适配结果")) {
            Sheet sales = wb.getSheet(ModelProdSalesConstants.SHEET_SALES_FORECAST);
            assertTrue(sales.getLastRowNum() >= 1, "旧名表头也应解析出销售预测行");
            assertEquals("机种A", sales.getRow(1).getCell(1).getStringCellValue());
        }
    }

    @Test
    void adaptDetectsHeaderShiftedFromConfiguredRow() throws Exception {
        byte[] bundle = buildMinimalBundle();
        // 整张表下移一行，表头不在第 14 行
        byte[] shifted;
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(bundle, "下移");
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            sheet.shiftRows(0, sheet.getLastRowNum(), 1);
            wb.write(out);
            shifted = out.toByteArray();
        }

        byte[] adapted = ModelProdSalesBundleSourceAdapter.adapt(shifted, List.of(2026, 2027));
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(adapted, "适配结果")) {
            Sheet sales = wb.getSheet(ModelProdSalesConstants.SHEET_SALES_FORECAST);
            assertTrue(sales.getLastRowNum() >= 1, "表头下移一行也应解析出销售预测行");
            assertEquals("机种A", sales.getRow(1).getCell(1).getStringCellValue());
        }
    }

    private static byte[] buildMinimalBundle() throws Exception {
        YearMonth ym = YearMonth.of(2026, 7);
        String[][] rows = new String[ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length][];
        String[] cats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES;
        int bizCol = ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
        for (int i = 0; i < cats.length; i++) {
            String[] row = new String[ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length];
            row[2] = "厂区A";
            row[3] = "P001";
            row[5] = "SM";
            row[6] = "平台A";
            row[7] = "大机种A";
            row[8] = "机种A";
            row[9] = "客户A";
            row[10] = "配置A";
            row[17] = "PIC";
            row[bizCol] = cats[i];
            rows[i] = row;
        }
        byte[] styled = ModelProdSalesPersonalDateTemplateSupport.buildStyledFromDataRows(ym, List.of(rows));

        // 在动态列写入：销售预测 / 瓶颈 / 良率 / 厂别勾选
        try (Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(styled, "填数");
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            Sheet sheet = wb.getSheetAt(0);
            int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row header = sheet.getRow(headerRow0);
            int firstDyn = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
            String week = ModelProdSalesLayout.weekHeaderText(2026, 7, 0);
            int weekCol = -1;
            for (int c = firstDyn; c < header.getLastCellNum(); c++) {
                if (week.equals(header.getCell(c).getStringCellValue())) {
                    weekCol = c;
                    break;
                }
            }
            assertTrue(weekCol > 0, "应有近月周列");
            int dataStart = headerRow0 + 1;
            sheet.getRow(dataStart).getCell(ModelProdSalesHeaderCatalog.fillBizCategoryColIndex())
                    .setCellValue("销售预测（1000）");
            // 销售预测
            sheet.getRow(dataStart).createCell(weekCol).setCellValue(40);
            // 瓶颈物料
            sheet.getRow(dataStart + 1).createCell(weekCol).setCellValue(10);
            // Optics良率
            sheet.getRow(dataStart + 2).createCell(weekCol).setCellValue(0.9);
            // Module 良率
            sheet.getRow(dataStart + 3).createCell(weekCol).setCellValue(0.95);
            // Optics 周期
            sheet.getRow(dataStart + 4).createCell(weekCol).setCellValue(2);
            // Optics 投产厂别 (1000)
            sheet.getRow(dataStart + 6).createCell(weekCol).setCellValue(1);
            wb.write(out);
            return out.toByteArray();
        }
    }
}
