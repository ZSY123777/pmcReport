package com.pva.bottleneck;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnPeriodQtyValuesTest {

    @Test
    void planWeekMatchesRangeMatchKeyWhenHeaderUsesTilde() {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_ProdPlan")) {
                    return List.of(Map.of(
                            "ModelName", "M1",
                            "ProcessStage", "PCBA",
                            "PeriodLabel", "9/22`9/28",
                            "QtyValue", 42));
                }
                return List.of();
            }
        };
        BnPeriodQtyValues qty = BnPeriodQtyValues.load(jdbc, "u");
        assertEquals(0, BigDecimal.valueOf(42).compareTo(qty.planWeek("M1", "PCBA", "9/22~9/28")));
    }

    @Test
    void planWeekDoesNotCrossProcessStage() {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_ProdPlan")) {
                    return List.of(Map.of(
                            "ModelName", "M1",
                            "ProcessStage", "SMT",
                            "PeriodLabel", "W1",
                            "QtyValue", 7));
                }
                return List.of();
            }
        };
        BnPeriodQtyValues qty = BnPeriodQtyValues.load(jdbc, "u");
        assertEquals(0, BigDecimal.ZERO.compareTo(qty.planWeek("M1", "PCBA", "W1")));
    }
}
