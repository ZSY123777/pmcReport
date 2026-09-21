package com.poi.modelprodsales.rollup;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesRollupHeaderValidatorTest {

    private static final YearMonth PERIOD = YearMonth.of(2026, 8);

    @Test
    void requiresProjectSummaryButAllowsMissingSalesSheets() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int headerRow = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            writeHeaders(project, headerRow,
                    ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(PERIOD));

            List<ModelProdSalesRollupHeaderIssues> issues =
                    ModelProdSalesRollupHeaderValidator.validate(wb, "仅项目汇总.xlsx", PERIOD);
            assertTrue(issues.isEmpty(), () -> "unexpected: " + issues);
        }
    }

    @Test
    void missingProjectSummaryIsError() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            wb.createSheet("Sheet1");
            List<ModelProdSalesRollupHeaderIssues> issues =
                    ModelProdSalesRollupHeaderValidator.validate(wb, "无项目.xlsx", PERIOD);
            assertEquals(1, issues.size());
            assertTrue(issues.get(0).getNote().contains("项目汇总"));
        }
    }

    @Test
    void openSalesPcAliasAcceptedAsPo() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int headerRow = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            List<String> headers = new java.util.ArrayList<>(
                    ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(PERIOD));
            for (int i = 0; i < headers.size(); i++) {
                if ("未清销售PO".equals(headers.get(i))) {
                    headers.set(i, "未清销售PC");
                }
            }
            writeHeaders(project, headerRow, headers);

            List<ModelProdSalesRollupHeaderIssues> issues =
                    ModelProdSalesRollupHeaderValidator.validate(wb, "旧PC表头.xlsx", PERIOD);
            assertTrue(issues.isEmpty(), () -> "unexpected: " + issues);
            assertEquals("未清销售PO",
                    ModelProdSalesRollupHeaderValidator.canonicalHeader("未清销售PC"));
        }
    }

    private static void writeHeaders(Sheet sheet, int rowIndex, List<String> headers) {
        Row row = sheet.createRow(rowIndex);
        for (int i = 0; i < headers.size(); i++) {
            row.createCell(i).setCellValue(headers.get(i));
        }
    }
}
