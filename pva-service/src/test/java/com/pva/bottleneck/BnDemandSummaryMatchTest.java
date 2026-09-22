package com.pva.bottleneck;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnDemandSummaryMatchTest {

    @Test
    void listsProdPlanModelsMissingInDemandSummary() {
        List<String> unmatched = BnDemandSummaryMatch.unmatchedProdPlanModels(stubJdbc(
                row("ModelName", "Model-B")), "u1");
        assertEquals(2, unmatched.size());
        assertEquals("Model-A", unmatched.get(0));
        assertEquals("Model-C", unmatched.get(1));
    }

    @Test
    void emptyWhenAllMatched() {
        List<String> unmatched = BnDemandSummaryMatch.unmatchedProdPlanModels(stubJdbc(
                row("ModelName", "Model-A"),
                row("ModelName", "Model-B"),
                row("ModelName", "Model-C")), "u1");
        assertTrue(unmatched.isEmpty());
    }

    private static JdbcTemplate stubJdbc(Map<String, Object>... demandRows) {
        List<Map<String, Object>> demand = List.of(demandRows);
        return new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
                if (sql.contains("INFORMATION_SCHEMA.TABLES")) {
                    return requiredType.cast(Integer.valueOf(1));
                }
                return requiredType.cast(Integer.valueOf(0));
            }

            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_ProdPlan")) {
                    return List.of(
                            row("ModelName", "Model-A"),
                            row("ModelName", "Model-B"),
                            row("ModelName", "Model-C"));
                }
                if (sql.contains("BN_DemandSummary")) {
                    return demand;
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
