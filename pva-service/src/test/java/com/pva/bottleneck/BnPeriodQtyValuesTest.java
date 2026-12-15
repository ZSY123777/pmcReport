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

    /** 飞书共享到料替换后：周列、月列各取一次，同一份数据不重复累加。 */
    @Test
    void overrideArrivalUsesBitableRowsOncePerColumn() {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                return List.of();
            }
        };
        BnPeriodQtyValues qty = BnPeriodQtyValues.load(jdbc, "u");
        // 上传到料的旧值，替换后不应再可见
        qty.overrideArrival(
                List.of(Map.of("RowNo", 1, "MaterialNo", "100-0001"),
                        Map.of("RowNo", 2, "MaterialNo", "100-0002")),
                Map.of("1\t12/8`12/14", BigDecimal.valueOf(100),
                        "1\t3月-27", BigDecimal.valueOf(50),
                        "2\t3月-27", BigDecimal.valueOf(30)));
        assertEquals(0, BigDecimal.valueOf(100).compareTo(qty.arrival("100-0001", "12/8`12/14")));
        assertEquals(0, BigDecimal.valueOf(50).compareTo(qty.arrival("100-0001", "3月-27")));
        assertEquals(0, BigDecimal.valueOf(30).compareTo(qty.arrival("100-0002", "3月-27")));
        assertEquals(0, BigDecimal.ZERO.compareTo(qty.arrival("100-0001", "12/15`12/21")));
    }
}
