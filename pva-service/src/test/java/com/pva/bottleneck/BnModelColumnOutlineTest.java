package com.pva.bottleneck;

import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class BnModelColumnOutlineTest {

    @Test
    void modelSheetsExportWithCollapsedColumnGroups() throws Exception {
        BnExportSession.open();
        try (SXSSFWorkbook wb = new SXSSFWorkbook()) {
            XSSFSheet sheet = wb.getXSSFWorkbook().createSheet("testModel");
            BnExportSession.registerModelOutputSheet("testModel");
            BnExportCells.value(sheet, 1, BnOutLayout.COL_MARKER, BnOutLayout.OUTPUT_MARKER,
                    wb.getXSSFWorkbook().createCellStyle(), wb.getXSSFWorkbook().createCellStyle());
            BnExportContext ctx = BnExportContext.testInstance(
                    new BnExportBounds(10, 10, 10, 10, 10, 10), List.of("W1"));
            BnWorkbookFinish.beforeWrite(wb, 12);
            BnModelColumnOutline.applyAllModelSheets(wb, 12);
            assertTrue(sheet.getDisplayGuts());
            assertTrue(sheet.isColumnHidden(BnOutLayout.COL_MFG_STK_M5000 - 1), "MFG库存列默认折叠");
            assertTrue(sheet.isColumnHidden(BnOutLayout.COL_VER - 1), "版本列默认折叠");
            assertTrue(sheet.isColumnHidden(BnOutLayout.COL_OVER_ISSUE - 1), "超领列默认折叠");
            assertTrue(!sheet.isColumnHidden(BnOutLayout.COL_RD_STK_M5000 - 1), "RD库存-5000 保持可见");
            assertTrue(!sheet.isColumnHidden(BnOutLayout.COL_ITEM - 1), "项目列保持可见");
            int tailStart = BnOutLayout.tailStartCol(12);
            assertTrue(!sheet.isColumnHidden(tailStart + 2));
            assertTrue(!sheet.isColumnHidden(tailStart + 3));
            assertTrue(!sheet.isColumnHidden(tailStart + 5), "总需求补单核算列不应折叠隐藏");
        } finally {
            BnExportSession.close();
        }
    }

    @Test
    void applyAllModelSheetsAfterSxssfFlushStillCollapsesColumns() throws Exception {
        BnExportSession.open();
        try (SXSSFWorkbook wb = new SXSSFWorkbook(1)) {
            org.apache.poi.ss.usermodel.Sheet sx = wb.createSheet("flushedModel");
            BnExportSession.registerModelOutputSheet("flushedModel");
            org.apache.poi.ss.usermodel.CellStyle styles = wb.getXSSFWorkbook().createCellStyle();
            BnExportCells.value(sx, 1, BnOutLayout.COL_MARKER, BnOutLayout.OUTPUT_MARKER, styles, styles);
            for (int r = 2; r <= 400; r++) {
                sx.createRow(r - 1).createCell(0).setCellValue(r);
            }
            BnWorkbookFinish.beforeWrite(wb, 12);
            BnModelColumnOutline.applyAllModelSheets(wb, 12);
            XSSFSheet sheet = wb.getXSSFWorkbook().getSheet("flushedModel");
            assertTrue(sheet.getDisplayGuts());
            assertTrue(sheet.isColumnHidden(BnOutLayout.COL_MFG_STK_M1000 - 1));
        } finally {
            BnExportSession.close();
        }
    }
}
