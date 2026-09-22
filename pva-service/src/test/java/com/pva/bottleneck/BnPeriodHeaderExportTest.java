package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnPeriodHeaderExportTest {

    @Test
    void exportMonthHeaderFromFullwidthDbLabel() throws Exception {
        byte[] bytes;
        try (SXSSFWorkbook wb = new SXSSFWorkbook()) {
            BnExportStyles styles = BnExportStyles.create(wb);
            Sheet sheet = wb.createSheet("到料计划");
            BnExportCells.periodHeader(sheet, 1, 15, "１２月－26", styles,
                    styles.arrivalPeriodHeader, styles.arrivalPeriodMonthHeader);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            wb.dispose();
            bytes = out.toByteArray();
        }

        try (XSSFWorkbook read = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Cell cell = read.getSheetAt(0).getRow(0).getCell(14);
            assertEquals(CellType.NUMERIC, cell.getCellType());
            String display = new org.apache.poi.ss.usermodel.DataFormatter(java.util.Locale.US)
                    .formatCellValue(cell);
            assertEquals("Dec-26", display);
        }
    }

    @Test
    void exportMonthHeaderFromChineseDbLabel() throws Exception {
        byte[] bytes;
        try (SXSSFWorkbook wb = new SXSSFWorkbook()) {
            BnExportStyles styles = BnExportStyles.create(wb);
            Sheet sheet = wb.createSheet("到料计划");
            BnExportCells.periodHeader(sheet, 1, 15, "12月-26", styles,
                    styles.periodHeader, styles.periodMonthHeader);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            wb.dispose();
            bytes = out.toByteArray();
        }

        try (XSSFWorkbook read = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Cell cell = read.getSheetAt(0).getRow(0).getCell(14);
            assertEquals(CellType.NUMERIC, cell.getCellType(), "month header must be numeric date");
            assertTrue(DateUtil.isCellDateFormatted(cell));
            LocalDate d = cell.getLocalDateTimeCellValue().toLocalDate();
            assertEquals(LocalDate.of(2026, 12, 1), d);
            String display = new org.apache.poi.ss.usermodel.DataFormatter(java.util.Locale.US)
                    .formatCellValue(cell);
            assertEquals("Dec-26", display);
        }
    }
}
