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
            assertTrue(names.contains(BnOutLayout.DEMAND_DETAIL_SHEET), "missing demand detail: " + names);
            assertTrue(names.contains(BnOutLayout.SUMMARY_SHEET), "missing risk summary: " + names);
            assertTrue(wb.getNumberOfSheets() >= 11, "sheet count=" + wb.getNumberOfSheets());
            assertTrue(wb.getSheetIndex(BnOutLayout.DEMAND_DETAIL_SHEET) == 9);
            assertTrue(wb.getSheetIndex(BnOutLayout.SUMMARY_SHEET) == 10);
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
