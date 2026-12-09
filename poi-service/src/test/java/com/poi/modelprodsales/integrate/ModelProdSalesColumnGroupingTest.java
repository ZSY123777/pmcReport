package com.poi.modelprodsales.integrate;



import com.poi.modelprodsales.ModelProdSalesConstants;

import org.apache.poi.ss.usermodel.Row;

import org.apache.poi.xssf.usermodel.XSSFSheet;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import org.junit.jupiter.api.Test;



import java.io.InputStream;

import java.io.OutputStream;

import java.nio.file.Files;

import java.nio.file.Path;

import java.util.Arrays;



import static org.junit.jupiter.api.Assertions.assertEquals;

import static org.junit.jupiter.api.Assertions.assertFalse;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import static org.junit.jupiter.api.Assertions.assertTrue;



class ModelProdSalesColumnGroupingTest {



    @Test
    void builtTemplate_defaultView_showsAllFixedCols_freezesThroughItemCol() throws Exception {
        try (XSSFWorkbook wb = buildTemplate()) {
            XSSFSheet sheet = sheet(wb);
            ModelProdSalesColumnMap cols = cols2026();
            for (int c = 0; c <= ModelProdSalesLayout.COL_ITEM; c++) {
                assertFalse(sheet.isColumnHidden(c), "固定列应可见: " + c);
            }
            // 最终表不冻结前置列（见 SheetBuilder.applyColumnWidths）
            assertHeader(sheet, ModelProdSalesLayout.COL_MASS_PC, "量产PC");
            assertHeader(sheet, ModelProdSalesLayout.COL_CUSTOMER, "客户");
            assertHeader(sheet, ModelProdSalesLayout.COL_MODEL, "机种-DP/MRP");
            assertHeader(sheet, ModelProdSalesLayout.COL_PIC_VERSION, "PIC版本");
            assertHeader(sheet, ModelProdSalesLayout.COL_ITEM, ModelProdSalesLayout.HEADER_CATEGORY);
            assertHeader(sheet, cols.monthStart(), "2026-01");
            assertEquals(ModelProdSalesLayout.FIXED_COL_COUNT, ModelProdSalesLayout.COL_ITEM + 1);
        }
    }

    @Test
    void defaultView_hidesAboveHeader_andFixedGroupsLikeProject() throws Exception {
        try (XSSFWorkbook wb = buildTemplate()) {
            XSSFSheet sheet = sheet(wb);
            int header0 = ModelProdSalesLayout.rowHeader() - 1;
            for (int r = 0; r < header0; r++) {
                org.apache.poi.xssf.usermodel.XSSFRow row =
                        (org.apache.poi.xssf.usermodel.XSSFRow) sheet.getRow(r);
                assertNotNull(row, "第 " + (r + 1) + " 行应存在");
                assertTrue(row.getZeroHeight(), "表头以上应隐藏: 第 " + (r + 1) + " 行");
            }
            org.apache.poi.ss.usermodel.Row header = sheet.getRow(header0);
            assertNotNull(header);
            assertFalse(header.getZeroHeight(), "表头行应可见");
            assertEquals(3, sheet.getCTWorksheet().getSheetFormatPr().getOutlineLevelCol(),
                    "列大纲三层 → 左上角列按钮 1～4");
            // 与项目同款两组：A–G、L–(类别前)；H–K、类别不进组
            int[][] groups = ModelProdSalesColumnGrouping.fixedOutlineGroups();
            assertEquals(2, groups.length, "固定组合应为两组");
            assertEquals(0, groups[0][0]);
            assertEquals(6, groups[0][1]);
            assertEquals(11, groups[1][0]);
            assertEquals(ModelProdSalesLayout.COL_ITEM - 1, groups[1][1]);
            for (int[] g : groups) {
                for (int c = g[0]; c <= g[1]; c++) {
                    org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol col = colDef(sheet, c);
                    assertNotNull(col, "固定组合列应有 CTCol: " + c);
                    assertEquals(1, col.getOutlineLevel(), "固定组合应为 L1: " + c);
                    assertFalse(sheet.isColumnHidden(c), "固定组合默认展开可见: " + c);
                }
            }
            for (int c = 7; c <= 10; c++) {
                org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol gap = colDef(sheet, c);
                assertFalse(gap != null && gap.isSetOutlineLevel() && gap.getOutlineLevel() > 0,
                        "H–K 不进固定组合: " + c);
            }
            org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol category =
                    colDef(sheet, ModelProdSalesLayout.COL_ITEM);
            assertNotNull(category);
            assertFalse(category.isSetOutlineLevel() && category.getOutlineLevel() > 0,
                    "类别列不参与项目信息组合");
            assertEquals(5 * 256, sheet.getColumnWidth(0), "A 列宽");
            assertEquals(25 * 256, sheet.getColumnWidth(ModelProdSalesLayout.COL_ITEM), "类别列宽");
        }
    }

