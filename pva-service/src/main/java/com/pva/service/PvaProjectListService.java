package com.pva.service;

import com.pva.PvaMcScope;
import com.pva.excel.ColumnDef;
import com.pva.excel.PvaTableRegistry;
import com.pva.excel.TableSpec;
import com.pva.util.PvaDateTimes;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class PvaProjectListService {

    private static final Set<String> SHEET_IMPORT_SKIP_HEADERS = new HashSet<String>(Arrays.asList(
            "代码", "ProjectCode", "项目代码",
            "已更新", "UpdatedFlag", "最后更新", "LastUpdateUser",
            "更新时间", "UploadTime", "项目号", "ProjectNo",
            "MatchProjectName", "定位名称", "MatchMc", "定位MC"));

    private final JdbcTemplate jdbcTemplate;
    private final PvaViewAllService viewAllService;

    public PvaProjectListService(@Qualifier("jdbcTemplate") JdbcTemplate jdbcTemplate,
                                 PvaViewAllService viewAllService) {
        this.jdbcTemplate = jdbcTemplate;
        this.viewAllService = viewAllService;
    }

    public void ensureColumns() {
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_ProjectList', N'LastUpdateUser') IS NULL "
                        + "ALTER TABLE dbo.PVA_ProjectList ADD LastUpdateUser NVARCHAR(80) NULL;");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_ProjectList', N'UpdatedFlag') IS NULL "
                        + "ALTER TABLE dbo.PVA_ProjectList ADD UpdatedFlag NVARCHAR(2) NULL;");
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_ProjectList', N'Pc') IS NULL "
                        + "ALTER TABLE dbo.PVA_ProjectList ADD Pc NVARCHAR(80) NULL;");
        // Excel 产品组4 偶有超 50 字；与 ProjectNameMerged 同宽
        jdbcTemplate.execute(
                "IF COL_LENGTH(N'dbo.PVA_ProjectList', N'ProductGroup4') IS NOT NULL "
                        + "AND COL_LENGTH(N'dbo.PVA_ProjectList', N'ProductGroup4') < 510 "
                        + "ALTER TABLE dbo.PVA_ProjectList ALTER COLUMN ProductGroup4 NVARCHAR(255) NULL;");
    }

    public Map<String, Object> list(String viewer) {
        ensureColumns();
        // 项目清单参考表：全员可见全量，不按 MC 过滤；本接口仅查阅，修改走 update/markAll
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT * FROM dbo.PVA_ProjectList ORDER BY Mc, ProjectNo, ProjectName");
        normalizeUploadTime(rows);
        TableSpec spec = PvaTableRegistry.require("projectList");
        List<Map<String, Object>> columns = new ArrayList<Map<String, Object>>();
        addColumn(columns, "UpdatedFlag", "已更新", false);
        addColumn(columns, "LastUpdateUser", "最后更新", false);
        addColumn(columns, "UploadTime", "更新时间", false);
        addColumn(columns, "ProjectNo", "项目号", false);
        for (ColumnDef col : spec.getColumns()) {
            if ("ProjectNo".equals(col.getDbColumn())
                    || "UpdatedFlag".equals(col.getDbColumn())
                    || "LastUpdateUser".equals(col.getDbColumn())
                    || "UploadTime".equals(col.getDbColumn())) {
                continue;
            }
            addColumn(columns, col.getDbColumn(), col.getExcelHeader(), false);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("mc", viewer == null ? "" : viewer.trim());
        out.put("viewAll", Boolean.TRUE);
        out.put("canEdit", Boolean.FALSE);
        out.put("columns", columns);
        out.put("rows", rows);
        return out;
    }

    public Map<String, Object> update(String viewer, String projectNo, Map<String, Object> fields) {
        ensureColumns();
        assertCanEdit(viewer);
        String no = projectNo == null ? "" : projectNo.trim();
        if (no.isEmpty()) {
            throw new IllegalArgumentException("项目号不能为空");
        }
        String restrictMc = viewAllService.restrictMc(viewer);
        List<Map<String, Object>> current = jdbcTemplate.queryForList(
                "SELECT * FROM dbo.PVA_ProjectList WHERE LTRIM(RTRIM(ProjectNo)) = ? AND LTRIM(RTRIM(Mc)) = ?",
                no, restrictMc);
        if (current.isEmpty()) {
            throw new IllegalArgumentException("找不到可编辑的项目号: " + no);
        }
        TableSpec spec = PvaTableRegistry.require("projectList");
        Map<String, ColumnDef> byDb = new LinkedHashMap<String, ColumnDef>();
        Map<String, ColumnDef> byHeader = new LinkedHashMap<String, ColumnDef>();
        for (ColumnDef col : spec.getColumns()) {
            byDb.put(col.getDbColumn().toUpperCase(Locale.ROOT), col);
            byHeader.put(col.getExcelHeader().toUpperCase(Locale.ROOT), col);
        }
        List<String> sets = new ArrayList<String>();
        List<Object> args = new ArrayList<Object>();
        if (fields != null) {
            for (Map.Entry<String, Object> entry : fields.entrySet()) {
                String key = entry.getKey() == null ? "" : entry.getKey().trim();
                if (key.isEmpty()) {
                    continue;
                }
                String upper = key.toUpperCase(Locale.ROOT);
                if ("PROJECTNO".equals(upper) || "项目号".equals(key)
                        || "LASTUPDATEUSER".equals(upper) || "UPDATEDFLAG".equals(upper)
                        || "最后更新".equals(key) || "已更新".equals(key) || "UPLOADTIME".equals(upper)) {
                    continue;
                }
                ColumnDef col = byDb.get(upper);
                if (col == null) {
                    col = byHeader.get(upper);
                }
                if (col == null) {
                    continue;
                }
                sets.add(col.getDbColumn() + " = ?");
                args.add(normalizeValue(entry.getValue()));
            }
        }
        sets.add("LastUpdateUser = ?");
        args.add(viewer == null ? "" : viewer.trim());
        sets.add("UpdatedFlag = ?");
        args.add("Y");
        sets.add("UploadTime = GETDATE()");
        StringBuilder sql = new StringBuilder("UPDATE dbo.PVA_ProjectList SET ");
        for (int i = 0; i < sets.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append(sets.get(i));
        }
        sql.append(" WHERE LTRIM(RTRIM(ProjectNo)) = ? AND LTRIM(RTRIM(Mc)) = ?");
        args.add(no);
        args.add(restrictMc);
        int updated = jdbcTemplate.update(sql.toString(), args.toArray());
        if (updated <= 0) {
            throw new IllegalArgumentException("更新失败: " + no);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("projectNo", no);
        out.put("updated", updated);
        out.put("updatedFlag", "Y");
        out.put("lastUpdateUser", viewer == null ? "" : viewer.trim());
        out.put("uploadTime", PvaDateTimes.nowDateTime());
        return out;
    }

    public Map<String, Object> markAll(String viewer) {
        return markAll(viewer, null);
    }

    /** 库存 Excel「项目清单」Sheet：与库内比对后 UPDATE，禁止新增项目。 */
    public Map<String, Object> importSheetRows(String viewer, List<Map<String, String>> parsedRows) {
        assertCanImportFromInventoryExcel(viewer);
        int saved = 0;
        int unchanged = 0;
        int skipped = 0;
        List<String> errors = new ArrayList<String>();
        if (parsedRows == null || parsedRows.isEmpty()) {
            return importSheetResult(saved, unchanged, skipped, errors);
        }
        TableSpec spec = PvaTableRegistry.require("projectList");
        Map<String, ColumnDef> byDb = columnByDb(spec);
        Map<String, ColumnDef> byHeader = columnByHeader(spec);
        List<Map<String, String>> rowsToImport = dedupeImportRows(parsedRows);
        for (Map<String, String> parsed : rowsToImport) {
            if (parsed == null || parsed.isEmpty()) {
                skipped++;
                continue;
            }
            String projectCode = firstText(parsed, "代码", "ProjectCode", "项目代码");
            if (projectCode.isEmpty()) {
                skipped++;
                continue;
            }
            String snapshotName = firstText(parsed, "MatchProjectName", "定位名称");
            String cellName = firstText(parsed, "名称", "ProjectName", "项目", "项目名称");
            String matchName = snapshotName.isEmpty() ? cellName : snapshotName;
            if (matchName.isEmpty()) {
                skipped++;
                continue;
            }
            String matchMc = firstText(parsed, "MatchMc", "定位MC");
            if (matchMc.isEmpty()) {
                matchMc = firstText(parsed, "MC", "Mc");
            }
            if (matchMc.isEmpty() && !viewAllService.isInventoryFullSubmitUser(viewer)) {
                String restrict = viewAllService.restrictMc(viewer);
                if (restrict != null) {
                    matchMc = restrict.trim();
                }
            }
            Map<String, Object> dbRow = null;
            if (!snapshotName.isEmpty()) {
                dbRow = findRowByCompositeKey(projectCode, snapshotName, matchMc);
            }
            if (dbRow == null && !cellName.isEmpty() && !cellName.equals(snapshotName)) {
                dbRow = findRowByCompositeKey(projectCode, cellName, matchMc);
                if (dbRow != null) {
                    dropUnmatchedNameFields(parsed, snapshotName);
                    matchName = cellName;
                }
            }
            if (dbRow == null) {
                String dbName = uniqueNameForCodeAndMc(projectCode, matchMc);
                if (dbName != null) {
                    dbRow = findRowByCompositeKey(projectCode, dbName, matchMc);
                    if (dbRow != null) {
                        dropUnmatchedNameFields(parsed, snapshotName);
                        dropUnmatchedNameFields(parsed, cellName);
                        matchName = dbName;
                    }
                }
            }
            if (dbRow == null && nameLooksLikeMc(snapshotName, cellName, matchName, matchMc)) {
                List<Map<String, Object>> candidates = findRowsByCodeAndMc(projectCode, matchMc);
                dropUnmatchedNameFields(parsed, snapshotName);
                dropUnmatchedNameFields(parsed, cellName);
                int already = 0;
                for (Map<String, Object> candidate : candidates) {
                    if (collectSheetChanges(parsed, candidate, byDb, byHeader).isEmpty()) {
                        already++;
                    }
                }
                if (already > 0) {
                    unchanged++;
                    continue;
                }
            }
            String label = "代码 " + projectCode + " / 名称 " + matchName + " / MC " + matchMc;
            if (dbRow == null) {
                errors.add(label + "：库中无匹配行（禁止新增，请核对代码+名称+MC）");
                continue;
            }
            Map<String, Object> fields = collectSheetChanges(parsed, dbRow, byDb, byHeader);
            if (fields.isEmpty()) {
                unchanged++;
                continue;
            }
            try {
                updateByCompositeKey(viewer, projectCode, matchName, matchMc, dbRow, fields);
                saved++;
            } catch (Exception ex) {
                errors.add(label + "：" + ex.getMessage());
            }
        }
        return importSheetResult(saved, unchanged, skipped, errors);
    }

    public Map<String, Object> importSheetRowsFromJson(String viewer, List<Map<String, Object>> rows) {
        List<Map<String, String>> parsed = new ArrayList<Map<String, String>>();
        if (rows != null) {
            for (Map<String, Object> row : rows) {
                Map<String, String> item = new LinkedHashMap<String, String>();
                if (row != null) {
                    for (Map.Entry<String, Object> entry : row.entrySet()) {
                        item.put(entry.getKey(), entry.getValue() == null ? "" : String.valueOf(entry.getValue()).trim());
                    }
                }
                parsed.add(item);
            }
        }
        return importSheetRows(viewer, parsed);
    }

    /** 导出 Sheet 黄表头：仅「代码」不可改；MC/PC/名称等可改（提交用隐藏快照 Match* 定位）。 */
    public static Set<String> editableSheetHeaders() {
        TableSpec spec = PvaTableRegistry.require("projectList");
        Set<String> headers = new LinkedHashSet<String>();
        for (ColumnDef col : spec.getColumns()) {
            String db = col.getDbColumn();
            if ("ProjectCode".equals(db) || "ProjectNo".equals(db)
                    || "UpdatedFlag".equals(db) || "LastUpdateUser".equals(db)
                    || "UploadTime".equals(db)) {
                continue;
            }
            headers.add(col.getExcelHeader());
        }
        return headers;
    }

    /** 库存导出「项目清单」：除提交/更新时间外字段完全相同则只保留一行。 */
    public static List<Map<String, Object>> distinctExportRows(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return rows;
        }
        Map<String, Map<String, Object>> kept = new LinkedHashMap<String, Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            if (row == null) {
                continue;
            }
            kept.putIfAbsent(exportRowDistinctKey(row), row);
        }
        return new ArrayList<Map<String, Object>>(kept.values());
    }

    static Set<String> exportExcludeHeaders() {
        return new LinkedHashSet<String>(Arrays.asList("项目号", "ProjectNo"));
    }

    /** 先写入有改动的行，再把当前 MC 下全部项目标为已更新。 */
    public Map<String, Object> markAll(String viewer, List<Map<String, Object>> dirtyRows) {
        ensureColumns();
        assertCanEdit(viewer);
        String who = viewer == null ? "" : viewer.trim();
        String restrictMc = viewAllService.restrictMc(viewer);
        int saved = 0;
        List<String> errors = new ArrayList<String>();
        if (dirtyRows != null) {
            for (Map<String, Object> row : dirtyRows) {
                if (row == null) {
                    continue;
                }
                String projectNo = extractProjectNo(row);
                if (projectNo.isEmpty()) {
                    continue;
                }
                try {
                    Map<String, Object> fields = new LinkedHashMap<String, Object>(row);
                    fields.remove("projectNo");
                    fields.remove("ProjectNo");
                    fields.remove("项目号");
                    update(viewer, projectNo, fields);
                    saved++;
                } catch (Exception ex) {
                    errors.add(projectNo + ": " + ex.getMessage());
                }
            }
        }
        int updated = jdbcTemplate.update(
                "UPDATE dbo.PVA_ProjectList SET LastUpdateUser = ?, UpdatedFlag = N'Y', UploadTime = GETDATE() "
                        + "WHERE LTRIM(RTRIM(ISNULL(Mc, N''))) = ?",
                who, restrictMc);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("mc", restrictMc);
        out.put("saved", Integer.valueOf(saved));
        out.put("updated", Integer.valueOf(updated));
        out.put("updatedFlag", "Y");
        out.put("lastUpdateUser", who);
        if (!errors.isEmpty()) {
            out.put("errors", errors);
        }
        return out;
    }

    private static String extractProjectNo(Map<String, Object> row) {
        Object no = row.get("projectNo");
        if (no == null) {
            no = row.get("ProjectNo");
        }
        if (no == null) {
            no = row.get("项目号");
        }
        return no == null ? "" : String.valueOf(no).trim();
    }

    private void assertCanEdit(String viewer) {
        String restrictMc = viewAllService.restrictMc(viewer);
        if (restrictMc != null && restrictMc.isEmpty()) {
            throw new IllegalArgumentException("未登录，无法更新项目清单");
        }
        if (!viewAllService.canEditMcData(viewer)) {
            throw new IllegalArgumentException("当前账号仅可查看，不能上传或修改");
        }
    }

    private void assertCanImportFromInventoryExcel(String viewer) {
        String name = viewer == null ? "" : viewer.trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("未登录，无法更新项目清单");
        }
        if (!viewAllService.canEditInventoryData(viewer)) {
            throw new IllegalArgumentException("当前账号不能修改项目清单");
        }
    }

    private void assertRowEditable(String viewer, Map<String, Object> dbRow) {
        if (viewAllService.isInventoryFullSubmitUser(viewer)) {
            return;
        }
        String restrictMc = viewAllService.restrictMc(viewer);
        if (restrictMc == null || restrictMc.isEmpty()) {
            throw new IllegalArgumentException("当前账号不能修改项目清单");
        }
        if (!PvaMcScope.rowAllowed(dbRow, restrictMc, projectKeysForViewer(restrictMc))) {
            throw new IllegalArgumentException("无权修改此行项目");
        }
    }

    private Map<String, Object> findRowByCompositeKey(String projectCode, String projectName, String rowMc) {
        String code = projectCode == null ? "" : projectCode.trim();
        String name = projectName == null ? "" : projectName.trim();
        String mc = rowMc == null ? "" : rowMc.trim();
        if (code.isEmpty() || name.isEmpty()) {
            return null;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT * FROM dbo.PVA_ProjectList "
                        + "WHERE LTRIM(RTRIM(ISNULL(ProjectCode, N''))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(ProjectName, N''))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(Mc, N''))) = ?",
                code, name, mc);
        if (rows.isEmpty()) {
            return null;
        }
        return rows.get(0);
    }

    private List<Map<String, Object>> findRowsByCodeAndMc(String projectCode, String rowMc) {
        String code = projectCode == null ? "" : projectCode.trim();
        String mc = rowMc == null ? "" : rowMc.trim();
        if (code.isEmpty()) {
            return new ArrayList<Map<String, Object>>();
        }
        return jdbcTemplate.queryForList(
                "SELECT * FROM dbo.PVA_ProjectList "
                        + "WHERE LTRIM(RTRIM(ISNULL(ProjectCode, N''))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(Mc, N''))) = ?",
                code, mc);
    }

    private static boolean nameLooksLikeMc(String snapshotName, String cellName, String matchName, String matchMc) {
        String mc = matchMc == null ? "" : matchMc.trim();
        if (mc.isEmpty()) {
            return false;
        }
        return mc.equals(snapshotName) || mc.equals(cellName) || mc.equals(matchName);
    }

    /** 名称对不上但代码+MC只对应一个名称时，用库内名称定位（Excel 误把「其他」等列当成名称）。 */
    private String uniqueNameForCodeAndMc(String projectCode, String rowMc) {
        String code = projectCode == null ? "" : projectCode.trim();
        String mc = rowMc == null ? "" : rowMc.trim();
        if (code.isEmpty()) {
            return null;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT DISTINCT LTRIM(RTRIM(ISNULL(ProjectName, N''))) AS ProjectName FROM dbo.PVA_ProjectList "
                        + "WHERE LTRIM(RTRIM(ISNULL(ProjectCode, N''))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(Mc, N''))) = ?",
                code, mc);
        if (rows.size() != 1) {
            return null;
        }
        String name = text(rows.get(0).get("ProjectName"));
        return name.isEmpty() ? null : name;
    }

    private static void dropUnmatchedNameFields(Map<String, String> parsed, String wrongName) {
        if (parsed == null) {
            return;
        }
        String wrong = wrongName == null ? "" : wrongName.trim();
        for (String key : new String[]{"名称", "ProjectName", "项目", "项目名称"}) {
            String val = parsed.get(key);
            if (val != null && val.trim().equals(wrong)) {
                parsed.remove(key);
            }
        }
    }

    private Map<String, Object> updateByCompositeKey(String viewer, String projectCode, String matchProjectName,
                                                     String rowMc, Map<String, Object> dbRow,
                                                     Map<String, Object> fields) {
        ensureColumns();
        assertCanImportFromInventoryExcel(viewer);
        assertRowEditable(viewer, dbRow);
        String code = projectCode == null ? "" : projectCode.trim();
        String name = matchProjectName == null ? "" : matchProjectName.trim();
        String mc = rowMc == null ? "" : rowMc.trim();
        if (mc.isEmpty()) {
            mc = text(dbRow.get("Mc"));
        }
        if (code.isEmpty()) {
            throw new IllegalArgumentException("缺少代码，无法更新");
        }
        if (mc.isEmpty() && viewAllService.isInventoryFullSubmitUser(viewer)) {
            throw new IllegalArgumentException("全量账号提交项目清单须带 MC 列");
        }
        TableSpec spec = PvaTableRegistry.require("projectList");
        Map<String, ColumnDef> byDb = new LinkedHashMap<String, ColumnDef>();
        Map<String, ColumnDef> byHeader = new LinkedHashMap<String, ColumnDef>();
        for (ColumnDef col : spec.getColumns()) {
            byDb.put(col.getDbColumn().toUpperCase(Locale.ROOT), col);
            byHeader.put(col.getExcelHeader().toUpperCase(Locale.ROOT), col);
        }
        List<String> sets = new ArrayList<String>();
        List<Object> args = new ArrayList<Object>();
        if (fields != null) {
            for (Map.Entry<String, Object> entry : fields.entrySet()) {
                String key = entry.getKey() == null ? "" : entry.getKey().trim();
                if (key.isEmpty()) {
                    continue;
                }
                String upper = key.toUpperCase(Locale.ROOT);
                if ("PROJECTCODE".equals(upper) || "代码".equals(key) || "项目代码".equals(key)
                        || "PROJECTNO".equals(upper) || "项目号".equals(key)
                        || "MATCHPROJECTNAME".equals(upper) || "定位名称".equals(key)
                        || "MATCHMC".equals(upper) || "定位MC".equals(key)
                        || "LASTUPDATEUSER".equals(upper) || "UPDATEDFLAG".equals(upper)
                        || "最后更新".equals(key) || "已更新".equals(key) || "UPLOADTIME".equals(upper)) {
                    continue;
                }
                ColumnDef col = byDb.get(upper);
                if (col == null) {
                    col = byHeader.get(upper);
                }
                if (col == null) {
                    continue;
                }
                sets.add(col.getDbColumn() + " = ?");
                args.add(normalizeValue(entry.getValue()));
            }
        }
        if (sets.isEmpty()) {
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("projectCode", code);
            out.put("updated", Integer.valueOf(0));
            return out;
        }
        sets.add("LastUpdateUser = ?");
        args.add(viewer == null ? "" : viewer.trim());
        sets.add("UpdatedFlag = ?");
        args.add("Y");
        sets.add("UploadTime = GETDATE()");
        StringBuilder sql = new StringBuilder("UPDATE dbo.PVA_ProjectList SET ");
        for (int i = 0; i < sets.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append(sets.get(i));
        }
        sql.append(" WHERE LTRIM(RTRIM(ISNULL(ProjectCode, N''))) = ? "
                + "AND LTRIM(RTRIM(ISNULL(ProjectName, N''))) = ? "
                + "AND LTRIM(RTRIM(ISNULL(Mc, N''))) = ?");
        args.add(code);
        args.add(name);
        args.add(mc);
        int updated = jdbcTemplate.update(sql.toString(), args.toArray());
        if (updated <= 0) {
            throw new IllegalArgumentException("更新失败: " + code + " / " + name + " / " + mc);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("projectCode", code);
        out.put("updated", Integer.valueOf(updated));
        out.put("updatedFlag", "Y");
        out.put("lastUpdateUser", viewer == null ? "" : viewer.trim());
        out.put("uploadTime", PvaDateTimes.nowDateTime());
        return out;
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private Set<String> projectKeysForViewer(String viewerName) {
        Set<String> keys = new LinkedHashSet<String>();
        if (viewerName == null || viewerName.isEmpty()) {
            return keys;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT ProjectNo, ProjectName, ProjectNameMerged, ProjectCode, ProjectAlias "
                        + "FROM dbo.PVA_ProjectList WHERE LTRIM(RTRIM(Mc)) = ? "
                        + "OR LTRIM(RTRIM(ISNULL(Pc, N''))) = ?",
                viewerName, viewerName);
        for (Map<String, Object> row : rows) {
            addProjectKey(keys, row.get("ProjectNo"));
            addProjectKey(keys, row.get("ProjectName"));
            addProjectKey(keys, row.get("ProjectNameMerged"));
            addProjectKey(keys, row.get("ProjectCode"));
            addProjectKey(keys, row.get("ProjectAlias"));
        }
        return keys;
    }

    private static void addProjectKey(Set<String> keys, Object value) {
        if (value == null) {
            return;
        }
        String t = String.valueOf(value).trim();
        if (!t.isEmpty() && !"NA".equalsIgnoreCase(t)) {
            keys.add(t.toUpperCase(Locale.ROOT));
        }
    }

    private static Map<String, Object> importSheetResult(int saved, int unchanged, int skipped, List<String> errors) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("saved", Integer.valueOf(saved));
        out.put("unchanged", Integer.valueOf(unchanged));
        out.put("skipped", Integer.valueOf(skipped));
        if (errors != null && !errors.isEmpty()) {
            out.put("errors", errors);
        }
        return out;
    }

    private static List<Map<String, String>> dedupeImportRows(List<Map<String, String>> parsedRows) {
        if (parsedRows == null || parsedRows.isEmpty()) {
            return parsedRows;
        }
        Map<String, Map<String, String>> kept = new LinkedHashMap<String, Map<String, String>>();
        for (Map<String, String> row : parsedRows) {
            if (row == null || row.isEmpty()) {
                continue;
            }
            String code = firstText(row, "代码", "ProjectCode", "项目代码");
            String name = firstText(row, "MatchProjectName", "定位名称", "名称", "ProjectName", "项目", "项目名称");
            String mc = firstText(row, "MatchMc", "定位MC", "MC", "Mc");
            String key = code + "\t" + name + "\t" + mc;
            kept.put(key, row);
        }
        return new ArrayList<Map<String, String>>(kept.values());
    }

    private static String exportRowDistinctKey(Map<String, Object> row) {
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Object> entry : row.entrySet()) {
            String col = entry.getKey();
            if (col == null || isExportDistinctSkipColumn(col)) {
                continue;
            }
            sb.append(col).append('=');
            Object val = entry.getValue();
            sb.append(val == null ? "" : String.valueOf(val).trim());
            sb.append('\t');
        }
        return sb.toString();
    }

    private static boolean isExportDistinctSkipColumn(String col) {
        if (col == null) {
            return true;
        }
        String u = col.toUpperCase(Locale.ROOT);
        if ("UPLOADTIME".equals(u) || "更新时间".equals(col) || "提交时间".equals(col)) {
            return true;
        }
        if ("UPDATEDFLAG".equals(u) || "已更新".equals(col) || "LASTUPDATEUSER".equals(u) || "最后更新".equals(col)) {
            return true;
        }
        return false;
    }

    private static String firstText(Map<String, String> row, String... keys) {
        for (String key : keys) {
            String val = row.get(key);
            if (val != null && !val.trim().isEmpty()) {
                return val.trim();
            }
        }
        return "";
    }

    private static Map<String, ColumnDef> columnByDb(TableSpec spec) {
        Map<String, ColumnDef> byDb = new LinkedHashMap<String, ColumnDef>();
        for (ColumnDef col : spec.getColumns()) {
            byDb.put(col.getDbColumn().toUpperCase(Locale.ROOT), col);
        }
        return byDb;
    }

    private static Map<String, ColumnDef> columnByHeader(TableSpec spec) {
        Map<String, ColumnDef> byHeader = new LinkedHashMap<String, ColumnDef>();
        for (ColumnDef col : spec.getColumns()) {
            byHeader.put(col.getExcelHeader().toUpperCase(Locale.ROOT), col);
        }
        return byHeader;
    }

    private static Map<String, Object> collectSheetChanges(Map<String, String> parsed, Map<String, Object> dbRow,
                                                          Map<String, ColumnDef> byDb,
                                                          Map<String, ColumnDef> byHeader) {
        Map<String, Object> fields = new LinkedHashMap<String, Object>();
        for (Map.Entry<String, String> entry : parsed.entrySet()) {
            String key = entry.getKey() == null ? "" : entry.getKey().trim();
            if (key.isEmpty() || SHEET_IMPORT_SKIP_HEADERS.contains(key)) {
                continue;
            }
            String upper = key.toUpperCase(Locale.ROOT);
            if (SHEET_IMPORT_SKIP_HEADERS.contains(upper)) {
                continue;
            }
            ColumnDef col = byHeader.get(upper);
            if (col == null) {
                col = byDb.get(upper);
            }
            if (col == null) {
                continue;
            }
            String imported = entry.getValue() == null ? "" : entry.getValue().trim();
            Object dbVal = dbRow.get(col.getDbColumn());
            String dbText = dbVal == null ? "" : String.valueOf(dbVal).trim();
            if (!imported.equals(dbText)) {
                fields.put(col.getDbColumn(), imported.isEmpty() ? null : imported);
            }
        }
        return fields;
    }

    private static void normalizeUploadTime(List<Map<String, Object>> rows) {
        if (rows == null) {
            return;
        }
        for (Map<String, Object> row : rows) {
            if (row == null) {
                continue;
            }
            Object uploadTime = row.get("UploadTime");
            if (uploadTime != null) {
                row.put("UploadTime", PvaDateTimes.formatDateTime(uploadTime));
            }
        }
    }

    private static void addColumn(List<Map<String, Object>> columns, String field, String label, boolean editable) {
        Map<String, Object> item = new LinkedHashMap<String, Object>();
        item.put("field", field);
        item.put("label", label);
        item.put("editable", Boolean.valueOf(editable));
        columns.add(item);
    }

    private static Object normalizeValue(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }
}
