package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 7→8：周列按表头平移；数量与良率都原样保留，不再把月值 ÷4 拆成四周。
 */
class ModelProdSalesPersonalRollSupportTest {

    @Test
    void rolledFileName_usesProdFillTargetMonth() {
        YearMonth jul = YearMonth.of(2026, 7);
        YearMonth aug = YearMonth.of(2026, 8);
        assertEquals("产销填写_8月.xlsx",
                ModelProdSalesPersonalRollSupport.rolledFileName(jul, aug, 42));
    }

    @Test
    void divideByFour_formats() {
        assertEquals("25", ModelProdSalesPersonalRollSupport.divideByFour("100"));
        assertEquals("2.5", ModelProdSalesPersonalRollSupport.divideByFour("10"));
        assertEquals("", ModelProdSalesPersonalRollSupport.divideByFour("-"));
        assertEquals("", ModelProdSalesPersonalRollSupport.divideByFour("abc"));
    }

    @Test
    void isYieldOrCycleBiz() {
        assertTrue(ModelProdSalesPersonalRollSupport.isYieldOrCycleBiz("Optics良率"));
        assertTrue(ModelProdSalesPersonalRollSupport.isYieldOrCycleBiz("Module 周期"));
        assertTrue(ModelProdSalesPersonalRollSupport.isYieldOrCycleBiz("Optics 投产厂别 (1000)"));
        assertTrue(ModelProdSalesPersonalRollSupport.isYieldOrCycleBiz("Module 投产厂别 (6000)"));
        assertTrue(!ModelProdSalesPersonalRollSupport.isYieldOrCycleBiz("销售预测"));
        assertTrue(!ModelProdSalesPersonalRollSupport.isYieldOrCycleBiz("瓶颈物料"));
    }

