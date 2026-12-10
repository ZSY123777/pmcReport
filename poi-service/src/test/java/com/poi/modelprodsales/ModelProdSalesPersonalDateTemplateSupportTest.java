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
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 日期模板：向前滚 24 月全部展开为周列；历史本年优先、不足 3 月补上年。
 */
class ModelProdSalesPersonalDateTemplateSupportTest {

    @Test
    void rollingWindow_julyAnchor() {
        YearMonth anchor = YearMonth.of(2026, 7);
        List<YearMonth> rolling = ModelProdSalesPersonalDateTemplateSupport.resolveRollingMonths(anchor);
        assertEquals(30, rolling.size());
        assertEquals(YearMonth.of(2026, 7), rolling.get(0));
        assertEquals(YearMonth.of(2028, 12), rolling.get(rolling.size() - 1));

        ModelProdSalesPersonalDateTemplateSupport.DateCols cols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(anchor);
        assertEquals(30, cols.weekOnly.size());
        assertEquals(YearMonth.of(2026, 7), cols.weekOnly.get(0));
        assertEquals(YearMonth.of(2028, 12), cols.weekOnly.get(cols.weekOnly.size() - 1));
        assertEquals(0, cols.monthOnly.size());
        // 时间序：历史周（折叠）→ 滚动周，无月列、无桥接
        assertEquals(cols.fixedCount, cols.historyStart);
        assertEquals(6, cols.historyWeeks.size());
        assertEquals(24, cols.historyCount);
        assertEquals(cols.historyStart + 24, cols.weekStart);
        assertEquals(120, cols.weekCount);
        assertEquals(cols.weekStart + 120, cols.monthStart);
        assertEquals(0, cols.monthCount);
        assertEquals(YearMonth.of(2026, 1), cols.historyWeeks.get(0));
        assertEquals(YearMonth.of(2026, 6), cols.historyWeeks.get(5));
        assertEquals(cols.fixedCount + 24 + 120, cols.totalCols);
    }

    @Test
    void historyWindow_januaryCoversPreviousFullYear() throws Exception {
        YearMonth anchor = YearMonth.of(2027, 1);
        List<YearMonth> hist = ModelProdSalesPersonalDateTemplateSupport.resolveHistoryMonths(anchor);
        assertEquals(12, hist.size());
        assertEquals(YearMonth.of(2026, 1), hist.get(0));
        assertEquals(YearMonth.of(2026, 12), hist.get(11));
        List<YearMonth> rolling = ModelProdSalesPersonalDateTemplateSupport.resolveRollingMonths(anchor);
        assertEquals(24, rolling.size());
        assertEquals(YearMonth.of(2027, 1), rolling.get(0));
        assertEquals(YearMonth.of(2028, 12), rolling.get(23));
        ModelProdSalesPersonalDateTemplateSupport.DateCols cols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(anchor);
        assertEquals(YearMonth.of(2026, 1), cols.historyWeeks.get(0));
        assertEquals(YearMonth.of(2028, 12), cols.weekOnly.get(cols.weekOnly.size() - 1));
        assertEquals("26/1/1", ModelProdSalesLayout.weekHeaderText(2026, 1, 0));
        assertEquals("28/12/22", ModelProdSalesLayout.weekHeaderText(2028, 12, 3));
        byte[] bytes = ModelProdSalesPersonalDateTemplateSupport.buildHeaderOnlyDateTemplate(anchor);
        try (Workbook wb = new XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int headerIdx = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row header = sheet.getRow(headerIdx);
            assertEquals("26/1/1", header.getCell(cols.historyStart).getStringCellValue());
            assertEquals("28/12/22", header.getCell(cols.totalCols - 1).getStringCellValue());
            assertEquals("@", header.getCell(cols.weekStart).getCellStyle().getDataFormatString());
        }
    }

    @Test
    void rollingWindow_decemberProjectRunsThrough2028() {
        YearMonth anchor = YearMonth.of(2026, 12);
        List<YearMonth> rolling = ModelProdSalesPersonalDateTemplateSupport.resolveRollingMonths(anchor);
        assertEquals(YearMonth.of(2026, 12), rolling.get(0));
        assertEquals(YearMonth.of(2028, 12), rolling.get(rolling.size() - 1));
        ModelProdSalesPersonalDateTemplateSupport.DateCols cols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(anchor);
        assertEquals(YearMonth.of(2026, 1), cols.historyWeeks.get(0));
        assertEquals(YearMonth.of(2026, 11), cols.historyWeeks.get(cols.historyWeeks.size() - 1));
        assertEquals(YearMonth.of(2028, 12), cols.weekOnly.get(cols.weekOnly.size() - 1));
        for (YearMonth ym : cols.historyWeeks) {
            assertTrue(ym.getYear() >= 2026 && ym.getYear() <= 2028, ym.toString());
        }
        for (YearMonth ym : cols.weekOnly) {
            assertTrue(ym.getYear() >= 2026 && ym.getYear() <= 2028, ym.toString());
        }
    }

