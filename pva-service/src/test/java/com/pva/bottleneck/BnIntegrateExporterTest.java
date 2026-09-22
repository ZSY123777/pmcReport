package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

class BnIntegrateExporterTest {

    @Test
    void exportAlwaysIncludesSummarySheetEvenWithoutData() throws Exception {
        byte[] bytes;
        try (SXSSFWorkbook wb = new SXSSFWorkbook()) {
            BnExportStyles styles = BnExportStyles.create(wb);
            for (String name : BnSheetNames.rawSheets()) {
                wb.createSheet(name);
            }
            new BnIntegrateExporter(emptyJdbc()).export(wb, styles, "tester");
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            wb.dispose();
            bytes = out.toByteArray();
        }
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Set<String> names = new HashSet<>();
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                names.add(wb.getSheetName(i));
            }
            assertTrue(names.contains(BnOutLayout.SUMMARY_SHEET), "missing summary sheet: " + names);
            assertTrue(wb.getNumberOfSheets() >= 10, "sheet count=" + wb.getNumberOfSheets());
            assertTrue(wb.getSheetIndex(BnOutLayout.SUMMARY_SHEET) == 9,
                    "summary must follow 9 raw sheets, index=" + wb.getSheetIndex(BnOutLayout.SUMMARY_SHEET));
        }
    }

    private static JdbcTemplate emptyJdbc() {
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
