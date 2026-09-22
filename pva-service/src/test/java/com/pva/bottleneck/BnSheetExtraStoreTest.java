package com.pva.bottleneck;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnSheetExtraStoreTest {

    @Test
    void remarkMatchesBySheetRowAndMaterialNo() {
        JdbcTemplate jdbc = extraJdbc(List.of(
                row("SheetName", "1.6T FR4+ 6km,TFLN,666", "LayoutRow", 12, "MaterialNo", "100-0024",
                        "Remark", "测试备注", "SupplierRemark", "", "SheetOutline", null)
        ));
        BnSheetExtraStore store = BnSheetExtraStore.load(jdbc, "u1");
        assertEquals("测试备注", store.remark("1.6T FR4+ 6km,TFLN,666", "100-0024", 12));
        assertEquals("", store.remark("1.6T FR4+ 6km,TFLN,666", "100-0024", 99));
        assertEquals("", store.remark("1.6T FR4+ 6km,TFLN,666", "100-9999", 12));
    }

    @Test
    void remarkFallsBackToSheetAndRowWhenPnMissing() {
        JdbcTemplate jdbc = extraJdbc(List.of(
                row("SheetName", "ModelA", "LayoutRow", 8, "MaterialNo", null,
                        "Remark", "行号备注", "SupplierRemark", "", "SheetOutline", null)
        ));
        BnSheetExtraStore store = BnSheetExtraStore.load(jdbc, "u1");
        assertEquals("行号备注", store.remark("ModelA", "100-0024", 8));
    }

    private static JdbcTemplate extraJdbc(List<Map<String, Object>> data) {
        return new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
                if (sql.contains("sys.tables")) {
                    return requiredType.cast(Integer.valueOf(1));
                }
                return requiredType.cast(Integer.valueOf(0));
            }

            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_SheetExtra")) {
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
