package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesPlantEditLockSupportTest {

    @Test
    void plantLocksTopTotalAndCategoryMonthsWeeks() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("1000");
            int catCol = ModelProdSalesHeaderCatalog.plantCategoryColIndex();
            int nov = catCol + 1;
            int dec = catCol + 2;
            int total = catCol + 3;
            int novWeek = catCol + 4;
            int decWeek = catCol + 5;
            Row header = sheet.createRow(ModelProdSalesLayout.rowHeader() - 1);
            header.createCell(catCol).setCellValue("类别");
            header.createCell(nov).setCellValue("2026-11");
            header.createCell(dec).setCellValue("2026-12");
            header.createCell(total).setCellValue("Total");
            header.createCell(novWeek).setCellValue("26/11/1");
            header.createCell(decWeek).setCellValue("26/12/1");

            Row top = sheet.createRow(1);
            top.createCell(0).setCellValue("Total-1000");
            top.createCell(nov).setCellFormula("SUM(A1)");
            top.createCell(decWeek).setCellFormula("SUM(A1)");
            top.createCell(total).setCellFormula("SUM(A1)");

            int data0 = ModelProdSalesLayout.rowDataStart() - 1;
            for (int i = 0; i < ModelProdSalesLayout.ITEM_LABELS.length; i++) {
                Row row = sheet.createRow(data0 + i);
                row.createCell(catCol).setCellValue(ModelProdSalesLayout.ITEM_LABELS[i]);
                row.createCell(nov).setCellValue(1);
                row.createCell(dec).setCellValue(1);
                row.createCell(total).setCellValue(2);
                row.createCell(novWeek).setCellValue(1);
                row.createCell(decWeek).setCellValue(1);
            }

            ModelProdSalesHistoryLockSupport.lockBeforeAnchor(wb, YearMonth.of(2026, 12));

            assertTrue(grayLocked(top.getCell(0)));
            assertTrue(grayLocked(top.getCell(nov)));
            assertTrue(grayLocked(top.getCell(decWeek)));
            assertTrue(grayLocked(top.getCell(total)));

            Row sales = sheet.getRow(data0);
            Row pmc = sheet.getRow(data0 + ModelProdSalesLayout.ITEM_PMC_REPLY);
            assertTrue(grayLocked(sales.getCell(nov)));
            assertTrue(grayLocked(sales.getCell(dec)));
            assertTrue(grayLocked(sales.getCell(total)));
            assertTrue(open(sales.getCell(novWeek)));
            assertTrue(open(sales.getCell(decWeek)));

            assertTrue(open(pmc.getCell(nov)));
            assertTrue(open(pmc.getCell(dec)));
            assertTrue(grayLocked(pmc.getCell(total)));
            assertTrue(grayLocked(pmc.getCell(novWeek)));
            assertTrue(grayLocked(pmc.getCell(decWeek)));
            XSSFSheet xs = (XSSFSheet) sheet;
            assertTrue(xs.isSheetLocked());
            assertFalse(xs.isSelectLockedCellsLocked());
            assertFalse(xs.isSelectUnlockedCellsLocked());
            assertFalse(xs.isFormatCellsLocked());
            assertFalse(xs.isFormatColumnsLocked());
            assertFalse(xs.isInsertRowsLocked());
            assertFalse(xs.isDeleteRowsLocked());
            assertFalse(xs.isSortLocked());
        }
    }

    @Test
    void sealKeepsGrayLockedAndLeavesOpenCellsEditable() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet("1000");
            XSSFCellStyle gray = (XSSFCellStyle) wb.createCellStyle();
            gray.setFillForegroundColor(new org.apache.poi.xssf.usermodel.XSSFColor(
                    new byte[]{(byte) 0xD9, (byte) 0xD9, (byte) 0xD9}, null));
            gray.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            gray.setLocked(false);
            Row row = sheet.createRow(0);
            Cell locked = row.createCell(0);
            locked.setCellValue(1);
            locked.setCellStyle(gray);
            XSSFCellStyle open = (XSSFCellStyle) wb.createCellStyle();
            open.setLocked(false);
            Cell openCell = row.createCell(1);
            openCell.setCellValue(2);
            openCell.setCellStyle(open);

            ModelProdSalesHistoryLockSupport.sealContentProtection(wb);

            assertTrue(locked.getCellStyle().getLocked());
            assertTrue(gray(locked));
            assertFalse(openCell.getCellStyle().getLocked());
            assertTrue(sheet.isSheetLocked());
            assertFalse(sheet.isFormatCellsLocked());
            assertFalse(sheet.isSelectLockedCellsLocked());
        }
    }

    private static boolean grayLocked(Cell cell) {
        return cell != null && cell.getCellStyle().getLocked() && gray(cell);
    }

    private static boolean open(Cell cell) {
        return cell != null && !cell.getCellStyle().getLocked() && !gray(cell);
    }

    private static boolean gray(Cell cell) {
        if (!(cell.getCellStyle() instanceof XSSFCellStyle)) {
            return false;
        }
        XSSFCellStyle style = (XSSFCellStyle) cell.getCellStyle();
        if (style.getFillPattern() != FillPatternType.SOLID_FOREGROUND) {
            return false;
        }
        byte[] rgb = style.getFillForegroundColorColor() == null
                ? null : style.getFillForegroundColorColor().getRGB();
        if (rgb == null || rgb.length < 3) {
            return false;
        }
        int o = rgb.length >= 4 ? rgb.length - 3 : 0;
        return rgb[o] == (byte) 0xD9 && rgb[o + 1] == (byte) 0xD9 && rgb[o + 2] == (byte) 0xD9;
    }
}
