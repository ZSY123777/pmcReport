package com.pva.service;

import com.pva.PvaMcScope;
import com.pva.excel.ColumnDef;
import com.pva.excel.PvaTableRegistry;
import com.pva.excel.TableSpec;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class PvaProjectListService {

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
    }

    public Map<String, Object> list(String viewer) {
        ensureColumns();
        String restrictMc = viewAllService.restrictMc(viewer);
        String sql = "SELECT * FROM dbo.PVA_ProjectList";
        List<Map<String, Object>> rows;
        if (restrictMc == null) {
            rows = jdbcTemplate.queryForList(sql + " ORDER BY Mc, ProjectNo, ProjectName");
        } else if (restrictMc.isEmpty()) {
            rows = new ArrayList<Map<String, Object>>();
        } else {
            rows = jdbcTemplate.queryForList(
                    sql + " WHERE LTRIM(RTRIM(Mc)) = ? ORDER BY Mc, ProjectNo, ProjectName",
                    restrictMc);
        }
        TableSpec spec = PvaTableRegistry.require("projectList");
        List<Map<String, Object>> columns = new ArrayList<Map<String, Object>>();
        addColumn(columns, "UpdatedFlag", "已更新", false);
        addColumn(columns, "LastUpdateUser", "最后更新", false);
        addColumn(columns, "ProjectNo", "项目号", false);
        for (ColumnDef col : spec.getColumns()) {
            if ("ProjectNo".equals(col.getDbColumn())) {
                continue;
            }
            addColumn(columns, col.getDbColumn(), col.getExcelHeader(), true);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("mc", viewer == null ? "" : viewer.trim());
        out.put("viewAll", restrictMc == null);
        out.put("columns", columns);
        out.put("rows", rows);
        return out;
    }

    public Map<String, Object> update(String viewer, String projectNo, Map<String, Object> fields) {
        ensureColumns();
        String no = projectNo == null ? "" : projectNo.trim();
        if (no.isEmpty()) {
            throw new IllegalArgumentException("项目号不能为空");
        }
        String restrictMc = viewAllService.restrictMc(viewer);
        if (restrictMc != null && restrictMc.isEmpty()) {
            throw new IllegalArgumentException("未登录，无法更新项目清单");
        }
        List<Map<String, Object>> current = restrictMc == null
                ? jdbcTemplate.queryForList(
                "SELECT * FROM dbo.PVA_ProjectList WHERE LTRIM(RTRIM(ProjectNo)) = ?", no)
                : jdbcTemplate.queryForList(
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
        sql.append(" WHERE LTRIM(RTRIM(ProjectNo)) = ?");
        args.add(no);
        if (restrictMc != null) {
            sql.append(" AND LTRIM(RTRIM(Mc)) = ?");
            args.add(restrictMc);
        }
        int updated = jdbcTemplate.update(sql.toString(), args.toArray());
        if (updated <= 0) {
            throw new IllegalArgumentException("更新失败: " + no);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("projectNo", no);
        out.put("updated", updated);
        out.put("updatedFlag", "Y");
        out.put("lastUpdateUser", viewer == null ? "" : viewer.trim());
        return out;
    }

    public Map<String, Object> markAll(String viewer) {
        ensureColumns();
        String who = viewer == null ? "" : viewer.trim();
        String restrictMc = viewAllService.restrictMc(viewer);
        if (restrictMc != null && restrictMc.isEmpty()) {
            throw new IllegalArgumentException("未登录，无法更新项目清单");
        }
        String targetMc = restrictMc == null ? who : restrictMc;
        if (targetMc.isEmpty()) {
            throw new IllegalArgumentException("未登录，无法更新项目清单");
        }
        int updated = jdbcTemplate.update(
                "UPDATE dbo.PVA_ProjectList SET LastUpdateUser = ?, UpdatedFlag = N'Y', UploadTime = GETDATE() "
                        + "WHERE LTRIM(RTRIM(ISNULL(Mc, N''))) = ?",
                who, targetMc);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("mc", targetMc);
        out.put("updated", Integer.valueOf(updated));
        out.put("updatedFlag", "Y");
        out.put("lastUpdateUser", who);
        return out;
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
