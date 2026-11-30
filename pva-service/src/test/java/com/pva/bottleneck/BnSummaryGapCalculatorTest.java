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

class BnSummaryGapCalculatorTest {

    @BeforeEach
    void resetImportBatchCache() {
        BnTestImportBatchReset.clearCachedEnabledFlag();
    }

    @Test
    void gapAfterUsesBnAllocNotOpticalDp() {
        JdbcTemplate jdbc = gapJdbc();
        BnIntegrateValues values = BnIntegrateValues.load(jdbc, "u");
        BnDemandSummaryValues demand = BnDemandSummaryValues.load(jdbc);
        BnPeriodQtyValues periodQty = BnPeriodQtyValues.load(jdbc, "u");
        List<String> models = List.of("M1");
        List<String> periods = List.of("9/1~9/7");

        Map<String, BigDecimal> after = BnSummaryGapCalculator.gapAfterByPeriod(
                values, demand, periodQty, "140-1748", "PCBA", models, periods);
        BigDecimal alloc = BigDecimal.valueOf(90);
        BigDecimal expected = BigDecimal.valueOf(100).subtract(alloc).add(BigDecimal.TEN);
        assertEquals(0, expected.compareTo(after.get("9/1~9/7")));
    }

    @Test
    void gapMatchesTotalGapWeekStructure() {
        JdbcTemplate jdbc = gapJdbc();
        BnIntegrateValues values = BnIntegrateValues.load(jdbc, "u");
        BnDemandSummaryValues demand = BnDemandSummaryValues.load(jdbc);
        BnPeriodQtyValues periodQty = BnPeriodQtyValues.load(jdbc, "u");
        List<String> models = List.of("M1");
        List<String> periods = List.of("9/1~9/7");

        Map<String, BigDecimal> gaps = BnSummaryGapCalculator.gapBeforeByPeriod(
                values, demand, periodQty, "140-1748", "PCBA", models, periods);

        BigDecimal totalBefore = BigDecimal.valueOf(150);
        BigDecimal expected = BigDecimal.valueOf(100).subtract(totalBefore).add(BigDecimal.TEN);
        assertEquals(0, expected.compareTo(gaps.get("9/1~9/7")));
    }

    @Test
    void negativeGapInLaterWeekIsHighRisk() {
        JdbcTemplate jdbc = highDemandJdbc();
        BnIntegrateValues values = BnIntegrateValues.load(jdbc, "u");
        BnDemandSummaryValues demand = BnDemandSummaryValues.load(jdbc);
        BnPeriodQtyValues periodQty = BnPeriodQtyValues.load(jdbc, "u");
        List<String> models = List.of("M1");
        List<String> periods = List.of("10/22~10/28");

        Map<String, BigDecimal> gaps = BnSummaryGapCalculator.gapBeforeByPeriod(
                values, demand, periodQty, "140-1748", "PCBA", models, periods);
        assertTrue(gaps.get("10/22~10/28").compareTo(BigDecimal.ZERO) < 0);
        Map<String, BigDecimal> orderGaps = BnSummaryOrderGapCalculator.orderGapBeforeByPeriod(
                values, demand, periodQty, "140-1748", "PCBA", models, periods);
        assertTrue(orderGaps.get("10/22~10/28").compareTo(BigDecimal.ZERO) < 0);
        assertEquals("高风险预警",
                BnSummaryRiskSupport.evaluateProdGapRisk(
                        values, demand, periodQty, "140-1748", "PCBA", models, periods, 20));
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
                            "StockQty", BigDecimal.valueOf(100)));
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
                            "StockQty", BigDecimal.valueOf(100)));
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
