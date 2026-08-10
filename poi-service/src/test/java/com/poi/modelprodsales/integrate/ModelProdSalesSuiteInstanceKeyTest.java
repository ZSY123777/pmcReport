package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesSuiteInstanceKeyTest {

    @AfterEach
    void clearWeekFactCache() {
        ModelProdSalesBundleWeekFactIndex.clearCache();
    }

    @Test
    void sameUniqueKeyDifferentSourceRowsStaySeparateSuites() {
        Map<String, String> fields = masterFields("配置同");
        ModelProdSalesRecord a = new ModelProdSalesRecord(
                "大", "机", "客", "配置同", null, 10, null, null, false, fields);
        ModelProdSalesRecord b = new ModelProdSalesRecord(
                "大", "机", "客", "配置同", null, 24, null, null, false, fields);
        assertEquals(a.productUniqueKey(), b.productUniqueKey());
        assertNotEquals(a.suiteInstanceId(), b.suiteInstanceId());

        ModelProdSalesSummarySalesIndex index =
                ModelProdSalesSummarySalesIndex.fromProjectRecords(Arrays.asList(a, b));
        String refA = index.salesWeekAbsRef(a, 13);
        String refB = index.salesWeekAbsRef(b, 13);
        assertTrue(refA != null && refB != null);
        assertNotEquals(refA, refB);
        // 第 1 套销售预测在 Excel 第 4 行；第 2 套在第 12 行
        assertTrue(refA.endsWith("14") || refA.contains("!N4") || refA.matches(".*![A-Z]+4"), refA);
        assertTrue(refB.contains("12") || refB.matches(".*![A-Z]+12"), refB);
    }

    @Test
    void groupBySuiteInstanceKeepsDuplicateProductKeysApart() {
        Map<String, String> fields = masterFields("配置同");
        ModelProdSalesRecord p1000a = new ModelProdSalesRecord(
                "大", "机", "客", "配置同", "1000", 10, null, null, false, fields);
        ModelProdSalesRecord p2000a = new ModelProdSalesRecord(
                "大", "机", "客", "配置同", "2000", 10, null, null, true, fields);
        ModelProdSalesRecord p1000b = new ModelProdSalesRecord(
                "大", "机", "客", "配置同", "1000", 24, null, null, false, fields);

        Map<String, List<ModelProdSalesPlantRollupSheetBuilder.PlantBlockRef>> groups =
                ModelProdSalesPlantRollupSheetBuilder.groupByProductKey(
                        Arrays.asList("1000", "2000"),
                        Arrays.asList(p1000a, p2000a, p1000b));
        assertEquals(2, groups.size());
        assertEquals(2, groups.get(p1000a.suiteInstanceId()).size());
        assertEquals(1, groups.get(p1000b.suiteInstanceId()).size());
    }

    @Test
    void bundleIndexAndWeekFactKeepSameUniqueKeySuitesApart() throws Exception {
        String[] fixed = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS;
        String[] bizCats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES;
        int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int weekCol = fixed.length;
        String weekLabel = "26/7/1";

        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            Row header = sheet.createRow(headerRow0);
            for (int i = 0; i < fixed.length; i++) {
                header.createCell(i).setCellValue(fixed[i]);
            }
            header.createCell(weekCol).setCellValue(weekLabel);

            int setA = headerRow0 + 1;
            int setB = setA + bizCats.length;
            writeSuite(sheet, setA, fixed, bizCats, weekCol, 111);
            writeSuite(sheet, setB, fixed, bizCats, weekCol, 222);

            ModelProdSalesBundleSheetIndex index = ModelProdSalesBundleSheetIndex.build(
                    sheet, Collections.singletonList(Integer.valueOf(2026)));
            assertFalseEmpty(index);

            Map<String, String> fields = masterFields("配置同");
            ModelProdSalesRecord a = new ModelProdSalesRecord(
                    "大机种A", "机种A", "客户A", "配置同", "1000",
                    Integer.valueOf(setA), null, null, false, fields);
            ModelProdSalesRecord b = new ModelProdSalesRecord(
                    "大机种A", "机种A", "客户A", "配置同", "1000",
                    Integer.valueOf(setB), null, null, false, fields);
            assertEquals(a.productUniqueKey(), b.productUniqueKey());

            Integer rowA = index.row0(a, ModelProdSalesBundleSheetIndex.BIZ_SALES);
            Integer rowB = index.row0(b, ModelProdSalesBundleSheetIndex.BIZ_SALES);
            assertNotNull(rowA);
            assertNotNull(rowB);
            assertEquals(Integer.valueOf(setA), rowA);
            assertEquals(Integer.valueOf(setB), rowB);

            // 禁止按唯一键回退到第一套
            ModelProdSalesRecord noSuite = new ModelProdSalesRecord(
                    "大机种A", "机种A", "客户A", "配置同", "1000",
                    null, null, null, false, fields);
            assertEquals(null, index.row0(noSuite, ModelProdSalesBundleSheetIndex.BIZ_SALES));

            ModelProdSalesBundleWeekFactIndex facts = ModelProdSalesBundleWeekFactIndex.of(index);
            String exprA = facts.weekFact(a, ModelProdSalesBundleSheetIndex.BIZ_SALES, weekLabel,
                    ModelProdSalesBundleWeekFactIndex.Kind.QUANTITY);
            String exprB = facts.weekFact(b, ModelProdSalesBundleSheetIndex.BIZ_SALES, weekLabel,
                    ModelProdSalesBundleWeekFactIndex.Kind.QUANTITY);
            assertNotNull(exprA);
            assertNotNull(exprB);
            assertNotEquals(exprA, exprB);
            assertTrue(exprA.contains(String.valueOf(setA + 1)), exprA);
            assertTrue(exprB.contains(String.valueOf(setB + 1)), exprB);
        }
    }

    private static void assertFalseEmpty(ModelProdSalesBundleSheetIndex index) {
        assertNotNull(index);
        assertTrue(!index.isEmpty(), "索引不应为空");
    }

    private static void writeSuite(Sheet sheet, int startRow0, String[] fixed, String[] bizCats,
                                   int weekCol, double salesQty) {
        int bizCol = -1;
        for (int i = 0; i < fixed.length; i++) {
            if ("业务分类".equals(fixed[i])) {
                bizCol = i;
                break;
            }
        }
        for (int i = 0; i < bizCats.length; i++) {
            Row row = sheet.createRow(startRow0 + i);
            row.createCell(indexOf(fixed, "厂区-DP")).setCellValue("厂区A");
            row.createCell(indexOf(fixed, "客户")).setCellValue("客户A");
            row.createCell(indexOf(fixed, "国别")).setCellValue("CN");
            row.createCell(indexOf(fixed, "系列")).setCellValue("S");
            row.createCell(indexOf(fixed, "机种")).setCellValue("机种A");
            row.createCell(indexOf(fixed, "版本")).setCellValue("V1");
            row.createCell(indexOf(fixed, "大机种")).setCellValue("大机种A");
            row.createCell(indexOf(fixed, "项目代码")).setCellValue("P1");
            row.createCell(indexOf(fixed, "配置")).setCellValue("配置同");
            row.createCell(indexOf(fixed, "PIC分类")).setCellValue("PIC");
            row.createCell(bizCol).setCellValue(bizCats[i]);
            if (i == 0) {
                row.createCell(weekCol).setCellValue(salesQty);
            }
        }
    }

    private static int indexOf(String[] headers, String name) {
        for (int i = 0; i < headers.length; i++) {
            if (name.equals(headers[i])) {
                return i;
            }
        }
        throw new IllegalArgumentException(name);
    }

    private static Map<String, String> masterFields(String config) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("厂区-DP", "厂区A");
        m.put("客户", "客户A");
        m.put("国别", "CN");
        m.put("系列", "S");
        m.put("机种", "机种A");
        m.put("版本", "V1");
        m.put("项目代码", "P1");
        m.put("配置", config);
        m.put("PIC分类", "PIC");
        return m;
    }
}
