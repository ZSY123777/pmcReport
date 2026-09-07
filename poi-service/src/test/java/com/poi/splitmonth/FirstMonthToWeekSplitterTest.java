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
            String monthLet = BottleneckExcelUtils.colLetter(monthCol0 + 1); // S
            sh.createRow(hdr - 1).createCell(monthCol0).setCellValue("Dec-26");
            sh.getRow(hdr - 1).createCell(monthCol0 + 1).setCellValue("Jan-27");

            int dataRow0 = 8; // Excel 行 9
            sh.createRow(dataRow0);
            // 与现场一致：绝对 $O/$F/$S + 相对结束列（当前月列）
            String src = "SUM($O9:$O13)+SUM($F9:$F13)-SUM($S9:" + monthLet + "10)+SUM($S11:" + monthLet + "11)";
            sh.getRow(dataRow0).createCell(monthCol0).setCellFormula(src);
            // 右侧未拆月列：结束列递进（对照）
            String janLet = BottleneckExcelUtils.colLetter(monthCol0 + 2); // T before split → after split +3 = W
            sh.getRow(dataRow0).createCell(monthCol0 + 1).setCellFormula(
                    "SUM($O9:$O13)+SUM($F9:$F13)-SUM($S9:" + janLet + "10)+SUM($S11:" + janLet + "11)");

            FirstMonthToWeekSplitter.split(wb);

            String[] expectedEnds = new String[4];
            for (int i = 0; i < 4; i++) {
                expectedEnds[i] = BottleneckExcelUtils.colLetter(monthCol0 + 1 + i);
                String predicted = normalizeFormula(BottleneckExcelUtils.shiftFormulaRefs(src, i, 0));
                String actual = normalizeFormula(
                        BottleneckExcelUtils.cellFormulaText(sh, dataRow0, monthCol0 + i));
                assertEquals(predicted, actual, "周" + (i + 1) + " 公式应右填漂移");
                assertTrue(actual.contains(":" + expectedEnds[i] + "10"),
                        "周" + (i + 1) + " 结束列应为 " + expectedEnds[i] + "，实际=" + actual);
                assertTrue(!actual.matches("(?is).*/\\s*4(\\.0+)?$"), actual);
            }
            // 四周公式互不相同（相对结束列递进）
            assertTrue(!normalizeFormula(BottleneckExcelUtils.cellFormulaText(sh, dataRow0, monthCol0))
                    .equals(normalizeFormula(BottleneckExcelUtils.cellFormulaText(sh, dataRow0, monthCol0 + 1))));

            // 未拆的 Jan 月列：右移 3 列后仍在原公式基础上由 POI 校正；结束列相对引用随列走
            int janCol0 = monthCol0 + 4;
            String janActual = normalizeFormula(
                    BottleneckExcelUtils.cellFormulaText(sh, dataRow0, janCol0));
            String janEnd = BottleneckExcelUtils.colLetter(janCol0 + 1);
            assertTrue(janActual.contains(":" + janEnd + "10"),
                    "未拆月列结束列应为自身 " + janEnd + "，实际=" + janActual);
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
        return s.replace(" ", "");
    }
}
