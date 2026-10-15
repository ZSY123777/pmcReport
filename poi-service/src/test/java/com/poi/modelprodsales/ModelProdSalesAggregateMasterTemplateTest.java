package com.poi.modelprodsales;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesAggregateMasterTemplateTest {

    @Test
    void aggregateMasterRowsKeepsSameKeyAsSeparateSuites() throws Exception {
        // 全部主数据列为唯一键；同键也不合并，两套都进模板
        Map<String, String> older = masterRow("厂区A", "客户A", "机种A", "配置同", "PIC同");
        Map<String, String> newer = masterRow("厂区A", "客户A", "机种A", "配置同", "PIC同");
        Map<String, String> other = masterRow("厂区B", "客户B", "机种B", "配置B", "PICB");

        List<Map<String, String>> aggregated = List.of(older, other, newer);
        assertEquals(3, aggregated.size());
        assertEquals(
                ModelProdSalesPersonalDateTemplateSupport.masterProductKey(older),
                ModelProdSalesPersonalDateTemplateSupport.masterProductKey(newer));

        byte[] pcs = minimalPcs("P1", "大机种X");
        byte[] out = ModelProdSalesPersonalDateTemplateSupport.buildDateTemplateFromMasterRows(
                aggregated, pcs, null, YearMonth.of(2026, 8)).getBytes();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(out))) {
            Sheet sheet = wb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            int configCol = -1;
            Row header = sheet.getRow(headerRow0);
            for (int c = 0; c < header.getLastCellNum(); c++) {
                if ("配置".equals(header.getCell(c).getStringCellValue())) {
                    configCol = c;
                    break;
                }
            }
            assertTrue(configCol >= 0);
            int setSize = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length;
            List<String> configs = new ArrayList<>();
            for (int r = headerRow0 + 1; r <= sheet.getLastRowNum(); r += setSize) {
                configs.add(sheet.getRow(r).getCell(configCol).getStringCellValue());
            }
            assertEquals(3, configs.size());
            assertEquals(2, configs.stream().filter(c -> "配置同".equals(c)).count());
            assertTrue(configs.contains("配置B"));
        }
    }

    @Test
    void productUniqueKeyIncludesAllMasterColumns() {
        Map<String, String> a = masterRow("厂区A", "客户A", "机种A", "配置1", "PIC1");
        Map<String, String> b = masterRow("厂区A", "客户A", "机种A", "配置2", "PIC1");
        assertTrue(!ModelProdSalesPersonalDateTemplateSupport.masterProductKey(a)
                .equals(ModelProdSalesPersonalDateTemplateSupport.masterProductKey(b)));
    }

    private static Map<String, String> masterRow(String plant, String customer, String model,
                                                 String config, String pic) {
        Map<String, String> m = new LinkedHashMap<>();
        for (String h : ModelProdSalesConstants.MASTER_DATA_HEADERS) {
            m.put(h, "");
        }
        m.put("量产PC", plant);
        m.put("客户", customer);
        m.put("机种-DP/MRP", model);
        m.put("配置", config);
        m.put("PIC版本", pic);
        m.put("项目号", "P1");
        return m;
    }

    private static byte[] minimalPcs(String projectNo, String desc) throws Exception {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("PCS_DP_DETAIL");
            Row h = sheet.createRow(0);
            h.createCell(0).setCellValue("项目号");
            h.createCell(1).setCellValue("项目描述");
            h.createCell(2).setCellValue("模块类型");
            h.createCell(3).setCellValue("光源类型");
            Row r = sheet.createRow(1);
            r.createCell(0).setCellValue(projectNo);
            r.createCell(1).setCellValue(desc);
            r.createCell(2).setCellValue("SM");
            r.createCell(3).setCellValue("平台A");
            wb.write(bos);
            return bos.toByteArray();
        }
    }
}
