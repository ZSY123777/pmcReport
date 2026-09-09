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
     * 原月列为公式时：第 1 周不残留月合计；绝对引用四周相同（已去 /4）。
     */
    @Test
    void firstWeekEqualsOtherWeeks_whenMonthCellIsFormula() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plan = wb.createSheet(BottleneckConstants.SHEET_PLAN);
            int weekStart = BottleneckConstants.PLAN_COL_WEEK_START - 1;
            plan.createRow(0).createCell(weekStart).setCellValue("Dec-26");
            plan.getRow(0).createCell(weekStart + 1).setCellValue("Jan-27");
            plan.createRow(1).createCell(0).setCellValue(8607);
            // 绝对列：右填漂移不应改引用
            plan.getRow(1).createCell(weekStart).setCellFormula("($A2)/4");
            plan.getRow(1).createCell(weekStart + 1).setCellValue(80);

            FirstMonthToWeekSplitter.split(wb);

            String f0 = normalizeFormula(BottleneckExcelUtils.cellFormulaText(plan.getRow(1).getCell(weekStart)));
            String f1 = normalizeFormula(BottleneckExcelUtils.cellFormulaText(plan.getRow(1).getCell(weekStart + 1)));
            String f2 = normalizeFormula(BottleneckExcelUtils.cellFormulaText(plan.getRow(1).getCell(weekStart + 2)));
            String f3 = normalizeFormula(BottleneckExcelUtils.cellFormulaText(plan.getRow(1).getCell(weekStart + 3)));
            assertTrue(!f0.contains("/4") && !f0.contains("/ 4"), "week0 不应再带 /4, formula=" + f0);
            assertEquals("($A2)", f0);
            assertEquals(f0, f1);
            assertEquals(f0, f2);
            assertEquals(f0, f3);

            wb.getCreationHelper().createFormulaEvaluator().evaluateAll();
            assertEquals(8607.0, BottleneckExcelUtils.cellDouble(plan, 1, weekStart), 1e-6);
            assertEquals(8607.0, BottleneckExcelUtils.cellDouble(plan, 1, weekStart + 1), 1e-6);
            assertEquals("Jan-27", BottleneckPlanWeekHdr.textAt(plan, 1, BottleneckConstants.PLAN_COL_WEEK_START + 4));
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
     * 对照：投产计划公式月 —— 绝对引用去 /4 后四周相同。
     */
    @Test
    void formulaMonthSplit_predictedFormulaAndValue_matchActual() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet(BottleneckConstants.SHEET_PLAN);
            int monthCol0 = BottleneckConstants.PLAN_COL_WEEK_START - 1; // D
            sh.createRow(0).createCell(monthCol0).setCellValue("Dec-26");
            sh.getRow(0).createCell(monthCol0 + 1).setCellValue("Jan-27");

            sh.createRow(1);
            sh.getRow(1).createCell(0).setCellValue(10);
            sh.getRow(1).createCell(1).setCellValue(20);
            sh.getRow(1).createCell(2).setCellValue(6);
            String srcFormula = "($A2+$B2-$C2)/4";
            sh.getRow(1).createCell(monthCol0).setCellFormula(srcFormula);
            sh.getRow(1).createCell(monthCol0 + 1).setCellValue(99);

            String predictedFormula = normalizeFormula(
                    FirstMonthToWeekSplitter.stripTrailingDivideByWeeks(srcFormula));
            assertEquals("($A2+$B2-$C2)", predictedFormula);
            double predictedValue = 10 + 20 - 6;

            FirstMonthToWeekSplitter.split(wb);

            String[] actualFormulas = new String[4];
            for (int i = 0; i < 4; i++) {
                actualFormulas[i] = normalizeFormula(
                        BottleneckExcelUtils.cellFormulaText(sh, 1, monthCol0 + i));
                assertTrue(!actualFormulas[i].matches("(?is).*/\\s*4(\\.0+)?$"),
                        "第" + (i + 1) + "周仍带 /4: " + actualFormulas[i]);
                assertEquals(predictedFormula, actualFormulas[i], "第" + (i + 1) + "周公式");
            }

            wb.getCreationHelper().createFormulaEvaluator().evaluateAll();
            for (int i = 0; i < 4; i++) {
                double actual = BottleneckExcelUtils.cellDouble(sh, 1, monthCol0 + i);
                assertEquals(predictedValue, actual, 1e-6,
                        "第" + (i + 1) + "周求值 预测=" + predictedValue + " 实际=" + actual
                                + " 公式=" + actualFormulas[i]);
            }

            assertEquals("Jan-27", BottleneckPlanWeekHdr.textAt(sh, 1,
                    BottleneckConstants.PLAN_COL_WEEK_START + 4));
            assertEquals(99.0, BottleneckExcelUtils.cellDouble(sh, 1, monthCol0 + 4), 1e-9);
        }
    }

    /**
     * 对照：数值月列仍应按月/4（与公式路径不同）。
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
