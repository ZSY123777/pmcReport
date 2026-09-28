package com.pva.bottleneck;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnDemandSummaryValuesTest {

    @Test
    void lookupMatchesModelPnAndPeriodGroupIgnoringVersion() {
        BnDemandSummaryValues v = BnDemandSummaryValues.load(stubJdbc(
                row("ModelName", "M1", "BomMaterialNo", "PN-1", "VersionRev", "1A",
                        "PeriodGroup", BnDemandSummaryValues.GROUP_OPTICAL_DP,
                        "PeriodLabel", "9/1`9/7", "QtyValue", 120),
                row("ModelName", "M1", "BomMaterialNo", "PN-1", "VersionRev", "1A",
                        "PeriodGroup", BnDemandSummaryValues.GROUP_BN_ALLOC,
                        "PeriodLabel", "9/1~9/7", "QtyValue", 80),
                row("ModelName", "M1", "BomMaterialNo", "PN-1", "VersionRev", "2B",
                        "PeriodGroup", BnDemandSummaryValues.GROUP_OPTICAL_DP,
                        "PeriodLabel", "9/1`9/7", "QtyValue", 999)
        ));
        assertTrue(v.hasData());
        assertEquals(new BigDecimal("1119"), v.qty(BnDemandSummaryValues.GROUP_OPTICAL_DP, "M1", "PN-1", "1A", "9/1~9/7"));
        assertEquals(new BigDecimal("80"), v.qty(BnDemandSummaryValues.GROUP_BN_ALLOC, "M1", "PN-1", "1A", "9/1`9/7"));
        assertEquals(new BigDecimal("1119"), v.qty(BnDemandSummaryValues.GROUP_OPTICAL_DP, "M1", "PN-1", "2B", "9/1~9/7"));
        assertEquals(BigDecimal.ZERO, v.qty(BnDemandSummaryValues.GROUP_OPTICAL_DP, "M2", "PN-1", "1A", "9/1~9/7"));
    }

    @Test
    void listsAllModelsForBomPnFromDemandSummary() {
        BnDemandSummaryValues v = BnDemandSummaryValues.load(stubJdbc(
                row("RowNo", 1, "ModelName", "M1", "BomMaterialNo", "PN-1", "VersionRev", "1A", "QtyBom", 2,
                        "PeriodGroup", BnDemandSummaryValues.GROUP_OPTICAL_DP,
                        "PeriodLabel", "9/1`9/7", "QtyValue", 10),
                row("RowNo", 5, "ModelName", "M2", "BomMaterialNo", "PN-1", "VersionRev", "2B", "QtyBom", 3,
                        "PeriodGroup", BnDemandSummaryValues.GROUP_OPTICAL_DP,
                        "PeriodLabel", "9/1`9/7", "QtyValue", 20),
                row("RowNo", 9, "ModelName", "M3", "BomMaterialNo", "PN-2", "VersionRev", "1A", "QtyBom", 1,
                        "PeriodGroup", BnDemandSummaryValues.GROUP_OPTICAL_DP,
                        "PeriodLabel", "9/1`9/7", "QtyValue", 30)
        ));
        assertEquals(List.of("M1", "M2"), v.modelsForBomPn("PN-1"));
        assertEquals(List.of("M3"), v.modelsForBomPn("PN-2"));
        assertEquals("1A", v.versionFor("M1", "PN-1"));
        assertEquals(new BigDecimal("3"), v.qtyBomFor("M2", "PN-1"));
    }

    @Test
    void periodKeyNormalizesMonthLabel() {
        assertEquals("12月-26", BnDemandSummaryValues.periodKey("12月-26"));
        assertEquals("9/1`9/7", BnDemandSummaryValues.periodKey("9/1~9/7"));
    }

    private static JdbcTemplate stubJdbc(Map<String, Object>... rows) {
        List<Map<String, Object>> data = List.of(rows);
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
                if (sql.contains("BN_DemandSummary")) {
                    return data;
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
