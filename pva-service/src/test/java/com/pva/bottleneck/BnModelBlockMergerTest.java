package com.pva.bottleneck;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnModelBlockMergerTest {

    @Test
    void altGroupDoesNotMergeBuyWhenThirdPnDiffers() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("m");
            fillThreePnBuy(sheet, 4, "张奇", "张奇", "李四");
            BnModelBlockMerger.apply(sheet, 4, true, 12);
            assertEquals(0, countMergedRegionsInCol(sheet, BnOutLayout.COL_BUY - 1));
        }
    }

    @Test
    void singlePnDoesNotMergeRdStockOrOprColumns() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("m3");
            BnModelBlockMerger.apply(sheet, 4, false, 12);
            assertEquals(0, countMergedRegionsInCol(sheet, BnOutLayout.COL_RD_STK - 1));
            assertEquals(0, countMergedRegionsInCol(sheet, BnOutLayout.COL_RD_OPEN - 1));
            assertEquals(0, countMergedRegionsInCol(sheet, BnOutLayout.COL_RD_OPR - 1));
            assertTrue(countMergedRegionsInCol(sheet, BnOutLayout.COL_PN - 1) >= 1);
            assertTrue(countMergedRegionsInCol(sheet, BnOutLayout.COL_SUPP - 1) >= 1);
            assertTrue(countMergedRegionsInCol(sheet, BnOutLayout.COL_BUY - 1) >= 1);
            assertTrue(countMergedRegionsInCol(sheet, BnOutLayout.COL_PROD_RISK - 1) >= 1);
            assertTrue(countMergedRegionsInCol(sheet, BnOutLayout.COL_ORD_RISK - 1) >= 1);
        }
    }

    @Test
    void altGroupMergesBuyWhenAllPnRowsMatch() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("m2");
            fillThreePnBuy(sheet, 4, "张奇", "张奇", "张奇");
            BnModelBlockMerger.apply(sheet, 4, true, 12);
            assertTrue(countMergedRegionsInCol(sheet, BnOutLayout.COL_BUY - 1) >= 1);
            assertEquals(0, countMergedRegionsInCol(sheet, BnOutLayout.COL_PN - 1));
            assertEquals(0, countMergedRegionsInCol(sheet, BnOutLayout.COL_SUPP - 1));
            assertTrue(countMergedRegionsInCol(sheet, BnOutLayout.COL_PROD_RISK - 1) >= 1);
            assertTrue(countMergedRegionsInCol(sheet, BnOutLayout.COL_ORD_RISK - 1) >= 1);
        }
    }

    private static void fillThreePnBuy(Sheet sheet, int base, String b1, String b2, String b3) {
        text(sheet, base, BnOutLayout.COL_PN, "100-1");
        text(sheet, base, BnOutLayout.COL_BUY, b1);
        text(sheet, base + 1, BnOutLayout.COL_PN, "100-2");
        text(sheet, base + 1, BnOutLayout.COL_BUY, b2);
        text(sheet, base + 2, BnOutLayout.COL_PN, "100-3");
        text(sheet, base + 2, BnOutLayout.COL_BUY, b3);
    }

    private static void text(Sheet sheet, int row1, int col1, String v) {
        BnExportCells.value(sheet, row1, col1, v,
                sheet.getWorkbook().createCellStyle(), sheet.getWorkbook().createCellStyle());
    }

    private static int countMergedRegionsInCol(Sheet sheet, int col0) {
        int n = 0;
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress r = sheet.getMergedRegion(i);
            if (r.getFirstColumn() == col0 && r.getLastColumn() == col0) {
                n++;
            }
        }
        return n;
    }
}
