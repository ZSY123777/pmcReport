package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import com.poi.modelprodsales.ModelProdSalesProdSalesDataSupport;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellValue;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesGroupSummarySupportTest {

    @Test
    void buildFromPlants_insertsDiffRows_withRelativeFormulas() throws Exception {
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

            java.util.List<Integer> buildYears = ModelProdSalesProdSalesDataSupport
                    .yearsCoveringRollingWindow(java.time.YearMonth.of(2026, 6));
            ModelProdSalesGroupSummarySupport.buildFromPlants(
                    wb, buildYears, Arrays.asList(rec),
                    Arrays.asList("1000"), null, null);
            Sheet group = wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            assertNull(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME),
                    "不应再生成汇总 Sheet");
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
            assertEquals("瓶颈投产-产能", text(group, groupDataStart + 4, cat));
            assertEquals(ModelProdSalesLayout.ITEM_LABEL_OPTICAL_DIFF,
                    text(group, groupDataStart + 5, cat));
            assertEquals("模块投入", text(group, groupDataStart + 6, cat));
            assertEquals("模块-产能", text(group, groupDataStart + 7, cat));
            assertEquals(ModelProdSalesLayout.ITEM_LABEL_MODULE_DIFF,
                    text(group, groupDataStart + 8, cat));
            assertEquals("模块产出", text(group, groupDataStart + 9, cat));

            int dynCol = cat + 1;
            int inExcel = groupDataStart + 6 + 1;
            int modCapExcel = groupDataStart + 7 + 1;
            int materialExcel = groupDataStart + 3 + 1;
            int opticalCapExcel = groupDataStart + 4 + 1;

            Cell optical = group.getRow(groupDataStart + 5).getCell(dynCol);
            assertEquals(CellType.FORMULA, optical.getCellType());
            String fOpt = optical.getCellFormula();
            assertFalse(fOpt.contains("$"), fOpt);
            assertTrue(fOpt.indexOf(String.valueOf(opticalCapExcel))
                            < fOpt.indexOf(String.valueOf(materialExcel)),
                    "光学差异应为产能−物料: " + fOpt);

            Cell module = group.getRow(groupDataStart + 8).getCell(dynCol);
            assertEquals(CellType.FORMULA, module.getCellType());
            String f2 = module.getCellFormula();
            assertFalse(f2.contains("$"), f2);
            // 模块产能 − 模块投入
            assertTrue(f2.indexOf(String.valueOf(modCapExcel))
                            < f2.indexOf(String.valueOf(inExcel)),
                    "模块差异应为产能−投入: " + f2);

            ModelProdSalesColumnMap remarkCols = new ModelProdSalesColumnMap(
                    buildYears, java.time.YearMonth.of(2026, 6));
            Cell diffRemark = group.getRow(groupDataStart + 8).getCell(remarkCols.bridgeEnd());
            assertTrue(diffRemark == null || diffRemark.getCellType() == CellType.BLANK
                            || (diffRemark.getCellType() == CellType.STRING
                            && (diffRemark.getStringCellValue() == null
                            || diffRemark.getStringCellValue().trim().isEmpty())),
                    "集团差异行备注应留空");

            int groupEnd = groupDataStart + ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK - 1;
            assertTrue(hasMergedInCol(group, 0, groupDataStart, groupEnd),
                    "集团汇总扩项后项目信息列应按套合并");
            assertEquals("RD", group.getRow(groupDataStart).getCell(0).getStringCellValue());
            assertEquals("RD", group.getRow(groupEnd).getCell(0).getStringCellValue());

            // 周列（AT 起）应被删除/隐藏，表头无周日期（列图须与 build 时 years 一致）
            java.time.YearMonth anchor = ModelProdSalesLayout.periodAnchor();
            java.util.List<Integer> years = buildYears;
            ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(years, anchor);
            assertTrue(cols.weekStart() >= 45, "weekStart 应对齐 AT(=45)");
            assertTrue(group.isColumnHidden(cols.weekStart()), "周列起始应 hidden");
            Row header = group.getRow(ModelProdSalesLayout.groupSummaryHeaderRow0());
            assertNotNull(header);
            int juneWeek = cols.weekCol(0, 6, 0);
            Cell weekHeader = header.getCell(juneWeek);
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
    void groupSalesForecastMonth_sumsPlantMonths_andTotalMatchesForecast() throws Exception {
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
            java.util.List<Integer> years = ModelProdSalesProdSalesDataSupport
                    .yearsCoveringRollingWindow(java.time.YearMonth.of(2026, 6));
            ModelProdSalesRecord summaryRec = new ModelProdSalesRecord(
                    "MAJOR", "MODEL", "ACME", "CFG", "1000",
                    null, null, null, false, fixed);
            ModelProdSalesRecord plant1000 = new ModelProdSalesRecord(
                    "MAJOR", "MODEL", "ACME", "CFG", "1000",
                    null, null, null, false, fixed);
            ModelProdSalesRecord plant5000 = new ModelProdSalesRecord(
                    "MAJOR", "MODEL", "ACME", "CFG", "5000",
                    null, null, null, false, fixed);
            ModelProdSalesSheetBuilder.buildOutputSheet(
                    wb, "1000", years, false, true,
                    Arrays.asList(plant1000),
                    null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null);
            ModelProdSalesSheetBuilder.buildOutputSheet(
                    wb, "5000", years, false, true,
                    Arrays.asList(plant5000),
                    null, null, null, null, null, null, null, null, null, null,
                    null, null, null, null);

            ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(
                    years, java.time.YearMonth.of(2026, 6));
            int plantStart = ModelProdSalesLayout.rowDataStart() - 1;
            Sheet s1000 = wb.getSheet("1000");
            Sheet s5000 = wb.getSheet("5000");
            int nItems = ModelProdSalesLayout.ITEM_LABELS.length;
            double[][][] plant = new double[2][nItems][years.size() * 12];
            for (int yearIdx = 0; yearIdx < years.size(); yearIdx++) {
                for (int month = 1; month <= 12; month++) {
                    int slot = yearIdx * 12 + (month - 1);
                    int col = cols.monthCol(yearIdx, month);
                    int weekFirst = cols.weekCol(yearIdx, month, 0);
                    for (int item = 0; item < nItems; item++) {
                        double a = (yearIdx + 1) * 10000.0 + item * 1000.0 + month * 10.0;
                        double b = (yearIdx + 1) * 1000.0 + item * 100.0 + month;
                        plant[0][item][slot] = a;
                        plant[1][item][slot] = b;
                        s1000.getRow(plantStart + item).createCell(col).setCellValue(a);
                        s5000.getRow(plantStart + item).createCell(col).setCellValue(b);
                        for (int w = 0; w < 4; w++) {
                            s1000.getRow(plantStart + item).createCell(weekFirst + w).setCellValue(99999);
                            s5000.getRow(plantStart + item).createCell(weekFirst + w).setCellValue(88888);
                        }
                    }
                }
            }

            ModelProdSalesGroupSummarySupport.buildFromPlants(
                    wb, years, Arrays.asList(summaryRec),
                    Arrays.asList("1000", "5000"), null, null);
            Sheet group = wb.getSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            assertNull(wb.getSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME));
            int groupStart = ModelProdSalesLayout.groupSummaryDataStartRow0();
            // 集团汇总套内行：八项中间插入两行差异
            int[] plantItem = {0, 1, 2, 3, 4, -1, 6, 7, -1, 9};
            String[] names = {
                    "销售预测", "PMC回复出货", "投产计划-DP", "瓶颈投产-物料", "瓶颈投产-产能",
                    "投产-光学差异", "模块投入", "模块-产能", "投产-模块差异", "模块产出"
            };
            FormulaEvaluator eval = wb.getCreationHelper().createFormulaEvaluator();
            int pastWeek = cols.weekCol(0, 1, 0);
            Cell pastWeekCell = group.getRow(groupStart).getCell(pastWeek);
            assertNotNull(pastWeekCell, "锚点月之前的周格应留下");
            assertEquals(CellType.FORMULA, pastWeekCell.getCellType(),
                    "锚点月之前的周格应留下公式");
            int juneWeek = cols.weekCol(0, 6, 0);
            Cell juneWeekCell = group.getRow(groupStart).getCell(juneWeek);
            assertTrue(juneWeekCell == null || juneWeekCell.getCellType() == CellType.BLANK,
                    "当月及之后的周格仍清空");

            for (int rowOff = 0; rowOff < names.length; rowOff++) {
                int row0 = groupStart + rowOff;
                assertEquals(names[rowOff], text(group, row0, ModelProdSalesLayout.COL_ITEM));
                double monthSum = 0;
                for (int yearIdx = 0; yearIdx < years.size(); yearIdx++) {
                    int year = years.get(yearIdx).intValue();
                    for (int month = 1; month <= 12; month++) {
                        int slot = yearIdx * 12 + (month - 1);
                        int col = cols.monthCol(yearIdx, month);
                        double want = expectedGroupMonth(plant, plantItem, rowOff, slot);
                        monthSum += want;
                        Cell monthCell = group.getRow(row0).getCell(col);
                        assertNotNull(monthCell, names[rowOff] + " " + year + "-" + month);
                        assertEquals(CellType.FORMULA, monthCell.getCellType(),
                                names[rowOff] + " 月列应是公式");
                        String formula = monthCell.getCellFormula();
                        int weekFirst = cols.weekCol(yearIdx, month, 0);
                        String weekLetter = ModelProdSalesExcelUtils.colLetterFromIndex(weekFirst);
                        assertFalse(formula.contains(weekLetter + (row0 + 1)),
                                names[rowOff] + " 月公式不应再加本表周列: " + formula);
                        if (plantItem[rowOff] >= 0) {
                            assertTrue(formula.contains("'1000'!"), names[rowOff] + " " + formula);
                            assertTrue(formula.contains("'5000'!"), names[rowOff] + " " + formula);
                        }
                        double got = numeric(eval, monthCell);
                        assertEquals(want, got, 0.51,
                                names[rowOff] + " " + year + "-" + month + " 最终值");
                        int topOff = topOffsetWithoutDiff(rowOff);
                        if (topOff >= 0) {
                            Cell top = group.getRow(1 + topOff).getCell(col);
                            assertNotNull(top, "顶部 " + names[rowOff] + " " + year + "-" + month);
                            assertEquals(CellType.FORMULA, top.getCellType(),
                                    "顶部 " + names[rowOff] + " " + year + "-" + month);
                            assertTrue(top.getCellFormula().startsWith("SUMIF("),
                                    top.getCellFormula());
                        }
                    }
                }
                Cell total = group.getRow(row0).getCell(cols.bridgeTotalCol());
                assertEquals(CellType.FORMULA, total.getCellType(), names[rowOff] + " Total 应是公式");
                double totalGot = numeric(eval, total);
                assertEquals(monthSum, totalGot, 0.51, names[rowOff] + " Total 应等于各月之和");
                int topTotalOff = topOffsetWithoutDiff(rowOff);
                if (topTotalOff >= 0) {
                    Cell topTotal = group.getRow(1 + topTotalOff).getCell(cols.bridgeTotalCol());
                    assertNotNull(topTotal);
                    assertEquals(CellType.FORMULA, topTotal.getCellType());
                    assertTrue(topTotal.getCellFormula().toUpperCase().contains("SUM"),
                            topTotal.getCellFormula());
                }
            }
            int janCol = cols.monthCol(0, 1);
            int juneCol = cols.monthCol(0, 6);
            String keptWeek = group.getRow(groupStart).getCell(pastWeek).getCellFormula();
            Cell historyNumber = group.getRow(groupStart).getCell(janCol);
            historyNumber.setBlank();
            historyNumber.setCellValue(42);
            group.getRow(groupStart + 1).getCell(janCol).setCellFormula("0");
            group.getRow(groupStart + 2).getCell(juneCol).setCellFormula("0");
            group.getRow(groupStart).getCell(cols.bridgeTotalCol()).setCellFormula("0");
            ModelProdSalesGroupSummarySupport.ensureMonthFormulas(group);
            assertEquals(CellType.NUMERIC, group.getRow(groupStart).getCell(janCol).getCellType(),
                    "锚点月之前已填的数字不能清掉");
            assertEquals(42d, group.getRow(groupStart).getCell(janCol).getNumericCellValue(), 0.01);
            String filledHistory = group.getRow(groupStart + 1).getCell(janCol).getCellFormula();
            assertTrue(filledHistory.toUpperCase().contains("SUM"), filledHistory);
            assertFalse("0".equals(filledHistory.trim()), filledHistory);
            String filledCurrent = group.getRow(groupStart + 2).getCell(juneCol).getCellFormula();
            assertTrue(filledCurrent.toUpperCase().contains("SUM"), filledCurrent);
            String filledTotal = group.getRow(groupStart).getCell(cols.bridgeTotalCol()).getCellFormula();
            assertTrue(filledTotal.toUpperCase().contains("SUM"), filledTotal);
            assertEquals(keptWeek, group.getRow(groupStart).getCell(pastWeek).getCellFormula(),
                    "锚点月之前的周公式不能清掉");
        } finally {
            if (prev != null) {
                ModelProdSalesLayout.setPeriodAnchor(prev);
            } else {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
        }
    }

    /** 集团 Total 只有 6 行。模块投入、模块产能和两行差异不在这一块。 */
    private static int topOffsetWithoutDiff(int rowOff) {
        if (rowOff < 5) {
            return rowOff;
        }
        if (rowOff == 9) {
            return 5;
        }
        return -1;
    }

    /** 厂别相加行取两厂同项之和；光学差异=产能−物料；模块差异=模块产能−投入。 */
    private static double expectedGroupMonth(double[][][] plant, int[] plantItem, int rowOff, int slot) {
        if (rowOff == 5) {
            // 光学产能(4) − 物料(3)
            return (plant[0][4][slot] + plant[1][4][slot]) - (plant[0][3][slot] + plant[1][3][slot]);
        }
        if (rowOff == 8) {
            // 模块产能(7) − 模块投入(6)
            return (plant[0][7][slot] + plant[1][7][slot]) - (plant[0][6][slot] + plant[1][6][slot]);
        }
        int item = plantItem[rowOff];
        return plant[0][item][slot] + plant[1][item][slot];
    }

    private static double numeric(FormulaEvaluator eval, Cell cell) {
        CellValue value = eval.evaluate(cell);
        assertNotNull(value);
        assertEquals(CellType.NUMERIC, value.getCellType(), String.valueOf(value));
        return value.getNumberValue();
    }

    @Test
    void sheetTabColors_projectAndGroupSummary_useArgbLightGray() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            wb.createSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            wb.createSheet("2000");
            ModelProdSalesSheetTabColors.applyProjectAndSummary(wb);

            org.apache.poi.xssf.usermodel.XSSFSheet project =
                    (org.apache.poi.xssf.usermodel.XSSFSheet) wb.getSheet(
                            ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            org.apache.poi.xssf.usermodel.XSSFSheet group =
                    (org.apache.poi.xssf.usermodel.XSSFSheet) wb.getSheet(
                            ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            org.apache.poi.xssf.usermodel.XSSFSheet plant =
                    (org.apache.poi.xssf.usermodel.XSSFSheet) wb.getSheet("2000");

            assertNotNull(project.getTabColor(), "项目页签应有颜色");
            assertNotNull(group.getTabColor(), "集团汇总页签应有颜色");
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
