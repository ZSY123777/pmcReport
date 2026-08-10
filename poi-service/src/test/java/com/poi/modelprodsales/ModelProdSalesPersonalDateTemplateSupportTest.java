package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 日期模板：向前滚 24 月（可跨年）；近 3 月周列；历史本年优先、不足 3 月补上年。
 */
class ModelProdSalesPersonalDateTemplateSupportTest {

    @Test
    void rollingWindow_julyAnchor() {
        YearMonth anchor = YearMonth.of(2026, 7);
        List<YearMonth> rolling = ModelProdSalesPersonalDateTemplateSupport.resolveRollingMonths(anchor);
        assertEquals(24, rolling.size());
        assertEquals(YearMonth.of(2026, 7), rolling.get(0));
        assertEquals(YearMonth.of(2028, 6), rolling.get(23));

        ModelProdSalesPersonalDateTemplateSupport.DateCols cols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(anchor);
        assertEquals(3, cols.weekOnly.size());
        assertEquals(YearMonth.of(2026, 7), cols.weekOnly.get(0));
        assertEquals(YearMonth.of(2026, 9), cols.weekOnly.get(2));
        assertEquals(21, cols.monthOnly.size());
        assertEquals(YearMonth.of(2026, 10), cols.monthOnly.get(0));
        assertEquals(YearMonth.of(2028, 6), cols.monthOnly.get(20));
        // 时间序：历史周（折叠）→ 近窗周 → 远月，无桥接
        assertEquals(cols.fixedCount, cols.historyStart);
        assertEquals(6, cols.historyWeeks.size());
        assertEquals(24, cols.historyCount);
        assertEquals(cols.historyStart + 24, cols.weekStart);
        assertEquals(12, cols.weekCount);
        assertEquals(cols.weekStart + 12, cols.monthStart);
        assertEquals(21, cols.monthCount);
        assertEquals(YearMonth.of(2026, 1), cols.historyWeeks.get(0));
        assertEquals(YearMonth.of(2026, 6), cols.historyWeeks.get(5));
        assertEquals(cols.fixedCount + 24 + 12 + 21, cols.totalCols);
    }

    @Test
    void historyWindow_januaryPadsPrevYearOctNovDec() {
        YearMonth anchor = YearMonth.of(2026, 1);
        List<YearMonth> hist = ModelProdSalesPersonalDateTemplateSupport.resolveHistoryMonths(anchor);
        assertEquals(List.of(
                YearMonth.of(2025, 10),
                YearMonth.of(2025, 11),
                YearMonth.of(2025, 12)), hist);
        List<YearMonth> rolling = ModelProdSalesPersonalDateTemplateSupport.resolveRollingMonths(anchor);
        assertEquals(24, rolling.size());
        assertEquals(YearMonth.of(2027, 12), rolling.get(23));
    }

    @Test
    void historyWindow_februaryPadsPrevYearNovDec() {
        List<YearMonth> hist = ModelProdSalesPersonalDateTemplateSupport.resolveHistoryMonths(
                YearMonth.of(2026, 2));
        assertEquals(List.of(
                YearMonth.of(2025, 11),
                YearMonth.of(2025, 12),
                YearMonth.of(2026, 1)), hist);
    }

