package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PpExportRollupHeaderTest {

    @Test
    void rollupHeadersMatchHomeGridLabels() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("detail");
            Row band = sh.createRow(1);
            Row head = sh.createRow(2);
            int c = 10;
            band.createCell(c).setCellValue(12);
            head.createCell(c++).setCellValue(java.sql.Date.valueOf(LocalDate.of(2027, 12, 22)));
            head.createCell(c++).setCellValue("");
            head.createCell(c++).setCellValue("");
            for (int m = 1; m <= 12; m++) {
                head.createCell(c++).setCellValue(m);
            }
            head.createCell(c).setCellValue("Y6 total");

            PpExportSheetStyles.mergeDetailMonthHeader(sh, 3);
            PpExportSheetStyles.applyDetailRollupHeaderLabels(sh, 3, "202612W4", c + 2);

            assertEquals("", text(head, 11));
            assertEquals("", text(head, 12));
            assertEquals("JAN-27", text(head, 13));
            assertEquals("DEC-27", text(head, 24));
            assertEquals("2027 Total", text(head, 25));
            head.createCell(26).setCellValue("字段1");
            sh.createRow(4).createCell(26).setCellValue(157);
            PpExportSheetStyles.scrubDetailColumnsAfterRollup(sh, 3, 5, 10, "202612W4");
            assertEquals("", text(sh.getRow(4), 26));
        }
    }

    private static String text(Row row, int col0) {
        if (row == null || row.getCell(col0) == null) {
            return "";
        }
        return com.pva.excel.CellValues.rawCellText(row.getCell(col0)).trim();
    }
}
