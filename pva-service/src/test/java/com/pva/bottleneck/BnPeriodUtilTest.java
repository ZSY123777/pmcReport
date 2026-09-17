package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnPeriodUtilTest {

    @Test
    void formatAndParseChineseMonth() {
        assertEquals("12月-26", BnPeriodUtil.formatChineseMonth(LocalDate.of(2026, 12, 1)));
        assertEquals("1月-27", BnPeriodUtil.formatChineseMonth(LocalDate.of(2027, 1, 1)));
        assertEquals(LocalDate.of(2026, 12, 1), BnPeriodUtil.parseStoredMonthLabel("12月-26"));
        assertEquals(LocalDate.of(2027, 1, 1), BnPeriodUtil.parseStoredMonthLabel("1月-27"));
    }

    @Test
    void normalizeRangeLabel() {
        assertEquals("9/1~9/7", BnPeriodUtil.normalizeRangeLabel("9/1`9/7"));
        assertEquals("11/22~11/30", BnPeriodUtil.normalizeRangeLabel("11/22~11/30"));
        assertNull(BnPeriodUtil.parseStoredMonthLabel("9/1~9/7"));
    }

    @Test
    void importLabelFromExcelDateCell() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet();
            Row row = sheet.createRow(0);
            Cell cell = row.createCell(0);
            cell.setCellValue(LocalDate.of(2026, 12, 1));
            org.apache.poi.ss.usermodel.CellStyle style = wb.createCellStyle();
            style.setDataFormat(wb.createDataFormat().getFormat("[$-409]mmm\\-yy;@"));
            cell.setCellStyle(style);
            assertEquals("12月-26", BnPeriodUtil.importLabel(cell));
        }
    }

    @Test
    void parseLegacyDateText() {
        assertEquals(LocalDate.of(2026, 12, 1), BnPeriodUtil.parseStoredMonthLabel("2026-12-01 00:00:00"));
        assertEquals(LocalDate.of(2026, 12, 1), BnPeriodUtil.parseStoredMonthLabel("2026/12/1"));
        assertTrue(BnPeriodUtil.isMonthLabel("Dec-26"));
    }
}
