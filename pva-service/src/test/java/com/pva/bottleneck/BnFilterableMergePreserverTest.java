package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnFilterableMergePreserverTest {

    @Test
    void preserveValuesAfterMergeKeepsBuyerOnEveryRow() {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("t");
            int first = 8;
            int last = 12;
            BnExportCells.value(sheet, first, BnSummaryLayout.COL_BUY, "buyer-a",
                    wb.createCellStyle(), wb.createCellStyle());
            for (int r = first + 1; r <= last; r++) {
                sheet.createRow(r - 1);
            }
            sheet.addMergedRegion(new CellRangeAddress(first - 1, last - 1,
                    BnSummaryLayout.COL_BUY - 1, BnSummaryLayout.COL_BUY - 1));
            BnFilterableMergePreserver.preserveIdentityAfterMerge(sheet, first, last,
                    BnSummaryLayout.COL_TYPE, BnSummaryLayout.COL_LT, false);
            for (int r = first; r <= last; r++) {
                assertEquals("buyer-a", sheet.getRow(r - 1).getCell(BnSummaryLayout.COL_BUY - 1).getStringCellValue());
            }
            assertTrue(sheet.getMergedRegions().stream().anyMatch(m -> m.getFirstColumn() == BnSummaryLayout.COL_BUY - 1));
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Test
    void preserveDoesNotTouchInventoryColumns() {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("t");
            int first = 8;
            int last = 10;
            BnExportCells.value(sheet, first, BnSummaryLayout.COL_STK, 100d,
                    wb.createCellStyle(), wb.createCellStyle());
            BnExportCells.value(sheet, first + 1, BnSummaryLayout.COL_STK, 200d,
                    wb.createCellStyle(), wb.createCellStyle());
            BnFilterableMergePreserver.preserveIdentityAfterMerge(sheet, first, last,
                    BnSummaryLayout.COL_TYPE, BnSummaryLayout.COL_PO, false);
            assertEquals(100d, sheet.getRow(first - 1).getCell(BnSummaryLayout.COL_STK - 1).getNumericCellValue());
            assertEquals(200d, sheet.getRow(first).getCell(BnSummaryLayout.COL_STK - 1).getNumericCellValue());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