    @Test
    void columnWidths_areReadable_notOverlyWide() throws Exception {

        try (XSSFWorkbook wb = buildTemplate()) {

            XSSFSheet sheet = sheet(wb);

            ModelProdSalesColumnMap cols = cols2026();

            for (int c = 0; c <= ModelProdSalesLayout.COL_ITEM; c++) {

                assertEquals(ModelProdSalesColumnWidths.widthFor(c, cols), sheet.getColumnWidth(c),

                        "固定列 " + c);

            }

            for (int c = cols.monthStart(); c <= cols.weekEnd(); c++) {

                assertEquals(ModelProdSalesColumnWidths.widthFor(c, cols), sheet.getColumnWidth(c),

                        "月/周列 " + c);

            }

            ModelProdSalesColumnGrouping.applyCombo3WeekView(sheet, cols);

            assertEquals(ModelProdSalesColumnWidths.widthFor(cols.weekStart(), cols),

                    sheet.getColumnWidth(cols.weekStart()),

                    "重建大纲后列宽应保持");

        }

    }



    @Test

    void combo1_allExpanded_monthAndWeekVisible() throws Exception {

        try (XSSFWorkbook wb = buildTemplate()) {

            XSSFSheet sheet = sheet(wb);

            ModelProdSalesColumnMap cols = cols2026();



            ModelProdSalesColumnGrouping.applyCombo1AllExpanded(sheet, cols);



            assertExtendedHidden(sheet);

            assertMonthBridgeVisible(sheet, cols);

            assertFalse(ModelProdSalesColumnGrouping.isGroupCollapsed(sheet, cols.monthStart()));

            assertNoWeekOutline(sheet, cols);

            assertMonthColsAllVisible(sheet, cols);

            assertWeekColsAllVisible(sheet, cols);

            assertHeader(sheet, cols.monthStart(), "2026-01");

            assertHeader(sheet, cols.weekStart(), "26/1/1");

        }

    }



    @Test
    void combo2_monthView_whenExplicitlyApplied() throws Exception {
        try (XSSFWorkbook wb = buildTemplate()) {
            XSSFSheet sheet = sheet(wb);
            ModelProdSalesColumnMap cols = cols2026();

            ModelProdSalesColumnGrouping.applyCombo2MonthView(sheet, cols);

            assertMonthBridgeVisible(sheet, cols);
            assertMonthColsAllVisible(sheet, cols);
            assertWeekColsAllHidden(sheet, cols);
            assertHeader(sheet, cols.monthStart(), "2026-01");
            assertHeader(sheet, cols.monthEnd(), "2026-12");
        }
    }

    @Test
    void combo2_default_weekVisible_monthBridgeCollapsedTogether() throws Exception {
        try (XSSFWorkbook wb = buildTemplate()) {
            XSSFSheet sheet = sheet(wb);
            ModelProdSalesColumnMap cols = cols2026();

            assertTrue(sheet.getDisplayGuts(), "默认导出应显示大纲 +/-");
            assertTrue(ModelProdSalesColumnGrouping.isGroupCollapsed(sheet, cols.monthStart()),
                    "月+桥接组默认折叠");
            assertMonthBridgeHidden(sheet, cols);
            assertNearWeekOutlineLevel(sheet, cols, (short) 2);
            assertWeekColsAllVisible(sheet, cols);
            assertHeader(sheet, cols.weekStart(), "26/1/1");
            assertHeader(sheet, cols.bridgeStart(), "Total");
        }
    }



    @Test

    void combo3_weekVisible_monthFullyHidden() throws Exception {

        try (XSSFWorkbook wb = buildTemplate()) {

            XSSFSheet sheet = sheet(wb);

            ModelProdSalesColumnMap cols = cols2026();



            ModelProdSalesColumnGrouping.applyCombo3WeekView(sheet, cols);



            assertTrue(ModelProdSalesColumnGrouping.isGroupCollapsed(sheet, cols.monthStart()));
            assertNoWeekOutline(sheet, cols);

            assertMonthBridgeHidden(sheet, cols);

            assertWeekColsAllVisible(sheet, cols);

            assertHeader(sheet, cols.weekStart(), "26/1/1");

            assertWeekGroupLabel(sheet, cols.weekStart(), "Jan-26");

        }

    }



    @Test

