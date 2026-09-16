package com.poi.splitmonth;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import com.poi.bottleneck.integrate.BottleneckPlanWeekHdr;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCell;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCellFormula;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellFormulaType;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FirstMonthToWeekSplitterTest {

    @Test
    void splitsFirstMonthOnPlanArriveAndOutput() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plan = wb.createSheet(BottleneckConstants.SHEET_PLAN);
            int weekStart = BottleneckConstants.PLAN_COL_WEEK_START - 1;
            plan.createRow(0).createCell(weekStart).setCellValue("Jul-26");
            plan.getRow(0).createCell(weekStart + 1).setCellValue("Aug-26");
            plan.createRow(1).createCell(weekStart).setCellValue(40);
            plan.getRow(1).createCell(weekStart + 1).setCellValue(80);

            Sheet arrive = wb.createSheet(BottleneckConstants.SHEET_ARRIVE);
            arrive.createRow(0).createCell(0).setCellValue("料号");
            arrive.getRow(0).createCell(1).setCellValue("Jul-26");
            arrive.getRow(0).createCell(2).setCellValue("Aug-26");
            arrive.createRow(1).createCell(0).setCellValue("100-1");
            arrive.getRow(1).createCell(1).setCellValue(8);
            arrive.getRow(1).createCell(2).setCellValue(16);

            Sheet out = wb.createSheet(BottleneckConstants.OUT_PREFIX + "_M1");
            int outWeekStart = BottleneckConstants.COL_WEEK_START - 1;
            out.createRow(BottleneckConstants.ROW_HDR - 1).createCell(outWeekStart).setCellValue("Jul-26");
            out.getRow(BottleneckConstants.ROW_HDR - 1).createCell(outWeekStart + 1).setCellValue("Aug-26");
            out.createRow(2).createCell(outWeekStart).setCellValue(12);

            Map<String, Object> meta = FirstMonthToWeekSplitter.split(wb);
            assertTrue(String.valueOf(meta.get("summary")).contains("投产计划"));
            assertEquals("Jul-26", meta.get("plan_first_month"));
            assertEquals("Jul-26", meta.get("arrive_first_month"));
            assertEquals("D", meta.get("plan_col"));
            assertEquals("B", meta.get("arrive_col"));
            assertEquals(1, meta.get("output_sheet_count"));

            assertEquals("7/1`7/7", BottleneckPlanWeekHdr.textAt(plan, 1, BottleneckConstants.PLAN_COL_WEEK_START));
            assertEquals("7/8`7/14", BottleneckPlanWeekHdr.textAt(plan, 1, BottleneckConstants.PLAN_COL_WEEK_START + 1));
            assertEquals("7/22`7/31", BottleneckPlanWeekHdr.textAt(plan, 1, BottleneckConstants.PLAN_COL_WEEK_START + 3));
            assertEquals("Aug-26", BottleneckPlanWeekHdr.textAt(plan, 1, BottleneckConstants.PLAN_COL_WEEK_START + 4));
            assertEquals(10.0, BottleneckExcelUtils.cellDouble(plan, 1, weekStart), 1e-9);
            assertEquals(10.0, BottleneckExcelUtils.cellDouble(plan, 1, weekStart + 1), 1e-9);
            assertEquals(10.0, BottleneckExcelUtils.cellDouble(plan, 1, weekStart + 2), 1e-9);
            assertEquals(10.0, BottleneckExcelUtils.cellDouble(plan, 1, weekStart + 3), 1e-9);
            assertEquals(80.0, BottleneckExcelUtils.cellDouble(plan, 1, weekStart + 4), 1e-9);

            assertEquals(2.0, BottleneckExcelUtils.cellDouble(arrive, 1, 1), 1e-9);
            assertEquals("7/1`7/7", BottleneckPlanWeekHdr.textAt(arrive, 1, 2));
            assertEquals("Aug-26", BottleneckPlanWeekHdr.textAt(arrive, 1, 6));

            assertEquals("7/1`7/7", BottleneckPlanWeekHdr.textAt(out, BottleneckConstants.ROW_HDR,
                    BottleneckConstants.COL_WEEK_START));
            assertEquals("Aug-26", BottleneckPlanWeekHdr.textAt(out, BottleneckConstants.ROW_HDR,
                    BottleneckConstants.COL_WEEK_START + 4));
            assertEquals(3.0, BottleneckExcelUtils.cellDouble(out, 2, outWeekStart), 1e-9);
        }
    }

    @Test
    void firstMonthIsAfterExistingWeekHeaders() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plan = wb.createSheet(BottleneckConstants.SHEET_PLAN);
            int col = BottleneckConstants.PLAN_COL_WEEK_START - 1;
            plan.createRow(0).createCell(col).setCellValue("6/24~6/30");
            plan.getRow(0).createCell(col + 1).setCellValue("Jul-26");
            plan.getRow(0).createCell(col + 2).setCellValue("Aug-26");
            plan.createRow(1).createCell(col).setCellValue(4);
            plan.getRow(1).createCell(col + 1).setCellValue(40);
            plan.getRow(1).createCell(col + 2).setCellValue(80);

            FirstMonthToWeekSplitter.split(wb);

            assertEquals("6/24~6/30", BottleneckPlanWeekHdr.textAt(plan, 1, BottleneckConstants.PLAN_COL_WEEK_START));
            assertEquals("7/1`7/7", BottleneckPlanWeekHdr.textAt(plan, 1, BottleneckConstants.PLAN_COL_WEEK_START + 1));
            assertEquals("Aug-26", BottleneckPlanWeekHdr.textAt(plan, 1, BottleneckConstants.PLAN_COL_WEEK_START + 5));
        }
    }

    @Test
    void productionPlanRow4_splitsDec26AfterWeeklyColumns() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plan = wb.createSheet(BottleneckConstants.SHEET_PLAN);
            int hdrRow0 = 3;
            int weekStart0 = BottleneckConstants.PLAN_COL_WEEK_START - 1;
            plan.createRow(hdrRow0).createCell(weekStart0).setCellValue("9/15/2");
            plan.getRow(hdrRow0).createCell(weekStart0 + 1).setCellValue("9/22/2");
            plan.getRow(hdrRow0).createCell(weekStart0 + 2).setCellValue("10/1/1");
            plan.getRow(hdrRow0).createCell(weekStart0 + 3).setCellValue("Dec-26");
            plan.getRow(hdrRow0).createCell(weekStart0 + 4).setCellValue("Jan-27");
            plan.createRow(hdrRow0 + 1).createCell(weekStart0 + 3).setCellValue(400);

            Map<String, Object> meta = FirstMonthToWeekSplitter.split(wb);
            assertEquals("Dec-26", meta.get("plan_first_month"));
            assertEquals(4, meta.get("plan_header_row"));

            assertEquals("9/15/2", BottleneckPlanWeekHdr.textAt(plan, 4, BottleneckConstants.PLAN_COL_WEEK_START));
            assertEquals("12/1`12/7", BottleneckPlanWeekHdr.textAt(plan, 4, BottleneckConstants.PLAN_COL_WEEK_START + 3));
            assertEquals("12/22`12/31", BottleneckPlanWeekHdr.textAt(plan, 4, BottleneckConstants.PLAN_COL_WEEK_START + 6));
            assertEquals("Jan-27", BottleneckPlanWeekHdr.textAt(plan, 4, BottleneckConstants.PLAN_COL_WEEK_START + 7));
            assertEquals(100.0, BottleneckExcelUtils.cellDouble(plan, 4, weekStart0 + 3), 1e-9);
        }
    }

    @Test
    void arrivePlan_splitsNov26AfterWeekRanges_whenNoPlanSheet() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet arrive = wb.createSheet(BottleneckConstants.SHEET_ARRIVE);
            arrive.createRow(0).createCell(2).setCellValue("料号");
            arrive.getRow(0).createCell(3).setCellValue("10/22~10/31");
            arrive.getRow(0).createCell(4).setCellValue("Nov-26");
            arrive.getRow(0).createCell(5).setCellValue("Dec-26");
            arrive.createRow(1).createCell(2).setCellValue("283-0073");
            arrive.getRow(1).createCell(4).setCellValue(90000);

            Map<String, Object> meta = FirstMonthToWeekSplitter.split(wb);
            assertEquals("Nov-26", meta.get("arrive_first_month"));
            assertEquals("E", meta.get("arrive_col"));

            assertEquals("10/22~10/31", BottleneckPlanWeekHdr.textAt(arrive, 1, 4));
            assertEquals("11/1`11/7", BottleneckPlanWeekHdr.textAt(arrive, 1, 5));
            assertEquals("11/22`11/30", BottleneckPlanWeekHdr.textAt(arrive, 1, 8));
            assertEquals("Dec-26", BottleneckPlanWeekHdr.textAt(arrive, 1, 9));
            assertEquals(22500.0, BottleneckExcelUtils.cellDouble(arrive, 1, 4), 1e-9);
        }
    }

    @Test
    void arrivePlan_splitsNovAndDecWhenPlanTargetsDec() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plan = wb.createSheet(BottleneckConstants.SHEET_PLAN);
            int hdrRow0 = 3;
            int weekStart0 = BottleneckConstants.PLAN_COL_WEEK_START - 1;
            plan.createRow(hdrRow0).createCell(weekStart0).setCellValue("9/15/2");
            plan.getRow(hdrRow0).createCell(weekStart0 + 3).setCellValue("Dec-26");
            plan.getRow(hdrRow0).createCell(weekStart0 + 4).setCellValue("Jan-27");
            plan.createRow(hdrRow0 + 1).createCell(weekStart0 + 3).setCellValue(400);

            Sheet arrive = wb.createSheet(BottleneckConstants.SHEET_ARRIVE);
            arrive.createRow(0).createCell(2).setCellValue("料号");
            arrive.getRow(0).createCell(3).setCellValue("10/22~10/31");
            arrive.getRow(0).createCell(4).setCellValue("Nov-26");
            arrive.getRow(0).createCell(5).setCellValue("Dec-26");
            arrive.getRow(0).createCell(6).setCellValue("Jan-27");
            arrive.createRow(1).createCell(2).setCellValue("283-0073");
            arrive.getRow(1).createCell(4).setCellValue(80000);
            arrive.getRow(1).createCell(5).setCellValue(120000);

            Map<String, Object> inspect = FirstMonthToWeekSplitter.inspect(wb);
            assertEquals(2, inspect.get("arrive_split_count"));
            assertTrue(String.valueOf(inspect.get("hint")).contains("第二个月"));
            assertTrue(String.valueOf(inspect.get("hint")).contains("同步至投产 Dec-26"));

            Map<String, Object> meta = FirstMonthToWeekSplitter.split(wb);
            assertEquals("Nov-26", meta.get("arrive_first_month"));
            assertEquals(2, meta.get("arrive_split_count"));

            assertEquals("10/22~10/31", BottleneckPlanWeekHdr.textAt(arrive, 1, 4));
            assertEquals("11/1`11/7", BottleneckPlanWeekHdr.textAt(arrive, 1, 5));
            assertEquals("11/22`11/30", BottleneckPlanWeekHdr.textAt(arrive, 1, 8));
            assertEquals("12/1`12/7", BottleneckPlanWeekHdr.textAt(arrive, 1, 9));
            assertEquals("12/22`12/31", BottleneckPlanWeekHdr.textAt(arrive, 1, 12));
            assertEquals("Jan-27", BottleneckPlanWeekHdr.textAt(arrive, 1, 13));
            assertEquals(20000.0, BottleneckExcelUtils.cellDouble(arrive, 1, 4), 1e-9);
            assertEquals(30000.0, BottleneckExcelUtils.cellDouble(arrive, 1, 8), 1e-9);
        }
    }

    @Test
    void outputSheet_splitsAllSyncedMonthsWhenHeadersExist() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plan = wb.createSheet(BottleneckConstants.SHEET_PLAN);
            int planHdr0 = 3;
            int planWeek0 = BottleneckConstants.PLAN_COL_WEEK_START - 1;
            plan.createRow(planHdr0).createCell(planWeek0).setCellValue("9/15/2");
            plan.getRow(planHdr0).createCell(planWeek0 + 3).setCellValue("Dec-26");
            plan.getRow(planHdr0).createCell(planWeek0 + 4).setCellValue("Jan-27");
            plan.createRow(planHdr0 + 1).createCell(planWeek0 + 3).setCellValue(400);

            Sheet arrive = wb.createSheet(BottleneckConstants.SHEET_ARRIVE);
            arrive.createRow(0).createCell(2).setCellValue("料号");
            arrive.getRow(0).createCell(4).setCellValue("Nov-26");
            arrive.getRow(0).createCell(5).setCellValue("Dec-26");
            arrive.getRow(0).createCell(6).setCellValue("Jan-27");
            arrive.createRow(1).createCell(4).setCellValue(80000);
            arrive.getRow(1).createCell(5).setCellValue(120000);

            Sheet out = wb.createSheet(BottleneckConstants.OUT_PREFIX + "_M1");
            int outWeek0 = BottleneckConstants.COL_WEEK_START - 1;
            int hdrRow = BottleneckConstants.ROW_HDR;
            out.createRow(hdrRow - 1).createCell(outWeek0).setCellValue("Nov-26");
            out.getRow(hdrRow - 1).createCell(outWeek0 + 1).setCellValue("Dec-26");
            out.getRow(hdrRow - 1).createCell(outWeek0 + 2).setCellValue("Jan-27");
            out.createRow(2).createCell(outWeek0).setCellValue(400);
            out.getRow(2).createCell(outWeek0 + 1).setCellValue(600);

            Map<String, Object> inspect = FirstMonthToWeekSplitter.inspect(wb);
            assertEquals(2, inspect.get("output_0_split_count"));
            assertTrue(String.valueOf(inspect.get("hint")).contains("瓶颈汇总明细"));
            assertTrue(String.valueOf(inspect.get("hint")).contains("第二个月"));

            FirstMonthToWeekSplitter.split(wb);

            assertEquals("11/1`11/7", BottleneckPlanWeekHdr.textAt(out, hdrRow, BottleneckConstants.COL_WEEK_START));
            assertEquals("11/22`11/30", BottleneckPlanWeekHdr.textAt(out, hdrRow,
                    BottleneckConstants.COL_WEEK_START + 3));
            assertEquals("12/1`12/7", BottleneckPlanWeekHdr.textAt(out, hdrRow,
                    BottleneckConstants.COL_WEEK_START + 4));
            assertEquals("12/22`12/31", BottleneckPlanWeekHdr.textAt(out, hdrRow,
                    BottleneckConstants.COL_WEEK_START + 7));
            assertEquals("Jan-27", BottleneckPlanWeekHdr.textAt(out, hdrRow,
                    BottleneckConstants.COL_WEEK_START + 8));
            assertEquals(100.0, BottleneckExcelUtils.cellDouble(out, 2, outWeek0), 1e-9);
            assertEquals(100.0, BottleneckExcelUtils.cellDouble(out, 2, outWeek0 + 1), 1e-9);
            assertEquals(100.0, BottleneckExcelUtils.cellDouble(out, 2, outWeek0 + 2), 1e-9);
            assertEquals(100.0, BottleneckExcelUtils.cellDouble(out, 2, outWeek0 + 3), 1e-9);
            assertEquals(150.0, BottleneckExcelUtils.cellDouble(out, 2, outWeek0 + 4), 1e-9);
            assertEquals(150.0, BottleneckExcelUtils.cellDouble(out, 2, outWeek0 + 5), 1e-9);
            assertEquals(150.0, BottleneckExcelUtils.cellDouble(out, 2, outWeek0 + 6), 1e-9);
            assertEquals(150.0, BottleneckExcelUtils.cellDouble(out, 2, outWeek0 + 7), 1e-9);
        }
    }

    /**
     * 投产计划原月列为公式时：先求值再 /4 写数值，四周相同且不保留公式。
     */
    @Test
    void firstWeekEqualsOtherWeeks_whenMonthCellIsFormula() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plan = wb.createSheet(BottleneckConstants.SHEET_PLAN);
            int weekStart = BottleneckConstants.PLAN_COL_WEEK_START - 1;
            plan.createRow(0).createCell(weekStart).setCellValue("Dec-26");
            plan.getRow(0).createCell(weekStart + 1).setCellValue("Jan-27");
            plan.createRow(1).createCell(0).setCellValue(8607);
            plan.getRow(1).createCell(weekStart).setCellFormula("A2");
            plan.getRow(1).createCell(weekStart + 1).setCellValue(80);

            FirstMonthToWeekSplitter.split(wb);

            double predicted = 8607.0 / 4.0;
            for (int i = 0; i < 4; i++) {
                Cell cell = plan.getRow(1).getCell(weekStart + i);
                assertTrue(cell == null || cell.getCellType() != CellType.FORMULA,
                        "投产周列不应保留公式, week=" + (i + 1));
                assertEquals(predicted, BottleneckExcelUtils.cellDouble(plan, 1, weekStart + i), 1e-6);
            }
            assertEquals("Jan-27", BottleneckPlanWeekHdr.textAt(plan, 1, BottleneckConstants.PLAN_COL_WEEK_START + 4));
            assertEquals(80.0, BottleneckExcelUtils.cellDouble(plan, 1, weekStart + 4), 1e-9);
        }
    }

    @Test
    void stripTrailingDivideByWeeks_removesOuterSlash4() {
        assertEquals("(SUM($O4:$O8)+SUM($F4:$F8)-SUM($S4:AF5)+SUM($S6:AF6))",
                FirstMonthToWeekSplitter.stripTrailingDivideByWeeks(
                        "(SUM($O4:$O8)+SUM($F4:$F8)-SUM($S4:AF5)+SUM($S6:AF6))/4"));
        assertEquals("A2+B2", FirstMonthToWeekSplitter.stripTrailingDivideByWeeks("A2+B2"));
        assertEquals("(A2)", FirstMonthToWeekSplitter.stripTrailingDivideByWeeks("=(A2)/4"));
    }

    /**
     * 对照：投产计划公式月 —— 求值后按月/4 写数值（不保留公式）。
     */
    @Test
    void formulaMonthSplit_plan_writesNumericQuarter() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet(BottleneckConstants.SHEET_PLAN);
            int monthCol0 = BottleneckConstants.PLAN_COL_WEEK_START - 1; // D
            sh.createRow(0).createCell(monthCol0).setCellValue("Dec-26");
            sh.getRow(0).createCell(monthCol0 + 1).setCellValue("Jan-27");

            sh.createRow(1);
            sh.getRow(1).createCell(0).setCellValue(10);
            sh.getRow(1).createCell(1).setCellValue(20);
            sh.getRow(1).createCell(2).setCellValue(6);
            sh.getRow(1).createCell(monthCol0).setCellFormula("A2+B2-C2");
            sh.getRow(1).createCell(monthCol0 + 1).setCellValue(99);

            double predicted = (10 + 20 - 6) / 4.0;
            FirstMonthToWeekSplitter.split(wb);

            for (int i = 0; i < 4; i++) {
                Cell cell = sh.getRow(1).getCell(monthCol0 + i);
                assertTrue(cell == null || cell.getCellType() != CellType.FORMULA,
                        "第" + (i + 1) + "周不应保留公式");
                assertEquals(predicted, BottleneckExcelUtils.cellDouble(sh, 1, monthCol0 + i), 1e-6,
                        "第" + (i + 1) + "周");
            }

            assertEquals("Jan-27", BottleneckPlanWeekHdr.textAt(sh, 1,
                    BottleneckConstants.PLAN_COL_WEEK_START + 4));
            assertEquals(99.0, BottleneckExcelUtils.cellDouble(sh, 1, monthCol0 + 4), 1e-9);
        }
    }

    /**
     * 到料计划公式月：同样求值后 /4，不写公式。
     */
    @Test
    void formulaMonthSplit_arrive_writesNumericQuarter() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plan = wb.createSheet(BottleneckConstants.SHEET_PLAN);
            int planCol0 = BottleneckConstants.PLAN_COL_WEEK_START - 1;
            plan.createRow(0).createCell(planCol0).setCellValue("Dec-26");
            plan.getRow(0).createCell(planCol0 + 1).setCellValue("Jan-27");
            plan.createRow(1).createCell(planCol0).setCellValue(400);

            Sheet arrive = wb.createSheet(BottleneckConstants.SHEET_ARRIVE);
            arrive.createRow(0).createCell(0).setCellValue("料号");
            arrive.getRow(0).createCell(1).setCellValue("Dec-26");
            arrive.getRow(0).createCell(2).setCellValue("Jan-27");
            arrive.createRow(1).createCell(0).setCellValue("PN1");
            arrive.getRow(1).createCell(3).setCellValue(100);
            arrive.getRow(1).createCell(1).setCellFormula("D2*2");

            FirstMonthToWeekSplitter.split(wb);

            double predicted = 200.0 / 4.0;
            for (int i = 0; i < 4; i++) {
                Cell cell = arrive.getRow(1).getCell(1 + i);
                assertTrue(cell == null || cell.getCellType() != CellType.FORMULA,
                        "到料周列不应保留公式");
                assertEquals(predicted, BottleneckExcelUtils.cellDouble(arrive, 1, 1 + i), 1e-6);
            }
        }
    }

    /**
     * 对照：数值月列仍应按月/4。
     */
    @Test
    void numericMonthSplit_predictedQuarter_matchActual() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet(BottleneckConstants.SHEET_PLAN);
            int monthCol0 = BottleneckConstants.PLAN_COL_WEEK_START - 1;
            sh.createRow(0).createCell(monthCol0).setCellValue("Dec-26");
            sh.getRow(0).createCell(monthCol0 + 1).setCellValue("Jan-27");
            sh.createRow(1).createCell(monthCol0).setCellValue(8607);
            sh.getRow(1).createCell(monthCol0 + 1).setCellValue(80);

            double predicted = 8607.0 / 4.0;
            FirstMonthToWeekSplitter.split(wb);

            for (int i = 0; i < 4; i++) {
                assertEquals(predicted, BottleneckExcelUtils.cellDouble(sh, 1, monthCol0 + i), 1e-6,
                        "数值第" + (i + 1) + "周");
            }
            assertEquals(80.0, BottleneckExcelUtils.cellDouble(sh, 1, monthCol0 + 4), 1e-9);
        }
    }

    /**
     * 投产计划：表头上从前一列公式右填漂移；表头下仍 /4 写数值。
     * 前一列 {@code =B1+1} → 四周 {@code C1+1 / D1+1 / E1+1 / F1+1}。
     */
    @Test
    void plan_aboveHeader_fillFormulaFromPrev_belowHeader_quarterValue() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plan = wb.createSheet(BottleneckConstants.SHEET_PLAN);
            int monthCol0 = BottleneckConstants.PLAN_COL_WEEK_START - 1; // D
            int prevCol0 = monthCol0 - 1; // C

            // 表头上方（Excel 行1）
            plan.createRow(0);
            plan.getRow(0).createCell(prevCol0 - 1).setCellValue(10); // B1
            plan.getRow(0).createCell(prevCol0).setCellFormula("B1+1"); // C1
            plan.getRow(0).createCell(monthCol0).setCellValue("meta"); // 将被四周公式覆盖
            plan.getRow(0).createCell(monthCol0 + 1).setCellValue("keep-jan-meta");

            // 表头行（Excel 行2）
            plan.createRow(1);
            plan.getRow(1).createCell(monthCol0).setCellValue("Dec-26");
            plan.getRow(1).createCell(monthCol0 + 1).setCellValue("Jan-27");

            // 表头下方数据
            plan.createRow(2);
            plan.getRow(2).createCell(monthCol0).setCellValue(400);
            plan.getRow(2).createCell(monthCol0 + 1).setCellValue(80);

            FirstMonthToWeekSplitter.split(wb);

            assertEquals("12/1`12/7", BottleneckPlanWeekHdr.textAt(plan, 2, BottleneckConstants.PLAN_COL_WEEK_START));
            String[] expected = {"C1+1", "D1+1", "E1+1", "F1+1"};
            for (int i = 0; i < 4; i++) {
                String actual = normalizeFormula(BottleneckExcelUtils.cellFormulaText(plan, 0, monthCol0 + i));
                assertEquals(expected[i], actual, "表头上第" + (i + 1) + "周公式");
            }
            double q = 400.0 / 4.0;
            for (int i = 0; i < 4; i++) {
                Cell cell = plan.getRow(2).getCell(monthCol0 + i);
                assertTrue(cell == null || cell.getCellType() != CellType.FORMULA, "表头下不应公式");
                assertEquals(q, BottleneckExcelUtils.cellDouble(plan, 2, monthCol0 + i), 1e-6);
            }
            assertEquals(80.0, BottleneckExcelUtils.cellDouble(plan, 2, monthCol0 + 4), 1e-9);
        }
    }

    /**
     * 前一列仅有数值、无公式文本：合成左邻+1 链条并右填满四周（不回退月列）。
     */
    @Test
    void plan_aboveHeader_numericPrev_synthesizesFullChain() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plan = wb.createSheet(BottleneckConstants.SHEET_PLAN);
            int monthCol0 = BottleneckConstants.PLAN_COL_WEEK_START - 1;

            plan.createRow(0);
            plan.getRow(0).createCell(monthCol0 - 1).setCellValue(60);
            // 月列即使有公式也不应作为种子
            plan.getRow(0).createCell(monthCol0).setCellFormula("Z1+99");

            plan.createRow(1);
            plan.getRow(1).createCell(monthCol0).setCellValue("Dec-26");
            plan.getRow(1).createCell(monthCol0 + 1).setCellValue("Jan-27");

            plan.createRow(2).createCell(monthCol0).setCellValue(8);

            FirstMonthToWeekSplitter.split(wb);

            String[] expected = {"C1+1", "D1+1", "E1+1", "F1+1"};
            for (int i = 0; i < 4; i++) {
                assertEquals(expected[i],
                        normalizeFormula(BottleneckExcelUtils.cellFormulaText(plan, 0, monthCol0 + i)),
                        "应从前一列合成并右填满，周" + (i + 1));
            }
            assertEquals(2.0, BottleneckExcelUtils.cellDouble(plan, 2, monthCol0), 1e-6);
        }
    }

    @Test
    void rebindRelativeRowsTo_bindsSharedMasterRowToCurrentRow() {
        assertEquals("P3+1", FirstMonthToWeekSplitter.rebindRelativeRowsTo("P2+1", 3));
        assertEquals("P3+Q3", FirstMonthToWeekSplitter.rebindRelativeRowsTo("P2+Q2", 3));
        assertEquals("$P$2+1", FirstMonthToWeekSplitter.rebindRelativeRowsTo("$P$2+1", 3));
        assertEquals("P3+$Q$2", FirstMonthToWeekSplitter.rebindRelativeRowsTo("P2+$Q$2", 3));
    }

    /**
     * 复现「光学有公式、PCBA 仅数值/共享从属格」：第二行前一列无公式文本但有数值时，
     * 仍应按「前列+1」合成右填，不能四周留空。
     */
    @Test
    void plan_aboveHeader_secondRow_numericPrev_synthesizesChain() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plan = wb.createSheet(BottleneckConstants.SHEET_PLAN);
            int monthCol0 = BottleneckConstants.PLAN_COL_WEEK_START - 1; // D
            int prevCol0 = monthCol0 - 1; // C

            // 行1（光学）：前一列有公式
            plan.createRow(0);
            plan.getRow(0).createCell(prevCol0 - 1).setCellValue(75);
            plan.getRow(0).createCell(prevCol0).setCellFormula("B1+1");

            // 行2（PCBA）：前一列只有数值（模拟共享公式从属格读不出文本）
            plan.createRow(1);
            plan.getRow(1).createCell(prevCol0 - 1).setCellValue(59);
            plan.getRow(1).createCell(prevCol0).setCellValue(60);

            // 表头
            plan.createRow(2);
            plan.getRow(2).createCell(monthCol0).setCellValue("Dec-26");
            plan.getRow(2).createCell(monthCol0 + 1).setCellValue("Jan-27");

            plan.createRow(3).createCell(monthCol0).setCellValue(400);

            FirstMonthToWeekSplitter.split(wb);

            String[] optics = {"C1+1", "D1+1", "E1+1", "F1+1"};
            for (int i = 0; i < 4; i++) {
                assertEquals(optics[i],
                        normalizeFormula(BottleneckExcelUtils.cellFormulaText(plan, 0, monthCol0 + i)),
                        "光学周" + (i + 1));
            }
            // PCBA：合成 C2+1 起右填，不再留空
            String[] pcba = {"C2+1", "D2+1", "E2+1", "F2+1"};
            for (int i = 0; i < 4; i++) {
                String actual = normalizeFormula(BottleneckExcelUtils.cellFormulaText(plan, 1, monthCol0 + i));
                assertEquals(pcba[i], actual, "PCBA周" + (i + 1) + " 不应为空");
            }
        }
    }

    /**
     * 共享公式从属格误带主格行号：应纠正到本行后再整式右填满四周。
     */
    @Test
    void plan_aboveHeader_sharedFormulaSlave_expandsPerRow() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plan = wb.createSheet(BottleneckConstants.SHEET_PLAN);
            int monthCol0 = BottleneckConstants.PLAN_COL_WEEK_START - 1;
            int prevCol0 = monthCol0 - 1;

            plan.createRow(0);
            plan.getRow(0).createCell(prevCol0 - 1).setCellValue(10);
            XSSFCell master = (XSSFCell) plan.getRow(0).createCell(prevCol0);
            master.setCellFormula("B1+1");

            plan.createRow(1);
            plan.getRow(1).createCell(prevCol0 - 1).setCellValue(20);
            XSSFCell slave = (XSSFCell) plan.getRow(1).createCell(prevCol0);
            // 模拟共享从属格：只有 t=shared si，无公式文本；若读到主格公式则行号为 1
            CTCell ct = slave.getCTCell();
            CTCellFormula cf = ct.isSetF() ? ct.getF() : ct.addNewF();
            cf.setT(STCellFormulaType.SHARED);
            cf.setSi(0);
            cf.setStringValue("");
            master.getCTCell().getF().setT(STCellFormulaType.SHARED);
            master.getCTCell().getF().setSi(0);
            master.getCTCell().getF().setRef("C1:C2");
            // 强制从属格侧也带上误读的主格公式文本（部分文件会这样）
            slave.getCTCell().getF().setStringValue("B1+1");

            plan.createRow(2);
            plan.getRow(2).createCell(monthCol0).setCellValue("Dec-26");
            plan.getRow(2).createCell(monthCol0 + 1).setCellValue("Jan-27");
            plan.createRow(3).createCell(monthCol0).setCellValue(8);

            FirstMonthToWeekSplitter.split(wb);

            assertEquals("C1+1", normalizeFormula(BottleneckExcelUtils.cellFormulaText(plan, 0, monthCol0)));
            String[] pcba = {"C2+1", "D2+1", "E2+1", "F2+1"};
            for (int i = 0; i < 4; i++) {
                assertEquals(pcba[i],
                        normalizeFormula(BottleneckExcelUtils.cellFormulaText(plan, 1, monthCol0 + i)),
                        "从属行周" + (i + 1) + " 应整式复制到本行");
            }
        }
    }

    /**
     * 瓶颈汇总明细缺口公式：结束列为相对引用，拆周后应右填递推（与未拆月列 AD/AE 递进同理），
     * 不是四周抄同一条 AF。
     */
    @Test
    void bottleneckGapFormula_relativeEndCol_driftsPerWeek() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plan = wb.createSheet(BottleneckConstants.SHEET_PLAN);
            int planMonth0 = BottleneckConstants.PLAN_COL_WEEK_START - 1;
            plan.createRow(0).createCell(planMonth0).setCellValue("Dec-26");
            plan.getRow(0).createCell(planMonth0 + 1).setCellValue("Jan-27");
            plan.createRow(1).createCell(planMonth0).setCellValue(400);

            Sheet sh = wb.createSheet(BottleneckConstants.OUT_PREFIX + "_GAP");
            int hdr = BottleneckConstants.ROW_HDR;
            int monthCol0 = BottleneckConstants.COL_WEEK_START - 1; // S
            int monthCol1 = monthCol0 + 1;
            String monthLet = BottleneckExcelUtils.colLetter(monthCol1); // S
            sh.createRow(hdr - 1).createCell(monthCol0).setCellValue("Dec-26");
            sh.getRow(hdr - 1).createCell(monthCol0 + 1).setCellValue("Jan-27");

            int dataRow0 = 8; // Excel 行 9
            sh.createRow(dataRow0);
            String src = "SUM($O9:$O13)+SUM($F9:$F13)-SUM($S9:" + monthLet + "10)+SUM($S11:" + monthLet + "11)";
            sh.getRow(dataRow0).createCell(monthCol0).setCellFormula(src);
            String janLet = BottleneckExcelUtils.colLetter(monthCol0 + 2);
            sh.getRow(dataRow0).createCell(monthCol0 + 1).setCellFormula(
                    "SUM($O9:$O13)+SUM($F9:$F13)-SUM($S9:" + janLet + "10)+SUM($S11:" + janLet + "11)");

            FirstMonthToWeekSplitter.split(wb);

            for (int i = 0; i < 4; i++) {
                String expectedEnd = BottleneckExcelUtils.colLetter(monthCol1 + i);
                String predicted = normalizeFormula(
                        BottleneckExcelUtils.shiftFormulaRefsForWeekSplit(src, i, monthCol1));
                String actual = normalizeFormula(
                        BottleneckExcelUtils.cellFormulaText(sh, dataRow0, monthCol0 + i));
                assertEquals(predicted, actual, "周" + (i + 1) + " 公式应右填漂移");
                assertTrue(actual.contains(":" + expectedEnd + "10"),
                        "周" + (i + 1) + " 结束列应为 " + expectedEnd + "，实际=" + actual);
            }
            assertTrue(!normalizeFormula(BottleneckExcelUtils.cellFormulaText(sh, dataRow0, monthCol0))
                    .equals(normalizeFormula(BottleneckExcelUtils.cellFormulaText(sh, dataRow0, monthCol0 + 1))));

            int janCol0 = monthCol0 + 4;
            String janActual = normalizeFormula(
                    BottleneckExcelUtils.cellFormulaText(sh, dataRow0, janCol0));
            String janEnd = BottleneckExcelUtils.colLetter(janCol0 + 1);
            assertTrue(janActual.contains(":" + janEnd + "10"),
                    "未拆月列结束列应为自身 " + janEnd + "，实际=" + janActual);
        }
    }

    /**
     * 改前 vs 改后对照：料号块 6 行公式。
     * <p>改前（仅相对列右填）：组头/主需求/其他/到料四周锁死原绝对列；仅缺口结束列递推。
     * <p>改后（绝对列+源表首周一并漂移）：六行四周均按周递推。
     */
    @Test
    void allBlockRows_beforeAfterFormulaCompare() throws Exception {
        String[] weeks = BottleneckPlanWeekHdr.fourWeekRangeHeaders(2026, 12);
        int planAnchor = BottleneckConstants.PLAN_COL_WEEK_START; // D
        int arriveAnchor = 2; // B
        int rdWeek0 = 5; // E
        int monthCol0 = BottleneckConstants.COL_WEEK_START - 1; // S
        int monthCol1 = monthCol0 + 1;
        String m = BottleneckExcelUtils.colLetter(monthCol1);
        String rdLet = BottleneckExcelUtils.colLetter(rdWeek0);

        String fGroup = "投产计划!$D$2";
        String fMain = "$" + m + "$3*$Q$4";
        String fOther = "SUMIFS(RD总需求!$" + rdLet + "$2:$" + rdLet + "$100,$A$2:$A$100,$I4)";
        String fArr = "XLOOKUP($I5,到料计划!$A$2:$A$100,到料计划!$B$2:$B$100,0)";
        String fProd = "SUM($O6:$O6)-SUM($S6:" + m + "6)+SUM($S7:" + m + "7)";
        String fOrd = "SUM($O8:$O8)-SUM($S8:" + m + "8)";

        // —— 改前预测：仅 relative shift（旧逻辑）——
        String[] oldGroup = new String[4];
        String[] oldMain = new String[4];
        String[] oldOther = new String[4];
        String[] oldArr = new String[4];
        String[] oldProd = new String[4];
        String[] oldOrd = new String[4];
        for (int i = 0; i < 4; i++) {
            oldGroup[i] = normalizeFormula(BottleneckExcelUtils.shiftFormulaRefs(fGroup, i, 0));
            oldMain[i] = normalizeFormula(BottleneckExcelUtils.shiftFormulaRefs(fMain, i, 0));
            oldOther[i] = normalizeFormula(BottleneckExcelUtils.shiftFormulaRefs(fOther, i, 0));
            oldArr[i] = normalizeFormula(BottleneckExcelUtils.shiftFormulaRefs(fArr, i, 0));
            oldProd[i] = normalizeFormula(BottleneckExcelUtils.shiftFormulaRefs(fProd, i, 0));
            oldOrd[i] = normalizeFormula(BottleneckExcelUtils.shiftFormulaRefs(fOrd, i, 0));
        }
        // 旧逻辑：绝对引用四周相同
        assertEquals(oldGroup[0], oldGroup[1], "改前组头四周应相同（复现旧问题）");
        assertEquals(oldMain[0], oldMain[3], "改前主需求四周应相同（复现旧问题）");
        assertEquals(oldOther[0], oldOther[2], "改前其他机种四周应相同（复现旧问题）");
        assertEquals(oldArr[0], oldArr[1], "改前到料四周应相同（复现旧问题）");
        // 旧逻辑：缺口相对结束列会递推
        assertTrue(!oldProd[0].equals(oldProd[1]), "改前投产缺口结束列已递推");
        assertTrue(!oldOrd[0].equals(oldOrd[1]), "改前订单缺口结束列已递推");

        // —— 改后实际 ——
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plan = wb.createSheet(BottleneckConstants.SHEET_PLAN);
            plan.createRow(0).createCell(planAnchor - 1).setCellValue("Dec-26");
            plan.getRow(0).createCell(planAnchor).setCellValue("Jan-27");
            plan.createRow(1).createCell(planAnchor - 1).setCellValue(400);

            Sheet arrive = wb.createSheet(BottleneckConstants.SHEET_ARRIVE);
            arrive.createRow(0).createCell(0).setCellValue("料号");
            arrive.getRow(0).createCell(1).setCellValue("Dec-26");
            arrive.getRow(0).createCell(2).setCellValue("Jan-27");
            arrive.createRow(1).createCell(0).setCellValue("PN1");
            arrive.getRow(1).createCell(1).setCellValue(8);

            Sheet rd = wb.createSheet(BottleneckConstants.SHEET_RD);
            rd.createRow(0).createCell(rdWeek0 - 1).setCellValue(weeks[0]);
            rd.getRow(0).createCell(rdWeek0).setCellValue(weeks[1]);

            Sheet sh = wb.createSheet(BottleneckConstants.OUT_PREFIX + "_BLK");
            int hdr = BottleneckConstants.ROW_HDR;
            sh.createRow(hdr - 1).createCell(monthCol0).setCellValue("Dec-26");
            sh.getRow(hdr - 1).createCell(monthCol0 + 1).setCellValue("Jan-27");

            int groupR = 2, mainR = 3, otherR = 4, arrR = 5, prodR = 6, ordR = 7;
            sh.createRow(groupR).createCell(monthCol0).setCellFormula(fGroup);
            sh.createRow(mainR).createCell(monthCol0).setCellFormula(fMain);
            sh.createRow(otherR).createCell(monthCol0).setCellFormula(fOther);
            sh.createRow(arrR).createCell(monthCol0).setCellFormula(fArr);
            sh.createRow(prodR).createCell(monthCol0).setCellFormula(fProd);
            sh.createRow(ordR).createCell(monthCol0).setCellFormula(fOrd);

            FirstMonthToWeekSplitter.split(wb);

            int[] drift = new int[]{monthCol1, planAnchor, arriveAnchor, rdWeek0};
            StringBuilder report = new StringBuilder();
            report.append("\n======== 拆月公式 改前 vs 改后 ========\n");

            String[] rows = {"制程组头", "主需求", "其他机种", "到料计划", "投产缺口", "订单缺口"};
            int[] rowIdx = {groupR, mainR, otherR, arrR, prodR, ordR};
            String[][] oldAll = {oldGroup, oldMain, oldOther, oldArr, oldProd, oldOrd};
            String[] srcAll = {fGroup, fMain, fOther, fArr, fProd, fOrd};

            for (int r = 0; r < rows.length; r++) {
                report.append("--- ").append(rows[r]).append(" ---\n");
                report.append("  拆前月列: ").append(normalizeFormula(srcAll[r])).append("\n");
                for (int i = 0; i < 4; i++) {
                    String actual = normalizeFormula(
                            BottleneckExcelUtils.cellFormulaText(sh, rowIdx[r], monthCol0 + i));
                    String predicted = normalizeFormula(
                            BottleneckExcelUtils.shiftFormulaRefsForWeekSplit(srcAll[r], i, drift));
                    assertEquals(predicted, actual,
                            rows[r] + " 周" + (i + 1) + " 预测 vs 实际");
                    report.append("  周").append(i + 1)
                            .append(" 改前=").append(oldAll[r][i])
                            .append("\n       改后=").append(actual)
                            .append(oldAll[r][i].equals(actual) ? "  [=]" : "  [已漂移]")
                            .append("\n");
                }
            }
            System.out.println(report);

            // 改后：六行四周均互不相同（相对或绝对递推）
            for (int r = 0; r < rowIdx.length; r++) {
                String w0 = normalizeFormula(BottleneckExcelUtils.cellFormulaText(sh, rowIdx[r], monthCol0));
                String w1 = normalizeFormula(BottleneckExcelUtils.cellFormulaText(sh, rowIdx[r], monthCol0 + 1));
                assertTrue(!w0.equals(w1), "改后 " + rows[r] + " 周1≠周2");
            }

            // 关键锚点断言
            assertTrue(normalizeFormula(BottleneckExcelUtils.cellFormulaText(sh, groupR, monthCol0 + 2))
                    .contains("$F$2"), "组头周3 → 投产 F");
            assertTrue(normalizeFormula(BottleneckExcelUtils.cellFormulaText(sh, mainR, monthCol0 + 1))
                    .startsWith("$T$3"), "主需求周2 → $T$3");
            assertTrue(normalizeFormula(BottleneckExcelUtils.cellFormulaText(sh, otherR, monthCol0 + 3))
                    .contains("$H$2:$H$100"), "其他机种周4 → RD H");
            assertTrue(normalizeFormula(BottleneckExcelUtils.cellFormulaText(sh, arrR, monthCol0 + 2))
                    .contains("到料计划!$D$"), "到料周3 → 到料 D");
            // 缺口：累计起点 $S 保留，结束列递推到本周
            String prodW2 = normalizeFormula(BottleneckExcelUtils.cellFormulaText(sh, prodR, monthCol0 + 1));
            assertTrue(prodW2.contains("$S6") && prodW2.contains(":T6"),
                    "投产缺口周2 应保留 $S 起点且结束到 T，实际=" + prodW2);
            String ordW3 = normalizeFormula(BottleneckExcelUtils.cellFormulaText(sh, ordR, monthCol0 + 2));
            assertTrue(ordW3.contains("$S8") && ordW3.contains(":U8"),
                    "订单缺口周3 应保留 $S 起点且结束到 U，实际=" + ordW3);
        }
    }

    private static String normalizeFormula(String f) {
        if (f == null) {
            return "";
        }
        String s = f.trim();
        if (s.startsWith("=")) {
            s = s.substring(1).trim();
        }
        // POI 落盘可能加 _xlfn. 前缀
        s = s.replace("_xlfn.", "");
        return s.replace(" ", "");
    }
}
