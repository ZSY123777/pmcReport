package com.poi.splitmonth;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import com.poi.bottleneck.integrate.BottleneckPlanWeekHdr;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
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
            assertEquals(150.0, BottleneckExcelUtils.cellDouble(out, 2, outWeek0 + 4), 1e-9);
        }
    }
}