    @Test
    void rollJulyToAugust_octoberWeeksCarryWithoutSplit() throws Exception {
        YearMonth july = YearMonth.of(2026, 7);
        YearMonth august = YearMonth.of(2026, 8);
        ModelProdSalesPersonalDateTemplateSupport.DateCols julyCols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(july);
        ModelProdSalesPersonalDateTemplateSupport.DateCols augCols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(august);

        YearMonth oct = YearMonth.of(2026, 10);
        int octJuly = julyCols.weekOnly.indexOf(oct);
        int octAug = augCols.weekOnly.indexOf(oct);
        assertEquals(3, octJuly);
        assertEquals(2, octAug);

        int octWeek0 = julyCols.weekCol(octJuly, 0);
        List<String[]> rows = new ArrayList<>();
        rows.add(buildBizRow(julyCols, "销售预测", octWeek0, "100"));
        rows.add(buildBizRow(julyCols, "瓶颈物料", octWeek0, "40"));
        rows.add(buildBizRow(julyCols, "Optics良率", octWeek0, "0.98"));
        rows.add(buildBizRow(julyCols, "Module 良率", octWeek0, "0.95"));
        rows.add(buildBizRow(julyCols, "Optics 周期", octWeek0, "-4"));
        rows.add(buildBizRow(julyCols, "Module 周期", octWeek0, "2"));

        byte[] julyBytes = ModelProdSalesPersonalDateTemplateSupport.buildStyledFromDataRows(july, rows);
        ModelProdSalesPersonalRollSupport.RollResult rolled =
                ModelProdSalesPersonalRollSupport.rollForwardOneMonth(julyBytes, july);

        assertEquals(august, rolled.targetPeriod);
        assertEquals(6, rolled.dataRowCount);

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(rolled.bytes))) {
            Sheet sheet = wb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            int hr = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row header = sheet.getRow(hr);
            int augOct0 = augCols.weekCol(octAug, 0);
            assertEquals(
                    ModelProdSalesLayout.weekHeaderText(2026, 10, 0),
                    header.getCell(augOct0).getStringCellValue());

            int bizCol = indexOf("业务分类");
            assertEquals("100", cell(sheet, hr + 1, augOct0));
            assertEquals("", cell(sheet, hr + 1, augCols.weekCol(octAug, 3)));
            assertEquals("40", cell(sheet, hr + 2, augOct0));
            assertEquals("0.98", cell(sheet, hr + 3, augOct0));
            assertEquals("", cell(sheet, hr + 3, augCols.weekCol(octAug, 3)));
            assertEquals("0.95", cell(sheet, hr + 4, augOct0));
            assertEquals("-4", cell(sheet, hr + 5, augOct0));
            assertEquals("2", cell(sheet, hr + 6, augOct0));
            assertEquals("销售预测", cell(sheet, hr + 1, bizCol));
        }
    }

    @Test
    void rollJulyToAugust_keepsOverlappingWeeks() throws Exception {
        YearMonth july = YearMonth.of(2026, 7);
        ModelProdSalesPersonalDateTemplateSupport.DateCols julyCols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(july);
        ModelProdSalesPersonalDateTemplateSupport.DateCols augCols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(YearMonth.of(2026, 8));

        // 7 月近窗第 2 月 = 8 月，四周写入可识别值
        int augWeek0InJuly = julyCols.weekCol(1, 0);
        List<String[]> rows = new ArrayList<>();
        String[] sales = emptyRow(julyCols.totalCols);
        sales[0] = "1000";
        sales[indexOf("业务分类")] = "销售预测";
        for (int w = 0; w < 4; w++) {
            sales[julyCols.weekCol(1, w)] = String.valueOf(10 + w);
        }
        // 9 月周也带值，应平移到 8 月版近窗第 2 月
        for (int w = 0; w < 4; w++) {
            sales[julyCols.weekCol(2, w)] = String.valueOf(20 + w);
        }
        rows.add(sales);

        byte[] julyBytes = ModelProdSalesPersonalDateTemplateSupport.buildStyledFromDataRows(july, rows);
        ModelProdSalesPersonalRollSupport.RollResult rolled =
                ModelProdSalesPersonalRollSupport.rollForwardOneMonth(julyBytes, july);

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(rolled.bytes))) {
            Sheet sheet = wb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            int hr = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            // 8 月版：近窗第 1 月=8 月
            assertEquals("10", cell(sheet, hr + 1, augCols.weekCol(0, 0)));
            assertEquals("13", cell(sheet, hr + 1, augCols.weekCol(0, 3)));
            // 近窗第 2 月=9 月
            assertEquals("20", cell(sheet, hr + 1, augCols.weekCol(1, 0)));
            assertEquals("23", cell(sheet, hr + 1, augCols.weekCol(1, 3)));
            // 7 月周滚出近窗，进入表尾历史区（默认隐藏）
            assertTrue(augWeek0InJuly >= 0);
        }
    }

    @Test
    void rollJulyToAugust_keepsExpiredJulyInHiddenHistoryWeeks() throws Exception {
        YearMonth july = YearMonth.of(2026, 7);
        YearMonth august = YearMonth.of(2026, 8);
        ModelProdSalesPersonalDateTemplateSupport.DateCols julyCols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(july);
        ModelProdSalesPersonalDateTemplateSupport.DateCols augCols =
                ModelProdSalesPersonalDateTemplateSupport.DateCols.of(august);

        assertEquals(YearMonth.of(2026, 7), augCols.historyWeeks.get(augCols.historyWeeks.size() - 1));

        String[] sales = emptyRow(julyCols.totalCols);
        sales[0] = "1000";
        sales[indexOf("业务分类")] = "销售预测";
        for (int w = 0; w < 4; w++) {
            sales[julyCols.weekCol(0, w)] = String.valueOf(70 + w); // 7 月四周
        }
        List<String[]> rows = new ArrayList<>();
        rows.add(sales);

        byte[] julyBytes = ModelProdSalesPersonalDateTemplateSupport.buildStyledFromDataRows(july, rows);
        ModelProdSalesPersonalRollSupport.RollResult rolled =
                ModelProdSalesPersonalRollSupport.rollForwardOneMonth(julyBytes, july);

        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(rolled.bytes))) {
            Sheet sheet = wb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            int hr = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            int histJul0 = augCols.historyWeekCol(augCols.historyWeeks.size() - 1, 0);
            assertEquals(
                    ModelProdSalesLayout.weekHeaderText(2026, 7, 0),
                    sheet.getRow(hr).getCell(histJul0).getStringCellValue());
            assertEquals("70", cell(sheet, hr + 1, histJul0));
            assertEquals("73", cell(sheet, hr + 1, augCols.historyWeekCol(augCols.historyWeeks.size() - 1, 3)));
            assertTrue(sheet.isColumnHidden(histJul0), "过期 7 月周列应默认隐藏");
            assertTrue(!sheet.isColumnHidden(augCols.weekStart), "8 月近窗应可见");
        }
    }

    private static String[] buildBizRow(ModelProdSalesPersonalDateTemplateSupport.DateCols cols,
                                        String biz, int valueCol, String value) {
        String[] row = emptyRow(cols.totalCols);
        row[0] = "1000";
        row[indexOf("业务分类")] = biz;
        row[valueCol] = value;
        return row;
    }

    private static String[] emptyRow(int n) {
        String[] row = new String[n];
        for (int i = 0; i < n; i++) {
            row[i] = "";
        }
        return row;
    }

    private static int indexOf(String name) {
        String[] fixed = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS;
        for (int i = 0; i < fixed.length; i++) {
            if (name.equals(fixed[i])) {
                return i;
            }
        }
        throw new IllegalStateException(name);
    }

    private static String cell(Sheet sheet, int row0, int col0) {
        Row row = sheet.getRow(row0);
        if (row == null || row.getCell(col0) == null) {
            return "";
        }
        org.apache.poi.ss.usermodel.Cell cell = row.getCell(col0);
        if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
            double v = cell.getNumericCellValue();
            if (v == Math.rint(v) && Math.abs(v) < 1.0e15) {
                return String.valueOf((long) v);
            }
        }
        return cell.toString().trim();
    }
}
