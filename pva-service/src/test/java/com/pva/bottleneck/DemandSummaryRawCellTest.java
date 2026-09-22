package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DemandSummaryRawCellTest {

    @Test
    void readsNumericRawTextWithoutDisplayFormat() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        Row row = wb.createSheet("t").createRow(0);
        Cell cell = row.createCell(0);
        cell.setCellValue(0.11);
        CellStyle style = wb.createCellStyle();
        style.setDataFormat(wb.createDataFormat().getFormat("0.000000"));
        cell.setCellStyle(style);
        assertEquals("0.11", DemandSummaryRawCell.rawText(row, 1, null));
        cell.setCellValue(0.024897);
        assertEquals("0.024897", DemandSummaryRawCell.rawText(row, 1, null));
        wb.close();
    }

    @Test
    void keepsStringTextWithoutTrim() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        Row row = wb.createSheet("t").createRow(0);
        row.createCell(0).setCellValue(" 巷泉[已经APL]; ");
        assertEquals(" 巷泉[已经APL]; ", DemandSummaryRawCell.rawText(row, 1, null));
        wb.close();
    }

    @Test
    void emptyQtyRules() {
        assertTrue(DemandSummaryRawCell.isEmptyQty(null));
        assertTrue(DemandSummaryRawCell.isEmptyQty(""));
        assertTrue(DemandSummaryRawCell.isEmptyQty("-"));
        assertNull(DemandSummaryRawCell.rawText(null, 1, null));
    }
}
