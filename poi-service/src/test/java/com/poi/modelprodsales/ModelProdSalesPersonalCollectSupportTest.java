package com.poi.modelprodsales;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesPersonalCollectSupportTest {

    @Test
    void periodLabels() {
        YearMonth ym = YearMonth.of(2026, 7);
        assertEquals("2026-07", ModelProdSalesPersonalCollectSupport.periodKey(ym));
        assertEquals("2026年7月版本", ModelProdSalesPersonalCollectSupport.periodVersionLabel(ym));
        assertEquals("7月集成.xlsx", ModelProdSalesPersonalCollectSupport.periodBundleFileName(ym));
    }

    @Test
    void extract_ignoresExpiredHistoryWeekHeaders() throws Exception {
        YearMonth ym = YearMonth.of(2026, 7);
        ModelProdSalesPersonalDateTemplateSupport.DateCols cols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(ym);
        // 旧口径：往前 12 月历史（含 25/7…）+ 近窗 + 远月
        List<String> oldHeaders = new java.util.ArrayList<>();
        oldHeaders.addAll(java.util.Arrays.asList(ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS));
        for (int i = 12; i >= 1; i--) {
            YearMonth hist = ym.minusMonths(i);
            for (int w = 0; w < 4; w++) {
                oldHeaders.add(com.poi.modelprodsales.integrate.ModelProdSalesLayout.weekHeaderText(
                        hist.getYear(), hist.getMonthValue(), w));
            }
        }
        for (YearMonth near : cols.weekOnly) {
            for (int w = 0; w < 4; w++) {
                oldHeaders.add(com.poi.modelprodsales.integrate.ModelProdSalesLayout.weekHeaderText(
                        near.getYear(), near.getMonthValue(), w));
            }
        }
        for (YearMonth far : cols.monthOnly) {
            oldHeaders.add(com.poi.modelprodsales.integrate.ModelProdSalesLayout.monthHeaderText(
                    far.getYear(), far.getMonthValue()));
        }
        byte[] bytes = buildWorkbook(ModelProdSalesConstants.SHEET_PROD_SALES_DATA, oldHeaders);
        ModelProdSalesPersonalCollectSupport.ExtractResult r =
                ModelProdSalesPersonalCollectSupport.extractAndValidate(bytes, ym);
        assertTrue(r.headerOk(), () -> String.join("; ", r.headerIssues));
    }

    @Test
    void stripHistoryWeekHeaders_dropsBeforeAnchor() {
        YearMonth anchor = YearMonth.of(2026, 7);
        List<String> actual = List.of(
                "量产PC", "客户",
                "25/7/1", "26/6/22", "26/7/1", "Oct-26");
        List<String> stripped = ModelProdSalesPersonalCollectSupport.stripHistoryWeekHeaders(
                actual, anchor, 2);
        assertEquals(List.of("量产PC", "客户", "26/7/1", "Oct-26"), stripped);
    }

    @Test
    void extract_acceptsSameHeadersInDifferentColumnOrder() throws Exception {
        YearMonth ym = YearMonth.of(2026, 7);
        ModelProdSalesPersonalDateTemplateSupport.DateCols cols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(ym);
        List<String> labels = new java.util.ArrayList<>(cols.expectedActiveHeaderLabels());
        // 打乱近窗/远月顺序，固定列保持但中间插入无关历史周
        List<String> shuffled = new java.util.ArrayList<>();
        shuffled.addAll(labels.subList(0, cols.fixedCount));
        shuffled.add("25/7/1");
        shuffled.add("25/7/8");
        List<String> period = new java.util.ArrayList<>(labels.subList(cols.fixedCount, labels.size()));
        java.util.Collections.reverse(period);
        shuffled.addAll(period);
        byte[] bytes = buildWorkbook(ModelProdSalesConstants.SHEET_PROD_SALES_DATA, shuffled);
        ModelProdSalesPersonalCollectSupport.ExtractResult r =
                ModelProdSalesPersonalCollectSupport.extractAndValidate(bytes, ym);
        assertTrue(r.headerOk(), () -> String.join("; ", r.headerIssues));
    }

    @Test
    void diffHeadersByPresence_onlyReportsMissingLabels() {
        List<String> issues = ModelProdSalesPersonalCollectSupport.diffHeadersByPresence(
                List.of("量产PC", "26/7/1", "Oct-26"),
                List.of("Oct-26", "额外列", "量产PC", "26/7/1"));
        assertTrue(issues.isEmpty());
        issues = ModelProdSalesPersonalCollectSupport.diffHeadersByPresence(
                List.of("量产PC", "26/7/1"),
                List.of("量产PC"));
        assertEquals(1, issues.size());
        assertTrue(issues.get(0).contains("26/7/1"));
        assertFalse(issues.get(0).contains("列 "));
    }

    @Test
    void diffHeadersByPresence_acceptsFormerNameAndWeekSpelling() {
        java.util.Map<String, java.util.Map<String, String>> scopes =
                new java.util.LinkedHashMap<String, java.util.Map<String, String>>();
        java.util.Map<String, String> fill = new java.util.LinkedHashMap<String, String>();
        fill.put("大机种", "小机种");
        scopes.put("fill", fill);
        ModelProdSalesHeaderNames.installScopes(scopes);
        try {
            List<String> issues = ModelProdSalesPersonalCollectSupport.diffHeadersByPresence(
                    List.of("小机种", "26/12/1"),
                    List.of("大机种", "2026/12/1"));
            assertTrue(issues.isEmpty(), () -> String.join("; ", issues));
        } finally {
            ModelProdSalesHeaderNames.installScopes(java.util.Collections.emptyMap());
        }
    }

    @Test
    void stack_mapsByHeaderLabel_whenHistoryLayoutDiffers() throws Exception {
        YearMonth ym = YearMonth.of(2026, 7);
        ModelProdSalesPersonalDateTemplateSupport.DateCols newCols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(ym);
        // 旧口径表头：往前 12 月历史 + 近窗 + 远月（列位与新年内历史不同）
        List<String> oldHeaders = new java.util.ArrayList<>();
        oldHeaders.addAll(java.util.Arrays.asList(ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS));
        for (int i = 12; i >= 1; i--) {
            YearMonth hist = ym.minusMonths(i);
            for (int w = 0; w < 4; w++) {
                oldHeaders.add(com.poi.modelprodsales.integrate.ModelProdSalesLayout.weekHeaderText(
                        hist.getYear(), hist.getMonthValue(), w));
            }
        }
        int near0 = oldHeaders.size();
        for (YearMonth near : newCols.weekOnly) {
            for (int w = 0; w < 4; w++) {
                oldHeaders.add(com.poi.modelprodsales.integrate.ModelProdSalesLayout.weekHeaderText(
                        near.getYear(), near.getMonthValue(), w));
            }
        }
        int octMi = newCols.weekOnly.indexOf(YearMonth.of(2026, 10));
        assertTrue(octMi >= 0);
        int octIdx = near0 + octMi * 4;

        String[] row = new String[oldHeaders.size()];
        java.util.Arrays.fill(row, "");
        row[0] = "1000";
        row[indexOfFixed("业务分类")] = "销售预测";
        row[near0] = "4000"; // 26/7/1
        row[octIdx] = "8000"; // 26/10/1
        // 历史区某列（旧 25/7/1）塞干扰值，按列位叠加会污染近窗
        row[ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length] = "999";

        byte[] src = buildWorkbookWithFullRow(oldHeaders, row);
        byte[] stacked = ModelProdSalesPersonalCollectSupport.stackPeriodFiles(List.of(src), ym).bytes;
        try (Workbook wb = new XSSFWorkbook(new java.io.ByteArrayInputStream(stacked))) {
            Sheet sheet = wb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            int hr = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            int dataR = hr + 1;
            assertEquals("4000", cell(sheet, dataR, newCols.weekCol(0, 0)));
            assertEquals("8000", cell(sheet, dataR, newCols.weekCol(octMi, 0)));
            // 新年内历史首列是 26/1/1，不应被旧历史首列 999 按位污染
            assertEquals("", cell(sheet, dataR, newCols.historyWeekCol(0, 0)));
        }
    }

    private static int indexOfFixed(String name) {
        String[] fixed = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS;
        for (int i = 0; i < fixed.length; i++) {
            if (name.equals(fixed[i])) {
                return i;
            }
        }
        return -1;
    }

    private static String cell(Sheet sheet, int r, int c) {
        Row row = sheet.getRow(r);
        if (row == null || row.getCell(c) == null) {
            return "";
        }
        org.apache.poi.ss.usermodel.Cell cell = row.getCell(c);
        if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING) {
            return cell.getStringCellValue();
        }
        if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
            return String.valueOf((long) cell.getNumericCellValue());
        }
        return "";
    }

    private static byte[] buildWorkbookWithFullRow(List<String> headers, String[] dataRow) throws Exception {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            int headerIdx = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row h = sheet.createRow(headerIdx);
            for (int i = 0; i < headers.size(); i++) {
                h.createCell(i).setCellValue(headers.get(i));
            }
            Row data = sheet.createRow(headerIdx + 1);
            for (int i = 0; i < dataRow.length; i++) {
                if (dataRow[i] != null && !dataRow[i].isEmpty()) {
                    data.createCell(i).setCellValue(dataRow[i]);
                }
            }
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    @Test
    void extract_usesFirstSheet_ignoresSheetName_andReportsHeaderIssues() throws Exception {
        YearMonth ym = YearMonth.of(2026, 7);
        // Sheet 名任意，只要是第一个
        byte[] bad = buildWorkbook("随便起名", List.of("量产PC", "客户", "乱序列"));
        ModelProdSalesPersonalCollectSupport.ExtractResult r =
                ModelProdSalesPersonalCollectSupport.extractAndValidate(bad, ym);
        assertFalse(r.headerOk());
        assertFalse(r.headerIssues.isEmpty());
        assertNull(r.suggestedPeriod);
        assertTrue(ModelProdSalesPersonalCollectSupport.formatHeaderMismatchMessage(ym, null)
                .startsWith("该文件的表头不对"));
    }

    @Test
    void extract_wrongPeriod_suggestsInferredMonth() throws Exception {
        YearMonth filePeriod = YearMonth.of(2026, 10);
        YearMonth selected = YearMonth.of(2026, 11);
        ModelProdSalesPersonalDateTemplateSupport.DateCols cols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(filePeriod);
        byte[] bytes = buildWorkbook("Sheet1", cols.expectedActiveHeaderLabels());
        ModelProdSalesPersonalCollectSupport.ExtractResult r =
                ModelProdSalesPersonalCollectSupport.extractAndValidate(bytes, selected);
        assertFalse(r.headerOk());
        assertEquals(filePeriod, r.suggestedPeriod);
        String msg = ModelProdSalesPersonalCollectSupport.formatHeaderMismatchMessage(
                selected, r.suggestedPeriod);
        assertTrue(msg.contains("目标月选错了"), msg);
        assertTrue(msg.contains("2026年10月版本"), msg);
        assertFalse(msg.contains("缺列"), msg);
    }

    @Test
    void extract_acceptsNonStandardSheetNameWhenHeadersOk() throws Exception {
        YearMonth ym = YearMonth.of(2026, 7);
        ModelProdSalesPersonalDateTemplateSupport.DateCols cols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(ym);
        byte[] bytes = buildWorkbook("Sheet1", cols.expectedActiveHeaderLabels());
        ModelProdSalesPersonalCollectSupport.ExtractResult r =
                ModelProdSalesPersonalCollectSupport.extractAndValidate(bytes, ym);
        assertTrue(r.headerOk(), () -> String.join("; ", r.headerIssues));
    }

    @Test
    void stack_appendsDataRows() throws Exception {
        YearMonth ym = YearMonth.of(2026, 7);
        ModelProdSalesPersonalDateTemplateSupport.DateCols cols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(ym);
        List<String> headers = cols.expectedHeaderLabels();
        byte[] a = buildWorkbookWithHeaderRow(headers, "A1");
        byte[] b = buildWorkbookWithHeaderRow(headers, "B1");
        byte[] stacked = ModelProdSalesPersonalCollectSupport.stackPeriodFiles(List.of(a, b), ym).bytes;
        try (Workbook wb = new XSSFWorkbook(new java.io.ByteArrayInputStream(stacked))) {
            Sheet sheet = wb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            int headerIdx = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            assertEquals("部门", sheet.getRow(headerIdx).getCell(0).getStringCellValue());
            assertEquals("A1", sheet.getRow(headerIdx + 1).getCell(0).getStringCellValue());
            assertEquals("B1", sheet.getRow(headerIdx + 2).getCell(0).getStringCellValue());
            assertTrue(sheet.getLastRowNum() >= headerIdx + 2);
        }
    }

    private static byte[] buildWorkbook(String sheetName, List<String> headers) throws Exception {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(sheetName);
            int headerIdx = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row h = sheet.createRow(headerIdx);
            for (int i = 0; i < headers.size(); i++) {
                h.createCell(i).setCellValue(headers.get(i));
            }
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    private static byte[] buildWorkbookWithHeaderRow(List<String> headers, String firstCell)
            throws Exception {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            int headerIdx = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row h = sheet.createRow(headerIdx);
            for (int i = 0; i < headers.size(); i++) {
                h.createCell(i).setCellValue(headers.get(i));
            }
            Row data = sheet.createRow(headerIdx + 1);
            data.createCell(0).setCellValue(firstCell);
            wb.write(bos);
            return bos.toByteArray();
        }
    }
}
