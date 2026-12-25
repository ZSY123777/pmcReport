package com.pva.mrp;

import com.pva.materialplan.MpMaintainService;
import com.pva.service.PvaViewAllService;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * MRP · BOM维护：全表共享 {@code BN_BomMaintain}，按项目清单 {@code PVA_ProjectList} 的 MC/PC 划分「我的」范围。
 */
@Service
public class MrpBomService {

    /** RD 整包导出里的 BOM 工作表名。 */
    public static final String BOM_DEMAND_SHEET_NAME = "BOM清单&需求-DP";

    public static final String[][] BOM_COLUMNS = {
            {"versionNo", "VersionNo", "版本号"},
            {"projectGroup", "ProjectGroup", "项目组"},
            {"materialType", "MaterialType", "物料类型"},
            {"modelName", "ModelName", "机种"},
            {"projectCode", "ProjectCode", "项目代码"},
            {"processOrPcba", "ProcessOrPcba", "制程端/PCBA料号"},
            {"pcbaEvbVer", "PcbaEvbVer", "PCBA/EVB版本"},
            {"topPn", "TopPn", "Top PN"},
            {"parentPn", "ParentPn", "Parent PN"},
            {"bomMaterialNo", "BomMaterialNo", "BOM料号"},
            {"versionRev", "VersionRev", "版本version"},
            {"ownerName", "OwnerName", "Owner"},
            {"partType", "PartType", "Part Type"},
            {"description", "Description", "描述 Description"},
            {"qtyBom", "QtyBom", "Qty-BOM"},
            {"scrapRate", "ScrapRate", "报废率"},
            {"supplier", "Supplier", "Suppier"},
            {"remark", "Remark", "Remark"},
            {"altGroup", "AltGroup", "替代组 AlternateGroup"},
            {"priority", "Priority", "优先级 Priority"},
            {"materialPhase", "MaterialPhase", "材料阶段 Material Phase"}
    };

    /** 维护人 / 提交时间（库字段 UploadUser、UploadTime）。 */
    private static final String[][] BOM_META_COLUMNS = {
            {"maintainUser", "UploadUser", "维护人"},
            {"uploadTime", "UploadTime", "提交时间"}
    };

    public static final String BOM_MAINTAIN_ORDER_BY =
            "ISNULL(ModelName,N''), ISNULL(ProjectCode,N''), ISNULL(TopPn,N''), "
                    + "ISNULL(ParentPn,N''), ISNULL(BomMaterialNo,N''), ISNULL(ProcessOrPcba,N''), RowNo, Id";

    private static final String[] BOM_SORT_ROW_KEYS = {
            "modelName", "projectCode", "topPn", "parentPn", "bomMaterialNo", "processOrPcba"
    };

    private static final DateTimeFormatter UPLOAD_TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final JdbcTemplate jdbc;

    public MrpBomService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public static String currentVersionNo() {
        return MpMaintainService.currentVersionNo();
    }

    /**
     * @param scope {@code self} 我的 BOM（项目清单 MC/PC）；{@code all} 全表只读
     */
    public Map<String, Object> loadBom(String user, String scope, PvaViewAllService viewAllService) {
        String uid = requireUser(user);
        boolean viewAll = isViewAllScope(scope);
        boolean canEditAll = viewAllService != null && viewAllService.isInventoryFullSubmitUser(uid);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("columns", columnsForScope(viewAll));
        out.put("scope", viewAll ? "all" : "self");
        out.put("readonly", Boolean.valueOf(viewAll));
        out.put("canEdit", Boolean.valueOf(!viewAll));

        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        if (tableExists("BN_BomMaintain")) {
            StringBuilder sql = new StringBuilder("SELECT ");
            appendSelectColumns(sql, viewAll);
            sql.append(" FROM dbo.BN_BomMaintain");
            List<Object> args = new ArrayList<Object>();
            if (!viewAll) {
                java.util.Set<String> allowed = assignedProjectCodes(uid, canEditAll);
                if (allowed.isEmpty()) {
                    out.put("rows", rows);
                    return out;
                }
                sql.append(" WHERE ").append(projectCodeInClause("ProjectCode", allowed, args));
            }
            sql.append(" ORDER BY ").append(BOM_MAINTAIN_ORDER_BY);
            for (Map<String, Object> dbRow : jdbc.queryForList(sql.toString(), args.toArray())) {
                rows.add(mapDbRow(dbRow, viewAll));
            }
        }
        out.put("rows", rows);
        return out;
    }