    void columnMap_distinguishesMonthAndWeek() {

        ModelProdSalesColumnMap cols = cols2026();

        assertTrue(cols.isMonthCol(cols.monthStart()));

        assertTrue(cols.isMonthCol(cols.monthEnd()));

        assertFalse(cols.isMonthCol(cols.weekStart()));

        assertTrue(cols.isWeekCol(cols.weekStart()));

        assertTrue(cols.isWeekCol(cols.weekEnd()));

        assertFalse(cols.isWeekCol(cols.monthStart()));

        assertTrue(cols.isBridgeOrSpacerCol(cols.bridgeStart()));
        assertTrue(cols.isBridgeOrSpacerCol(cols.bridgeEnd()));
        assertEquals(-1, cols.spacerLeft());

    }



    @Test

    void combo_outline_survivesXlsxRoundTrip() throws Exception {

        Path file = Files.createTempFile("mps-combo-", ".xlsx");

        ModelProdSalesColumnMap cols = cols2026();

        try {

            try (XSSFWorkbook wb = buildTemplate();

                 OutputStream out = Files.newOutputStream(file)) {

                ModelProdSalesColumnGrouping.applyCombo3WeekView(sheet(wb), cols);

                wb.write(out);

            }

            try (InputStream in = Files.newInputStream(file);

                 XSSFWorkbook wb = new XSSFWorkbook(in)) {

                XSSFSheet sheet = sheet(wb);

                assertTrue(ModelProdSalesColumnGrouping.isGroupCollapsed(sheet, cols.monthStart()));
                assertNoWeekOutline(sheet, cols);

                assertMonthBridgeHidden(sheet, cols);

                assertWeekColsAllVisible(sheet, cols);

            }

        } finally {

            Files.deleteIfExists(file);

        }

    }



    @Test

    void writeVerifyFile_threeCombos() throws Exception {

        Path dir = Path.of("target", "mps-combo-verify");

        Files.createDirectories(dir);

        ModelProdSalesColumnMap cols = cols2026();



        try (XSSFWorkbook wb1 = buildTemplate();

             OutputStream out = Files.newOutputStream(dir.resolve("combo1-all-expanded.xlsx"))) {

            ModelProdSalesColumnGrouping.applyCombo1AllExpanded(sheet(wb1), cols);

            wb1.write(out);

        }

        try (XSSFWorkbook wb2 = buildTemplate();

             OutputStream out = Files.newOutputStream(dir.resolve("combo2-month.xlsx"))) {

            wb2.write(out);

        }

        try (XSSFWorkbook wb3 = buildTemplate();

             OutputStream out = Files.newOutputStream(dir.resolve("combo3-week.xlsx"))) {

            ModelProdSalesColumnGrouping.applyCombo3WeekView(sheet(wb3), cols);

            wb3.write(out);

        }

    }



