package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesPcsModelMatchSupportTest {

    @Test
    void eitherPcsColumnCountsAsMatch() throws Exception {
        byte[] pcs = sheetBytes("PCS_DP_DETAIL", new String[][] {
                {"项目号", "机种", "项目描述"},
                {"P100", "机种甲", "名称甲"},
                {"P200", "机种乙", "名称乙"}
        });
        byte[] book = projectBytes(new String[][] {
                {"项目号", "大机种", "机种-DP/MRP"},
                {"P100", "别的大机种", "机种甲"},
                {"P200", "别的大机种", "P200"},
                {"P300", "机种甲", "没有的机种"}
        });
        List<String> misses = ModelProdSalesPcsModelMatchSupport.unmatched(book, pcs);
        assertEquals(1, misses.size());
        assertTrue(misses.get(0).contains("P300"), misses.toString());
        assertTrue(misses.get(0).contains("机种-DP/MRP"), misses.toString());
        assertTrue(misses.get(0).contains("没有的机种"), misses.toString());
    }

    @Test
    void missingPcsOnlyHints() throws Exception {
        byte[] book = projectBytes(new String[][] {
                {"项目号", "机种-DP/MRP"},
                {"P100", "机种甲"}
        });
        List<String> misses = ModelProdSalesPcsModelMatchSupport.unmatched(book, null);
        assertEquals(1, misses.size());
        assertTrue(misses.get(0).contains("PCS_DP_DETAIL"), misses.toString());
    }

    private static byte[] projectBytes(String[][] rows) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            write(wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME), rows);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    private static byte[] sheetBytes(String name, String[][] rows) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            write(wb.createSheet(name), rows);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            return bos.toByteArray();
        }
    }

    private static void write(org.apache.poi.ss.usermodel.Sheet sheet, String[][] rows) {
        for (int r = 0; r < rows.length; r++) {
            org.apache.poi.ss.usermodel.Row row = sheet.createRow(r);
            for (int c = 0; c < rows[r].length; c++) {
                row.createCell(c).setCellValue(rows[r][c]);
            }
        }
    }
}
