package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnExportFormatTest {

    @Test
    void arrivalQtyUsesThousandsSeparatorFormat() throws Exception {
        try (SXSSFWorkbook wb = new SXSSFWorkbook()) {
            BnExportStyles styles = BnExportStyles.create(wb);
            Sheet sheet = wb.createSheet(BnSheetNames.ARRIVAL_PLAN);
            BnExportCells.qty(sheet, 2, 2, new BigDecimal("17681867"), styles.qty);
            Cell cell = sheet.getRow(1).getCell(1);
            assertTrue(cell.getCellStyle().getDataFormatString().contains("#,##0"),
                    "expected thousands format, got " + cell.getCellStyle().getDataFormatString());
            DataFormatter fmt = new DataFormatter();
            assertEquals("17,681,867", fmt.formatCellValue(cell));
        }
    }

    @Test
    void prodPlanRowsAreConsecutiveWithoutOutline() throws Exception {
        try (SXSSFWorkbook wb = new SXSSFWorkbook()) {
            Sheet sheet = wb.createSheet(BnSheetNames.PROD_PLAN);
            int start = BnSheetLayout.ProdPlan.DATA_START_ROW;
            for (int i = 0; i < 6; i++) {
                Row row = sheet.createRow(start + i - 1);
                row.createCell(0).setCellValue("r" + i);
            }
            BnSummaryOutlineHelper.expandAllRows(sheet);
            assertFalse(sheet.getRow(start + 2 - 1).getZeroHeight());
            assertEquals(6, sheet.getLastRowNum() - (start - 1) + 1);
        }
    }
}
