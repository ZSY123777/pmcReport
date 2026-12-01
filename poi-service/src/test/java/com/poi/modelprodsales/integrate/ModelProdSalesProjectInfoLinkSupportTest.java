package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
            String yieldFormula = yield.getCellFormula();
            assertTrue(yieldFormula.startsWith("AVERAGE("), yieldFormula);
            assertTrue(yieldFormula.contains("*AVERAGE("), yieldFormula);
            assertTrue(!yieldFormula.contains("$"), yieldFormula);
            int opticsExcel = start + 2;
            int moduleExcel = start + 3;
            for (int i = 0; i < 4; i++) {
                String col = org.apache.poi.ss.util.CellReference.convertNumToColString(week + i);
                assertTrue(yieldFormula.contains(col + opticsExcel), yieldFormula);
                assertTrue(yieldFormula.contains(col + moduleExcel), yieldFormula);
            }
            assertTrue(yield.getCellStyle().getLocked());
            assertEquals("0%", yield.getCellStyle().getDataFormatString());

            Cell plantDept = plant.getRow(data).getCell(0);
            assertEquals(CellType.FORMULA, plantDept.getCellType());
            assertEquals("'项目'!A" + (start + 1), plantDept.getCellFormula());
            Cell plantNext = plant.getRow(data + 1).getCell(0);
            assertEquals(CellType.BLANK, plantNext.getCellType());
            assertTrue(merged(plant, data, data + ModelProdSalesLayout.ROWS_PER_BLOCK - 1, 0));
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
            assertEquals("'项目'!Q" + (start + 1), plantYield.getCellFormula());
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