    @Test
    void historyWindow_februaryStaysInsideProjectYears() {
        List<YearMonth> hist = ModelProdSalesPersonalDateTemplateSupport.resolveHistoryMonths(
                YearMonth.of(2026, 2));
        assertEquals(List.of(YearMonth.of(2026, 1)), hist);
    }

    @Test
    void dateTemplate_headersChronologicalWeeksOnly_noBridge() throws Exception {
        byte[] master = buildMaster("P001");
        byte[] pcs = buildPcs("项目_PCS_DP_DETAIL_备份", "P001");

        Method build = ModelProdSalesPersonalDateTemplateSupport.class
                .getDeclaredMethod("buildDateTemplate", byte[].class, byte[].class, String.class,
                        YearMonth.class);
        build.setAccessible(true);

        YearMonth anchor = YearMonth.of(2026, 7);
        ModelProdSalesPersonalDateTemplateSupport.DateCols expect =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(anchor);

        Object result = build.invoke(null, master, pcs, "ignored", anchor);
        byte[] out = (byte[]) result.getClass().getMethod("getBytes").invoke(result);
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
                if ("机种-DP/MRP".equals(ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS[i])) {
                    modelCol = i;
                    break;
                }
            }
            assertTrue(modelCol >= 0);
            assertEquals(18 * 256, sheet.getColumnWidth(modelCol), "机种-DP/MRP 列宽应在大纲折叠后仍生效");
            Row dataRow = sheet.getRow(ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW);
            Row nextRow = sheet.getRow(ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW + 1);
            org.apache.poi.ss.usermodel.Cell nextModel = nextRow.getCell(modelCol);
            int firstExcel = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW + 1;
            String modelColName = org.apache.poi.ss.util.CellReference.convertNumToColString(modelCol);
            assertEquals(org.apache.poi.ss.usermodel.CellType.FORMULA, nextModel.getCellType());
            assertEquals(modelColName + firstExcel, nextModel.getCellFormula());
            assertEquals(org.apache.poi.ss.usermodel.BorderStyle.THIN,
                    nextModel.getCellStyle().getBorderTop());
            assertEquals(org.apache.poi.ss.usermodel.BorderStyle.THIN,
                    nextModel.getCellStyle().getBorderBottom());
            assertEquals(org.apache.poi.ss.usermodel.HorizontalAlignment.CENTER,
                    nextModel.getCellStyle().getAlignment());
            assertEquals(org.apache.poi.ss.usermodel.VerticalAlignment.CENTER,
                    nextModel.getCellStyle().getVerticalAlignment());
            assertTrue(nextModel.getCellStyle().getWrapText(), "项目信息列自动换行");
            assertTrue(mergedDown(sheet, dataRow.getRowNum(), modelCol), "项目信息列应按套合并显示");
            int bizCol = -1;
            for (int i = 0; i < ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length; i++) {
                if ("类别".equals(ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS[i])) {
                    bizCol = i;
                    break;
                }
            }
            assertTrue(bizCol > modelCol);
            assertTrue(!dataRow.getCell(bizCol).getCellStyle().getWrapText(), "业务分类列本身不换行");
            assertEquals(5 * 256, sheet.getColumnWidth(0), "A 列宽");
            assertEquals(25 * 256, sheet.getColumnWidth(bizCol), "类别列宽");
            org.apache.poi.xssf.usermodel.XSSFSheet xssf = (org.apache.poi.xssf.usermodel.XSSFSheet) sheet;
            org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol infoCol = null;
            org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol bizCt = null;
            for (org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol col
                    : xssf.getCTWorksheet().getColsArray(0).getColList()) {
                if (col.getMin() <= 1 && col.getMax() >= 1) {
                    infoCol = col;
                }
                long bizExcel = bizCol + 1L;
                if (col.getMin() <= bizExcel && col.getMax() >= bizExcel) {
                    bizCt = col;
                }
            }
            assertTrue(infoCol != null && infoCol.getOutlineLevel() == 1, "A–R 应可组合折叠");
            assertTrue(bizCt == null || !bizCt.isSetOutlineLevel() || bizCt.getOutlineLevel() == 0,
                    "S 业务分类不进组合");
            assertTrue(!sheet.isColumnHidden(0), "项目信息列默认展开");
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