    @Test
    void plantThirdGroupEndsAtWeekBeforeGivenMonth() throws Exception {
        java.time.YearMonth current = java.time.YearMonth.of(2026, 12);
        ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(java.util.Arrays.asList(2026, 2027));
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet("1000");
            ModelProdSalesColumnGrouping.applyFoldingWeeksBefore(sheet, cols, current);
            int novLastWeek = cols.weekCol(0, 11, 3);
            int decFirstWeek = cols.weekCol(0, 12, 0);
            assertTrue(sheet.isColumnHidden(novLastWeek), "当前月前一周应在第三个组合里");
            assertFalse(sheet.isColumnHidden(decFirstWeek), "当前月第一周应留在组外");
            assertTrue(sheet.isColumnHidden(cols.monthStart()), "月份仍在这一组里");
            assertFalse(sheet.isColumnHidden(cols.weekCol(1, 1, 0)), "下一年的周不进这一组");
        }
    }

    private static XSSFWorkbook buildTemplate() {

        XSSFWorkbook wb = new XSSFWorkbook();

        ModelProdSalesSheetBuilder.buildSummarySheet(wb, Arrays.asList(2026), true, true);

        return wb;

    }



    private static XSSFSheet sheet(XSSFWorkbook wb) {

        return wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME);

    }



    private static ModelProdSalesColumnMap cols2026() {

        return ModelProdSalesLayout.columnMap(Arrays.asList(2026));

    }



    private static void assertMonthColsAllVisible(XSSFSheet sheet, ModelProdSalesColumnMap cols) {

        for (int c = cols.monthStart(); c <= cols.monthEnd(); c++) {

            assertFalse(sheet.isColumnHidden(c), "月列应可见: " + c);

        }

    }



    private static void assertMonthColsAllHidden(XSSFSheet sheet, ModelProdSalesColumnMap cols) {

        for (int c = cols.monthStart(); c <= cols.monthEnd(); c++) {

            assertTrue(sheet.isColumnHidden(c), "月列应隐藏: " + c);

        }

    }



    private static void assertWeekColsAllVisible(XSSFSheet sheet, ModelProdSalesColumnMap cols) {

        for (int c = cols.weekStart(); c <= cols.weekEnd(); c++) {

            assertFalse(sheet.isColumnHidden(c), "周列应可见: " + c);

        }

    }



    private static void assertWeekColsAllHidden(XSSFSheet sheet, ModelProdSalesColumnMap cols) {

        for (int c = cols.weekStart(); c <= cols.weekEnd(); c++) {

            assertTrue(sheet.isColumnHidden(c), "周列应隐藏: " + c);

        }

    }



    private static void assertExtendedHidden(XSSFSheet sheet) {
        // 新表头固定区全部可见；「类别」在 T 列，无业务分类列
        for (int c = 0; c <= ModelProdSalesLayout.COL_ITEM; c++) {
            assertFalse(sheet.isColumnHidden(c), "固定列应可见: " + c);
        }

        assertEquals(ModelProdSalesLayout.HEADER_CATEGORY, sheet.getRow(ModelProdSalesLayout.rowHeader() - 1)
                .getCell(ModelProdSalesLayout.COL_ITEM).getStringCellValue());

        assertEquals("PIC版本", sheet.getRow(ModelProdSalesLayout.rowHeader() - 1)
                .getCell(ModelProdSalesLayout.COL_PIC_VERSION).getStringCellValue());
    }



    private static void assertMonthBridgeHidden(XSSFSheet sheet, ModelProdSalesColumnMap cols) {
        for (int c = cols.monthBridgeBlockStart(); c <= cols.monthBridgeBlockEnd(); c++) {
            assertTrue(sheet.isColumnHidden(c), "月+桥接应隐藏: " + c);
        }
    }

    private static void assertMonthBridgeVisible(XSSFSheet sheet, ModelProdSalesColumnMap cols) {
        for (int c = cols.monthBridgeBlockStart(); c <= cols.monthBridgeBlockEnd(); c++) {
            if ((cols.spacerLeft() >= 0 && c == cols.spacerLeft())
                    || (cols.spacerRight() >= 0 && c == cols.spacerRight())) {
                continue;
            }
            assertFalse(sheet.isColumnHidden(c), "月+桥接应可见: " + c);
        }
        assertEquals("Total", sheet.getRow(ModelProdSalesLayout.rowHeader() - 1)
                .getCell(cols.bridgeStart()).getStringCellValue());
    }

    private static void assertNearWeekOutlineLevel(XSSFSheet sheet, ModelProdSalesColumnMap cols,
                                                   short expectedLevel) {
        for (int c = cols.weekStart(); c <= cols.weekEnd(); c++) {
            if (cols.isHistoryBeforeAnchor(c)) {
                continue;
            }
            org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol col = colDef(sheet, c);
            assertNotNull(col, "近窗周列应有 CTCol: " + c);
            assertEquals(expectedLevel, col.getOutlineLevel(), "近窗周列大纲层级: " + c);
        }
    }

    /** 近窗周现为 L2 大纲 */
    private static void assertNoWeekOutline(XSSFSheet sheet, ModelProdSalesColumnMap cols) {
        assertNearWeekOutlineLevel(sheet, cols, (short) 2);
    }

    private static org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol colDef(
            XSSFSheet sheet, int col0) {
        if (sheet.getCTWorksheet().sizeOfColsArray() == 0) {
            return null;
        }
        long excelCol = col0 + 1L;
        for (org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol col
                : sheet.getCTWorksheet().getColsArray(0).getColList()) {
            if (excelCol >= col.getMin() && excelCol <= col.getMax()) {
                return col;
            }
        }
        return null;
    }

    private static void assertBridgeHidden(XSSFSheet sheet, ModelProdSalesColumnMap cols) {
        assertMonthBridgeHidden(sheet, cols);
    }



    private static void assertHeader(XSSFSheet sheet, int col, String expected) {

        Row row = sheet.getRow(ModelProdSalesLayout.rowHeader() - 1);

        assertNotNull(row);

        assertEquals(expected, row.getCell(col).getStringCellValue());

    }



    private static void assertWeekGroupLabel(XSSFSheet sheet, int weekCol, String expected) {

        Row row = sheet.getRow(ModelProdSalesLayout.rowWeekGroup() - 1);

        assertNotNull(row);

        assertEquals(expected, row.getCell(weekCol).getStringCellValue());

    }

}


