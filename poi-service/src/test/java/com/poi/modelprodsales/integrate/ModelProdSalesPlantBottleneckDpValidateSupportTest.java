package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 厂别表：瓶颈投产-物料 > 投产计划-DP 时标红并提醒，不抛错。
 */
class ModelProdSalesPlantBottleneckDpValidateSupportTest {

    @Test
    void marksRedAndWarnsWhenBottleneckExceedsDp() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("1000");
            writeMinimalPlantBlock(sheet, 100, 50);
            List<String> warnings = assertDoesNotThrow(
                    () -> ModelProdSalesPlantBottleneckDpValidateSupport.validateAfterEvaluate(wb, null));
            assertEquals(1, warnings.size());
            assertTrue(warnings.get(0).contains("瓶颈投产-物料"));
            int dataStart = ModelProdSalesLayout.ROW_DATA_START - 1;
            int catCol = ModelProdSalesLayout.colItem();
            int dynCol = catCol + 1;
            Cell bn = sheet.getRow(dataStart + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL).getCell(dynCol);
            Cell dp = sheet.getRow(dataStart + ModelProdSalesLayout.ITEM_DP_PLAN).getCell(dynCol);
            assertEquals(FillPatternType.SOLID_FOREGROUND, bn.getCellStyle().getFillPattern());
            assertEquals(FillPatternType.SOLID_FOREGROUND, dp.getCellStyle().getFillPattern());
        }
    }

    @Test
    void noWarningWhenBottleneckWithinDp() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("1000");
            writeMinimalPlantBlock(sheet, 50, 100);
            List<String> warnings =
                    ModelProdSalesPlantBottleneckDpValidateSupport.validateAfterEvaluate(wb, null);
            assertTrue(warnings.isEmpty());
        }
    }

    @Test
    void skipsMonthAndTotalColumns() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("1000");
            int catCol = ModelProdSalesLayout.colItem();
            int monthCol = catCol + 2;
            int totalCol = catCol + 3;
            writeMinimalPlantBlock(sheet, 50, 100);
            Row header = sheet.getRow(ModelProdSalesLayout.ROW_HEADER - 1);
            header.createCell(monthCol).setCellValue("2026-11");
            header.createCell(totalCol).setCellValue("Total");
            int dataStart = ModelProdSalesLayout.ROW_DATA_START - 1;
            sheet.getRow(dataStart + ModelProdSalesLayout.ITEM_DP_PLAN)
                    .createCell(monthCol).setCellValue(0);
            sheet.getRow(dataStart + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL)
                    .createCell(monthCol).setCellValue(5000);
            sheet.getRow(dataStart + ModelProdSalesLayout.ITEM_DP_PLAN)
                    .createCell(totalCol).setCellValue(10);
            sheet.getRow(dataStart + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL)
                    .createCell(totalCol).setCellValue(999);
            List<String> warnings =
                    ModelProdSalesPlantBottleneckDpValidateSupport.validateAfterEvaluate(wb, null);
            assertTrue(warnings.isEmpty(), "月列/Total 不应计入: " + warnings);
        }
    }

    @Test
    void fallsBackToSummaryWhenNoPlantSheet() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("汇总");
            writeMinimalPlantBlock(sheet, 200, 10);
            List<String> warnings =
                    ModelProdSalesPlantBottleneckDpValidateSupport.validateAfterEvaluate(wb, null);
            assertEquals(1, warnings.size());
            assertTrue(warnings.get(0).contains("汇总"));
        }
    }

    private static void writeMinimalPlantBlock(Sheet sheet, double bn, double dp) {
        int header0 = ModelProdSalesLayout.ROW_HEADER - 1;
        int catCol = ModelProdSalesLayout.colItem();
        int dynCol = catCol + 1;
        int dataStart = ModelProdSalesLayout.ROW_DATA_START - 1;

        Row header = sheet.createRow(header0);
        header.createCell(catCol).setCellValue("类别");
        header.createCell(dynCol).setCellValue("26/9/8");

        for (int i = 0; i < ModelProdSalesLayout.ITEM_LABELS.length; i++) {
            Row row = sheet.createRow(dataStart + i);
            row.createCell(0).setCellValue("P1");
            row.createCell(catCol).setCellValue(ModelProdSalesLayout.ITEM_LABELS[i]);
            if (i == ModelProdSalesLayout.ITEM_DP_PLAN) {
                row.createCell(dynCol).setCellValue(dp);
            } else if (i == ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL) {
                row.createCell(dynCol).setCellValue(bn);
            }
        }
    }
}
