package com.poi.modelprodsales;

import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesPublicSheetSupportTest {

    @Test
    void extractSheetForSlot_rejectsWhenPcsSheetMissing() throws Exception {
        byte[] bytes = workbookWithSheets("Sheet1", "其它数据");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ModelProdSalesPublicSheetSupport.extractSheetForSlot(
                        bytes, ModelProdSalesConstants.SHEET_PCS_DP_DETAIL));
        String msg = ex.getMessage();
        assertTrue(msg.contains("【缺少必需 Sheet】"), msg);
        assertTrue(msg.contains("PCS_DP_DETAIL"), msg);
        assertTrue(msg.contains("Sheet1"), msg);
        assertTrue(msg.contains("其它数据"), msg);
    }

    @Test
    void extractSheetForSlot_rejectsSingleUnnamedSheet() throws Exception {
        byte[] bytes = workbookWithSheets("随便起名");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ModelProdSalesPublicSheetSupport.extractSheetForSlot(
                        bytes, ModelProdSalesConstants.SHEET_PCS_DP_DETAIL));
        assertTrue(ex.getMessage().contains("【缺少必需 Sheet】"));
    }

    @Test
    void extractSheetForSlot_acceptsExactName() throws Exception {
        byte[] bytes = workbookWithSheets("PCS_DP_DETAIL", "其它");
        ModelProdSalesPublicSheetSupport.SheetBlob blob =
                ModelProdSalesPublicSheetSupport.extractSheetForSlot(
                        bytes, ModelProdSalesConstants.SHEET_PCS_DP_DETAIL);
        assertTrue("PCS_DP_DETAIL".equals(blob.getSheetName()));
        assertTrue(blob.getBytes().length > 0);
    }

    @Test
    void missingSlotSheetMessageListsFound() {
        String msg = ModelProdSalesPublicSheetSupport.missingSlotSheetMessage(
                "PCS_DP_DETAIL", List.of("A", "B"));
        assertTrue(msg.contains("A、B"));
        assertTrue(msg.contains("【缺少必需 Sheet】"));
    }

    @Test
    void extract5001_keepsTabColorAndFill() throws Exception {
        byte[] rgbFill = new byte[] {(byte) 255, 80, 80};
        byte[] rgbTab = new byte[] {0, 102, (byte) 204};
        byte[] srcBytes;
        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            XSSFSheet keep = wb.createSheet("5001");
            wb.createSheet("其它");
            XSSFCellStyle st = wb.createCellStyle();
            st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            st.setFillForegroundColor(new XSSFColor(rgbFill, null));
            XSSFCell cell = keep.createRow(0).createCell(0);
            cell.setCellValue("KEEP");
            cell.setCellStyle(st);
            keep.setTabColor(new XSSFColor(rgbTab, null));
            wb.write(bos);
            srcBytes = bos.toByteArray();
        }
        ModelProdSalesPublicSheetSupport.SheetBlob blob =
                ModelProdSalesPublicSheetSupport.extractSheetForSlot(
                        srcBytes, ModelProdSalesConstants.SHEET_PUBLIC_5001);
        assertEquals("5001", blob.getSheetName());
        try (XSSFWorkbook out = new XSSFWorkbook(new ByteArrayInputStream(blob.getBytes()))) {
            assertEquals(1, out.getNumberOfSheets());
            XSSFSheet sheet = out.getSheet("5001");
            assertNotNull(sheet);
            assertEquals("KEEP", sheet.getRow(0).getCell(0).getStringCellValue());
            XSSFColor fill = sheet.getRow(0).getCell(0).getCellStyle().getFillForegroundColorColor();
            assertNotNull(fill);
            assertArrayEquals(rgbFill, fill.getRGB());
            XSSFColor tab = sheet.getTabColor();
            assertNotNull(tab, "页签色应随原簿保留，不能在抽 Sheet 时丢掉");
            assertArrayEquals(rgbTab, tab.getRGB());
        }
    }

    private static byte[] workbookWithSheets(String... names) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            for (String name : names) {
                wb.createSheet(name);
            }
            wb.write(bos);
            return bos.toByteArray();
        }
    }
}
