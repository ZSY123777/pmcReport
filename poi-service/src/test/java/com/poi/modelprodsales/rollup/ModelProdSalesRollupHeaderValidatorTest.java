package com.poi.modelprodsales.rollup;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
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
    void hiddenSummaryWithPlantHeadersIsAccepted() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int projectHeader = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            writeHeaders(project, projectHeader,
                    ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(PERIOD));
            Sheet summary = wb.createSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME);
            writeHeaders(summary, ModelProdSalesLayout.rowHeader() - 1,
                    ModelProdSalesRollupHeaderValidator.expectedPlantHeaders(PERIOD));
            wb.setSheetHidden(wb.getSheetIndex(summary), true);

            List<ModelProdSalesRollupHeaderIssues> issues =
                    ModelProdSalesRollupHeaderValidator.validate(wb, "带隐藏汇总.xlsx", PERIOD);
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
            assertTrue(issues.get(0).getNote().contains("项目"));
        }
    }

    @Test
    void inferPeriodFromHeaders_usesFirstFarMonthMinus3() {
        // 远月从锚点+3 起：首个远月 2027-01 → 版本月 2026-10
        List<String> headers = List.of(
                "部门", "客户",
                "26/1/1", "26/1/8", "26/1/15", "26/1/22", // 历史周，不可当成版本月
                "26/10/1", "26/10/8", "26/10/15", "26/10/22",
                "26/11/1", "26/11/8", "26/11/15", "26/11/22",
                "26/12/1", "26/12/8", "26/12/15", "26/12/22",
                "2027-01", "2027-02");
        YearMonth inferred = ModelProdSalesRollupHeaderValidator.inferPeriodFromHeaders(headers);
        assertEquals(YearMonth.of(2026, 10), inferred);
    }

    @Test
    void inferPeriodFromHeaders_allWeekWindow_lastMonthMinus23() {
        List<String> headers = new java.util.ArrayList<>();
        headers.add("部门");
        for (int m = 1; m <= 6; m++) {
            headers.add(com.poi.modelprodsales.integrate.ModelProdSalesLayout.weekHeaderText(2026, m, 0));
        }
        YearMonth cursor = YearMonth.of(2026, 8);
        for (int i = 0; i < 24; i++) {
            YearMonth ym = cursor.plusMonths(i);
            headers.add(com.poi.modelprodsales.integrate.ModelProdSalesLayout.weekHeaderText(
                    ym.getYear(), ym.getMonthValue(), 0));
        }
        YearMonth inferred = ModelProdSalesRollupHeaderValidator.inferPeriodFromHeaders(headers);
        assertEquals(YearMonth.of(2026, 8), inferred);
    }

    @Test
    void wrongMonthMessage_suggestsInferredPeriod() throws Exception {
        YearMonth selected = YearMonth.of(2026, 12);
        YearMonth filePeriod = YearMonth.of(2026, 10);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int headerRow = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            writeHeaders(project, headerRow,
                    ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(filePeriod));
            ModelProdSalesRollupHeaderValidator.ValidateResult vr =
                    ModelProdSalesRollupHeaderValidator.validateDetailed(wb, "产销_自动.xlsx", selected);
            assertTrue(!vr.issues.isEmpty());
            assertEquals(filePeriod, vr.suggestedPeriod);
            String msg = new ModelProdSalesRollupHeaderException(
                    vr.issues, selected, vr.suggestedPeriod).getMessage();
            assertTrue(msg.contains("目标月选错了"), msg);
            assertTrue(msg.contains("2026年12月版本"), msg);
            assertTrue(msg.contains("2026年10月版本"), msg);
            assertTrue(!msg.contains("缺了这些表头列"), msg);
        }
    }

    @Test
    void legacyFarMonthProjectHeadersAcceptedForSamePeriod() throws Exception {
        // 旧「项目」：近周 + 远月；新口径要 24 个月全周。同月版本汇总不得误杀。
        YearMonth period = YearMonth.of(2026, 10);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME_LEGACY);
            int headerRow = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            List<String> headers = new java.util.ArrayList<>();
            headers.addAll(java.util.Arrays.asList(
                    com.poi.modelprodsales.ModelProdSalesHeaderCatalog.fillFixedHeaders()));
            // 历史+当年周（含锚点月）
            for (int m = 1; m <= 12; m++) {
                for (int w = 0; w < 4; w++) {
                    headers.add(com.poi.modelprodsales.integrate.ModelProdSalesLayout
                            .weekHeaderText(2026, m, w));
                }
            }
            // 旧远月：2027-01 .. 2028-09
            YearMonth far = YearMonth.of(2027, 1);
            for (int i = 0; i < 21; i++) {
                YearMonth ym = far.plusMonths(i);
                headers.add(com.poi.modelprodsales.integrate.ModelProdSalesLayout
                        .monthHeaderText(ym.getYear(), ym.getMonthValue()));
            }
            writeHeaders(project, headerRow, headers);

            List<ModelProdSalesRollupHeaderIssues> issues =
                    ModelProdSalesRollupHeaderValidator.validate(wb, "产销_确认_旧远月.xlsx", period);
            assertTrue(issues.isEmpty(), () -> "unexpected: " + issues);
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
