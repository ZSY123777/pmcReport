package com.poi.modelprodsales;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesPercentSupportTest {

    @Test
    void parseToFractionHandlesPercentAndDecimal() {
        assertEquals(0.8, ModelProdSalesPercentSupport.parseToFraction("80%"), 1e-9);
        assertEquals(0.8, ModelProdSalesPercentSupport.parseToFraction("0.8"), 1e-9);
        assertEquals(0.8, ModelProdSalesPercentSupport.parseToFraction("80"), 1e-9);
        assertEquals("80%", ModelProdSalesPercentSupport.formatAsPercent(0.8));
        assertEquals("80.5%", ModelProdSalesPercentSupport.formatAsPercent(0.805));
        assertEquals("80.25%", ModelProdSalesPercentSupport.formatAsPercent(0.8025));
        assertEquals(0.8, ModelProdSalesPercentSupport.parseToFraction("80.%"), 1e-9);
        // 中转串保留更多位，避免滚动丢精度
        assertEquals("80.555%", ModelProdSalesPercentSupport.formatAsPercentExact(0.80555));
        assertEquals(0.80555,
                ModelProdSalesPercentSupport.parseToFraction(
                        ModelProdSalesPercentSupport.formatAsPercentExact(0.80555)),
                1e-12);
    }

    @Test
    void yieldDisplayIsIntegerWhileValueKeepsDecimals() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Cell cell = wb.createSheet().createRow(0).createCell(0);
            cell.setCellValue(0.80123456789);
            ModelProdSalesPercentSupport.applyYieldIntegerDisplay(cell);
            assertEquals(0.80123456789, cell.getNumericCellValue(), 0);
            assertEquals("0%", cell.getCellStyle().getDataFormatString());
            String exact = ModelProdSalesPercentSupport.formatAsPercentExact(cell.getNumericCellValue());
            assertEquals(cell.getNumericCellValue(),
                    ModelProdSalesPercentSupport.parseToFraction(exact), 1e-12);
            assertTrue(exact.startsWith("80.123456789"), exact);
        }
    }

    @Test
    void plantRatioDisplayIsIntegerWhileValueKeepsDecimals() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Cell cell = wb.createSheet().createRow(0).createCell(0);
            cell.setCellValue(0.8025);
            ModelProdSalesPercentSupport.applyYieldIntegerDisplay(cell);
            assertEquals(0.8025, cell.getNumericCellValue(), 0);
            assertEquals("0%", cell.getCellStyle().getDataFormatString());
        }
    }

    @Test
    void percentDataFormatDefaultHasNoHashPlaceholder() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            short fmt = ModelProdSalesPercentSupport.percentDataFormat(wb.createDataFormat());
            String s = wb.createDataFormat().getFormat(fmt);
            assertEquals("0%", s, "空格默认整数百分比，手填 100 显示 100%，不要 100.00%");
            assertFalse(s.contains("#"), "默认勿用 0.##%（Excel 会显示 80.%），实际=" + s);
        }
    }

    @Test
    void rollAndRewriteKeepsPercentDisplay() throws Exception {
        YearMonth ym = YearMonth.of(2026, 7);
        ModelProdSalesPersonalDateTemplateSupport.DateCols cols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(ym);
        int bizCol = -1;
        String[] fixed = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS;
        for (int i = 0; i < fixed.length; i++) {
            if ("业务分类".equals(fixed[i])) {
                bizCol = i;
                break;
            }
        }
        List<String[]> rows = new ArrayList<>();
        for (String biz : ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES) {
            String[] row = new String[cols.totalCols];
            for (int c = 0; c < cols.fixedCount; c++) {
                row[c] = c == bizCol ? biz : ("V" + c);
            }
            if (biz.contains("良率")) {
                for (int c = cols.weekStart; c < cols.monthStart; c++) {
                    row[c] = "80%";
                }
            }
            rows.add(row);
        }
        byte[] bytes = ModelProdSalesPersonalDateTemplateSupport.buildStyledFromDataRows(ym, rows);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheetAt(0);
            int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            int opticsRow = -1;
            for (int r = headerRow0 + 1; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null || row.getCell(bizCol) == null) {
                    continue;
                }
                if (row.getCell(bizCol).getStringCellValue().contains("Optics")
                        && row.getCell(bizCol).getStringCellValue().contains("良率")) {
                    opticsRow = r;
                    break;
                }
            }
            assertTrue(opticsRow >= 0);
            Cell cell = sheet.getRow(opticsRow).getCell(cols.weekStart);
            assertEquals(0.8, cell.getNumericCellValue(), 1e-9);
            CellStyle style = cell.getCellStyle();
            assertEquals("0%", style.getDataFormatString());
            String shown = com.poi.modelprodsales.integrate.ModelProdSalesCellReader.read(cell, wb);
            assertTrue(shown.contains("80"), "应保留底层百分比，实际=" + shown);
        }
    }

    @Test
    void projectSummaryCoerceAppliesPercentFormatToYieldAndPlantRatio() throws Exception {
        YearMonth ym = YearMonth.of(2026, 8);
        String[] cats = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.clone();
        cats[0] = "销售预测（1000）";
        List<String[]> rows = new ArrayList<>();
        for (String cat : cats) {
            String[] row = new String[ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length];
            row[2] = "1000-SZ";
            row[3] = "P001";
            row[7] = "大机种A";
            row[8] = "机种A";
            row[9] = "客户A";
            row[10] = "配置A";
            row[17] = "PIC";
            row[18] = cat;
            rows.add(row);
        }
        byte[] styled = ModelProdSalesPersonalDateTemplateSupport.buildStyledFromDataRows(ym, rows);
        try (org.apache.poi.ss.usermodel.Workbook wb = ModelProdSalesPoiBootstrap.openWorkbook(styled, "pct")) {
            Sheet sheet = wb.getSheetAt(0);
            int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row header = sheet.getRow(headerRow0);
            int firstDyn = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
            int dataStart = headerRow0 + 1;
            int weekCol = -1;
            for (int c = firstDyn; c < header.getLastCellNum(); c++) {
                if (header.getCell(c) != null
                        && com.poi.modelprodsales.integrate.ModelProdSalesLayout.weekHeaderText(2026, 9, 0)
                        .equals(header.getCell(c).getStringCellValue())) {
                    weekCol = c;
                    break;
                }
            }
            assertTrue(weekCol > 0);
            // 故意用不带百分比样式的 createCell 写入小数（模拟粘贴/手填）
            sheet.getRow(dataStart + 2).createCell(weekCol).setCellValue(0.9);
            sheet.getRow(dataStart + 3).createCell(weekCol).setCellValue(0.8);
            sheet.getRow(dataStart + 6).createCell(weekCol).setCellValue(1.0);
            sheet.getRow(dataStart + 7).createCell(weekCol).setCellValue(0.3333);

            com.poi.modelprodsales.integrate.ModelProdSalesProjectSummaryNumericCoerce.apply(sheet);

            Cell oy = sheet.getRow(dataStart + 2).getCell(weekCol);
            Cell my = sheet.getRow(dataStart + 3).getCell(weekCol);
            Cell ratio = sheet.getRow(dataStart + 6).getCell(weekCol);
            Cell ratioDecimals = sheet.getRow(dataStart + 7).getCell(weekCol);
            assertEquals(0.9, oy.getNumericCellValue(), 1e-9);
            assertEquals(0.8, my.getNumericCellValue(), 1e-9);
            assertEquals(1.0, ratio.getNumericCellValue(), 1e-9);
            assertEquals(0.3333, ratioDecimals.getNumericCellValue(), 0);
            assertEquals("0%", oy.getCellStyle().getDataFormatString());
            assertEquals("0%", my.getCellStyle().getDataFormatString());
            assertEquals("0%", ratio.getCellStyle().getDataFormatString(), "整数 100% 不要显示成 100.00%");
            assertEquals("0%", ratioDecimals.getCellStyle().getDataFormatString(), "有小数也只显示整数百分比");
        }
    }
}
