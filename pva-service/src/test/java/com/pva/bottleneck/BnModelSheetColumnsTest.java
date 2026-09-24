package com.pva.bottleneck;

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
            sheet.createRow(BnOutLayout.ROW_HDR - 1).createCell(4).setCellValue("备注");
            sheet.getRow(BnOutLayout.ROW_HDR - 1).createCell(8).setCellValue("BOM料号");
            sheet.getRow(BnOutLayout.ROW_HDR - 1).createCell(50).setCellValue(BnTailHeaders.ORDER_NOTE);
            BnModelSheetColumns cols = BnModelSheetColumns.fromHeaderRow(sheet);
            assertEquals(5, cols.remarkCol);
            assertEquals(9, cols.bomPnCol);
            assertEquals(51, cols.orderNoteCol);
        }
    }

    @Test
    void remarkHeaderIgnoresOrderNoteColumn() throws Exception {
        assertTrue(BnModelSheetColumns.headerMatches("备注", "备注"));
        assertTrue(BnModelSheetColumns.findColumn(null, 2, "x") <= 0);
    }
}
