package com.pva.materialplan;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pva.service.PvaViewAllService;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 物料计划 · 缺料管理：BOM维护表 / 机种需求维护表 的在线表格读写。
 * 按 UploadUser 隔离，保存时整人全量替换（与瓶颈明细「上传并替换我的数据」一致）。
 */
@Service
public class MpMaintainService {

    /** 表1 固定列：{前端 key, 库列, 表头文案}。顺序即横向列顺序，版本号在最前。 */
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

    /** 表2 固定列：版本号 + 7 个固定列。 */
    public static final String[][] DEMAND_COLUMNS = {
            {"versionNo", "VersionNo", "版本号"},
            {"modelName", "ModelName", "机种"},
            {"projectCode", "ProjectCode", "项目号"},
            {"pm", "Pm", "PM"},
            {"mc", "Mc", "MC"},
            {"factory", "Factory", "工厂"},
            {"pic", "Pic", "PIC"},
            {"materialType", "MaterialType", "类型"}
    };

    private final JdbcTemplate jdbc;

    public MpMaintainService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------ 版本号（年月WK）

    /**
     * 按当前日期生成版本号：{@code 2026-11-WK3}。
     * 每周（自然周，周一为起始）内提交都得到同一个版本号，实现「这周更新的都是这个版本号」。
     */
    public static String currentVersionNo() {
        return versionNoOf(LocalDate.now());
    }

    /** @param date 基准日期 */
    public static String versionNoOf(LocalDate date) {
        LocalDate d = date == null ? LocalDate.now() : date;
        // 以 ISO 周为准：同一自然周（周一~周日）内提交得到同一版本号
        java.time.temporal.WeekFields iso = java.time.temporal.WeekFields.ISO;
        int weekYear = d.get(iso.weekBasedYear());
        int week = d.get(iso.weekOfWeekBasedYear());
        // 月份取该周周一所在月，跨月周归到周一所属月
        LocalDate monday = d.with(java.time.DayOfWeek.MONDAY);
        int month = monday.getMonthValue();
        return weekYear + "-" + (month < 10 ? "0" + month : String.valueOf(month))
                + "-WK" + (week < 10 ? "0" + week : String.valueOf(week));
    }

    /** 一周内所有提交共用同一个版本号；返回本周版本号。 */
    private static String weeklyVersionNo() {
        return currentVersionNo();
    }

    // ------------------------------------------------------------------ 读取

    /** 表1：BOM维护，返回 {columns, rows}。 */
    public Map<String, Object> loadBom(String user) {
        String uid = requireUser(user);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("columns", columnsOf(BOM_COLUMNS));
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        if (tableExists("BN_BomMaintain")) {
            StringBuilder sql = new StringBuilder("SELECT ");
            for (int i = 0; i < BOM_COLUMNS.length; i++) {
                if (i > 0) {
                    sql.append(", ");
                }
                sql.append(BOM_COLUMNS[i][1]);
            }
            sql.append(", RowNo FROM dbo.BN_BomMaintain WHERE UploadUser=? ORDER BY RowNo");
            for (Map<String, Object> dbRow : jdbc.queryForList(sql.toString(), uid)) {
                Map<String, Object> row = new LinkedHashMap<String, Object>();
                row.put("rowNo", dbRow.get("RowNo"));
                for (String[] col : BOM_COLUMNS) {
                    row.put(col[0], dbRow.get(col[1]));
                }
                rows.add(row);
            }
        }
        out.put("rows", rows);
        return out;
    }

