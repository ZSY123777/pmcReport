package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * RD未清-总 = 库存 BN_Inventory.OpoTotal，线边 RD，三厂合计（写死数值，非公式）。
 */
class BnRdOpenOpoSampleTest {

    private static final String PN_MULTI = "140-1319";
    private static final String PN_SINGLE = "100-0024";
    private static final String PN_MISSING = "999-9999";

    @Test
    void sampleMaterialsSumOpoFromInventoryRows() {
        BnIntegrateValues values = loadInventory(
                inv("140-1319", "1000", "RD", 0, 0, new BigDecimal("3160000")),
                inv("140-1319", "2000", "MFG", 0, 0, new BigDecimal("500000")),
                inv("100-0024", "1000", "RD", 0, 0, new BigDecimal("12180000")),
                inv("100-0024", "5000", "RD", 0, 0, new BigDecimal("12610000")));

        assertEquals(new BigDecimal("3160000"), values.stockOpoInventory(PN_MULTI));
        assertEquals(new BigDecimal("24800000"), values.stockOpoInventory(PN_SINGLE));
        assertEquals(BigDecimal.ZERO, values.stockOpoInventory(PN_MISSING));
        assertEquals(new BigDecimal("3160000"), values.stockOpoLine("", PN_MULTI));
    }

    @Test
    void materialNoNormalizedForLookup() {
        BnIntegrateValues values = loadInventory(
                inv("140-1319", "1000", "RD", 0, 0, new BigDecimal("100")));
        assertEquals(new BigDecimal("100"), values.stockOpoInventory(" 140-1319 "));
        assertEquals(new BigDecimal("100"), values.stockOpoInventory("140－1319"));
    }

    @Test
    void exporterWritesRdOpenAsNumericOnModelRow() throws Exception {
        BnIntegrateValues values = loadInventory(
                inv("100-0024", "1000", "RD", 0, 0, new BigDecimal("12180000")));
        try (SXSSFWorkbook wb = new SXSSFWorkbook()) {
            Sheet sheet = wb.createSheet("666");
            BnOutSheetTheme theme = BnOutSheetTheme.create(wb);
            int row = 9;
            BnExportCells.value(sheet, row, BnOutLayout.COL_PN, "100-0024", theme.metaText, theme.metaQty);
            writeRdOpen(sheet, values, theme, row, "100-0024");
            Cell cell = sheet.getRow(row - 1).getCell(BnOutLayout.COL_RD_OPEN - 1);
            assertEquals(12180000.0, cell.getNumericCellValue(), 0.01);
        }
    }

    private static void writeRdOpen(Sheet sheet, BnIntegrateValues values, BnOutSheetTheme theme, int row, String pn) {
        BigDecimal opo = values.stockOpoLine("", pn);
        BnExportCells.value(sheet, row, BnOutLayout.COL_RD_OPEN, opo, theme.metaText, theme.metaQty);
    }

    private static BnIntegrateValues loadInventory(Map<String, Object>... rows) {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_InventoryBlock")) {
                    return List.of();
                }
                if (sql.contains("BN_Inventory")) {
                    return List.of(rows);
                }
                if (sql.contains("BN_AltGroup")) {
                    return List.of();
                }
                return List.of();
            }
        };
        return BnIntegrateValues.load(jdbc, "u1");
    }

    private static Map<String, Object> inv(String pn, String plant, String lineSide, int stk, int rdOpr,
                                           BigDecimal opo) {
        Map<String, Object> m = new HashMap<>();
        m.put("MaterialNo", pn);
        m.put("Plant", plant);
        m.put("LineSide", lineSide);
        m.put("StockQty", BigDecimal.valueOf(stk));
        m.put("PrPoInReview", BigDecimal.ZERO);
        m.put("RdOpr", BigDecimal.valueOf(rdOpr));
        m.put("OpoTotal", opo);
        m.put("PoInExecution", BigDecimal.ZERO);
        return m;
    }
}