    @Test
    void dateTemplate_headersChronologicalWeeksThenMonths_noBridge() throws Exception {
        byte[] master = buildMaster("P001");
        byte[] pcs = buildPcs("项目_PCS_DP_DETAIL_备份", "P001");

        Method build = ModelProdSalesPersonalDateTemplateSupport.class
                .getDeclaredMethod("buildDateTemplate", byte[].class, byte[].class, String.class,
                        YearMonth.class);
        build.setAccessible(true);

        YearMonth anchor = YearMonth.of(2026, 7);
        ModelProdSalesPersonalDateTemplateSupport.DateCols expect =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(anchor);

        byte[] out = (byte[]) build.invoke(null, master, pcs, "ignored", anchor);
        try (Workbook wb = new XSSFWorkbook(new java.io.ByteArrayInputStream(out))) {
            Sheet sheet = wb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            int headerIdx = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            int groupIdx = headerIdx - 1;
            Row header = sheet.getRow(headerIdx);
            Row group = sheet.getRow(groupIdx);

            YearMonth firstHist = expect.historyWeeks.get(0);
            assertEquals(
                    ModelProdSalesLayout.weekHeaderText(firstHist.getYear(), firstHist.getMonthValue(), 0),
                    header.getCell(expect.historyStart).getStringCellValue());
            assertTrue(sheet.isColumnHidden(expect.historyStart), "历史周列应按月版本默认折叠隐藏");
            assertTrue(!sheet.isColumnHidden(expect.weekStart), "近窗周列应可见");
            // 大纲重建后列宽仍须保留（机种列约 40 字符，不能回退默认 8）
            int modelCol = -1;
            for (int i = 0; i < ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length; i++) {
                if ("机种".equals(ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS[i])) {
                    modelCol = i;
                    break;
                }
            }
            assertTrue(modelCol >= 0);
            assertEquals(40 * 256, sheet.getColumnWidth(modelCol), "机种列宽应在大纲折叠后仍生效");
            assertEquals(18f, header.getHeightInPoints(), 0.1f);

            YearMonth firstWeekMonth = expect.weekOnly.get(0);
            assertEquals(
                    ModelProdSalesLayout.weekHeaderText(firstWeekMonth.getYear(), firstWeekMonth.getMonthValue(), 0),
                    header.getCell(expect.weekStart).getStringCellValue());
            assertEquals(
                    ModelProdSalesLayout.periodLabel(firstWeekMonth.getYear(), firstWeekMonth.getMonthValue()),
                    group.getCell(expect.weekStart).getStringCellValue());
            assertEquals(
                    ModelProdSalesLayout.weekHeaderText(
                            expect.weekOnly.get(2).getYear(), expect.weekOnly.get(2).getMonthValue(), 3),
                    header.getCell(expect.weekStart + 11).getStringCellValue());

            YearMonth firstMonth = expect.monthOnly.get(0);
            assertEquals(
                    ModelProdSalesLayout.monthHeaderText(firstMonth.getYear(), firstMonth.getMonthValue()),
                    header.getCell(expect.monthStart).getStringCellValue());
            YearMonth lastMonth = expect.monthOnly.get(expect.monthOnly.size() - 1);
            assertEquals(
                    ModelProdSalesLayout.monthHeaderText(lastMonth.getYear(), lastMonth.getMonthValue()),
                    header.getCell(expect.monthStart + expect.monthCount - 1).getStringCellValue());

            // 无 Total / 桥接列
            for (int c = expect.historyStart; c < expect.totalCols; c++) {
                String v = header.getCell(c) == null ? "" : header.getCell(c).getStringCellValue();
                assertTrue(!"Total".equals(v), "日期模板不应含汇总桥接列 Total，col=" + c);
            }
            assertTrue(header.getLastCellNum() >= expect.totalCols);
            assertNull(header.getCell(expect.totalCols));
        }
    }

    @Test
    void pickSheetNameForSlot_containsMatch() {
        assertEquals("PCS_DP_DETAIL",
                ModelProdSalesConstants.pickSheetNameForSlot(
                        List.of("其它", "PCS_DP_DETAIL", "产销1000"), "PCS_DP_DETAIL"));
        assertEquals("项目_PCS_DP_DETAIL_v2",
                ModelProdSalesConstants.pickSheetNameForSlot(
                        List.of("封面", "项目_PCS_DP_DETAIL_v2"), "PCS_DP_DETAIL"));
    }

    private static byte[] buildMaster(String projectCode) throws Exception {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(ModelProdSalesConstants.SHEET_MASTER_DATA);
            Row h = sheet.createRow(0);
            String[] cols = ModelProdSalesConstants.MASTER_DATA_HEADERS;
            for (int i = 0; i < cols.length; i++) {
                h.createCell(i).setCellValue(cols[i]);
            }
            Row r = sheet.createRow(1);
            r.createCell(0).setCellValue("1000");
            r.createCell(1).setCellValue("客户A");
            r.createCell(2).setCellValue("CN");
            r.createCell(3).setCellValue("系列");
            r.createCell(4).setCellValue("机种X");
            r.createCell(5).setCellValue("V1");
            r.createCell(6).setCellValue(projectCode);
            r.createCell(7).setCellValue("CFG");
            r.createCell(8).setCellValue("PIC");
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    private static byte[] buildPcs(String sheetName, String projectNo) throws Exception {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(sheetName);
            Row h = sheet.createRow(0);
            String[] cols = ModelProdSalesConstants.PCS_DP_DETAIL_HEADERS;
            for (int i = 0; i < cols.length; i++) {
                h.createCell(i).setCellValue(cols[i]);
            }
            Row r = sheet.createRow(1);
            r.createCell(0).setCellValue("业务");
            r.createCell(1).setCellValue("厂区");
            r.createCell(2).setCellValue("客户");
            r.createCell(3).setCellValue("国际");
            r.createCell(4).setCellValue("系列");
            r.createCell(5).setCellValue("机种");
            r.createCell(6).setCellValue("光源");
            r.createCell(7).setCellValue("SM");
            r.createCell(8).setCellValue(projectNo);
            r.createCell(9).setCellValue("大机种描述");
            wb.write(bos);
            return bos.toByteArray();
        }
    }
}