    /** 表2：光学投产汇总。
     * 返回全部数据 + 权限标记，由前端按固定列筛选框过滤：
     * <ul>
     *   <li>MC 人员：默认只加载自己 MC 的行，可提交自己那一份；</li>
     *   <li>筛到别人 MC：提交按钮置灰（只读）；</li>
     *   <li>非 MC 人员：默认加载全部，但不能提交/修改；</li>
     *   <li>admin / 赵永晓 / 孙静（同项目价值分析全量账号）：可改可提交。</li>
     * </ul>
     */
    public Map<String, Object> loadDemand(String user, String mcFilter, PvaViewAllService viewAllService) {
        String uid = requireUser(user);
        String owner = stringOrEmpty(mcFilter);
        // 同项目价值分析：全量提交账号（admin / 赵永晓 / 孙静）可改全部
        boolean canEditAll = viewAllService != null && viewAllService.isInventoryFullSubmitUser(uid);
        boolean scopeViewAll = com.pva.PvaMcScope.isViewAll(uid);
        boolean isMcPerson = isMcPerson(uid);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("columns", columnsOf(DEMAND_COLUMNS));
        out.put("scopeViewAll", Boolean.valueOf(scopeViewAll));
        out.put("canEditAll", Boolean.valueOf(canEditAll));
        out.put("isMcPerson", Boolean.valueOf(isMcPerson));
        // 选中范围：显式传了就用传的；否则 MC 人员默认本人，非 MC 人员默认全部
        String selected = owner.isEmpty()
                ? (isMcPerson ? uid : "__ALL__")
                : owner;
        out.put("selectedMc", selected);
        out.put("selfMc", uid);

        // 可提交条件：筛到自己（或全量账号）
        boolean viewingSelf = uid.equalsIgnoreCase(selected);
        boolean canSubmit = canEditAll || (isMcPerson && viewingSelf);
        out.put("canEdit", Boolean.valueOf(canSubmit));
        out.put("readonly", Boolean.valueOf(!canSubmit));

        List<Map<String, Object>> periodList = loadPeriodMeta(uid);
        out.put("periods", periodList);

        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        if (tableExists("BN_DemandMaintain")) {
            StringBuilder sql = new StringBuilder("SELECT ");
            for (int i = 0; i < DEMAND_COLUMNS.length; i++) {
                if (i > 0) {
                    sql.append(", ");
                }
                sql.append(DEMAND_COLUMNS[i][1]);
            }
            sql.append(", RowNo, PeriodColNo, QtyValue FROM dbo.BN_DemandMaintain")
                    .append(" ORDER BY RowNo, PeriodColNo");
            Map<Integer, Map<String, Object>> byRow = new LinkedHashMap<Integer, Map<String, Object>>();
            Map<Integer, Map<Integer, Object>> qtyByRow = new LinkedHashMap<Integer, Map<Integer, Object>>();
            for (Map<String, Object> dbRow : jdbc.queryForList(sql.toString())) {
                int rowNo = ((Number) dbRow.get("RowNo")).intValue();
                Map<String, Object> row = byRow.get(rowNo);
                if (row == null) {
                    row = new LinkedHashMap<String, Object>();
                    row.put("rowNo", rowNo);
                    for (String[] col : DEMAND_COLUMNS) {
                        row.put(col[0], dbRow.get(col[1]));
                    }
                    byRow.put(rowNo, row);
                    qtyByRow.put(rowNo, new LinkedHashMap<Integer, Object>());
                }
                Object colNo = dbRow.get("PeriodColNo");
                if (colNo instanceof Number) {
                    qtyByRow.get(rowNo).put(((Number) colNo).intValue(), dbRow.get("QtyValue"));
                }
            }
            for (Map.Entry<Integer, Map<String, Object>> e : byRow.entrySet()) {
                Map<String, Object> row = e.getValue();
                Map<Integer, Object> qty = qtyByRow.get(e.getKey());
                List<Object> cells = new ArrayList<Object>();
                for (Map<String, Object> p : periodList) {
                    cells.add(qty.get(((Number) p.get("colNo")).intValue()));
                }
                row.put("qty", cells);
                rows.add(row);
            }
        }
        out.put("rows", rows);
        return out;
    }

