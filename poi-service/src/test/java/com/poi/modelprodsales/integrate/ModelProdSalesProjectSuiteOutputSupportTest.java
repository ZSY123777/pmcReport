package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesProjectSuiteOutputSupportTest {

    @Test
    void insertsTenRows_diffFormulaGrayLock_keepsYieldRows() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row header = sheet.createRow(header0);
            header.createCell(0).setCellValue("业务分类");
            header.createCell(1).setCellValue("26/11/1");
            header.createCell(2).setCellValue("2026-12");

            Row sales = sheet.createRow(header0 + 1);
            sales.createCell(0).setCellValue("销售预测（1000）");
            sales.createCell(1).setCellValue(8);
            Row material = sheet.createRow(header0 + 2);
            material.createCell(0).setCellValue("瓶颈物料");
            Row yield = sheet.createRow(header0 + 3);
            yield.createCell(0).setCellValue("Optics良率");

            ModelProdSalesProjectSuiteOutputSupport.apply(sheet);

            String[] labels = ModelProdSalesConstants.PROJECT_SUITE_LABELS;
            assertEquals("销售预测（1000）", text(sheet, header0 + 1, 0));
            for (int i = 1; i < labels.length; i++) {
                assertEquals(labels[i], text(sheet, header0 + 1 + i, 0), "第 " + i + " 行");
            }
            int after = header0 + 1 + labels.length;
            assertEquals("瓶颈物料", text(sheet, after, 0));
            assertEquals("Optics良率", text(sheet, after + 1, 0));

            int diffRow = header0 + 1 + 5;
            Cell diffWeek = sheet.getRow(diffRow).getCell(1);
            assertEquals(CellType.FORMULA, diffWeek.getCellType());
            String formula = diffWeek.getCellFormula();
            assertFalse(formula.contains("$"));
            assertTrue(formula.contains("B" + (header0 + 1 + 4 + 1)));
            assertTrue(formula.contains("B" + (header0 + 1 + 3 + 1)));
            assertTrue(isGrayLocked(diffWeek));

            Cell diffMonth = sheet.getRow(diffRow).getCell(2);
            assertEquals(CellType.FORMULA, diffMonth.getCellType());
            assertFalse(diffMonth.getCellFormula().contains("$"));
            assertTrue(isGrayLocked(diffMonth));

            int moduleDiff = header0 + 1 + 8;
            String moduleFormula = sheet.getRow(moduleDiff).getCell(1).getCellFormula();
            assertFalse(moduleFormula.contains("$"));
            assertTrue(moduleFormula.contains("B" + (header0 + 1 + 7 + 1)));
            assertTrue(moduleFormula.contains("B" + (header0 + 1 + 6 + 1)));
            assertTrue(isGrayLocked(sheet.getRow(moduleDiff).getCell(2)));

            int pmc = header0 + 1 + 1;
            Cell pmcWeek = sheet.getRow(pmc).getCell(1);
            assertEquals(0d, pmcWeek.getNumericCellValue(), 0.001);
            assertTrue(isGrayLocked(pmcWeek));
            Cell pmcMonth = sheet.getRow(pmc).getCell(2);
            assertFalse(pmcMonth.getCellStyle().getLocked());
            assertFalse(isGray(pmcMonth));

            int dp = header0 + 1 + 2;
            assertFalse(sheet.getRow(dp).getCell(1).getCellStyle().getLocked());
            assertTrue(isGrayLocked(sheet.getRow(dp).getCell(2)));

            assertEquals(8d, sheet.getRow(header0 + 1).getCell(1).getNumericCellValue(), 0.001);

            ModelProdSalesProjectSuiteOutputSupport.apply(sheet);
            assertEquals("瓶颈物料", text(sheet, after, 0));
            assertEquals("Optics良率", text(sheet, after + 1, 0));
        }
    }

    private static String text(XSSFSheet sheet, int row0, int col) {
        return ModelProdSalesCellReader.read(sheet, row0, col);
    }

    private static boolean isGrayLocked(Cell cell) {
        return cell.getCellStyle().getLocked() && isGray(cell);
    }

    private static boolean isGray(Cell cell) {
        if (!(cell.getCellStyle() instanceof XSSFCellStyle)) {
            return false;
        }
        XSSFCellStyle style = (XSSFCellStyle) cell.getCellStyle();
        if (style.getFillPattern() != FillPatternType.SOLID_FOREGROUND) {
            return false;
        }
        byte[] rgb = style.getFillForegroundColorColor().getRGB();
        int o = rgb.length >= 4 ? rgb.length - 3 : 0;
        return (rgb[o] & 0xFF) == 0xD9 && (rgb[o + 1] & 0xFF) == 0xD9 && (rgb[o + 2] & 0xFF) == 0xD9;
    }
}
