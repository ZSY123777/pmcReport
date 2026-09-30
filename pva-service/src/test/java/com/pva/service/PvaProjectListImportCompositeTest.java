package com.pva.service;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 复合主键导入 + 「有改动应 saved、无改动应 unchanged」回归（不依赖 Excel 宏）。 */
class PvaProjectListImportCompositeTest {

    @Test
    void distinctExportRows_dropsDuplicateIgnoringUploadTime() {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        Map<String, Object> a = new LinkedHashMap<String, Object>();
        a.put("ProjectCode", "P1");
        a.put("ProjectName", "N1");
        a.put("Mc", "mc1");
        a.put("UploadTime", "2026-01-01");
        Map<String, Object> b = new LinkedHashMap<String, Object>(a);
        b.put("UploadTime", "2026-02-02");
        rows.add(a);
        rows.add(b);
        List<Map<String, Object>> out = PvaProjectListService.distinctExportRows(rows);
        assertEquals(1, out.size());
    }

    @Test
    void importJson_savesWhenRemarkChanged() {
        StubJdbc jdbc = new StubJdbc();
        PvaViewAllService views = new PvaViewAllService(jdbc) {
            @Override
            public boolean canEditInventoryData(String viewer) {
                return true;
            }

            @Override
            public boolean isInventoryFullSubmitUser(String viewer) {
                return true;
            }
        };
        PvaProjectListService svc = new PvaProjectListService(jdbc, views);

        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("代码", "500000-1");
        row.put("名称", "模型分析");
        row.put("MC", "admin");
        row.put("说明", "test333");
        rows.add(row);

        Map<String, Object> out = svc.importSheetRowsFromJson("admin", rows);
        assertEquals(1, ((Number) out.get("saved")).intValue());
        assertTrue(jdbc.updateCalled, "expected UPDATE when 说明 changed");
    }

    @Test
    void importJson_usesMatchMcWhenMcCellChanged() {
        StubJdbc jdbc = new StubJdbc();
        PvaViewAllService views = new PvaViewAllService(jdbc) {
            @Override
            public boolean canEditInventoryData(String viewer) {
                return true;
            }

            @Override
            public boolean isInventoryFullSubmitUser(String viewer) {
                return true;
            }
        };
        PvaProjectListService svc = new PvaProjectListService(jdbc, views);

        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("代码", "500000-1");
        row.put("名称", "模型分析");
        row.put("MC", "新MC");
        row.put("MatchMc", "admin");
        row.put("说明", "same-remark");
        rows.add(row);

        Map<String, Object> out = svc.importSheetRowsFromJson("admin", rows);
        assertEquals(1, ((Number) out.get("saved")).intValue());
        assertTrue(jdbc.updateCalled);
    }

    @Test
    void importJson_usesMatchProjectNameWhenNameCellChanged() {
        StubJdbc jdbc = new StubJdbc();
        PvaViewAllService views = new PvaViewAllService(jdbc) {
            @Override
            public boolean canEditInventoryData(String viewer) {
                return true;
            }

            @Override
            public boolean isInventoryFullSubmitUser(String viewer) {
                return true;
            }
        };
        PvaProjectListService svc = new PvaProjectListService(jdbc, views);

        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("代码", "500000-1");
        row.put("名称", "新名称");
        row.put("MatchProjectName", "模型分析");
        row.put("MC", "admin");
        row.put("说明", "same-remark");
        rows.add(row);

        Map<String, Object> out = svc.importSheetRowsFromJson("admin", rows);
        assertEquals(1, ((Number) out.get("saved")).intValue());
        assertTrue(jdbc.updateCalled);
    }

    @Test
    void importJson_usesCellNameWhenSnapshotNameIsMc() {
        StubJdbc jdbc = new StubJdbc();
        PvaViewAllService views = new PvaViewAllService(jdbc) {
            @Override
            public boolean canEditInventoryData(String viewer) {
                return true;
            }

            @Override
            public boolean isInventoryFullSubmitUser(String viewer) {
                return true;
            }
        };
        PvaProjectListService svc = new PvaProjectListService(jdbc, views);

        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("代码", "R00411");
        row.put("名称", "模型分析");
        row.put("MatchProjectName", "成研");
        row.put("MC", "成研");
        row.put("MatchMc", "成研");
        row.put("说明", "test333");
        rows.add(row);

        Map<String, Object> out = svc.importSheetRowsFromJson("admin", rows);
        assertEquals(1, ((Number) out.get("saved")).intValue());
        assertTrue(out.get("errors") == null, "snapshot 成研 must not block the real 名称");
        assertTrue(jdbc.updateCalled);
        assertTrue(!jdbc.lastSql.contains("ProjectName = ?"), jdbc.lastSql);
        boolean locatedByCellName = false;
        for (Object arg : jdbc.lastArgs) {
            if ("模型分析".equals(arg)) {
                locatedByCellName = true;
            }
        }
        assertTrue(locatedByCellName, "WHERE should use the sheet 名称");
    }

    @Test
    void importJson_unchangedWhenRemarkSameAsDb() {
        StubJdbc jdbc = new StubJdbc();
        PvaViewAllService views = new PvaViewAllService(jdbc) {
            @Override
            public boolean canEditInventoryData(String viewer) {
                return true;
            }

            @Override
            public boolean isInventoryFullSubmitUser(String viewer) {
                return true;
            }
        };
        PvaProjectListService svc = new PvaProjectListService(jdbc, views);

        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("代码", "500000-1");
        row.put("名称", "模型分析");
        row.put("MC", "admin");
        row.put("说明", "same-remark");
        rows.add(row);

        Map<String, Object> out = svc.importSheetRowsFromJson("admin", rows);
        assertEquals(0, ((Number) out.get("saved")).intValue());
        assertEquals(1, ((Number) out.get("unchanged")).intValue());
        assertTrue(!jdbc.updateCalled, "no UPDATE when nothing changed");
    }

    private static final class StubJdbc extends JdbcTemplate {
        boolean updateCalled;
        String lastSql = "";
        Object[] lastArgs = new Object[0];

        @Override
        public List<Map<String, Object>> queryForList(String sql, Object... args) {
            if (sql.contains("DISTINCT")) {
                return List.of();
            }
            if (sql.contains("PVA_ProjectList") && sql.contains("ProjectName") && args.length > 1) {
                String name = String.valueOf(args[1]);
                if (!"模型分析".equals(name)) {
                    return List.of();
                }
                Map<String, Object> db = new LinkedHashMap<String, Object>();
                db.put("ProjectCode", args[0]);
                db.put("ProjectNo", args[0]);
                db.put("Mc", args.length > 2 ? args[2] : "admin");
                db.put("Remark", "same-remark");
                db.put("ProjectName", "模型分析");
                return List.of(db);
            }
            return List.of();
        }

        @Override
        public int update(String sql, Object... args) {
            updateCalled = true;
            lastSql = sql;
            lastArgs = args;
            return 1;
        }
    }
}
