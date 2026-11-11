package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnModelSheetColumnsTest {

    @Test
    void resolvesRemarkOrderNoteAndBomByHeaderNames() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet("S");
            Row hdr = sheet.createRow(BnOutLayout.ROW_HDR - 1);
            hdr.createCell(BnOutLayout.COL_REMARK - 1).setCellValue("备注");
            hdr.createCell(BnOutLayout.COL_PN - 1).setCellValue("BOM料号");
            hdr.createCell(50).setCellValue(BnTailHeaders.ORDER_NOTE);
            BnModelSheetColumns cols = BnModelSheetColumns.fromHeaderRow(sheet);
            assertEquals(BnOutLayout.COL_REMARK, cols.remarkCol);
            assertEquals(BnOutLayout.COL_PN, cols.bomPnCol);
            assertEquals(51, cols.orderNoteCol);
        }
    }

    @Test
    void remarkHeaderIgnoresOrderNoteColumn() throws Exception {
        assertTrue(BnModelSheetColumns.headerMatches("备注", "备注"));
        assertTrue(BnModelSheetColumns.findColumn(null, 2, "x") <= 0);
    }

    @Test
    void orderNoteColumnFallsBackToTailLayoutWhenHeaderMissing() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet("S");
            sheet.createRow(BnOutLayout.ROW_HDR - 1).createCell(0).setCellValue("风险");
            int weekCount = 12;
            BnModelSheetColumns cols = BnModelSheetColumns.fromHeaderRow(sheet, weekCount);
            assertEquals(BnOutLayout.tailStartCol(weekCount) + BnOutLayout.TAIL_COLUMN_COUNT - 1,
                    cols.orderNoteCol);
        }
    }
}
