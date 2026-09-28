package com.pva.bottleneck;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnIntegrateValuesStockTest {

    @BeforeEach
    void resetImportBatchCache() {
        BnTestImportBatchReset.clearCachedEnabledFlag();
    }

    @Test
    void stockRdStkSumsFactoryStockMinusBlocked() {
        BnIntegrateValues values = load(
                List.of(
                        invRow("100-0024", "1000", "RD", 500),
                        invRow("100-0024", "1000", "MFG", 120),
                        invRow("100-0024", "2000", "RD", 310),
                        invRow("100-0024", "5000", "RD", 180)),
                List.of(
                        blockRow("100-0024", "1000", 38),
                        blockRow("100-0024", "2000", 22),
                        blockRow("100-0024", "5000", 12)));

        assertEquals(BigDecimal.valueOf(462), values.stockRdStk("", "100-0024", BnOutLayout.STK_FAC_1000));
        assertEquals(BigDecimal.valueOf(288), values.stockRdStk("", "100-0024", BnOutLayout.STK_FAC_2000));
        assertEquals(BigDecimal.valueOf(168), values.stockRdStk("", "100-0024", BnOutLayout.STK_FAC_5000));
    }

    private static BnIntegrateValues load(List<Map<String, Object>> invRows, List<Map<String, Object>> blockRows) {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_InventoryBlock")) {
                    return blockRows;
                }
                if (sql.contains("BN_Inventory")) {
                    return invRows;
                }
                return List.of();
            }
        };
        return BnIntegrateValues.load(jdbc, "u1");
    }

    private static Map<String, Object> invRow(String pn, String plant, String lineSide, int qty) {
        return invRow(pn, plant, lineSide, qty, 0, 0);
    }

    private static Map<String, Object> invRow(String pn, String plant, String lineSide, int qty, int rdOpr,
                                              int opo) {
        Map<String, Object> m = new HashMap<>();
        m.put("MaterialNo", pn);
        m.put("Plant", plant);
        m.put("LineSide", lineSide);
        m.put("StockQty", BigDecimal.valueOf(qty));
        m.put("PrPoInReview", BigDecimal.ZERO);
        m.put("RdOpr", BigDecimal.valueOf(rdOpr));
        m.put("OpoTotal", BigDecimal.valueOf(opo));
        m.put("PoInExecution", BigDecimal.ZERO);
        return m;
    }

    @Test
    void stockRdStkSubtractsBlockedWhenIsBlockedEmpty() {
        BnIntegrateValues values = load(
                List.of(invRow("100-0024", "1000", "RD", 620)),
                List.of(blockRow("100-0024", "1000", 38, null)));
        assertEquals(BigDecimal.valueOf(582), values.stockRdStk("", "100-0024", BnOutLayout.STK_FAC_1000));
    }

    @Test
    void stockOpoInventoryIgnoresMaterialRev() {
        BnIntegrateValues values = load(
                List.of(
                        invRow("100-0024", "1000", "RD", 0, 0, 100),
                        invRow("100-0024", "1000", "RD", 0, 0, 200)),
                List.of());
        assertEquals(new BigDecimal("300"), values.stockOpoInventory("100-0024"));
    }

    @Test
    void stockOpoInventorySumsRdLineOpoOnly() {
        BnIntegrateValues values = load(
                List.of(
                        invRow("100-0024", "1000", "RD", 100, 0, 120),
                        invRow("100-0024", "2000", "MFG", 50, 0, 80),
                        invRow("100-0024", "5000", "RD-成都", 10, 0, 30)),
                List.of());
        assertEquals(BigDecimal.valueOf(120), values.stockOpoInventory("100-0024"));
        assertEquals(BigDecimal.valueOf(120), values.stockOpoLine("", "100-0024"));
    }

    @Test
    void summaryStockQtySumsRdAndMfgLineSide() {
        BnIntegrateValues values = load(
                List.of(
                        invRow("100-0024", "1000", "RD", 100),
                        invRow("100-0024", "1000", "MFG", 900),
                        invRow("100-0024", "5000", "RD-成都", 50)),
                List.of());
        assertEquals(BigDecimal.valueOf(1050), values.summaryStockQty("100-0024"));
        assertEquals(BigDecimal.valueOf(0), values.summaryPrPo("100-0024"));
    }

    @Test
    void summaryStockQtySumsAllInventoryRowsForPn() {
        BnIntegrateValues values = load(
                List.of(
                        invRow("100-0024", "1000", "RD", 140205726),
                        invRow("100-0024", "1000", "MFG", 116203898),
                        invRow("100-0024", "5000", "RD-成都", 143820160),
                        invRow("100-0024", "2000", "", 6979)),
                List.of());
        assertEquals(new BigDecimal("400236763"), values.summaryStockQty("100-0024"));
    }

    @Test
    void summaryPrPoAndPoExecSumAllInventoryRowsForPn() {
        BnIntegrateValues values = load(
                List.of(
                        invRow("100-0024", "1000", "RD", 0, 100000, 200000),
                        invRow("100-0024", "1000", "MFG", 0, 50000, 80000),
                        invRow("100-0024", "5000", "RD-成都", 0, 0, 0),
                        invRow("100-0024", "2000", "", 0, 10, 20)),
                List.of());
        assertEquals(new BigDecimal("150010"), values.summaryPrPo("100-0024"));
        assertEquals(new BigDecimal("280020"), values.summaryPoExec("100-0024"));
    }

    @Test
    void stockRdOprIgnoresMfgLineSide() {
        BnIntegrateValues values = load(
                List.of(
                        invRow("100-0024", "1000", "RD", 100, 50, 0),
                        invRow("100-0024", "1000", "MFG", 200, 80, 0),
                        invRow("100-0024", "1000", "RD-成都", 999, 999, 999)),
                List.of());
        assertEquals(BigDecimal.valueOf(50), values.stockRdOprAll("", "100-0024"));
    }

    @Test
    void stockRdStkSumsAltGroupMembers() {
        BnIntegrateValues values = loadWithAlt(
                List.of(
                        altRow("140-1319", "G1"),
                        altRow("140-1473", "G1")),
                List.of(
                        invRow("140-1319", "1000", "RD", 100),
                        invRow("140-1473", "1000", "RD", 50)),
                List.of());
        assertEquals(BigDecimal.valueOf(150), values.stockRdStk("", "140-1319", BnOutLayout.STK_FAC_1000));
    }

    private static Map<String, Object> blockRow(String pn, String plant, int qty) {
        return blockRow(pn, plant, qty, "是");
    }

    private static Map<String, Object> blockRow(String pn, String plant, int qty, String isBlocked) {
        Map<String, Object> m = new HashMap<>();
        m.put("MaterialNo", pn);
        m.put("Plant", plant);
        m.put("Qty", BigDecimal.valueOf(qty));
        m.put("IsBlocked", isBlocked);
        return m;
    }

    private static BnIntegrateValues loadWithAlt(List<Map<String, Object>> altRows,
                                                 List<Map<String, Object>> invRows,
                                                 List<Map<String, Object>> blockRows) {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_AltGroup")) {
                    return altRows;
                }
                if (sql.contains("BN_InventoryBlock")) {
                    return blockRows;
                }
                if (sql.contains("BN_Inventory")) {
                    return invRows;
                }
                return List.of();
            }
        };
        return BnIntegrateValues.load(jdbc, "u1");
    }

    private static Map<String, Object> altRow(String pn, String group) {
        Map<String, Object> m = new HashMap<>();
        m.put("BomMaterialNo", pn);
        m.put("AltGroup", group);
        return m;
    }
}
