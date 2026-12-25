package com.pva.materialplan;

import com.pva.mrp.MrpBomService;
import com.pva.service.PvaViewAllService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 物料计划 · BOM维护（按 {@code UploadUser} 隔离 + 光学投产机种校验）。
 * <p>MRP 菜单 BOM 见 {@link MrpBomService}，勿与本类混用。</p>
 */
@Service
public class MpBomLegacyService {

    private final JdbcTemplate jdbc;

    public MpBomLegacyService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Map<String, Object> loadBom(String user) {
        String uid = requireUser(user);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("columns", columnsOf(MrpBomService.BOM_COLUMNS));
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        if (tableExists("BN_BomMaintain")) {
            StringBuilder sql = new StringBuilder("SELECT ");
            String[][] cols = MrpBomService.BOM_COLUMNS;
            for (int i = 0; i < cols.length; i++) {
                if (i > 0) {
                    sql.append(", ");
                }
                sql.append(cols[i][1]);
            }
            sql.append(", RowNo FROM dbo.BN_BomMaintain WHERE UploadUser=? ORDER BY ")
                    .append(MrpBomService.BOM_MAINTAIN_ORDER_BY);
            for (Map<String, Object> dbRow : jdbc.queryForList(sql.toString(), uid)) {
                Map<String, Object> row = new LinkedHashMap<String, Object>();
                row.put("rowNo", dbRow.get("RowNo"));
                for (String[] col : cols) {
                    row.put(col[0], dbRow.get(col[1]));
                }
                rows.add(row);
            }
        }
        out.put("rows", rows);
        out.put("scope", "self");
        out.put("readonly", Boolean.FALSE);
        return out;
    }

    @Transactional
    public Map<String, Object> saveBom(String user, List<Map<String, Object>> rows) {
        return saveBom(user, rows, null);
    }

    @Transactional
    public Map<String, Object> saveBom(String user, List<Map<String, Object>> rows,
                                       PvaViewAllService viewAllService) {
        String uid = requireUser(user);
        requireTable("BN_BomMaintain");
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        String versionNo = MrpBomService.currentVersionNo();

        java.util.LinkedHashSet<String> submittedModels = new java.util.LinkedHashSet<String>();
        boolean hasBlankModel = false;
        for (Map<String, Object> row : safeRows(rows)) {
            if (row == null || isBlankRow(row, MrpBomService.BOM_COLUMNS)) {
                continue;
            }
            String model = stringOrEmpty(row.get("modelName"));
            if (!model.isEmpty()) {
                submittedModels.add(model);
            } else {
                hasBlankModel = true;
            }
        }
        if (submittedModels.isEmpty() && !hasBlankModel) {
            throw new IllegalArgumentException("没有可提交的数据行");
        }

        boolean canEditAll = viewAllService != null && viewAllService.isInventoryFullSubmitUser(uid);
        enforceBomModelsExist(uid, submittedModels, canEditAll);

        Map<String, Integer> rowNoByModel = new LinkedHashMap<String, Integer>();
        int saved = 0;
        String[][] bomCols = MrpBomService.BOM_COLUMNS;
        StringBuilder headSql = new StringBuilder("INSERT INTO dbo.BN_BomMaintain (");
        StringBuilder headVals = new StringBuilder(") VALUES (");
        for (int i = 0; i < bomCols.length; i++) {
            if (i > 0) {
                headSql.append(", ");
                headVals.append(", ");
            }
            headSql.append(bomCols[i][1]);
            headVals.append("?");
        }
        headSql.append(", RowNo, UploadUser, UploadTime").append(headVals).append(", ?, ?, ?)");
        String insertSql = headSql.toString();

        List<Map<String, Object>> dataRows = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : safeRows(rows)) {
            if (row != null && !isBlankRow(row, bomCols)) {
                dataRows.add(row);
            }
        }
        MrpBomService.sortBomRows(dataRows);

        List<Object[]> batchArgs = new ArrayList<Object[]>();
        for (Map<String, Object> row : dataRows) {
            String model = stringOrEmpty(row.get("modelName"));
            Integer next = rowNoByModel.get(model);
            int rowNo = next == null ? 1 : next.intValue() + 1;
            rowNoByModel.put(model, Integer.valueOf(rowNo));

            Object[] args = new Object[bomCols.length + 3];
            for (int i = 0; i < bomCols.length; i++) {
                args[i] = "VersionNo".equals(bomCols[i][1])
                        ? versionNo
                        : blankToNull(row.get(bomCols[i][0]));
            }
            args[bomCols.length] = Integer.valueOf(rowNo);
            args[bomCols.length + 1] = uid;
            args[bomCols.length + 2] = now;
            batchArgs.add(args);
            saved++;
        }

        int deleted = 0;
        for (String model : submittedModels) {
            deleted += jdbc.update(
                    "DELETE FROM dbo.BN_BomMaintain WHERE UploadUser=? AND ModelName=?", uid, model);
        }
        if (hasBlankModel) {
            deleted += jdbc.update("DELETE FROM dbo.BN_BomMaintain WHERE UploadUser=? "
                    + "AND (ModelName IS NULL OR LTRIM(RTRIM(ModelName))='')", uid);
        }
        if (!batchArgs.isEmpty()) {
            jdbc.batchUpdate(insertSql, batchArgs);
        }

