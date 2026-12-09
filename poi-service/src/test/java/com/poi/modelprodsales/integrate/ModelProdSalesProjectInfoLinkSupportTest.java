package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesProjectInfoLinkSupportTest {

    @Test
    void suiteFirstRowIsValue_othersAndPlantsPointAtIt() throws Exception {
        YearMonth anchor = YearMonth.of(2026, 11);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row head = project.createRow(header);
            head.createCell(0).setCellValue("部门");
            head.createCell(3).setCellValue("项目号");
            head.createCell(8).setCellValue("机种-DP/MRP");
            head.createCell(ModelProdSalesLayout.COL_TOTAL_YIELD).setCellValue("Total良率");
            head.createCell(ModelProdSalesLayout.COL_TOTAL_CYCLE).setCellValue("总生产周期");
            head.createCell(ModelProdSalesLayout.COL_PIC_VERSION).setCellValue("PIC版本");
            head.createCell(19).setCellValue("倍数");
            head.createCell(20).setCellValue("业务分类");
            int week = 21;
            head.createCell(week).setCellValue("26/11/1");
            head.createCell(week + 1).setCellValue("26/11/8");
            head.createCell(week + 2).setCellValue("26/11/15");
            head.createCell(week + 3).setCellValue("26/11/22");

            int start = header + 1;
            Row sales = project.createRow(start);
            sales.createCell(0).setCellValue("RD");
            sales.createCell(3).setCellValue("500603-2");
            sales.createCell(8).setCellValue("1.6T OSFP224 2xFR4 Gen2.0 SiP");
            sales.createCell(20).setCellValue("销售预测（1000）");
            Row optics = project.createRow(start + 1);
            optics.createCell(20).setCellValue("Optics良率");
            optics.createCell(week).setCellValue(0.9d);
            Row module = project.createRow(start + 2);
            module.createCell(20).setCellValue("Module 良率");
            module.createCell(week).setCellValue(0.8d);

            Sheet plant = wb.createSheet("1000");
            int plantHeader = ModelProdSalesLayout.rowHeader() - 1;
            Row plantHead = plant.createRow(plantHeader);
            for (int c = 0; c < ModelProdSalesLayout.FIXED_HEADERS.length; c++) {
                plantHead.createCell(c).setCellValue(ModelProdSalesLayout.FIXED_HEADERS[c]);
            }
            int data = ModelProdSalesLayout.rowDataStart() - 1;
            for (int i = 0; i < ModelProdSalesLayout.ROWS_PER_BLOCK; i++) {
                Row row = plant.createRow(data + i);
                if (i == 0) {
                    row.createCell(0).setCellValue("RD");
                    row.createCell(3).setCellValue("500603-2");
                    row.createCell(8).setCellValue("1.6T OSFP224 2xFR4 Gen2.0 SiP");
                    row.createCell(9).setCellValue("699");
                }
                row.createCell(ModelProdSalesLayout.COL_ITEM)
                        .setCellValue(ModelProdSalesLayout.ITEM_LABELS[i]);
            }

            ModelProdSalesProjectInfoLinkSupport.applyWorkbook(wb, anchor);

            Cell deptNext = project.getRow(start + 1).getCell(0);
            assertEquals(CellType.FORMULA, deptNext.getCellType());
            assertEquals("A" + (start + 1), deptNext.getCellFormula());
            assertTrue(merged(project, start, start + 2, 0));
            assertEquals("RD", project.getRow(start).getCell(0).getStringCellValue());

            Cell yield = project.getRow(start).getCell(ModelProdSalesLayout.COL_TOTAL_YIELD);
            assertEquals(CellType.FORMULA, yield.getCellType());
            String yieldFormula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(yield);
            assertTrue(yieldFormula.startsWith("IFERROR("), yieldFormula);
            assertTrue(yieldFormula.contains("\n"), yieldFormula);
            assertTrue(yieldFormula.contains("LET("), yieldFormula);
            assertTrue(yieldFormula.contains(")/("), yieldFormula);
            assertFalse(yieldFormula.contains("AVERAGE("), yieldFormula);
            assertFalse(yieldFormula.contains("100%"), yieldFormula);
            assertTrue(yieldFormula.contains("\"0%\""), yieldFormula);
            assertTrue(yieldFormula.endsWith(")"), yieldFormula);
            assertTrue(!yieldFormula.contains("$"), yieldFormula);
            int opticsExcel = start + 2;
            int moduleExcel = start + 3;
            String firstWeek = org.apache.poi.ss.util.CellReference.convertNumToColString(week);
            assertTrue(yieldFormula.contains(firstWeek + opticsExcel + "*" + firstWeek + moduleExcel),
                    yieldFormula);
            for (int i = 0; i < 4; i++) {
                String col = org.apache.poi.ss.util.CellReference.convertNumToColString(week + i);
                assertTrue(yieldFormula.contains(col + opticsExcel), yieldFormula);
                assertTrue(yieldFormula.contains(col + moduleExcel), yieldFormula);
            }
            assertFalse(yield.getCellStyle().getLocked());
            assertEquals("0%", yield.getCellStyle().getDataFormatString());

            Cell plantDept = plant.getRow(data).getCell(0);
            assertEquals(CellType.FORMULA, plantDept.getCellType());
            assertEquals("项目!A" + (start + 1), plantDept.getCellFormula());
            Cell plantModel = plant.getRow(data).getCell(8);
            assertEquals(CellType.FORMULA, plantModel.getCellType());
            assertEquals("项目!I" + (start + 1), plantModel.getCellFormula());
            Cell plantNext = plant.getRow(data + 1).getCell(0);
            assertEquals(CellType.FORMULA, plantNext.getCellType());
            assertEquals("项目!A" + (start + 1), plantNext.getCellFormula());
            assertFalse(merged(plant, data, data + ModelProdSalesLayout.ROWS_PER_BLOCK - 1, 0));
            boolean plantHasMultiplier = false;
            short plantLast = plantHead.getLastCellNum();
            for (int c = 0; c < plantLast; c++) {
                if ("倍数".equals(plantHead.getCell(c).getStringCellValue())) {
                    plantHasMultiplier = true;
                }
            }
            assertTrue(!plantHasMultiplier);
            Cell plantYield = plant.getRow(data).getCell(ModelProdSalesLayout.COL_TOTAL_YIELD);
            assertEquals(CellType.FORMULA, plantYield.getCellType());
            assertEquals("项目!Q" + (start + 1), plantYield.getCellFormula());
            Cell plantYieldNext = plant.getRow(data + 1).getCell(ModelProdSalesLayout.COL_TOTAL_YIELD);
            assertEquals(CellType.FORMULA, plantYieldNext.getCellType());
            assertEquals("项目!Q" + (start + 1), plantYieldNext.getCellFormula());

            ModelProdSalesHistoryLockSupport.lockBeforeAnchor(wb, anchor);
            Cell biz = project.getRow(start).getCell(20);
            assertTrue(biz.getCellStyle().getLocked());
            assertTrue(biz.getCellStyle().getFillPattern() != FillPatternType.SOLID_FOREGROUND);
            assertTrue(!project.getRow(start).getCell(0).getCellStyle().getLocked());
            assertTrue(deptNext.getCellStyle().getLocked());
            Cell plantCat = plant.getRow(data).getCell(ModelProdSalesLayout.COL_ITEM);
            assertTrue(plantCat.getCellStyle().getLocked());
            assertTrue(plantCat.getCellStyle().getFillPattern() != FillPatternType.SOLID_FOREGROUND);
        }
    }

    @Test
    void nextMonthYieldPointsAtThatMonthsWeeks() throws Exception {
        YearMonth nov = YearMonth.of(2026, 11);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row head = project.createRow(header);
            head.createCell(0).setCellValue("部门");
            head.createCell(ModelProdSalesLayout.COL_TOTAL_YIELD).setCellValue("Total良率");
            head.createCell(20).setCellValue("业务分类");
            int novWeek = 21;
            int decWeek = 25;
            head.createCell(novWeek).setCellValue("26/11/1");
            head.createCell(novWeek + 1).setCellValue("26/11/8");
            head.createCell(novWeek + 2).setCellValue("26/11/15");
            head.createCell(novWeek + 3).setCellValue("26/11/22");
            head.createCell(decWeek).setCellValue("26/12/1");
            head.createCell(decWeek + 1).setCellValue("26/12/8");
            head.createCell(decWeek + 2).setCellValue("26/12/15");
            head.createCell(decWeek + 3).setCellValue("26/12/22");
            int start = header + 1;
            project.createRow(start).createCell(20).setCellValue("销售预测（1000）");
            project.createRow(start + 1).createCell(20).setCellValue("Optics良率");
            project.createRow(start + 2).createCell(20).setCellValue("Module 良率");

            ModelProdSalesProjectInfoLinkSupport.applyWorkbook(wb, nov);
            int opticsExcel = start + 2;
            String novCol = org.apache.poi.ss.util.CellReference.convertNumToColString(novWeek);
            String decCol = org.apache.poi.ss.util.CellReference.convertNumToColString(decWeek);
            String now = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(
                    project.getRow(start).getCell(ModelProdSalesLayout.COL_TOTAL_YIELD));
            assertTrue(now.contains(novCol + opticsExcel), now);
            assertFalse(now.contains(decCol + opticsExcel), now);

            ModelProdSalesProjectInfoLinkSupport.rewriteTotalYield(project, YearMonth.of(2026, 12));
            String next = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(
                    project.getRow(start).getCell(ModelProdSalesLayout.COL_TOTAL_YIELD));
            assertTrue(next.startsWith("IFERROR("), next);
            assertTrue(next.contains("\n"), next);
            assertTrue(next.contains("LET("), next);
            assertFalse(next.contains("100%"), next);
            assertTrue(next.contains(decCol + opticsExcel), next);
            assertFalse(next.contains(novCol + opticsExcel), next);
            assertTrue(next.contains("\"0%\""), next);
            assertTrue(next.endsWith(")"), next);
            assertFalse(next.contains("$"), next);
        }
    }

    @Test
    void refreshProjectYieldAndThirdGroup_usesTargetMonth() throws Exception {
        // 当月=目标月：统一收尾把 Total良率改到 12 月四周，并把 11 月周折进第三组合
        YearMonth target = YearMonth.of(2026, 12);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row head = project.createRow(header);
            head.createCell(0).setCellValue("部门");
            head.createCell(ModelProdSalesLayout.COL_TOTAL_YIELD).setCellValue("Total良率");
            head.createCell(20).setCellValue("业务分类");
            int novWeek = 21;
            int decWeek = 25;
            head.createCell(novWeek).setCellValue("26/11/1");
            head.createCell(novWeek + 1).setCellValue("26/11/8");
            head.createCell(novWeek + 2).setCellValue("26/11/15");
            head.createCell(novWeek + 3).setCellValue("26/11/22");
            head.createCell(decWeek).setCellValue("26/12/1");
            head.createCell(decWeek + 1).setCellValue("26/12/8");
            head.createCell(decWeek + 2).setCellValue("26/12/15");
            head.createCell(decWeek + 3).setCellValue("26/12/22");
            int start = header + 1;
            project.createRow(start).createCell(20).setCellValue("销售预测（1000）");
            project.createRow(start + 1).createCell(20).setCellValue("Optics良率");
            project.createRow(start + 2).createCell(20).setCellValue("Module 良率");

            ModelProdSalesProjectInfoLinkSupport.applyWorkbook(wb, YearMonth.of(2026, 11));
            ModelProdSalesProjectInfoLinkSupport.refreshProjectYieldAndThirdGroup(wb, target);

            int opticsExcel = start + 2;
            String novCol = org.apache.poi.ss.util.CellReference.convertNumToColString(novWeek);
            String decCol = org.apache.poi.ss.util.CellReference.convertNumToColString(decWeek);
            String formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(
                    project.getRow(start).getCell(ModelProdSalesLayout.COL_TOTAL_YIELD));
            assertTrue(formula.contains(decCol + opticsExcel), formula);
            assertFalse(formula.contains(novCol + opticsExcel), formula);
            assertTrue(project.isColumnHidden(novWeek));
            assertFalse(project.isColumnHidden(decWeek));
        }
    }

    private static boolean merged(Sheet sheet, int start, int end, int col) {
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getFirstRow() == start && region.getLastRow() == end
                    && region.getFirstColumn() == col && region.getLastColumn() == col) {
                return true;
            }
        }
        return false;
    }

    @Test
    void eachSheetLinksInProjectOrderAndDoesNotStealRows() throws Exception {
        YearMonth anchor = YearMonth.of(2026, 11);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row head = project.createRow(header);
            head.createCell(0).setCellValue("部门");
            head.createCell(3).setCellValue("项目号");
            head.createCell(8).setCellValue("机种-DP/MRP");
            head.createCell(20).setCellValue("业务分类");
            int first = header + 1;
            int second = first + 6;
            fillProjectSuite(project, first, "RD", "P-A", "Model-A");
            fillProjectSuite(project, second, "QC", "P-B", "Model-B");

            int plantHeader = ModelProdSalesLayout.rowHeader() - 1;
            int data = ModelProdSalesLayout.rowDataStart() - 1;
            Sheet plant1000 = plantSheet(wb, "1000", plantHeader, data);
            fillPlantBlock(plant1000, data, "RD", "P-A", "Model-A");
            fillPlantBlock(plant1000, data + ModelProdSalesLayout.ROWS_PER_BLOCK, "QC", "P-B", "Model-B");
            Sheet plant5000 = plantSheet(wb, "5000", plantHeader, data);
            fillPlantBlock(plant5000, data, "RD", "P-A", "Model-A");
            fillPlantBlock(plant5000, data + ModelProdSalesLayout.ROWS_PER_BLOCK, "QC", "P-B", "Model-B");

            Sheet group = wb.createSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            int groupHeader = ModelProdSalesLayout.groupSummaryHeaderRow0();
            int groupData = ModelProdSalesLayout.groupSummaryDataStartRow0();
            Row groupHead = group.createRow(groupHeader);
            for (int c = 0; c < ModelProdSalesLayout.FIXED_HEADERS.length; c++) {
                groupHead.createCell(c).setCellValue(ModelProdSalesLayout.FIXED_HEADERS[c]);
            }
            fillGroupBlock(group, groupData, "RD", "P-A", "Model-A");
            fillGroupBlock(group, groupData + ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK, "QC", "P-B", "Model-B");

            ModelProdSalesProjectInfoLinkSupport.applyWorkbook(wb, anchor);

            assertEquals("项目!A" + (first + 1), plant1000.getRow(data).getCell(0).getCellFormula());
            assertEquals("项目!A" + (second + 1),
                    plant1000.getRow(data + ModelProdSalesLayout.ROWS_PER_BLOCK).getCell(0).getCellFormula());
            assertEquals("项目!A" + (first + 1), plant5000.getRow(data).getCell(0).getCellFormula());
            assertEquals("项目!A" + (second + 1),
                    plant5000.getRow(data + ModelProdSalesLayout.ROWS_PER_BLOCK).getCell(0).getCellFormula());
            assertEquals("项目!A" + (first + 1), group.getRow(groupData).getCell(0).getCellFormula());
            assertEquals("项目!A" + (second + 1),
                    group.getRow(groupData + ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK).getCell(0).getCellFormula());
        }
    }

    @Test
    void sameProjectNoDoesNotPointAtTheFirstSuite() throws Exception {
        YearMonth anchor = YearMonth.of(2026, 11);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int header = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row head = project.createRow(header);
            head.createCell(0).setCellValue("部门");
            head.createCell(3).setCellValue("项目号");
            head.createCell(8).setCellValue("机种-DP/MRP");
            head.createCell(20).setCellValue("业务分类");
            int first = header + 1;
            int second = first + 6;
            fillProjectSuite(project, first, "RD", "P-1", "Model-A");
            fillProjectSuite(project, second, "RD", "P-1", "Model-B");

            int plantHeader = ModelProdSalesLayout.rowHeader() - 1;
            int data = ModelProdSalesLayout.rowDataStart() - 1;
            Sheet plant = plantSheet(wb, "1000", plantHeader, data);
            fillPlantBlock(plant, data, "RD", "P-1", "Model-A");
            int secondBlock = data + ModelProdSalesLayout.ROWS_PER_BLOCK;
            fillPlantBlock(plant, secondBlock, "其他部门", "P-1", "Model-B");
            plant.getRow(secondBlock).createCell(30).setCellFormula("项目!A" + (second + 1));

            ModelProdSalesProjectInfoLinkSupport.applyWorkbook(wb, anchor);

            assertEquals("项目!A" + (first + 1), plant.getRow(data).getCell(0).getCellFormula());
            assertEquals("项目!I" + (second + 1), plant.getRow(secondBlock).getCell(8).getCellFormula());
        }
    }

    private static void fillProjectSuite(Sheet project, int row0, String dept, String projectNo, String model) {
        Row sales = project.createRow(row0);
        sales.createCell(0).setCellValue(dept);
        sales.createCell(3).setCellValue(projectNo);
        sales.createCell(8).setCellValue(model);
        sales.createCell(20).setCellValue("销售预测（1000）");
        Row next = project.createRow(row0 + 1);
        next.createCell(20).setCellValue("Optics良率");
    }

    private static Sheet plantSheet(XSSFWorkbook wb, String name, int header0, int data0) {
        Sheet plant = wb.createSheet(name);
        Row head = plant.createRow(header0);
        for (int c = 0; c < ModelProdSalesLayout.FIXED_HEADERS.length; c++) {
            head.createCell(c).setCellValue(ModelProdSalesLayout.FIXED_HEADERS[c]);
        }
        return plant;
    }

    private static void fillPlantBlock(Sheet plant, int row0, String dept, String projectNo, String model) {
        for (int i = 0; i < ModelProdSalesLayout.ROWS_PER_BLOCK; i++) {
            Row row = plant.createRow(row0 + i);
            if (i == 0) {
                row.createCell(0).setCellValue(dept);
                row.createCell(3).setCellValue(projectNo);
                row.createCell(8).setCellValue(model);
            }
            row.createCell(ModelProdSalesLayout.COL_ITEM)
                    .setCellValue(ModelProdSalesLayout.PLANT_SUITE_LABELS[i]);
        }
    }

    private static void fillGroupBlock(Sheet group, int row0, String dept, String projectNo, String model) {
        for (int i = 0; i < ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK; i++) {
            Row row = group.createRow(row0 + i);
            if (i == 0) {
                row.createCell(0).setCellValue(dept);
                row.createCell(3).setCellValue(projectNo);
                row.createCell(8).setCellValue(model);
            }
            row.createCell(ModelProdSalesLayout.COL_ITEM)
                    .setCellValue(ModelProdSalesLayout.GROUP_SUITE_LABELS[i]);
        }
    }

    @Test
    void blankAnchorMonthYieldStaysEmpty() {
        YearMonth anchor = YearMonth.of(2026, 11);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("产销数据");
            int header = 13;
            Row head = sheet.createRow(header);
            head.createCell(0).setCellValue("部门");
            head.createCell(1).setCellValue("业务分类");
            head.createCell(2).setCellValue("26/11/1");
            head.createCell(3).setCellValue("26/11/8");
            head.createCell(4).setCellValue("26/11/15");
            head.createCell(5).setCellValue("26/11/22");
            Row sales = sheet.createRow(14);
            sales.createCell(1).setCellValue("销售预测（1000）");
            Row optics = sheet.createRow(15);
            optics.createCell(1).setCellValue("Optics良率");
            optics.createCell(2).setCellValue(0.9d);
            Row module = sheet.createRow(16);
            module.createCell(1).setCellValue("Module 良率");
            module.createCell(2).setCellValue(0.8d);

            ModelProdSalesProjectInfoLinkSupport.applyGeneratedDefaults(sheet, header, anchor);
            assertEquals(0.9d, optics.getCell(2).getNumericCellValue(), 0.0001d);
            assertNull(optics.getCell(3));
            assertNull(optics.getCell(5));
            assertNull(module.getCell(3));
            assertNull(module.getCell(5));
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }
}