  /** 兼容旧签名：默认「我的 BOM」。 */
    public Map<String, Object> loadBom(String user) {
        return loadBom(user, "self", null);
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
        boolean canEditAll = viewAllService != null && viewAllService.isInventoryFullSubmitUser(uid);
        java.util.Set<String> allowed = assignedProjectCodes(uid, canEditAll);
        if (allowed.isEmpty()) {
            throw new IllegalArgumentException(
                    "你在「项目价值分析 · 项目清单」里尚未被配置为 MC 或 PC，不能维护 BOM。"
                            + "请先在项目清单中维护对应项目的 MC/PC。");
        }

        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        String versionNo = currentVersionNo();

        List<Map<String, Object>> dataRows = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : safeRows(rows)) {
            if (row != null && !isBlankRow(row, BOM_COLUMNS)) {
                dataRows.add(row);
            }
        }
        if (dataRows.isEmpty()) {
            throw new IllegalArgumentException("没有可提交的数据行");
        }
        enforceProjectCodesAllowed(dataRows, allowed, canEditAll);
        sortBomRows(dataRows);

        java.util.LinkedHashSet<String> replaceKeys = new java.util.LinkedHashSet<String>();
        for (Map<String, Object> row : dataRows) {
            String model = stringOrEmpty(row.get("modelName"));
            String pc = normProjectCode(row.get("projectCode"));
            if (model.isEmpty()) {
                throw new IllegalArgumentException("有 BOM 行未填机种，不能提交");
            }
            if (pc.isEmpty()) {
                throw new IllegalArgumentException("有 BOM 行未填项目代码，不能提交");
            }
            replaceKeys.add(model + "\u0001" + pc);
        }

        int deleted = 0;
        for (String key : replaceKeys) {
            int sep = key.indexOf('\u0001');
            String model = key.substring(0, sep);
            String pc = key.substring(sep + 1);
            deleted += jdbc.update(
                    "DELETE FROM dbo.BN_BomMaintain WHERE ModelName=? AND "
                            + "UPPER(LTRIM(RTRIM(ISNULL(ProjectCode,N''))))=?",
                    model, pc);
        }

        StringBuilder headSql = new StringBuilder("INSERT INTO dbo.BN_BomMaintain (");
        StringBuilder headVals = new StringBuilder(") VALUES (");
        for (int i = 0; i < BOM_COLUMNS.length; i++) {
            if (i > 0) {
                headSql.append(", ");
                headVals.append(", ");
            }
            headSql.append(BOM_COLUMNS[i][1]);
            headVals.append("?");
        }
        headSql.append(", RowNo, UploadUser, UploadTime").append(headVals).append(", ?, ?, ?)");
        String insertSql = headSql.toString();

        Map<String, Integer> rowNoByGroup = new LinkedHashMap<String, Integer>();
        List<Object[]> batchArgs = new ArrayList<Object[]>();
        int saved = 0;
        for (Map<String, Object> row : dataRows) {
            String model = stringOrEmpty(row.get("modelName"));
            String pc = normProjectCode(row.get("projectCode"));
            String gk = model + "\u0001" + pc;
            Integer next = rowNoByGroup.get(gk);
            int rowNo = next == null ? 1 : next.intValue() + 1;
            rowNoByGroup.put(gk, Integer.valueOf(rowNo));

            Object[] args = new Object[BOM_COLUMNS.length + 3];
            for (int i = 0; i < BOM_COLUMNS.length; i++) {
                args[i] = "VersionNo".equals(BOM_COLUMNS[i][1])
                        ? versionNo
                        : blankToNull(row.get(BOM_COLUMNS[i][0]));
            }
            args[BOM_COLUMNS.length] = Integer.valueOf(rowNo);
            args[BOM_COLUMNS.length + 1] = uid;
            args[BOM_COLUMNS.length + 2] = now;
            batchArgs.add(args);
            saved++;
        }
        if (!batchArgs.isEmpty()) {
            jdbc.batchUpdate(insertSql, batchArgs);
        }

