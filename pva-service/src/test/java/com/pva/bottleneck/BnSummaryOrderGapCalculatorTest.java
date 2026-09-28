package com.pva.bottleneck;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnSummaryOrderGapCalculatorTest {

    @BeforeEach
    void resetImportBatchCache() {
        BnTestImportBatchReset.clearCachedEnabledFlag();
    }

    @Test
    void supplySumsAllInventoryRowsPerPnForOrderGap() {
        BnIntegrateValues values = loadInventory(
                List.of(
                        inv("100-0024", "1000", "RD", 140205726, 100, 200),
                        inv("100-0024", "1000", "MFG", 116203898, 50, 80),
                        inv("100-0024", "5000", "RD-成都", 143820160, 0, 0),
                        inv("100-0024", "2000", "", 6979, 10, 20)));
        assertEquals(new BigDecimal("400237223"),
                BnSummaryOrderGapCalculator.summarySupplyCombined(values, "100-0024"));
    }

    @Test
    void orderGapUsesSupplyMinusCumulativeDemandPlusArrival() {
        JdbcTemplate jdbc = gapJdbc();
        BnIntegrateValues values = BnIntegrateValues.load(jdbc, "u");
        BnDemandSummaryValues demand = BnDemandSummaryValues.load(jdbc);
        BnPeriodQtyValues periodQty = BnPeriodQtyValues.load(jdbc, "u");
        List<String> models = List.of("M1");
        List<String> periods = List.of("9/1~9/7");

        Map<String, BigDecimal> gaps = BnSummaryOrderGapCalculator.orderGapBeforeByPeriod(
                values, demand, periodQty, "140-1748", "PCBA", models, periods);

        BigDecimal supply = new BigDecimal("130");
        BigDecimal demandWeek = BigDecimal.valueOf(150).multiply(BigDecimal.valueOf(1.05));
        BigDecimal expected = supply.subtract(demandWeek).add(BigDecimal.TEN);
        assertEquals(0, expected.compareTo(gaps.get("9/1~9/7")));
    }

    @Test
    void riskFromOrderGapNotTotalGapOnly() {
        JdbcTemplate jdbc = highDemandJdbc();
        BnIntegrateValues values = BnIntegrateValues.load(jdbc, "u");
        BnDemandSummaryValues demand = BnDemandSummaryValues.load(jdbc);
        BnPeriodQtyValues periodQty = BnPeriodQtyValues.load(jdbc, "u");
        List<String> models = List.of("M1");
        List<String> periods = List.of("10/22~10/28");

        Map<String, BigDecimal> orderGaps = BnSummaryOrderGapCalculator.orderGapBeforeByPeriod(
                values, demand, periodQty, "140-1748", "PCBA", models, periods);
        assertTrue(orderGaps.get("10/22~10/28").compareTo(BigDecimal.ZERO) < 0);
        assertEquals("高风险预警",
                BnSummaryRiskSupport.evaluateOrderGapRisk(
                        values, demand, periodQty, "140-1748", "PCBA", models, periods, 20));
    }

    private static BnIntegrateValues loadInventory(List<Map<String, Object>> invRows) {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_InventoryBlock")) {
                    return List.of();
                }
                if (sql.contains("BN_Inventory")) {
                    return invRows;
                }
                return List.of();
            }
        };
        return BnIntegrateValues.load(jdbc, "u1");
    }

    private static Map<String, Object> inv(String pn, String plant, String lineSide, int stk, int prpo, int po) {
        Map<String, Object> m = new HashMap<>();
        m.put("MaterialNo", pn);
        m.put("Plant", plant);
        m.put("LineSide", lineSide);
        m.put("StockQty", BigDecimal.valueOf(stk));
        m.put("PrPoInReview", BigDecimal.valueOf(prpo));
        m.put("PoInExecution", BigDecimal.valueOf(po));
        m.put("RdOpr", BigDecimal.ZERO);
        m.put("OpoTotal", BigDecimal.ZERO);
        return m;
    }

    private static JdbcTemplate gapJdbc() {
        return new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
                if (sql.contains("INFORMATION_SCHEMA.TABLES")) {
                    if (args.length > 0 && "BN_DemandSummary".equals(String.valueOf(args[0]))) {
                        return requiredType.cast(Integer.valueOf(1));
                    }
                    return requiredType.cast(Integer.valueOf(0));
                }
                if (sql.contains("sys.columns")) {
                    return requiredType.cast(Integer.valueOf(0));
                }
                return requiredType.cast(Integer.valueOf(0));
            }

            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_DemandSummary") && sql.contains("DISTINCT")) {
                    return List.of(row("ModelName", "M1", "BomMaterialNo", "140-1748",
                            "VersionRev", "1A", "QtyBom", BigDecimal.valueOf(2)));
                }
                if (sql.contains("BN_DemandSummary") && sql.contains("PeriodGroup")) {
                    return List.of(
                            row("ModelName", "M1", "BomMaterialNo", "140-1748", "VersionRev", "1A",
                                    "PeriodGroup", BnDemandSummaryValues.GROUP_OPTICAL_DP,
                                    "PeriodLabel", "9/1~9/7", "QtyValue", "150"),
                            row("ModelName", "M1", "BomMaterialNo", "140-1748", "VersionRev", "1A",
                                    "PeriodGroup", BnDemandSummaryValues.GROUP_BN_ALLOC,
                                    "PeriodLabel", "9/1~9/7", "QtyValue", "90")
                    );
                }
                if (sql.contains("BN_BomList") && sql.contains("GROUP BY")) {
                    return List.of(row("ModelName", "M1", "ProcessOrPcba", "PCBA", "MaterialNo", "140-1748",
                            "Qty", BigDecimal.valueOf(2), "ScrapRate", "0.05"));
                }
                if (sql.contains("BN_Inventory")) {
                    return List.of(row("MaterialNo", "140-1748", "Plant", "1000", "LineSide", "RD",
                            "StockQty", BigDecimal.valueOf(100), "PrPoInReview", BigDecimal.valueOf(20),
                            "PoInExecution", BigDecimal.valueOf(10)));
                }
                if (sql.contains("BN_ArrivalPlan")) {
                    return List.of(row("MaterialNo", "140-1748", "PeriodLabel", "9/1~9/7", "QtyValue", 10));
                }
                return List.of();
            }
        };
    }

    private static JdbcTemplate highDemandJdbc() {
        return new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
                if (sql.contains("INFORMATION_SCHEMA.TABLES")) {
                    if (args.length > 0 && "BN_DemandSummary".equals(String.valueOf(args[0]))) {
                        return requiredType.cast(Integer.valueOf(1));
                    }
                    return requiredType.cast(Integer.valueOf(0));
                }
                if (sql.contains("sys.columns")) {
                    return requiredType.cast(Integer.valueOf(0));
                }
                return requiredType.cast(Integer.valueOf(0));
            }

            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_DemandSummary") && sql.contains("DISTINCT")) {
                    return List.of(row("ModelName", "M1", "BomMaterialNo", "140-1748",
                            "VersionRev", "1A", "QtyBom", BigDecimal.valueOf(2)));
                }
                if (sql.contains("BN_DemandSummary") && sql.contains("PeriodGroup")) {
                    return List.of(
                            row("ModelName", "M1", "BomMaterialNo", "140-1748", "VersionRev", "1A",
                                    "PeriodGroup", BnDemandSummaryValues.GROUP_OPTICAL_DP,
                                    "PeriodLabel", "10/22~10/28", "QtyValue", "5000"),
                            row("ModelName", "M1", "BomMaterialNo", "140-1748", "VersionRev", "1A",
                                    "PeriodGroup", BnDemandSummaryValues.GROUP_BN_ALLOC,
                                    "PeriodLabel", "10/22~10/28", "QtyValue", "5000")
                    );
                }
                if (sql.contains("BN_BomList") && sql.contains("GROUP BY")) {
                    return List.of(row("ModelName", "M1", "ProcessOrPcba", "PCBA", "MaterialNo", "140-1748",
                            "Qty", BigDecimal.valueOf(2), "ScrapRate", "0.05"));
                }
                if (sql.contains("BN_Inventory")) {
                    return List.of(row("MaterialNo", "140-1748", "Plant", "1000", "LineSide", "RD",
                            "StockQty", BigDecimal.valueOf(100), "PrPoInReview", BigDecimal.ZERO,
                            "PoInExecution", BigDecimal.ZERO));
                }
                return List.of();
            }
        };
    }

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }
}