    /** 是否 MC 人员：登录名在项目清单（PVA_ProjectList）的 MC 列里出现即视为 MC。
     * 用项目清单而不是本表数据，新人一旦被分配项目就能识别（不受是否有历史提交影响）。 */
    public boolean isMcPerson(String user) {
        String uid = requireUser(user);
        if (com.pva.PvaMcScope.isViewAll(uid)) {
            // admin 等全量账号不算「MC 人员」，走全量权限
            return false;
        }
        if (!tableExists("PVA_ProjectList")) {
            return false;
        }
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo.PVA_ProjectList WHERE LTRIM(RTRIM(Mc))=?",
                Integer.class, uid);
        return n != null && n.intValue() > 0;
    }

    /** 可筛选的 MC 列表：以项目清单 PVA_ProjectList 的 MC 列为准（含新人），并合并本表已有数据。 */
    public List<String> listMc() {
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<String>();
        if (tableExists("PVA_ProjectList")) {
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT DISTINCT LTRIM(RTRIM(Mc)) AS Mc FROM dbo.PVA_ProjectList "
                            + "WHERE Mc IS NOT NULL AND LTRIM(RTRIM(Mc))<>'' "
                            + "AND LTRIM(RTRIM(Mc))<>'其他' AND LTRIM(RTRIM(Mc))<>'TBD' "
                            + "AND LTRIM(RTRIM(Mc))<>'以上此列填充' ORDER BY Mc")) {
                set.add(String.valueOf(row.get("Mc")));
            }
        }
        if (tableExists("BN_DemandMaintain")) {
            for (Map<String, Object> row : jdbc.queryForList(
                    "SELECT DISTINCT LTRIM(RTRIM(Mc)) AS Mc FROM dbo.BN_DemandMaintain "
                            + "WHERE Mc IS NOT NULL AND LTRIM(RTRIM(Mc))<>'' ORDER BY Mc")) {
                set.add(String.valueOf(row.get("Mc")));
            }
        }
        return new ArrayList<String>(set);
    }

    /** 期间列元数据直接从 BN_DemandMaintain 去重取（不额外建表）。 */
    private List<Map<String, Object>> loadPeriodMeta(String uid) {
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        if (tableExists("BN_DemandMaintain")) {
            for (Map<String, Object> dbRow : jdbc.queryForList(
                    "SELECT PeriodColNo, PeriodYear, PeriodLabel FROM dbo.BN_DemandMaintain "
                            + "WHERE UploadUser=? GROUP BY PeriodColNo, PeriodYear, PeriodLabel "
                            + "ORDER BY PeriodColNo", uid)) {
                Map<String, Object> p = new LinkedHashMap<String, Object>();
                p.put("colNo", dbRow.get("PeriodColNo"));
                p.put("year", dbRow.get("PeriodYear"));
                p.put("label", dbRow.get("PeriodLabel"));
                list.add(p);
            }
        }
        if (list.isEmpty()) {
            for (MpPeriodGenerator.Period p : MpPeriodGenerator.buildDefault()) {
                Map<String, Object> item = new LinkedHashMap<String, Object>();
                item.put("colNo", Integer.valueOf(p.colNo));
                item.put("year", Integer.valueOf(p.year));
                item.put("label", p.label);
                list.add(item);
            }
        }
        return list;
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

    // ------------------------------------------------------------------ 保存

    /** 表1 全量替换（提交人 = 当前登录人，提交时间 = 服务端时间）。 */
    @Transactional
    public Map<String, Object> saveBom(String user, List<Map<String, Object>> rows) {
        String uid = requireUser(user);
        requireTable("BN_BomMaintain");
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        // 版本号由后端按「年-月-WK」自动生成，同一周内提交共用同一版本号
        String versionNo = weeklyVersionNo();
        int saved = 0;
        int rowNo = 0;
        // 批量插入，避免逐条往返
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
        List<Object[]> batchArgs = new ArrayList<Object[]>();
        for (Map<String, Object> row : safeRows(rows)) {
            if (row == null || isBlankRow(row, BOM_COLUMNS)) {
                continue;
            }
            rowNo++;
            Object[] args = new Object[BOM_COLUMNS.length + 3];
            for (int i = 0; i < BOM_COLUMNS.length; i++) {
                // 版本号列统一写自动生成值，忽略前端传的内容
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
        // 插入成功后再删旧数据，避免中途失败丢数据
        jdbc.update("DELETE FROM dbo.BN_BomMaintain WHERE UploadUser=?", uid);
        Map<String, Object> out = result("BN_BomMaintain", saved);
        out.put("versionNo", versionNo);
        return out;
    }

    /** 表2 全量替换（含期间列元数据）：一行 = 一个业务行的全部周列值。 */
    @Transactional
    public Map<String, Object> saveDemand(String user, List<Map<String, Object>> rows,
                                          List<Map<String, Object>> periods,
                                          PvaViewAllService viewAllService) {
        String uid = requireUser(user);
        requireTable("BN_DemandMaintain");
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());

        // 权限：与项目价值分析一致
        // - 全量账号（admin/赵永晓/孙静）：可提交全部行
        // - MC 人员：只能提交 MC=本人的行
        // - 其他人员：不能提交
        boolean canEditAll = viewAllService != null && viewAllService.isInventoryFullSubmitUser(uid);
        boolean isMcPerson = isMcPerson(uid);
        if (!canEditAll) {
            if (!isMcPerson) {
                throw new IllegalArgumentException("当前账号不是 MC 人员，只能查看，不能提交或修改");
            }
            int line = 0;
            for (Map<String, Object> row : safeRows(rows)) {
                if (row == null) {
                    continue;
                }
                line++;
                String mc = stringOrEmpty(row.get("mc"));
                if (!mc.isEmpty() && !mc.equalsIgnoreCase(uid)) {
                    throw new IllegalArgumentException(
                            "第 " + line + " 行 MC 为「" + mc + "」，不是你本人的数据，不能提交");
                }
            }
        }

        // 期间列优先用前端传来的表头（用户看到的），否则按当前时间生成
        List<Map<String, Object>> cols = new ArrayList<Map<String, Object>>();
        if (periods != null && !periods.isEmpty()) {
            int colNo = 1;
            for (Map<String, Object> p : periods) {
                if (p == null) {
                    continue;
                }
                String label = stringOrEmpty(p.get("label"));
                if (label.isEmpty()) {
                    continue;
                }
                Map<String, Object> col = new LinkedHashMap<String, Object>();
                col.put("colNo", Integer.valueOf(colNo++));
                col.put("year", Integer.valueOf(intOf(p.get("year"))));
                col.put("label", label);
                cols.add(col);
            }
        }
        if (cols.isEmpty()) {
            for (MpPeriodGenerator.Period p : MpPeriodGenerator.buildDefault()) {
                Map<String, Object> col = new LinkedHashMap<String, Object>();
                col.put("colNo", Integer.valueOf(p.colNo));
                col.put("year", Integer.valueOf(p.year));
                col.put("label", p.label);
                cols.add(col);
            }
        }

        // 版本号：后端按「年-月-WK」自动生成，同一周提交共用同一版本号
        String versionNo = weeklyVersionNo();
        boolean viewAllSubmit = canEditAll;
        int saved = 0;
        int rowNo = 0;
        java.util.Set<String> deletedOwners = new java.util.LinkedHashSet<String>();
        // 普通账号：插入成功后再删旧数据（避免中途失败丢数据）
        if (!viewAllSubmit) {
            deletedOwners.add(uid);
        }
        // 批量插入，避免逐条 jdbc.update 造成 2 万次往返（300+ 行 × 54 周会超时）
        List<Object[]> batchArgs = new ArrayList<Object[]>();
        StringBuilder headSql = new StringBuilder("INSERT INTO dbo.BN_DemandMaintain (");
        StringBuilder headVals = new StringBuilder(") VALUES (");
        for (int c = 0; c < DEMAND_COLUMNS.length; c++) {
            if (c > 0) {
                headSql.append(", ");
                headVals.append(", ");
            }
            headSql.append(DEMAND_COLUMNS[c][1]);
            headVals.append("?");
        }
        headSql.append(", PeriodYear, PeriodLabel, PeriodColNo, QtyValue, RowNo, UploadUser, UploadTime")
                .append(headVals).append(", ?, ?, ?, ?, ?, ?, ?)");
        String insertSql = headSql.toString();
        for (Map<String, Object> row : safeRows(rows)) {
            if (row == null || (isBlankRow(row, DEMAND_COLUMNS) && isBlankQty(row.get("qty")))) {
                continue;
            }
            rowNo++;
            Object qtyObj = row.get("qty");
            List<?> qty = qtyObj instanceof List ? (List<?>) qtyObj : new ArrayList<Object>();
            // 归属人：普通账号=本人；看全部账号=行上 MC（为空则用本人）
            String owner = uid;
            if (viewAllSubmit) {
                String rowMc = stringOrEmpty(row.get("mc"));
                if (!rowMc.isEmpty()) {
                    owner = rowMc;
                }
                // 记录需清理的归属人，插入成功后再统一删除
                deletedOwners.add(owner);
            }
            for (int i = 0; i < cols.size(); i++) {
                Object val = i < qty.size() ? qty.get(i) : null;
                if (stringOrEmpty(val).isEmpty()) {
                    continue;
                }
                Map<String, Object> col = cols.get(i);
                Object[] args = new Object[DEMAND_COLUMNS.length + 7];
                for (int c = 0; c < DEMAND_COLUMNS.length; c++) {
                    // 版本号列统一写自动生成值
                    args[c] = "VersionNo".equals(DEMAND_COLUMNS[c][1])
                            ? versionNo
                            : blankToNull(row.get(DEMAND_COLUMNS[c][0]));
                }
                args[DEMAND_COLUMNS.length] = col.get("year");
                args[DEMAND_COLUMNS.length + 1] = col.get("label");
                args[DEMAND_COLUMNS.length + 2] = col.get("colNo");
                args[DEMAND_COLUMNS.length + 3] = decimalOrNull(val);
                args[DEMAND_COLUMNS.length + 4] = Integer.valueOf(rowNo);
                args[DEMAND_COLUMNS.length + 5] = owner;
                args[DEMAND_COLUMNS.length + 6] = now;
                batchArgs.add(args);
            }
            saved++;
        }
        if (!batchArgs.isEmpty()) {
            jdbc.batchUpdate(insertSql, batchArgs);
        }
        // 删除旧版本数据：只删本次涉及的归属人、且版本号不等于本次（保留刚插入的数据）
        for (String owner : deletedOwners) {
            jdbc.update("DELETE FROM dbo.BN_DemandMaintain WHERE UploadUser=? AND "
                    + "(VersionNo IS NULL OR VersionNo<>?)", owner, versionNo);
        }
        Map<String, Object> out = result("BN_DemandMaintain", saved);
        out.put("versionNo", versionNo);
        return out;
    }

    private static Map<String, Object> result(String table, int rows) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("table", table);
        out.put("rows", Integer.valueOf(rows));
        out.put("savedAt", LocalDateTime.now().toString());
        return out;
    }

    // ------------------------------------------------------------------ 工具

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

    private static boolean isBlankQty(Object qty) {
        if (!(qty instanceof List)) {
            return true;
        }
        for (Object v : (List<?>) qty) {
            if (!stringOrEmpty(v).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static Object blankToNull(Object v) {
        String s = stringOrEmpty(v);
        return s.isEmpty() ? null : s;
    }

    private static Object decimalOrNull(Object v) {
        String s = stringOrEmpty(v).replace(",", "");
        if (s.isEmpty() || "-".equals(s)) {
            return null;
        }
        try {
            return new java.math.BigDecimal(s);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static int intOf(Object v) {
        if (v instanceof Number) {
            return ((Number) v).intValue();
        }
        try {
            return Integer.parseInt(stringOrEmpty(v));
        } catch (NumberFormatException ex) {
            return LocalDate.now().getYear();
        }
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