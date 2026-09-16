package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesSheetBuilderPerfTest {

    @Test
    void buildTwoYearTemplate_underFiveSeconds() throws Exception {
        List<Integer> years = Arrays.asList(2026, 2027);
        long start = System.currentTimeMillis();
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            wb.createSheet(ModelProdSalesConstants.SUMMARY_SHEET_NAME);
            ModelProdSalesSheetBuilder.buildSummarySheet(wb, years, true, true);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            assertTrue(bos.size() > 1000);
        }
        long elapsed = System.currentTimeMillis() - start;
        assertTrue(elapsed < 5000, "生成耗时 " + elapsed + "ms，应小于 5s");
    }
}
