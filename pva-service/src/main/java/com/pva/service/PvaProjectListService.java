package com.pva.service;

import com.pva.excel.ColumnDef;
import com.pva.excel.PvaTableRegistry;
import com.pva.excel.TableSpec;
import com.pva.util.PvaDateTimes;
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
        boolean canEdit = viewAllService.canEditMcData(viewer);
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
            addColumn(columns, col.getDbColumn(), col.getExcelHeader(), canEdit);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("mc", viewer == null ? "" : viewer.trim());
        out.put("viewAll", restrictMc == null);
        out.put("canEdit", Boolean.valueOf(canEdit));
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
