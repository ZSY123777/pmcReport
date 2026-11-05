package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesGroupSummarySupportTest {

    @Test
    void buildFromSummary_insertsDiffRows_withRelativeFormulas() throws Exception {
        java.time.YearMonth prev = ModelProdSalesLayout.periodAnchor();
        ModelProdSalesLayout.setPeriodAnchor(java.time.YearMonth.of(2026, 6));
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Map<String, String> fixed = new LinkedHashMap<String, String>();
            fixed.put("部门", "RD");
            fixed.put("量产PC", "1000-SZ");
            fixed.put("客户", "ACME");
            fixed.put("配置", "CFG");
            fixed.put("大机种", "MAJOR");
            fixed.put("机种-DP/MRP", "MODEL");

            ModelProdSalesRecord rec = new ModelProdSalesRecord(
                    "MAJOR", "MODEL", "ACME", "CFG", "1000",
                    null, null, null, false, fixed);

            ModelProdSalesSheetBuilder.buildOutputSheet(
                    wb, ModelProdSalesConstants.SUMMARY_SHEET_NAME,
                    Arrays.asList(2026), false, true,
                    Arrays.asList(rec),
                    null, null, null,
                    null, null, null,
                    null, null, null, null,
                    null, null, null, null);

            Sheet summary = wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME);
            assertNotNull(summary);
            int dataStart = ModelProdSalesLayout.ROW_DATA_START - 1;
            assertTrue(hasMergedInCol(summary, 0, dataStart, dataStart + 7),
                    "汇总项目信息列应纵向合并");
            assertEquals("RD", summary.getRow(dataStart).getCell(0).getStringCellValue());
            assertEquals("RD", summary.getRow(dataStart + 7).getCell(0).getStringCellValue());

            ModelProdSalesGroupSummarySupport.buildFromSummary(wb, null);
            Sheet group = wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            assertNotNull(group);

            // 顶部插入 2 行后，数据起点下移
            int groupDataStart = ModelProdSalesLayout.groupSummaryDataStartRow0();
            int cat = ModelProdSalesLayout.COL_ITEM;
            int header0 = ModelProdSalesLayout.groupSummaryHeaderRow0();
            int weekGroup0 = ModelProdSalesLayout.groupSummaryWeekGroupRow0();
            assertNotNull(group.getRow(header0), "集团汇总主表头应在下移后的行");
            assertNotNull(group.getRow(weekGroup0), "集团汇总周分组行应在下移后的行");

            assertEquals("销售预测", text(group, groupDataStart, cat));
            assertEquals("瓶颈投产-物料", text(group, groupDataStart + 3, cat));
            assertEquals("瓶颈投产-光学产能", text(group, groupDataStart + 4, cat));
            assertEquals(ModelProdSalesLayout.ITEM_LABEL_OPTICAL_DIFF,
                    text(group, groupDataStart + 5, cat));
            assertEquals("模块投入", text(group, groupDataStart + 6, cat));
            assertEquals("模块-产能", text(group, groupDataStart + 7, cat));
            assertEquals(ModelProdSalesLayout.ITEM_LABEL_MODULE_DIFF,
                    text(group, groupDataStart + 8, cat));
            assertEquals("模块产出", text(group, groupDataStart + 9, cat));

            int dynCol = cat + 1;
            int matExcel = groupDataStart + 3 + 1;
            int capExcel = groupDataStart + 4 + 1;
            int inExcel = groupDataStart + 6 + 1;
            int modCapExcel = groupDataStart + 7 + 1;
            Cell optical = group.getRow(groupDataStart + 5).getCell(dynCol);
            assertEquals(CellType.FORMULA, optical.getCellType());
            String f1 = optical.getCellFormula();
            assertFalse(f1.contains("$"), f1);
            assertTrue(f1.contains("IFERROR("), f1);
            // 产能 − 物料
            assertTrue(f1.indexOf(String.valueOf(capExcel))
                            < f1.indexOf(String.valueOf(matExcel)),
                    "光学差异应为产能−物料: " + f1);

            Cell module = group.getRow(groupDataStart + 8).getCell(dynCol);
            assertEquals(CellType.FORMULA, module.getCellType());
            String f2 = module.getCellFormula();
            assertFalse(f2.contains("$"), f2);
            // 模块产能 − 模块投入
            assertTrue(f2.indexOf(String.valueOf(modCapExcel))
                            < f2.indexOf(String.valueOf(inExcel)),
                    "模块差异应为产能−投入: " + f2);

            assertTrue(hasMergedInCol(group, 0, groupDataStart, groupDataStart + 9),
                    "集团汇总扩项后项目信息列应按 10 行合并");
            assertEquals("RD", group.getRow(groupDataStart).getCell(0).getStringCellValue());
            assertEquals("RD", group.getRow(groupDataStart + 9).getCell(0).getStringCellValue());

            // 周列（AT 起）应被删除/隐藏，表头无周日期
            java.time.YearMonth anchor = ModelProdSalesLayout.periodAnchor();
            java.util.List<Integer> years = com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport
                    .yearsCoveringRollingWindow(anchor);
            ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, anchor);
            assertTrue(cols.weekStart() >= 45, "weekStart 应对齐 AT(=45)");
            assertTrue(group.isColumnHidden(cols.weekStart()), "周列起始应 hidden");
            Row header = group.getRow(ModelProdSalesLayout.groupSummaryHeaderRow0());
            assertNotNull(header);
            Cell weekHeader = header.getCell(cols.weekStart());
            assertTrue(weekHeader == null || weekHeader.getCellType() == CellType.BLANK
                            || (weekHeader.getCellType() == CellType.STRING
                            && (weekHeader.getStringCellValue() == null
                            || weekHeader.getStringCellValue().trim().isEmpty())),
                    "周列表头应已清空");

            // 库存列暂不 SUM（会话撤回）
            int wipCol = ModelProdSalesLayout.colWipModule();
            Cell wip = group.getRow(groupDataStart).getCell(wipCol);
            if (wip != null && wip.getCellType() == CellType.FORMULA) {
                assertFalse(wip.getCellFormula().toUpperCase().contains("SUMIFS"),
                        "库存列不应再写 SUMIFS");
            }

            // 顶部 Total 桥接列 = SUM(月列)
            Cell topTotal = group.getRow(1).getCell(cols.bridgeTotalCol());
            assertNotNull(topTotal);
            assertEquals(CellType.FORMULA, topTotal.getCellType());
            assertTrue(topTotal.getCellFormula().toUpperCase().contains("SUM"),
                    topTotal.getCellFormula());

            // 列组合：近窗可见；历史折叠；+/- 在近窗首月，不在 AT
            org.apache.poi.xssf.usermodel.XSSFSheet xssf =
                    (org.apache.poi.xssf.usermodel.XSSFSheet) group;
            assertTrue(xssf.getDisplayGuts(), "集团汇总应显示列大纲 +/-");
            assertFalse(group.isColumnHidden(cols.monthEnd()), "近窗月列应可见");
            assertFalse(group.isColumnHidden(cols.bridgeTotalCol()), "Total 列应可见");
            assertTrue(group.isColumnHidden(cols.weekStart()), "AT 周列应 hidden");
            assertFalse(ModelProdSalesColumnGrouping.isGroupCollapsed(xssf, cols.weekStart()),
                    "AT 上不应挂折叠号");

            // 年份窗可能含 2026+2027；取锚点年 1 月
            int yearIdx = years.indexOf(2026);
            assertTrue(yearIdx >= 0, "应含 2026");
            int jan = cols.monthCol(yearIdx, 1);
            assertTrue(cols.isHistoryBeforeAnchor(jan), "2026-01 应为历史");
            assertTrue(group.isColumnHidden(jan), "历史月默认折叠隐藏");

            int june = cols.monthCol(yearIdx, 6);
            assertFalse(cols.isHistoryBeforeAnchor(june), "2026-06 应为近窗");
            assertFalse(group.isColumnHidden(june), "近窗月应可见");
            assertTrue(ModelProdSalesColumnGrouping.isGroupCollapsed(xssf, june),
                    "历史组 +/- 应挂在第一个近窗月上");
        } finally {
            if (prev != null) {
                ModelProdSalesLayout.setPeriodAnchor(prev);
            } else {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
        }
    }

    @Test
    void sheetTabColors_projectAndSummary_useArgbLightGray() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            wb.createSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME);
            wb.createSheet("2000");
            ModelProdSalesSheetTabColors.applyProjectAndSummary(wb);

            org.apache.poi.xssf.usermodel.XSSFSheet project =
                    (org.apache.poi.xssf.usermodel.XSSFSheet) wb.getSheet(
                            ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            org.apache.poi.xssf.usermodel.XSSFSheet summary =
                    (org.apache.poi.xssf.usermodel.XSSFSheet) wb.getSheet(
                            ModelProdSalesConstants.SUMMARY_SHEET_NAME);
            org.apache.poi.xssf.usermodel.XSSFSheet plant =
                    (org.apache.poi.xssf.usermodel.XSSFSheet) wb.getSheet("2000");

            assertNotNull(project.getTabColor(), "项目页签应有颜色");
            assertNotNull(summary.getTabColor(), "汇总页签应有颜色");
            byte[] rgb = project.getTabColor().getRGB();
            assertNotNull(rgb);
            // getRGB 可能返回 3 或 4 字节；末三字节应为 D9D9D9
            int n = rgb.length;
            assertEquals((byte) 0xD9, rgb[n - 3]);
            assertEquals((byte) 0xD9, rgb[n - 2]);
            assertEquals((byte) 0xD9, rgb[n - 1]);
            assertTrue(plant.getTabColor() == null
                            || plant.getCTWorksheet().getSheetPr() == null
                            || !plant.getCTWorksheet().getSheetPr().isSetTabColor(),
                    "厂别页签不应被标浅灰");
        }
    }

    @Test
    void thousandFormat_isIntegerWithoutDecimalPoint() {
        String fmt = com.poi.modelprodsales.ModelProdSalesExcelUtils.NUM_FORMAT_THOUSAND_DASH;
        assertTrue(fmt.startsWith("#,##0"));
        assertFalse(fmt.contains("."), "非百分比数量格不显示小数点: " + fmt);
    }

    @Test
    void buildOutputSheet_doesNotOverwritePublic5001() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet keep = wb.createSheet(ModelProdSalesConstants.SHEET_PUBLIC_5001);
            keep.createRow(0).createCell(0).setCellValue("KEEP-ORIGIN");

            ModelProdSalesRecord rec = new ModelProdSalesRecord(
                    "MAJOR", "MODEL", "ACME", "CFG", "5001",
                    null, null, null, false, null);
            ModelProdSalesSheetBuilder.buildOutputSheet(
                    wb, ModelProdSalesConstants.SHEET_PUBLIC_5001,
                    Arrays.asList(2026), false, true,
                    Arrays.asList(rec),
                    null, null, null,
                    null, null, null,
                    null, null, null, null,
                    null, null, null, null);

            Sheet still = wb.getSheet(ModelProdSalesConstants.SHEET_PUBLIC_5001);
            assertNotNull(still);
            assertEquals("KEEP-ORIGIN", still.getRow(0).getCell(0).getStringCellValue());
        }
    }

    private static String text(Sheet sheet, int row0, int col) {
        Row row = sheet.getRow(row0);
        assertNotNull(row, "row " + row0);
        Cell cell = row.getCell(col);
        assertNotNull(cell, "cell " + row0 + "," + col);
        return cell.getStringCellValue();
    }

    private static boolean hasMergedInCol(Sheet sheet, int col, int fromRow, int toRow) {
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            org.apache.poi.ss.util.CellRangeAddress a = sheet.getMergedRegion(i);
            if (a.getFirstColumn() == col && a.getLastColumn() == col
                    && a.getFirstRow() <= toRow && a.getLastRow() >= fromRow
                    && a.getLastRow() > a.getFirstRow()) {
                return true;
            }
        }
        return false;
    }
}
