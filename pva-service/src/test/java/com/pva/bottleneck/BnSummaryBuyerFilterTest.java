package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 筛采购时整块保留：采购列不竖向合并，块内每行有采购值（子行白字）。
 */
class BnSummaryBuyerFilterTest {

    @Test
    void everyBlockRowHasBuyerForAutoFilter() throws Exception {
        byte[] bytes;
        BnTestExport.open();
        try (SXSSFWorkbook wb = new SXSSFWorkbook()) {
            BnExportStyles styles = BnExportStyles.create(wb);
            for (String name : BnSheetNames.rawSheets()) {
                wb.createSheet(name);
            }
            new BnIntegrateExporter(stubJdbc()).export(wb, styles, "tester");
            bytes = BnTestExport.finish(wb, 2);
            wb.dispose();
        } finally {
            BnTestExport.close();
        }

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheet(BnSummaryLayout.SHEET);
            int blockFirst = BnSummaryLayout.ROW_DATA_START;
            int planCount = 1;
            int otherCount = 1;
            int pnHeader = 0;
            int blockEnd = blockFirst + BnSummaryLayout.blockSize(planCount, otherCount, pnHeader) - 1;
            String buyer = cellStr(sheet, blockFirst, BnSummaryLayout.COL_BUY);
            assertFalse(buyer.isEmpty());
            for (int r = blockFirst; r <= blockEnd; r++) {
                assertEquals(buyer, cellStr(sheet, r, BnSummaryLayout.COL_BUY),
                        "row " + r + " must carry buyer for filter");
            }
            assertTrue(isColumnMergedAcrossRows(sheet, blockFirst, blockEnd, BnSummaryLayout.COL_BUY),
                    "buyer column visually merged like RD template");
        }
    }

    private static boolean isColumnMergedAcrossRows(Sheet sheet, int rowFrom, int rowTo, int col1) {
        int col0 = col1 - 1;
        for (CellRangeAddress m : sheet.getMergedRegions()) {
            if (m.getFirstColumn() == col0 && m.getLastColumn() == col0
                    && m.getFirstRow() + 1 <= rowFrom && m.getLastRow() + 1 >= rowTo
                    && m.getLastRow() > m.getFirstRow()) {
                return true;
            }
        }
        return false;
    }

    private static String cellStr(Sheet sheet, int row1, int col1) {
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col1 - 1);
        if (cell == null || cell.getCellType() != CellType.STRING) {
            return "";
        }
        String s = cell.getStringCellValue();
        return s == null ? "" : s.trim();
    }

    private static JdbcTemplate stubJdbc() {
        return new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
                return requiredType.cast(Integer.valueOf(0));
            }

            @Override
            public java.util.List<java.util.Map<String, Object>> queryForList(String sql, Object... args) {
                return java.util.List.of();
            }
        };
    }
}
