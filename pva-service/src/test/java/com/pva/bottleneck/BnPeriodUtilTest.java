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
    void importRangeLabelUsesBacktickOnly() {
        assertEquals("9/1`9/7", BnPeriodUtil.importRangeLabel("9/1`9/7"));
        assertEquals("9/1-9/7", BnPeriodUtil.importRangeLabel("9/1-9/7"));
        assertEquals("9/15`9/21", BnPeriodUtil.importRangeLabel("9/15~9/21"));
        assertEquals("11/22`11/30", BnPeriodUtil.importRangeLabel("11/22~11/30"));
        assertNull(BnPeriodUtil.parseStoredMonthLabel("9/1`9/7"));
    }

    @Test
    void exportRangeLabelNormalizesWeekSeparatorToBacktick() {
        assertEquals("9/1`9/7", BnPeriodUtil.exportRangeLabel("9/1`9/7"));
        assertEquals("9/15`9/21", BnPeriodUtil.exportRangeLabel("9/15~9/21"));
        assertEquals("9/15`9/21", BnPeriodUtil.canonicalPeriodLabel("9/15~9/21"));
    }

    @Test
    void rangeMatchKeyTreatsSeparatorsEquivalent() {
        assertTrue(BnPeriodUtil.rangeLabelsMatch("9/15`9/21", "9/15~9/21"));
        assertEquals("9/15`9/21", BnPeriodUtil.rangeMatchKey("9/15~9/21"));
        assertEquals("12月-26", BnPeriodUtil.rangeMatchKey("12月-26"));
    }

    @Test
    void importLabelNormalizesWeekSeparatorToBacktick() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Cell cell = wb.createSheet().createRow(0).createCell(0);
            cell.setCellValue("9/15`9/21");
            assertEquals("9/15`9/21", BnPeriodUtil.importLabel(cell));
            cell.setCellValue("9/15~9/21");
            assertEquals("9/15`9/21", BnPeriodUtil.importLabel(cell));
        }
    }

    @Test
    void importLabelUsesRawValueNotDisplayFormat() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Cell cell = wb.createSheet().createRow(0).createCell(0);
            cell.setCellValue("7/15`7/21");
            org.apache.poi.ss.usermodel.CellStyle style = wb.createCellStyle();
            style.setDataFormat(wb.createDataFormat().getFormat("0\"~\"0"));
            cell.setCellStyle(style);
            assertEquals("7/15~7/21", com.pva.excel.CellValues.displayCellText(cell));
            assertEquals("7/15`7/21", BnPeriodUtil.importPeriodHeaderLabel(cell));
        }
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

    @Test
    void repairCorruptedWeekRangeLabelRestoresBacktick() {
        assertEquals("4/1`4/7", BnPeriodUtil.repairCorruptedWeekRangeLabel("4/14/7"));
        assertEquals("4/8`4/14", BnPeriodUtil.repairCorruptedWeekRangeLabel("4/84/14"));
        assertEquals("12/1`12/7", BnPeriodUtil.repairCorruptedWeekRangeLabel("12/112/7"));
        assertEquals("9/1`9/7", BnPeriodUtil.repairCorruptedWeekRangeLabel("9/1`9/7"));
        assertEquals("PCBA/EVB版本", BnPeriodUtil.repairCorruptedWeekRangeLabel("PCBA/EVB版本"));
    }

    @Test
    void requireWeekRangeLabelsRejectsMissingSeparator() {
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() ->
                BnPeriodUtil.requireWeekRangeLabels(java.util.Arrays.asList("4/1`4/7", "4/8`4/14")));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () ->
                BnPeriodUtil.requireWeekRangeLabels(java.util.Collections.singletonList("4/14/7")));
    }
}
