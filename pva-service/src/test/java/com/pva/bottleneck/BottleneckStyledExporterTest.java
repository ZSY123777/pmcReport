package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BottleneckStyledExporterTest {

    @Test
    void textValueUsesExcelTextFormat() throws Exception {
        try (SXSSFWorkbook wb = new SXSSFWorkbook()) {
            BnExportStyles styles = BnExportStyles.create(wb);
            Sheet sheet = wb.createSheet("t");
            BnExportCells.textValue(sheet, 1, 1, "1000", styles, styles.dengxianData);
            Cell cell = sheet.getRow(0).getCell(0);
            assertEquals("1000", cell.getStringCellValue());
            assertEquals("@", cell.getCellStyle().getDataFormatString());
        }
    }

    @Test
    void styledWorkbookContainsOnlyNineRawSheetsWithHeaders() throws Exception {
        byte[] bytes;
        try (SXSSFWorkbook wb = new SXSSFWorkbook()) {
            BnExportStyles styles = BnExportStyles.create(wb);
            for (String sheetName : BnSheetNames.rawSheets()) {
                Sheet sheet = wb.createSheet(sheetName);
                if (BnSheetNames.ALT_GROUP.equals(sheetName)) {
                    BnExportCells.headers(sheet, 1, 1, BnSheetHeaders.ALT_GROUP, styles.altGroupHeader);
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            wb.dispose();
            bytes = out.toByteArray();
        }

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            assertEquals(9, wb.getNumberOfSheets());
            Set<String> names = new HashSet<String>();
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                names.add(wb.getSheetName(i));
            }
            for (String sheet : BnSheetNames.rawSheets()) {
                assertTrue(names.contains(sheet), "missing sheet: " + sheet);
            }
            Sheet alt = wb.getSheet(BnSheetNames.ALT_GROUP);
            Row header = alt.getRow(0);
            Cell cell = header.getCell(0);
            assertEquals("BOM料号", cell.getStringCellValue());
        }
    }
}