        Map<String, Object> out = result("BN_BomMaintain", saved);
        out.put("versionNo", versionNo);
        out.put("deleted", Integer.valueOf(deleted));
        out.put("mode", "byModelProject");
        out.put("replaceGroups", Integer.valueOf(replaceKeys.size()));
        return out;
    }

    public static void sortBomRows(List<Map<String, Object>> rows) {
        if (rows == null || rows.size() < 2) {
            return;
        }
        rows.sort(MrpBomService::compareBomRows);
    }

    private static int compareBomRows(Map<String, Object> a, Map<String, Object> b) {
        if (a == b) {
            return 0;
        }
        if (a == null) {
            return -1;
        }
        if (b == null) {
            return 1;
        }
        for (String key : BOM_SORT_ROW_KEYS) {
            int c = stringOrEmpty(a.get(key)).compareToIgnoreCase(stringOrEmpty(b.get(key)));
            if (c != 0) {
                return c;
            }
        }
        return 0;
    }

    /**
     * 当前用户在项目清单上可维护的项目代码（匹配 BOM 的「项目代码」列；清单的代码/项目号均纳入）。
     */
    java.util.Set<String> assignedProjectCodes(String uid, boolean canEditAll) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<String>();
        if (!tableExists("PVA_ProjectList")) {
            return out;
        }
        List<Map<String, Object>> rows;
        if (canEditAll) {
            rows = jdbc.queryForList(
                    "SELECT LTRIM(RTRIM(ProjectCode)) AS ProjectCode, LTRIM(RTRIM(ProjectNo)) AS ProjectNo"
                            + " FROM dbo.PVA_ProjectList");
        } else {
            rows = jdbc.queryForList(
                    "SELECT LTRIM(RTRIM(ProjectCode)) AS ProjectCode, LTRIM(RTRIM(ProjectNo)) AS ProjectNo"
                            + " FROM dbo.PVA_ProjectList"
                            + " WHERE UPPER(LTRIM(RTRIM(ISNULL(Mc,N''))))=UPPER(?)"
                            + " OR UPPER(LTRIM(RTRIM(ISNULL(Pc,N''))))=UPPER(?)",
                    uid, uid);
        }
        for (Map<String, Object> row : rows) {
            addCode(out, row.get("ProjectCode"));
            addCode(out, row.get("ProjectNo"));
        }
        return out;
    }

    private static void addCode(java.util.Set<String> set, Object raw) {
        String n = normProjectCode(raw);
        if (!n.isEmpty()) {
            set.add(n);
        }
    }

    private static String normProjectCode(Object raw) {
        return stringOrEmpty(raw).toUpperCase(Locale.ROOT);
    }

    private void enforceProjectCodesAllowed(List<Map<String, Object>> dataRows,
                                            java.util.Set<String> allowed,
                                            boolean canEditAll) {
        List<String> forbidden = new ArrayList<String>();
        for (Map<String, Object> row : dataRows) {
            String pc = normProjectCode(row.get("projectCode"));
            if (pc.isEmpty()) {
                continue;
            }
            if (!allowed.contains(pc)) {
                forbidden.add(stringOrEmpty(row.get("projectCode")));
            }
        }
        if (forbidden.isEmpty()) {
            return;
        }
        StringBuilder msg = new StringBuilder();
        msg.append("以下项目代码不在你的 MC/PC 负责范围内，不能导入或提交：");
        java.util.LinkedHashSet<String> uniq = new java.util.LinkedHashSet<String>(forbidden);
        int i = 0;
        for (String code : uniq) {
            if (i >= 10) {
                msg.append("\n…还有 ").append(uniq.size() - 10).append(" 个");
                break;
            }
            msg.append("\n· ").append(code);
            i++;
        }
        if (canEditAll) {
            msg.append("\n（全量账号也必须在项目清单中存在对应代码/项目号）");
        }
        throw new IllegalArgumentException(msg.toString());
    }

    private static boolean isViewAllScope(String scope) {
        return "all".equalsIgnoreCase(stringOrEmpty(scope));
    }

    private void appendSelectColumns(StringBuilder sql, boolean includeMeta) {
        boolean first = true;
        for (String[] col : BOM_COLUMNS) {
            if (!first) {
                sql.append(", ");
            }
            sql.append(col[1]);
            first = false;
        }
        if (includeMeta) {
            for (String[] col : BOM_META_COLUMNS) {
                sql.append(", ");
                sql.append(col[1]);
            }
        }
        sql.append(", RowNo");
    }

    private Map<String, Object> mapDbRow(Map<String, Object> dbRow, boolean includeMeta) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("rowNo", dbRow.get("RowNo"));
        for (String[] col : BOM_COLUMNS) {
            row.put(col[0], dbRow.get(col[1]));
        }
        if (includeMeta) {
            row.put("maintainUser", dbRow.get("UploadUser"));
            Object ut = dbRow.get("UploadTime");
            if (ut instanceof Timestamp) {
                row.put("uploadTime", UPLOAD_TIME_FMT.format(((Timestamp) ut).toLocalDateTime()));
            } else if (ut instanceof java.util.Date) {
                row.put("uploadTime", UPLOAD_TIME_FMT.format(
                        new Timestamp(((java.util.Date) ut).getTime()).toLocalDateTime()));
            } else {
                row.put("uploadTime", ut == null ? "" : String.valueOf(ut));
            }
        }
        return row;
    }

    /** 「全部 BOM」才展示维护人 / 提交时间；「我的 BOM」不展示。 */
    private static List<Map<String, Object>> columnsForScope(boolean viewAll) {
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (String[] def : BOM_COLUMNS) {
            list.add(columnDef(def));
        }
        if (viewAll) {
            for (String[] def : BOM_META_COLUMNS) {
                list.add(columnDef(def));
            }
        }
        return list;
    }

    private static Map<String, Object> columnDef(String[] def) {
        Map<String, Object> col = new LinkedHashMap<String, Object>();
        col.put("key", def[0]);
        col.put("label", def[2]);
        return col;
    }

    private static String projectCodeInClause(String column, java.util.Set<String> codes, List<Object> args) {
        StringBuilder in = new StringBuilder("UPPER(LTRIM(RTRIM(ISNULL(").append(column).append(",N'')))) IN (");
        boolean first = true;
        for (String code : codes) {
            if (!first) {
                in.append(", ");
            }
            in.append("?");
            args.add(code);
            first = false;
        }
        in.append(")");
        return in.toString();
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