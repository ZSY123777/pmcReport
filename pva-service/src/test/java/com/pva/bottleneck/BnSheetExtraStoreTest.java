package com.pva.bottleneck;

import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnSheetExtraStoreTest {

    @Test
    void remarkMatchesBySheetMaterialAndBlockLine() {
        JdbcTemplate jdbc = extraJdbc(List.of(
                row("SheetName", "1.6T FR4+ 6km,TFLN,666", "LayoutRow", 1, "MaterialNo", "100-0024",
                        "Remark", "机型备注", "SupplierRemark", "", "SheetOutline", null),
                row("SheetName", "1.6T FR4+ 6km,TFLN,666", "LayoutRow", 3, "MaterialNo", "100-0024",
                        "Remark", "到料备注", "SupplierRemark", "", "SheetOutline", null)
        ));
        BnSheetExtraStore store = BnSheetExtraStore.load(jdbc, "u1");
        assertEquals("机型备注", store.remark("1.6T FR4+ 6km,TFLN,666", "100-0024", 1, 0));
        assertEquals("到料备注", store.remark("1.6T FR4+ 6km,TFLN,666", "100-0024", 3, 0));
        assertEquals("", store.remark("1.6T FR4+ 6km,TFLN,666", "100-0024", 2, 0));
        assertEquals("", store.remark("1.6T FR4+ 6km,TFLN,666", "100-9999", 1, 0));
    }

    @Test
    void importUsesFiveRowBlocksAndMainPn() throws Exception {
        List<Map<String, Object>> inserted = new ArrayList<>();
        JdbcTemplate jdbc = capturingJdbc(inserted);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet("ModelX");
            int base = 3;
            sheet.createRow(base).createCell(BnOutLayout.COL_PN - 1).setCellValue("140-1319");
            sheet.getRow(base).createCell(BnOutLayout.COL_REMARK - 1).setCellValue("主料备注");
            sheet.createRow(base + 1).createCell(BnOutLayout.COL_PN - 1).setCellValue("140-1473");
            sheet.getRow(base + 1).createCell(BnOutLayout.COL_REMARK - 1).setCellValue("替代行备注");
            for (int i = 2; i < 5; i++) {
                sheet.createRow(base + i);
            }
            BnSheetExtraStore.replaceFromWorkbook(jdbc, wb, "admin", 1L, false);
        }
        assertEquals(2, inserted.size());
        assertEquals(1, inserted.get(0).get("LayoutRow"));
        assertEquals(2, inserted.get(1).get("LayoutRow"));
        assertEquals("140-1319", inserted.get(0).get("MaterialNo"));
        assertEquals("140-1319", inserted.get(1).get("MaterialNo"));
        assertEquals("替代行备注", inserted.get(1).get("Remark"));
    }

    @Test
    void legacyAbsoluteExcelRowStillWorksOnce() {
        JdbcTemplate jdbc = extraJdbc(List.of(
                row("SheetName", "ModelA", "LayoutRow", 120, "MaterialNo", "100-0024",
                        "Remark", "旧行号备注", "SupplierRemark", "", "SheetOutline", null)
        ));
        BnSheetExtraStore store = BnSheetExtraStore.load(jdbc, "u1");
        assertEquals("旧行号备注", store.remark("ModelA", "100-0024", 1, 120));
        assertEquals("", store.remark("ModelA", "100-0024", 1, 0));
    }

    @Test
    void looksLikeBomPnPattern() {
        assertTrue(BnSheetExtraStore.looksLikeBomPn("285-1092"));
        assertTrue(BnSheetExtraStore.looksLikeBomPn("204-0299-C1"));
    }

    private static JdbcTemplate capturingJdbc(List<Map<String, Object>> inserted) {
        return new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
                if (sql.contains("sys.tables")) {
                    return requiredType.cast(1);
                }
                return requiredType.cast(0);
            }

            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_ProdPlan") && sql.contains("SheetTitle")) {
                    return List.of(row("ModelName", "M1", "SheetTitle", "ModelX"));
                }
                if (sql.contains("BN_ProdPlan") && sql.contains("ModelName")) {
                    return List.of(row("ModelName", "M1"));
                }
                return List.of();
            }

            @Override
            public int update(String sql, Object... args) {
                if (sql.contains("DELETE")) {
                    return 0;
                }
                if (sql.contains("INSERT") && args.length >= 5) {
                    Map<String, Object> row = new HashMap<>();
                    row.put("SheetName", args[1]);
                    row.put("LayoutRow", args[2]);
                    row.put("MaterialNo", args[3]);
                    row.put("Remark", args[4]);
                    inserted.add(row);
                }
                return 1;
            }
        };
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
