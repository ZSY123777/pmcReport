package com.poi.modelprodsales;

import org.apache.poi.ss.usermodel.SheetVisibility;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesSortWorkbookTest {

    @Test
    void finishWritesSortSheetAndMacro() throws Exception {
        byte[] bytes;
        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            wb.createSheet("集团汇总").addMergedRegion(new CellRangeAddress(0, 1, 0, 0));
            ModelProdSalesWorkbookFinish.write(wb, bos);
            bytes = bos.toByteArray();
        }
        try (XSSFWorkbook out = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertTrue(out.isMacroEnabled());
            assertEquals(ModelProdSalesConstants.SHEET_SORT_MAP, out.getSheetName(out.getNumberOfSheets() - 1));
            assertEquals(SheetVisibility.VERY_HIDDEN,
                    out.getSheetVisibility(out.getSheetIndex(ModelProdSalesConstants.SHEET_SORT_MAP)));
            assertEquals("部门", out.getSheet(ModelProdSalesConstants.SHEET_SORT_MAP).getRow(0).getCell(0).getStringCellValue());
            assertEquals("速率", out.getSheet(ModelProdSalesConstants.SHEET_SORT_MAP).getRow(0).getCell(1).getStringCellValue());
            assertEquals("量产", out.getSheet(ModelProdSalesConstants.SHEET_SORT_MAP).getRow(1).getCell(0).getStringCellValue());
            assertEquals("低速率", out.getSheet(ModelProdSalesConstants.SHEET_SORT_MAP).getRow(1).getCell(1).getStringCellValue());
            assertEquals(18, out.getSheet(ModelProdSalesConstants.SHEET_SORT_MAP).getLastRowNum());
            assertEquals(1, out.getSheet("集团汇总").getNumMergedRegions());
        }
    }

    @Test
    void plainWriteSkipsSortSheetAndMacro() throws Exception {
        byte[] bytes;
        try (XSSFWorkbook wb = new XSSFWorkbook();
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            wb.createSheet("产销数据");
            ModelProdSalesWorkbookFinish.writePlain(wb, bos);
            bytes = bos.toByteArray();
        }
        try (XSSFWorkbook out = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            assertTrue(!out.isMacroEnabled());
            assertEquals(null, out.getSheet(ModelProdSalesConstants.SHEET_SORT_MAP));
        }
    }

    @Test
    void normalizeRejectsDuplicatePair() {
        Map<String, String> first = new LinkedHashMap<String, String>();
        first.put("dept", "量产");
        first.put("speed", "200G");
        Map<String, String> again = new LinkedHashMap<String, String>();
        again.put("dept", " 量产 ");
        again.put("speed", "200G");
        List<Map<String, String>> rows = Arrays.asList(first, again);
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
                () -> ModelProdSalesSortMapSupport.normalize(rows));
        assertTrue(ex.getMessage().contains("重复"));
    }
}
