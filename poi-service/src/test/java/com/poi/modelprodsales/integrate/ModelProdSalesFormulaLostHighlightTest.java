package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesFormulaLostHighlightTest {

    private static final int HEADER = 10;
    private static final int WEEK = 20;
    private static final int MONTH = 24;
    private static final int TOTAL = 25;

    @Test
    void marksFormulaSlotsThatBecameNumbers() {
        int cat = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet plant = wb.createSheet("1000");
            writeHeader(plant);
            Row above = plant.createRow(2);
            above.createCell(cat).setCellValue("瓶颈投产-物料");
            above.createCell(WEEK).setCellValue(9);

            Row formulaRow = plant.createRow(HEADER + 1);
            formulaRow.createCell(cat).setCellValue("销售预测");
            formulaRow.createCell(WEEK).setCellFormula("1+1");
            formulaRow.createCell(MONTH).setCellFormula("SUM(U12:X12)");

            Row lost = plant.createRow(HEADER + 2);
            lost.createCell(cat).setCellValue("销售预测");
            lost.createCell(WEEK).setCellValue(3);
            lost.createCell(TOTAL).setCellValue(8);
            lost.createCell(WEEK + 1).setCellValue("-");

            Row bottleneck = plant.createRow(HEADER + 3);
            bottleneck.createCell(cat).setCellValue("瓶颈投产-物料");
            bottleneck.createCell(WEEK).setCellValue(4);
            bottleneck.createCell(MONTH).setCellValue(5);

            Sheet dataPlant = wb.createSheet("2000");
            writeHeader(dataPlant);
            Row dataRow = dataPlant.createRow(HEADER + 1);
            dataRow.createCell(cat).setCellValue("销售预测");
            dataRow.createCell(WEEK).setCellValue(6);
            dataRow.createCell(MONTH).setCellValue(7);

            Sheet project = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            writeHeader(project);
            Row projectRow = project.createRow(HEADER + 1);
            projectRow.createCell(WEEK).setCellValue(1);

            Sheet group = wb.createSheet(ModelProdSalesConstants.GROUP_SUMMARY_SHEET_NAME);
            writeHeader(group);
            Row groupRow = group.createRow(HEADER + 1);
            groupRow.createCell(MONTH).setCellValue(2);
            groupRow.createCell(TOTAL).setCellFormula("SUM(Y12:Y12)");

            XSSFCellStyle red = wb.createCellStyle();
            red.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            red.setFillForegroundColor(new XSSFColor(
                    new byte[] {(byte) 255, (byte) 199, (byte) 206}, null));
            Row redRow = plant.createRow(HEADER + 4);
            redRow.createCell(cat).setCellValue("销售预测");
            Cell redCell = redRow.createCell(WEEK);
            redCell.setCellValue(11);
            redCell.setCellStyle(red);

            int marked = ModelProdSalesFormulaLostHighlight.mark(wb);

            assertTrue(isYellow(above.getCell(WEEK)));
            assertFalse(isYellow(formulaRow.getCell(WEEK)));
            assertFalse(isYellow(formulaRow.getCell(MONTH)));
            assertTrue(isYellow(lost.getCell(WEEK)));
            assertTrue(isYellow(lost.getCell(TOTAL)));
            assertFalse(isYellow(lost.getCell(WEEK + 1)));
            assertFalse(isYellow(bottleneck.getCell(WEEK)));
            assertTrue(isYellow(bottleneck.getCell(MONTH)));
            assertFalse(isYellow(dataRow.getCell(WEEK)));
            assertTrue(isYellow(dataRow.getCell(MONTH)));
            assertFalse(isYellow(projectRow.getCell(WEEK)));
            assertTrue(isYellow(groupRow.getCell(MONTH)));
            assertFalse(isYellow(groupRow.getCell(TOTAL)));
            assertFalse(isYellow(redCell));
            assertEquals(6, marked);
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }

    private static void writeHeader(Sheet sheet) {
        Row header = sheet.createRow(HEADER);
        header.createCell(WEEK).setCellValue("26/11/1");
        header.createCell(WEEK + 1).setCellValue("26/11/8");
        header.createCell(MONTH).setCellValue("2026-11");
        header.createCell(TOTAL).setCellValue("Total");
        Row group = sheet.createRow(HEADER - 1);
        group.createCell(WEEK).setCellValue("2026-11");
    }

    private static boolean isYellow(Cell cell) {
        if (cell == null || !(cell.getCellStyle() instanceof XSSFCellStyle)) {
            return false;
        }
        XSSFCellStyle style = (XSSFCellStyle) cell.getCellStyle();
        if (style.getFillPattern() != FillPatternType.SOLID_FOREGROUND) {
            return false;
        }
        XSSFColor color = style.getFillForegroundColorColor();
        if (color == null || color.getRGB() == null || color.getRGB().length < 3) {
            return false;
        }
        byte[] rgb = color.getRGB();
        int n = rgb.length;
        return (rgb[n - 3] & 0xFF) == 255
                && (rgb[n - 2] & 0xFF) == 255
                && (rgb[n - 1] & 0xFF) == 153;
    }
}
