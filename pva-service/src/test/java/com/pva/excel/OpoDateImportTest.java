package com.pva.excel;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class OpoDateImportTest {

    private static final String USER_FILE = "data/opo-user-dates.xlsx";

    private static final String[] DATE_COLS = {
            "PrDocDate", "PrApprovalDate", "PoApprovalDate", "PoCreateDate", "DeliveryDate"
    };

    @Test
    void sameMmDdYyTextAsDoWip() {
        assertTrue(OpoExcelDates.parse("01-01-26") != null);
        assertTrue(OpoExcelDates.parse("10-02-26") != null);
        assertTrue(OpoExcelDates.parse("2026-1-1") != null);
    }

    @Test
    void userOpoWorkbookDatesNotEmpty() throws Exception {
        File file = new File(USER_FILE);
        assumeTrue(file.isFile(), "sample not on this machine: " + USER_FILE);
        TableSpec spec = PvaTableRegistry.require("opo");
        PvaXlsxStreamParser.ParseResult parsed = PvaXlsxStreamParser.parse(file, spec);
        List<Object[]> rows = parsed.rows;
        assertTrue(rows.size() > 100, "parsed rows=" + rows.size());
        int[] idx = new int[DATE_COLS.length];
        for (int i = 0; i < DATE_COLS.length; i++) {
            idx[i] = -1;
            for (int c = 0; c < spec.getColumns().size(); c++) {
                if (DATE_COLS[i].equals(spec.getColumns().get(c).getDbColumn())) {
                    idx[i] = c;
                }
            }
            assertTrue(idx[i] >= 0, DATE_COLS[i]);
        }
        int[] filled = new int[DATE_COLS.length];
        for (Object[] row : rows) {
            for (int i = 0; i < DATE_COLS.length; i++) {
                if (row[idx[i]] != null) {
                    filled[i]++;
                }
            }
        }
        StringBuilder detail = new StringBuilder("rows=").append(rows.size());
        for (int i = 0; i < DATE_COLS.length; i++) {
            Object sample = rows.get(0)[idx[i]];
            detail.append('\n').append(DATE_COLS[i])
                    .append(" filled=").append(filled[i])
                    .append(" sample=").append(sample);
            assertTrue(filled[i] * 10 > rows.size(),
                    DATE_COLS[i] + " mostly empty. " + detail);
        }
        System.out.println(detail);
    }
}
