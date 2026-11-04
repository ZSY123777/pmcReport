package com.pva.bottleneck;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnModelGapMultiModelTest {

    @Test
    void orderGapSumsDemandAcrossSheetModelsAndExcludesAll() {
        BnIntegrateValues values = loadValues(List.of(
                inv("C", "1000", "RD", 100)));
        BnPeriodQtyValues periodQty = loadPeriod(
                List.of(
                        plan(1, "A", "PCBA", "W1", 10),
                        plan(2, "B", "PCBA", "W1", 5)),
                List.of(
                        rd("OTHER", "C", "W1", 20),
                        rd("A", "C", "W1", 1),
                        rd("B", "C", "W1", 1)));

        List<BnModelGapCalculator.ModelDemand> demands = List.of(
                new BnModelGapCalculator.ModelDemand("A", "PCBA", BnSourceCols.PLAN_DATA_START, BigDecimal.ONE,
                        BigDecimal.ZERO),
                new BnModelGapCalculator.ModelDemand("B", "PCBA", BnSourceCols.PLAN_DATA_START + 1, BigDecimal.ONE,
                        BigDecimal.ZERO));

        Map<String, BigDecimal> gaps = BnModelGapCalculator.orderGapByPeriod(
                null, values, periodQty, BnDemandSummaryValues.load(emptyJdbc()),
                demands, BnOutLayout.STK_FAC_1000, "C", List.of("W1"), List.of("C"), false, 6);

        // 库存100；机型需求 10+5；其他机种排除 A/B 后剩 20 → 100-15-20=65
        assertEquals(0, BigDecimal.valueOf(65).compareTo(gaps.get("W1")));
    }

    private static Map<String, Object> inv(String pn, String plant, String line, int qty) {
        Map<String, Object> row = new HashMap<>();
        row.put("MaterialNo", pn);
        row.put("Plant", plant);
        row.put("LineSide", line);
        row.put("StockQty", BigDecimal.valueOf(qty));
        return row;
    }

    private static Map<String, Object> plan(int rowNo, String model, String proc, String period, int qty) {
        Map<String, Object> row = new HashMap<>();
        row.put("RowNo", rowNo);
        row.put("ModelName", model);
        row.put("ProcessStage", proc);
        row.put("PeriodLabel", period);
        row.put("QtyValue", qty);
        return row;
    }

    private static Map<String, Object> rd(String model, String pn, String period, int qty) {
        Map<String, Object> row = new HashMap<>();
        row.put("ModelName", model);
        row.put("BomMaterialNo", pn);
        row.put("PeriodLabel", period);
        row.put("QtyValue", qty);
        return row;
    }

    private static BnIntegrateValues loadValues(List<Map<String, Object>> invRows) {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_Inventory") && !sql.contains("Block")) {
                    return invRows;
                }
                return List.of();
            }
        };
        return BnIntegrateValues.load(jdbc, "u1");
    }

    private static BnPeriodQtyValues loadPeriod(List<Map<String, Object>> planRows,
                                                List<Map<String, Object>> rdRows) {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_ProdPlan")) {
                    return planRows;
                }
                if (sql.contains("BN_RdDemand")) {
                    return rdRows;
                }
                return List.of();
            }
        };
        return BnPeriodQtyValues.load(jdbc, "u1");
    }

    private static JdbcTemplate emptyJdbc() {
        return new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                return List.of();
            }
        };
    }
}
