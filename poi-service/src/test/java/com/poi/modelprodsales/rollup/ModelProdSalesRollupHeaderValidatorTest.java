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
    void inferPeriodFromHeaders_allWeekSheet_returnsNull() {
        // 全周表没有远月列，不能从周窗反推目标月
        List<String> headers = new java.util.ArrayList<>();
        headers.add("部门");
        YearMonth cursor = YearMonth.of(2027, 2);
        for (int i = 0; i < 24; i++) {
            YearMonth ym = cursor.plusMonths(i);
            headers.add(com.poi.modelprodsales.integrate.ModelProdSalesLayout.weekHeaderText(
                    ym.getYear(), ym.getMonthValue(), 0));
        }
        assertEquals(null, ModelProdSalesRollupHeaderValidator.inferPeriodFromHeaders(headers));
    }

    @Test
    void parseMonthHeader_rejectsDateLikeStrings() {
        assertEquals(null, ModelProdSalesRollupHeaderValidator.parseMonthHeader("2027-01-01"));
        assertEquals(YearMonth.of(2027, 2), ModelProdSalesRollupHeaderValidator.parseMonthHeader("2027-02"));
    }

    @Test
    void sameVersionYear_fixedHeadersPassAcrossMonths() throws Exception {
        // 年窗固定：同年 10 月与 12 月项目标准表头相同，不再因「月滚动」互斥
        YearMonth selected = YearMonth.of(2026, 12);
        YearMonth filePeriod = YearMonth.of(2026, 10);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int headerRow = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            java.util.ArrayList<String> headers = new java.util.ArrayList<>();
            headers.addAll(java.util.Arrays.asList(
                    com.poi.modelprodsales.ModelProdSalesHeaderCatalog.fillFixedHeaders()));
            headers.addAll(ModelProdSalesRollupHeaderValidator.expectedProjectHistoryWeekLabels(filePeriod));
            headers.addAll(ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(filePeriod)
                    .subList(com.poi.modelprodsales.ModelProdSalesHeaderCatalog.fillFixedHeaders().length,
                            ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(filePeriod).size()));
            writeHeaders(project, headerRow, headers);
            ModelProdSalesRollupHeaderValidator.ValidateResult vr =
                    ModelProdSalesRollupHeaderValidator.validateDetailed(wb, "产销_自动.xlsx", selected);
            assertTrue(vr.issues.isEmpty(), () -> "unexpected: " + vr.issues);
            assertEquals(null, vr.suggestedPeriod, "全周表不再反推目标月");
        }
    }

    @Test
    void wrongVersionYear_allWeekSheet_noGuessedPeriod() throws Exception {
        YearMonth selected = YearMonth.of(2027, 2);
        YearMonth filePeriod = YearMonth.of(2025, 10);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int headerRow = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            writeHeaders(project, headerRow,
                    ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(filePeriod));
            ModelProdSalesRollupHeaderValidator.ValidateResult projectOnly =
                    ModelProdSalesRollupHeaderValidator.validateDetailed(wb, "产销_自动.xlsx", selected);
            assertTrue(projectOnly.issues.isEmpty(), () -> "项目表头不拦: " + projectOnly.issues);
            Sheet plant = wb.createSheet("1000");
            writeHeaders(plant, com.poi.modelprodsales.integrate.ModelProdSalesLayout.rowHeader() - 1,
                    java.util.List.of("部门"));
            ModelProdSalesRollupHeaderValidator.ValidateResult vr =
                    ModelProdSalesRollupHeaderValidator.validateDetailed(wb, "产销_自动.xlsx", selected);
            assertTrue(!vr.issues.isEmpty());
            assertEquals(null, vr.suggestedPeriod, "全周表不再反推目标月");
            String msg = new ModelProdSalesRollupHeaderException(
                    vr.issues, selected, null).getMessage();
            assertTrue(msg.contains("该文件的表头不对"), msg);
            assertTrue(msg.contains("2027年2月版本"), msg);
            assertTrue(msg.contains("1000"), msg);
            assertTrue(!msg.contains("项目："), msg);
        }
    }

    @Test
    void febAllWeekFile_doesNotSuggestPeriodAgainstJan() throws Exception {
        YearMonth jan = YearMonth.of(2027, 1);
        YearMonth feb = YearMonth.of(2027, 2);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int headerRow = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            java.util.ArrayList<String> headers = new java.util.ArrayList<>();
            headers.addAll(java.util.Arrays.asList(
                    com.poi.modelprodsales.ModelProdSalesHeaderCatalog.fillFixedHeaders()));
            for (int w = 0; w < 4; w++) {
                headers.add(ModelProdSalesLayout.weekHeaderText(2027, 1, w));
            }
            headers.addAll(ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(feb)
                    .subList(com.poi.modelprodsales.ModelProdSalesHeaderCatalog.fillFixedHeaders().length,
                            ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(feb).size()));
            writeHeaders(project, headerRow, headers);

            ModelProdSalesRollupHeaderValidator.ValidateResult vr =
                    ModelProdSalesRollupHeaderValidator.validateDetailed(wb, "产销_公式_2月.xlsx", jan);
            assertEquals(null, vr.suggestedPeriod, "全周表不反推，由用户所选目标月为准");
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
    void sourcesAligned_sameHeadersPass_differentFail() throws Exception {
        YearMonth jan = YearMonth.of(2027, 1);
        try (XSSFWorkbook a = new XSSFWorkbook(); XSSFWorkbook b = new XSSFWorkbook();
             XSSFWorkbook c = new XSSFWorkbook()) {
            writeHeaders(a.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME),
                    ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1,
                    ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(jan));
            writeHeaders(b.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME),
                    ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1,
                    ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(jan));
            java.util.ArrayList<String> drifted = new java.util.ArrayList<>(
                    ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(jan));
            drifted.add("乱改列");
            writeHeaders(c.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME),
                    ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1, drifted);

            assertTrue(ModelProdSalesRollupHeaderValidator.validateSourcesAligned(
                    java.util.Arrays.asList("a.xlsx", "b.xlsx"),
                    java.util.Arrays.asList(a, b)).isEmpty());
            List<ModelProdSalesRollupHeaderIssues> bad =
                    ModelProdSalesRollupHeaderValidator.validateSourcesAligned(
                            java.util.Arrays.asList("a.xlsx", "c.xlsx"),
                            java.util.Arrays.asList(a, c));
            assertTrue(!bad.isEmpty());
            assertTrue(bad.get(0).getNote().contains("表头不一致"), bad.get(0).getNote());
        }
    }

    @Test
    void fixedYearWindow_februaryAcceptsPlantAndProject2026_2027() throws Exception {
        YearMonth feb = YearMonth.of(2027, 2);
        assertEquals(YearMonth.of(2027, 1),
                ModelProdSalesRollupHeaderValidator.fixedProjectHeaderAnchor(feb));
        assertEquals(java.util.List.of(2026, 2027),
                com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(feb));
        assertEquals(java.util.List.of(2026, 2027, 2028),
                com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport.projectWeekYears(feb));
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int projectHeader = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            java.util.ArrayList<String> projectHeaders = new java.util.ArrayList<>();
            projectHeaders.addAll(java.util.Arrays.asList(
                    com.poi.modelprodsales.ModelProdSalesHeaderCatalog.fillFixedHeaders()));
            projectHeaders.addAll(
                    ModelProdSalesRollupHeaderValidator.expectedProjectHistoryWeekLabels(feb));
            projectHeaders.addAll(
                    ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(feb).subList(
                            com.poi.modelprodsales.ModelProdSalesHeaderCatalog.fillFixedHeaders().length,
                            ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(feb).size()));
            writeHeaders(project, projectHeader, projectHeaders);
            assertTrue(projectHeaders.contains(
                    ModelProdSalesLayout.weekHeaderText(2028, 12, 3)));
            assertTrue(!ModelProdSalesRollupHeaderValidator.expectedPlantHeaders(feb).contains(
                    ModelProdSalesLayout.weekHeaderText(2028, 1, 0)));
            assertTrue(!ModelProdSalesRollupHeaderValidator.expectedPlantHeaders(feb).contains(
                    ModelProdSalesLayout.monthHeaderText(2028, 1)));

            Sheet plant = wb.createSheet("1000");
            writeHeaders(plant, ModelProdSalesLayout.rowHeader() - 1,
                    ModelProdSalesRollupHeaderValidator.expectedPlantHeaders(feb));

            List<ModelProdSalesRollupHeaderIssues> issues =
                    ModelProdSalesRollupHeaderValidator.validate(wb, "产销_公式_2月.xlsx", feb);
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

    @Test
    void emptyPlantHeaderRowReportsSheetAndRow() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            writeHeaders(project, ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1,
                    ModelProdSalesRollupHeaderValidator.expectedProjectActiveHeaders(PERIOD));
            wb.createSheet("1000"); // 正式表头行空

            List<ModelProdSalesRollupHeaderIssues> issues =
                    ModelProdSalesRollupHeaderValidator.validate(wb, "拆分后.xlsx", PERIOD);
            assertEquals(1, issues.size());
            assertEquals("1000", issues.get(0).getSheetName());
            assertTrue(issues.get(0).getNote().contains("没有可用的表头"), issues.get(0).getNote());
            String msg = new ModelProdSalesRollupHeaderException(issues, PERIOD, null).getMessage();
            assertTrue(msg.contains("1000"), msg);
            assertTrue(msg.contains("没有可用的表头") || msg.contains("找不到可用的表头"), msg);
        }
    }

    private static void writeHeaders(Sheet sheet, int rowIndex, List<String> headers) {
        Row row = sheet.createRow(rowIndex);
        for (int i = 0; i < headers.size(); i++) {
            row.createCell(i).setCellValue(headers.get(i));
        }
    }
}
