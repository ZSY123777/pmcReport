package com.pva.bottleneck;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnDemandSummaryOtherModelsTest {

    @BeforeEach
    void resetImportBatchCache() {
        BnTestImportBatchReset.clearCachedEnabledFlag();
    }

    @Test
    void otherModelsAllocAfterSumsBnAllocExcludingCurrentModel() {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
                if (sql.contains("INFORMATION_SCHEMA") || sql.contains("TABLE_NAME") || sql.contains("sys.columns")) {
                    return requiredType.cast(Integer.valueOf(1));
                }
                if (sql.contains("COUNT(1)")) {
                    return requiredType.cast(Integer.valueOf(1));
                }
                throw new UnsupportedOperationException(sql);
            }

            @Override
            public java.util.List<java.util.Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("DISTINCT RowNo")) {
                    return java.util.List.of(
                            row("M1", "PN1", "V1"),
                            row("M2", "PN1", "V1"));
                }
                if (sql.contains("PeriodGroup IN")) {
                    return java.util.List.of(
                            qtyRow(BnDemandSummaryValues.GROUP_BN_ALLOC, "M1", "PN1", "V1", "12/1~12/7", "10"),
                            qtyRow(BnDemandSummaryValues.GROUP_BN_ALLOC, "M2", "PN1", "V1", "12/1~12/7", "20"));
                }
                return java.util.List.of();
            }

            private java.util.Map<String, Object> row(String model, String pn, String ver) {
                java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
                m.put("RowNo", 1);
                m.put("ModelName", model);
                m.put("BomMaterialNo", pn);
                m.put("VersionRev", ver);
                m.put("QtyBom", BigDecimal.ONE);
                return m;
            }

            private java.util.Map<String, Object> qtyRow(String group, String model, String pn, String ver,
                                                         String label, String qty) {
                java.util.Map<String, Object> m = new java.util.LinkedHashMap<>();
                m.put("PeriodGroup", group);
                m.put("ModelName", model);
                m.put("BomMaterialNo", pn);
                m.put("VersionRev", ver);
                m.put("PeriodLabel", label);
                m.put("QtyValue", new BigDecimal(qty));
                return m;
            }
        };
        BnDemandSummaryValues v = BnDemandSummaryValues.load(jdbc);
        BigDecimal other = v.otherModelsAllocAfter("M1", java.util.List.of("PN1"), "12/1~12/7");
        assertEquals(0, new BigDecimal("20").compareTo(other));
    }
}