            YearMonth lastWeekMonth = expect.weekOnly.get(expect.weekOnly.size() - 1);
            assertEquals(
                    ModelProdSalesLayout.weekHeaderText(
                            lastWeekMonth.getYear(), lastWeekMonth.getMonthValue(), 3),
                    header.getCell(expect.weekStart + expect.weekCount - 1).getStringCellValue());
            assertEquals(0, expect.monthCount);
            for (int c = expect.weekStart; c < expect.totalCols; c++) {
                String v = header.getCell(c) == null ? "" : header.getCell(c).getStringCellValue();
                assertTrue(v.contains("/"), "滚动区应全是周列，col=" + c + " header=" + v);
            }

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
    void unmatchedPcsProjectStillWrittenWithoutWarning() throws Exception {
        byte[] masterMatched = buildMaster("P001");
        byte[] masterMiss = buildMaster("P999");
        // 合并两行主数据
        List<Map<String, String>> rows = new java.util.ArrayList<>();
        rows.addAll(ModelProdSalesPersonalDateTemplateSupport.readMasterRows(masterMatched));
        rows.addAll(ModelProdSalesPersonalDateTemplateSupport.readMasterRows(masterMiss));
        byte[] pcs = buildPcs("PCS_DP_DETAIL", "P001");

        ModelProdSalesPersonalDateTemplateSupport.DateTemplateBuildResult built =
                ModelProdSalesPersonalDateTemplateSupport.buildDateTemplateFromMasterRows(
                        rows, pcs, null, YearMonth.of(2026, 7));

        assertTrue(built.getUnmatchedProjectCodes().isEmpty());
        assertNull(built.getWarningMessage());

        int setSize = ModelProdSalesConstants.DATE_TEMPLATE_BIZ_CATEGORIES.length;
        try (Workbook wb = new XSSFWorkbook(new java.io.ByteArrayInputStream(built.getBytes()))) {
            Sheet sheet = wb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            int dataRows = sheet.getLastRowNum() - (ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1);
            assertEquals(2 * setSize, dataRows, "匹配与未匹配各应展开一套");
        }
    }

    @Test
    void pickSheetNameForSlot_containsMatch() {
        assertEquals("PCS_DP_DETAIL",
                ModelProdSalesConstants.pickSheetNameForSlot(
                        List.of("其它", "PCS_DP_DETAIL", "1000"), "PCS_DP_DETAIL"));
        assertEquals("项目_PCS_DP_DETAIL_v2",
                ModelProdSalesConstants.pickSheetNameForSlot(
                        List.of("封面", "项目_PCS_DP_DETAIL_v2"), "PCS_DP_DETAIL"));
    }

    private static boolean mergedDown(Sheet sheet, int row, int col) {
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            org.apache.poi.ss.util.CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getFirstColumn() == col && region.getLastColumn() == col
                    && region.getFirstRow() <= row && region.getLastRow() >= row
                    && region.getFirstRow() != region.getLastRow()) {
                return true;
            }
        }
        return false;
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
            // 部门,速率,量产PC,项目号,RD/智禾 PC,机种-DP/MRP,客户,配置,...
            r.createCell(2).setCellValue("1000");
            r.createCell(3).setCellValue(projectCode);
            r.createCell(7).setCellValue("机种X");
            r.createCell(8).setCellValue("机种X");
            r.createCell(9).setCellValue("客户A");
            r.createCell(10).setCellValue("CFG");
            r.createCell(18).setCellValue("PIC");
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    @Test
    void suiteInfoWorkbook_hidesTotalYieldKeepsValue() throws Exception {
        java.util.Map<String, String> row = new java.util.LinkedHashMap<String, String>();
        row.put("项目号", "P1");
        row.put("Total良率", "85%");
        byte[] bytes = ModelProdSalesPersonalDateTemplateSupport.buildSuiteInfoWorkbook(java.util.List.of(row));
        try (Workbook wb = new XSSFWorkbook(new java.io.ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheetAt(0);
            Row header = sheet.getRow(0);
            int yieldCol = -1;
            for (int c = 0; c < header.getLastCellNum(); c++) {
                String name = header.getCell(c).getStringCellValue();
                if (ModelProdSalesHeaderNames.same("Total良率", name)) {
                    yieldCol = c;
                    assertTrue(sheet.isColumnHidden(c));
                } else {
                    assertTrue(!sheet.isColumnHidden(c));
                }
            }
            assertTrue(yieldCol >= 0);
            assertEquals("85%", sheet.getRow(1).getCell(yieldCol).getStringCellValue());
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
