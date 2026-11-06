package com.pva.bottleneck;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnModelGapCalculatorTest {

    @Test
    void prodGapIncludesAllAltStockAndArrival() {
        BnIntegrateValues values = loadValues(
                List.of(altRow("MAIN", "G1"), altRow("ALT1", "G1")),
                List.of(
                        invRow("MAIN", "1000", "RD", 10),
                        invRow("ALT1", "1000", "RD", 5)));
        BnPeriodQtyValues periodQty = loadPeriodQty(
                List.of(row("MaterialNo", "MAIN", "PeriodLabel", "W1", "QtyValue", 1),
                        row("MaterialNo", "ALT1", "PeriodLabel", "W1", "QtyValue", 2)));
        BnDemandSummaryValues demand = BnDemandSummaryValues.load(emptyJdbc());

        List<String> altMembers = List.of("MAIN", "ALT1");
        Map<String, BigDecimal> gaps = BnModelGapCalculator.prodGapByPeriod(
                null, values, periodQty, demand, "M1", "PCBA", 0, BnOutLayout.STK_FAC_1000, "MAIN",
                BigDecimal.ONE, BigDecimal.ZERO, List.of("W1"), altMembers, true);

        // 库存 MAIN+ALT1=15；订单/投产缺口公式不含到料累加
        assertEquals(0, BigDecimal.valueOf(15).compareTo(gaps.get("W1")));
    }

    @Test
    void orderGapUsesPlanFactoryColumnsOnce() {
        Map<String, Object> rd1000 = invRow("MAIN", "1000", "RD", 10);
        rd1000.put("RdOpr", BigDecimal.valueOf(4));
        Map<String, Object> rd5000 = invRow("MAIN", "5000", "RD", 900);
        rd5000.put("RdOpr", BigDecimal.valueOf(80));
        BnIntegrateValues values = loadValues(List.of(), List.of(rd1000, rd5000));
        BnPeriodQtyValues periodQty = loadPeriodQty(List.of());
        List<BnModelGapCalculator.ModelDemand> demands = List.of(
                new BnModelGapCalculator.ModelDemand("M1", "CB", 0, BigDecimal.ZERO, BigDecimal.ZERO),
                new BnModelGapCalculator.ModelDemand("M2", "CB", 0, BigDecimal.ZERO, BigDecimal.ZERO));
        Map<String, BigDecimal> narrow = BnModelGapCalculator.orderGapByPeriod(
                null, values, periodQty, BnDemandSummaryValues.load(emptyJdbc()), demands,
                "1000", "MAIN", List.of("W1"), List.of("MAIN"), false, 5);
        Map<String, BigDecimal> broad = BnModelGapCalculator.orderGapByPeriod(
                null, values, periodQty, BnDemandSummaryValues.load(emptyJdbc()), demands,
                "5000", "MAIN", List.of("W1"), List.of("MAIN"), false, 5);
        assertEquals(0, new BigDecimal("14").compareTo(narrow.get("W1")));
        assertEquals(0, new BigDecimal("994").compareTo(broad.get("W1")));
    }

    @Test
    void orderGapWithoutDemandIsStockOnly() {
        BnIntegrateValues values = loadValues(List.of(altRow("MAIN", "G1")),
                List.of(invRow("MAIN", "1000", "RD", 7)));
        BnPeriodQtyValues periodQty = loadPeriodQty(List.of());
        Map<String, BigDecimal> gaps = BnModelGapCalculator.orderGapByPeriod(
                null, values, periodQty, BnDemandSummaryValues.load(emptyJdbc()), "M1", "PCBA", 0,
                BnOutLayout.STK_FAC_1000, "MAIN", BigDecimal.ZERO, BigDecimal.ZERO, List.of("W1"),
                List.of("MAIN"), false);
        assertEquals(0, BigDecimal.valueOf(7).compareTo(gaps.get("W1")));
    }

    @Test
    void orderGapOtherRowSumsAllAltPnRdLikeFormula() {
        BnIntegrateValues values = loadValues(
                List.of(altRow("MAIN", "G1"), altRow("ALT1", "G1")),
                List.of(invRow("MAIN", "1000", "RD", 100), invRow("ALT1", "1000", "RD", 100)));
        BnPeriodQtyValues periodQty = loadPeriodQtyWithRd(
                List.of(row("ModelName", "OTHER", "BomMaterialNo", "MAIN", "PeriodLabel", "W1", "QtyValue", 50),
                        row("ModelName", "OTHER", "BomMaterialNo", "ALT1", "PeriodLabel", "W1", "QtyValue", 80)));
        Map<String, BigDecimal> gaps = BnModelGapCalculator.orderGapByPeriod(
                null, values, periodQty, BnDemandSummaryValues.load(emptyJdbc()), "M1", "PCBA", 0,
                BnOutLayout.STK_FAC_1000, "MAIN", BigDecimal.ONE, BigDecimal.ZERO, List.of("W1"),
                List.of("MAIN", "ALT1"), true);
        // 库存 200；其他机种行公式对大替代组各 I 列料号 RD 相加 → 50+80
        assertEquals(0, BigDecimal.valueOf(70).compareTo(gaps.get("W1")));
    }

    private static BnPeriodQtyValues loadPeriodQtyWithRd(List<Map<String, Object>> rdRows) {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_RdDemand")) {
                    return rdRows;
                }
                if (sql.contains("BN_ArrivalPlan")) {
                    return List.of();
                }
                if (sql.contains("BN_ProdPlan")) {
                    return List.of();
                }
                return List.of();
            }
        };
        return BnPeriodQtyValues.load(jdbc, "u1");
    }

    private static BnIntegrateValues loadValues(List<Map<String, Object>> altRows,
                                                List<Map<String, Object>> invRows) {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_AltGroup")) {
                    return altRows;
                }
                if (sql.contains("BN_Inventory") && !sql.contains("Block")) {
                    return invRows;
                }
                return List.of();
            }
        };
        return BnIntegrateValues.load(jdbc, "u1");
    }

    private static BnPeriodQtyValues loadPeriodQty(List<Map<String, Object>> arrivalRows) {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_ArrivalPlan")) {
                    return arrivalRows;
                }
                return List.of();
            }
        };
        return BnPeriodQtyValues.load(jdbc, "u1");
    }

    private static JdbcTemplate emptyJdbc() {
        return new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
                if (sql.contains("INFORMATION_SCHEMA.TABLES")) {
                    return requiredType.cast(Integer.valueOf(0));
                }
                return requiredType.cast(Integer.valueOf(0));
            }

            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                return List.of();
            }
        };
    }

    private static Map<String, Object> altRow(String pn, String group) {
        Map<String, Object> m = new HashMap<>();
        m.put("BomMaterialNo", pn);
        m.put("AltGroup", group);
        return m;
    }

    private static Map<String, Object> invRow(String pn, String plant, String line, int qty) {
        Map<String, Object> m = new HashMap<>();
        m.put("MaterialNo", pn);
        m.put("Plant", plant);
        m.put("LineSide", line);
        m.put("StockQty", BigDecimal.valueOf(qty));
        return m;
    }

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }
}