        Map<String, Object> out = result("BN_BomMaintain", saved);
        int purgedVersions = stampOtherVersions(versionNo, java.util.Collections.singletonList(uid));
        out.put("versionNo", versionNo);
        out.put("models", Integer.valueOf(submittedModels.size()));
        out.put("deleted", Integer.valueOf(deleted));
        out.put("stampedVersions", Integer.valueOf(purgedVersions));
        out.put("mode", "byModel");
        return out;
    }

    private void enforceBomModelsExist(String uid, java.util.Collection<String> models, boolean canEditAll) {
        if (models == null || models.isEmpty()) {
            return;
        }
        java.util.Set<String> allowed = demandModelsOf(uid, canEditAll);
        if (allowed.isEmpty()) {
            throw new IllegalArgumentException(
                    "你的「光学投产汇总」里还没有任何机种，不能提交 BOM。"
                            + "请先在「光学投产汇总」页签新增机种并提交，再来维护 BOM。");
        }
        List<String> missing = new ArrayList<String>();
        for (String model : models) {
            String m = stringOrEmpty(model);
            if (!m.isEmpty() && !allowed.contains(m)) {
                missing.add(m);
            }
        }
        if (missing.isEmpty()) {
            return;
        }
        StringBuilder msg = new StringBuilder();
        msg.append("BOM 里的 ").append(missing.size())
                .append(" 个机种在「光学投产汇总」里不存在，不能提交（也不允许改已有 BOM 机种名）：");
        for (int i = 0; i < missing.size() && i < 10; i++) {
            msg.append("\n· ").append(missing.get(i));
        }
        if (missing.size() > 10) {
            msg.append("\n…还有 ").append(missing.size() - 10).append(" 个");
        }
        msg.append("\n请先在「光学投产汇总」页签新增这些机种并提交，再来维护 BOM。");
        throw new IllegalArgumentException(msg.toString());
    }

    private java.util.Set<String> demandModelsOf(String uid, boolean canEditAll) {
        java.util.Set<String> out = new java.util.LinkedHashSet<String>();
        if (!tableExists("BN_DemandMaintain")) {
            return out;
        }
        List<Map<String, Object>> rows = canEditAll
                ? jdbc.queryForList("SELECT DISTINCT LTRIM(RTRIM(ModelName)) AS ModelName"
                        + " FROM dbo.BN_DemandMaintain WHERE ModelName IS NOT NULL")
                : jdbc.queryForList("SELECT DISTINCT LTRIM(RTRIM(ModelName)) AS ModelName"
                        + " FROM dbo.BN_DemandMaintain WHERE UploadUser=? AND ModelName IS NOT NULL", uid);
        for (Map<String, Object> row : rows) {
            String m = stringOrEmpty(row.get("ModelName"));
            if (!m.isEmpty()) {
                out.add(m);
            }
        }
        return out;
    }

    private int stampOtherVersions(String keepVersion, java.util.Collection<String> owners) {
        if (!tableExists("BN_BomMaintain") || owners == null || owners.isEmpty()) {
            return 0;
        }
        StringBuilder in = new StringBuilder();
        List<Object> args = new ArrayList<Object>();
        for (String owner : owners) {
            if (owner == null || owner.trim().isEmpty()) {
                continue;
            }
            if (in.length() > 0) {
                in.append(", ");
            }
            in.append("?");
            args.add(owner.trim());
        }
        if (in.length() == 0) {
            return 0;
        }
        List<Object> updateArgs = new ArrayList<Object>();
        updateArgs.add(keepVersion);
        updateArgs.addAll(args);
        updateArgs.add(keepVersion);
        return jdbc.update("UPDATE dbo.BN_BomMaintain SET VersionNo=? WHERE UploadUser IN (" + in
                + ") AND (VersionNo IS NULL OR VersionNo <> ?)", updateArgs.toArray());
    }

    private static List<Map<String, Object>> columnsOf(String[][] defs) {
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (String[] def : defs) {
            Map<String, Object> col = new LinkedHashMap<String, Object>();
            col.put("key", def[0]);
            col.put("label", def[2]);
            list.add(col);
        }
        return list;
    }

    private static Map<String, Object> result(String table, int rows) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("table", table);
        out.put("rows", Integer.valueOf(rows));
        out.put("savedAt", LocalDateTime.now().toString());
        return out;
    }

    private static List<Map<String, Object>> safeRows(List<Map<String, Object>> rows) {
        return rows == null ? new ArrayList<Map<String, Object>>() : rows;
    }

    private static boolean isBlankRow(Map<String, Object> row, String[][] defs) {
        for (String[] def : defs) {
            if (!stringOrEmpty(row.get(def[0])).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static Object blankToNull(Object v) {
        String s = stringOrEmpty(v);
        return s.isEmpty() ? null : s;
    }

    private static String stringOrEmpty(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static String requireUser(String viewer) {
        String user = viewer == null ? "" : viewer.trim();
        if (user.isEmpty()) {
            throw new IllegalArgumentException("请先登录");
        }
        return user;
    }

    private void requireTable(String table) {
        if (!tableExists(table)) {
            throw new IllegalStateException("缺少表 dbo." + table
                    + "，请先执行 pva-service/sql/MaterialPlanBomMaintain.sql");
        }
    }

    private boolean tableExists(String table) {
        try {
            Integer n = jdbc.queryForObject(
                    "SELECT COUNT(1) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA='dbo' AND TABLE_NAME=?",
                    Integer.class, table);
            return n != null && n > 0;
        } catch (Exception ex) {
            return false;
        }
    }
}