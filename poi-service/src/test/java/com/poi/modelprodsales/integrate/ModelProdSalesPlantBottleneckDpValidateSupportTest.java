package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesWorkbookFinish;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 厂别表：瓶颈投产-物料 > 投产计划-DP 时标红并提醒，不抛错。
 */
class ModelProdSalesPlantBottleneckDpValidateSupportTest {

    private static final YearMonth SEP = YearMonth.of(2026, 9);
    private static final YearMonth OCT = YearMonth.of(2026, 10);

    @Test
    void marksRedAndWarnsWhenBottleneckExceedsDp() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("1000");
            writeMinimalPlantBlock(sheet, 100, 50);
            List<String> warnings = assertDoesNotThrow(
                    () -> ModelProdSalesPlantBottleneckDpValidateSupport
                            .validateAfterEvaluate(wb, null, SEP));
            assertEquals(1, warnings.size());
            assertTrue(warnings.get(0).contains("瓶颈投产-物料"));
            int dataStart = ModelProdSalesLayout.rowDataStart() - 1;
            int catCol = ModelProdSalesLayout.colItem();
            int dynCol = catCol + 1;
            Cell bn = sheet.getRow(dataStart + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL).getCell(dynCol);
            Cell dp = sheet.getRow(dataStart + ModelProdSalesLayout.ITEM_DP_PLAN).getCell(dynCol);
            assertEquals(FillPatternType.SOLID_FOREGROUND, bn.getCellStyle().getFillPattern());
            assertEquals(FillPatternType.SOLID_FOREGROUND, dp.getCellStyle().getFillPattern());
        }
    }

    @Test
    void skipsWeeksBeforeSelectedPeriodMonth() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("1000");
            // 周列 26/9/8：10 月版本不应比对 9 月周
            writeMinimalPlantBlock(sheet, 1000, 0);
            List<String> warnings = ModelProdSalesPlantBottleneckDpValidateSupport
                    .validateAfterEvaluate(wb, null, OCT);
            assertTrue(warnings.isEmpty(), "已选月之前的周不应告警: " + warnings);
        }
    }

    @Test
    void noWarningWhenBottleneckWithinDp() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("1000");
            writeMinimalPlantBlock(sheet, 50, 100);
            List<String> warnings =
                    ModelProdSalesPlantBottleneckDpValidateSupport.validateAfterEvaluate(wb, null, SEP);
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
            Row header = sheet.getRow(ModelProdSalesLayout.rowHeader() - 1);
            header.createCell(monthCol).setCellValue("2026-11");
            header.createCell(totalCol).setCellValue("Total");
            int dataStart = ModelProdSalesLayout.rowDataStart() - 1;
            sheet.getRow(dataStart + ModelProdSalesLayout.ITEM_DP_PLAN)
                    .createCell(monthCol).setCellValue(0);
            sheet.getRow(dataStart + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL)
                    .createCell(monthCol).setCellValue(5000);
            sheet.getRow(dataStart + ModelProdSalesLayout.ITEM_DP_PLAN)
                    .createCell(totalCol).setCellValue(10);
            sheet.getRow(dataStart + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL)
                    .createCell(totalCol).setCellValue(999);
            List<String> warnings =
                    ModelProdSalesPlantBottleneckDpValidateSupport.validateAfterEvaluate(wb, null, SEP);
            assertTrue(warnings.isEmpty(), "月列/Total 不应计入: " + warnings);
        }
    }

    @Test
    void fallsBackToSummaryWhenNoPlantSheet() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("汇总");
            writeMinimalPlantBlock(sheet, 200, 10);
            List<String> warnings =
                    ModelProdSalesPlantBottleneckDpValidateSupport.validateAfterEvaluate(wb, null, SEP);
            assertEquals(1, warnings.size());
            assertTrue(warnings.get(0).contains("汇总"));
        }
    }

    @Test
    void treatsEmptyBottleneckAsZeroAndStillCompares() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("1000");
            writeMinimalPlantBlockOptional(sheet, null, null);
            assertTrue(ModelProdSalesPlantBottleneckDpValidateSupport
                    .validateAfterEvaluate(wb, null, SEP).isEmpty());
        }
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("1000");
            writeMinimalPlantBlockOptional(sheet, 80.0, null);
            List<String> warnings =
                    ModelProdSalesPlantBottleneckDpValidateSupport.validateAfterEvaluate(wb, null, SEP);
            assertEquals(1, warnings.size());
            assertTrue(warnings.get(0).contains("空→0"));
        }
    }

    @Test
    void zeroBottleneckStillComparedAndDoesNotExceedPositiveDp() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("1000");
            writeMinimalPlantBlock(sheet, 0, 100);
            List<String> warnings =
                    ModelProdSalesPlantBottleneckDpValidateSupport.validateAfterEvaluate(wb, null, SEP);
            assertTrue(warnings.isEmpty(), "0 ≤ DP 不应标红: " + warnings);
        }
    }

    @Test
    void skipsLetFormulaDpSoPoiZeroCacheDoesNotFalseRed() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("1000");
            writeMinimalPlantBlockOptional(sheet, 500.0, null);
            int dataStart = ModelProdSalesLayout.rowDataStart() - 1;
            int dynCol = ModelProdSalesLayout.colItem() + 1;
            Cell dp = sheet.getRow(dataStart + ModelProdSalesLayout.ITEM_DP_PLAN).createCell(dynCol);
            // 与生成产销相同：中文 LET 落盘后 POI 缓存为 0，旧逻辑会误判 BN>DP
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                    dp, ModelProdSalesExcelFormula.safeDpPlanWeek("1000", "1", "1", null));
            assertTrue(ModelProdSalesPlantBottleneckDpValidateSupport
                    .isUnevaluableLetFormula(sheet, dataStart + ModelProdSalesLayout.ITEM_DP_PLAN, dynCol));
            List<String> warnings = ModelProdSalesPlantBottleneckDpValidateSupport
                    .validateAfterEvaluate(wb, null, SEP);
            assertTrue(warnings.isEmpty(), "LET 公式 DP 不可信为 0，不应误标红: " + warnings);
        }
    }

    @Test
    void redStaysAfterWriteWithoutProtectionOrMacro() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("1000");
            writeMinimalPlantBlock(sheet, 100, 50);
            Sheet project = wb.createSheet("项目");
            Row projectHeader = project.createRow(ModelProdSalesLayout.rowHeader() - 1);
            projectHeader.createCell(ModelProdSalesLayout.colItem()).setCellValue("类别");
            List<String> warnings = ModelProdSalesPlantBottleneckDpValidateSupport
                    .validateAfterEvaluate(wb, null, SEP);
            assertEquals(1, warnings.size());
            int dataStart = ModelProdSalesLayout.rowDataStart() - 1;
            int dynCol = ModelProdSalesLayout.colItem() + 1;
            Cell bn = sheet.getRow(dataStart + ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL).getCell(dynCol);
            assertEquals(FillPatternType.SOLID_FOREGROUND, bn.getCellStyle().getFillPattern());
            XSSFColor color = ((XSSFCellStyle) bn.getCellStyle()).getFillForegroundColorColor();
            byte[] rgb = color.getRGB();
            assertEquals((byte) 255, rgb[rgb.length - 3]);
            assertEquals((byte) 199, rgb[rgb.length - 2]);
            assertEquals((byte) 206, rgb[rgb.length - 1]);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            ModelProdSalesWorkbookFinish.write(wb, bos);
            byte[] out = bos.toByteArray();
            assertFalse(zipHas(out, "xl/vbaProject.bin"));
            assertFalse(zipTextHas(out, "sheetProtection"));
            assertFalse(((XSSFSheet) sheet).getCTWorksheet().isSetSheetProtection());
            assertFalse(((XSSFSheet) project).getCTWorksheet().isSetSheetProtection());
        }
    }

    private static boolean zipHas(byte[] zip, String name) throws Exception {
        ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zip));
        try {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (name.equals(entry.getName())) {
                    return true;
                }
            }
        } finally {
            zis.close();
        }
        return false;
    }

    private static boolean zipTextHas(byte[] zip, String text) throws Exception {
        ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zip));
        try {
            ZipEntry entry;
            byte[] buf = new byte[8192];
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory() || !entry.getName().endsWith(".xml")) {
                    continue;
                }
                StringBuilder sb = new StringBuilder();
                int n;
                while ((n = zis.read(buf)) >= 0) {
                    if (n > 0) {
                        sb.append(new String(buf, 0, n, java.nio.charset.StandardCharsets.UTF_8));
                    }
                }
                if (sb.indexOf(text) >= 0) {
                    return true;
                }
            }
        } finally {
            zis.close();
        }
        return false;
    }

    private static void writeMinimalPlantBlock(Sheet sheet, double bn, double dp) {
        writeMinimalPlantBlockOptional(sheet, bn, dp);
    }

    private static void writeMinimalPlantBlockOptional(Sheet sheet, Double bn, Double dp) {
        int header0 = ModelProdSalesLayout.rowHeader() - 1;
        int catCol = ModelProdSalesLayout.colItem();
        int dynCol = catCol + 1;
        int dataStart = ModelProdSalesLayout.rowDataStart() - 1;

        Row header = sheet.createRow(header0);
        header.createCell(catCol).setCellValue("类别");
        header.createCell(dynCol).setCellValue("26/9/8");

        for (int i = 0; i < ModelProdSalesLayout.ITEM_LABELS.length; i++) {
            Row row = sheet.createRow(dataStart + i);
            row.createCell(0).setCellValue("P1");
            row.createCell(catCol).setCellValue(ModelProdSalesLayout.ITEM_LABELS[i]);
            if (i == ModelProdSalesLayout.ITEM_DP_PLAN) {
                if (dp != null) {
                    row.createCell(dynCol).setCellValue(dp);
                }
            } else if (i == ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL) {
                if (bn != null) {
                    row.createCell(dynCol).setCellValue(bn);
                }
            }
        }
    }
}
