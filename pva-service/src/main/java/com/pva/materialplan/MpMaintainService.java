package com.pva.materialplan;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.pva.service.PvaViewAllService;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 物料计划 · 缺料管理：BOM维护表 / 机种需求维护表 的在线表格读写。
 * <p>BOM维护：按 UploadUser 隔离，保存时整人全量替换。</p>
 * <p>机种需求（光学投产汇总）：按「机种 + 项目号 + 类型」主键增量覆盖，
 * 未提交（被筛选掉）的行不动；过去区间的记录在保存时一并清理。</p>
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

    /**
     * 表2 固定列：{前端 key, 库列, 表头文案}。
     * 顺序即「个人视图」的横向列顺序（版本号不在个人视图展示，见 {@link #demandColumns(boolean)}）。
     */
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

    /** 主键：机种 + 项目号 + 类型（一行 = 这三者的组合，时间区间是横向坐标）。 */
    private static final String[][] DEMAND_KEY_COLUMNS = {
            {"modelName", "ModelName"},
            {"projectCode", "ProjectCode"},
            {"materialType", "MaterialType"}
    };

    private final JdbcTemplate jdbc;

    public MpMaintainService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------ 版本号（年月WK）

    /**
     * 按当前日期生成版本号：{@code 202611W49}（年年年年 + 两位月 + W + 两位周）。
     *
     * <p>每周（自然周，周一为起始）只有一个版本：这一周内所有提交都写同一个版本号，
     * 下周自然变成 {@code 202611W50}，不再产生 {@code .2/.3} 之类修订号。</p>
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
        return String.valueOf(weekYear)
                + (month < 10 ? "0" + month : String.valueOf(month))
                + "W" + (week < 10 ? "0" + week : String.valueOf(week));
    }

    /**
     * 是否「本周版本」：新版 {@code 202611W49} 与旧版 {@code 2026-11-WK49} / {@code 2026-11-WK49.3} 都算。
     * 旧数据仍能按周归档，但新提交一律只写当前周版本号。
     */
    static boolean isSameWeekVersion(String stored, String current) {
        if (stored == null || current == null) {
            return false;
        }
        String a = stored.trim();
        String b = current.trim();
        if (a.isEmpty() || b.isEmpty()) {
            return false;
        }
        if (a.equals(b)) {
            return true;
        }
        // 旧格式 2026-11-WK49(.n) ↔ 新格式 202611W49
        String legacyBase = b.substring(0, 4) + "-" + b.substring(4, 6) + "-WK" + b.substring(7);
        if (a.equals(legacyBase)) {
            return true;
        }
        return a.startsWith(legacyBase + ".");
    }

    /** 一周内所有提交共用同一个版本号；返回本周版本号。 */
    private static String weeklyVersionNo() {
        return currentVersionNo();
    }

    /**
     * 本次提交要写入的版本号：本周唯一，形如 {@code 202611W49}。
     * <p>同一周内重复提交仍然写同一个版本号（不再有 .2/.3 修订号），
     * 这样「两张表都只留一个版本，每周只更新当周版本」。</p>
     */
    private String nextVersionNoFor(String table, java.util.Collection<String> owners) {
        return weeklyVersionNo();
    }

    /**
     * 把同一个人（或几个人）名下所有行的版本号统一改成当周版本。
     *
     * <p>为什么不直接删旧版本：光学投产/BOM 都支持「只提交筛选后的行」，
     * 直接按版本删会把这次没提交的机种一起删掉。改成统一改写版本号后，
     * 表里每个提交人只保留 {@code 202611W49} 这一个版本，且不会丢数据。</p>
     *
     * @return 被改写的行数
     */
    private int stampOtherVersions(String table, String keepVersion, java.util.Collection<String> owners) {
        if (!tableExists(table) || owners == null || owners.isEmpty()) {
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
        return jdbc.update("UPDATE dbo." + table + " SET VersionNo=? WHERE UploadUser IN (" + in
                + ") AND (VersionNo IS NULL OR VersionNo <> ?)", updateArgs.toArray());
    }

    // ------------------------------------------------------------------ 期间列

    /** 光学投产汇总当前可见的期间列：今天所在段 → 第 13 个月最后一段。 */
    public static List<Map<String, Object>> currentPeriods() {
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (MpPeriodGenerator.Period p : MpPeriodGenerator.buildDefault()) {
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("colNo", Integer.valueOf(p.colNo));
            item.put("year", Integer.valueOf(p.year));
            item.put("label", p.label);
            list.add(item);
        }
        return list;
    }

    /**
     * 解析区间文案得到结束日，用于判断该列是否已经过去。
     * 文案由 {@link MpPeriodGenerator} 生成，形如 {@code 12/1`12/7}，year 为起始日所属年份。
     *
     * @return 解析失败返回 null（此时按「未过期」处理，宁可不删）
     */
    public static LocalDate periodEndDate(Integer year, String label) {
        String text = label == null ? "" : label.trim();
        int sep = text.indexOf('`');
        if (sep <= 0 || sep >= text.length() - 1) {
            return null;
        }
        int[] start = parseMonthDay(text.substring(0, sep));
        int[] end = parseMonthDay(text.substring(sep + 1));
        if (start == null || end == null) {
            return null;
        }
        int baseYear = year == null ? LocalDate.now().getYear() : year.intValue();
        boolean crossYear = end[0] < start[0];
        int endYear = baseYear + (crossYear ? 1 : 0);
        int endMonth = end[0];
        if (endMonth < 1 || endMonth > 12) {
            return null;
        }
        int day = Math.min(end[1], YearMonth.of(endYear, endMonth).lengthOfMonth());
        return LocalDate.of(endYear, endMonth, Math.max(day, 1));
    }

    /** {@code 12/7} → [12, 7]。 */
    private static int[] parseMonthDay(String text) {
        String s = text == null ? "" : text.trim();
        int slash = s.indexOf('/');
        if (slash <= 0 || slash >= s.length() - 1) {
            return null;
        }
        try {
            int month = Integer.parseInt(s.substring(0, slash).trim());
            int day = Integer.parseInt(s.substring(slash + 1).trim());
            if (month < 1 || month > 12 || day < 1 || day > 31) {
                return null;
            }
            return new int[]{month, day};
        } catch (NumberFormatException ex) {
            return null;
        }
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

    /**
     * 表2：光学投产汇总。
     * <ul>
     *   <li>{@code scope=self}：MC 人员只返回本人的行，可编辑提交；</li>
     *   <li>{@code scope=all}：返回全部 MC 的数据，<b>一律只读</b>（只可导出）；</li>
     *   <li>admin / 赵永晓 / 孙静 等白名单账号（{@code PVA_InventoryFullSubmitUser}）：
     *       「个人」视图返回<b>全部数据</b>并可编辑提交（他们本来不拥有业务行，
     *       若按 UploadUser 过滤会得到空表）。</li>
     * </ul>
     * 版本号：个人视图不展示（接口也不回传）；「全部」视图放在表格第一列（A 列）。
     * 个人视图期间列从第 8 列（H 列）开始，全部视图从第 9 列（I 列）开始，
     * 都用「今天起」的区间生成，库里已过去区间的记录不再返回。
     */
    public Map<String, Object> loadDemand(String user, String scope, PvaViewAllService viewAllService) {
        String uid = requireUser(user);
        // 同项目价值分析：全量提交账号（admin / 赵永晓 / 孙静）可改全部
        boolean canEditAll = viewAllService != null && viewAllService.isInventoryFullSubmitUser(uid);
        boolean scopeViewAll = com.pva.PvaMcScope.isViewAll(uid);
        boolean isMcPerson = isMcPerson(uid);
        boolean viewAll = resolveViewAll(scope, isMcPerson, canEditAll);

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        // 固定列：个人视图 7 列（周区间从 H 列起）；全部视图版本号在最前（周区间从 I 列起）
        out.put("columns", demandColumns(viewAll));
        out.put("scope", viewAll ? "all" : "self");
        out.put("scopeViewAll", Boolean.valueOf(scopeViewAll));
        out.put("canEditAll", Boolean.valueOf(canEditAll));
        out.put("isMcPerson", Boolean.valueOf(isMcPerson));
        out.put("selfMc", uid);
        // 版本号由后端按「年-月-WK」自动生成；个人视图不回传，避免被看到
        out.put("versionNo", viewAll ? weeklyVersionNo() : "");

        // 「全部」视图一律只读（所有人都只能看/导出）；「个人」视图按账号权限决定能否提交
        boolean canSubmit = !viewAll && (canEditAll || isMcPerson);
        out.put("canEdit", Boolean.valueOf(canSubmit));
        out.put("readonly", Boolean.valueOf(!canSubmit));

        List<Map<String, Object>> periodList = currentPeriods();
        out.put("periods", periodList);
        // 期间列横向坐标：year|label → 第几列
        Map<String, Integer> colIndex = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < periodList.size(); i++) {
            Map<String, Object> p = periodList.get(i);
            colIndex.put(periodKey(p.get("year"), p.get("label")), Integer.valueOf(i));
        }

        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        if (tableExists("BN_DemandMaintain") && !colIndex.isEmpty()) {
            StringBuilder sql = new StringBuilder("SELECT ");
            for (int i = 0; i < DEMAND_COLUMNS.length; i++) {
                if (i > 0) {
                    sql.append(", ");
                }
                sql.append(DEMAND_COLUMNS[i][1]);
            }
            sql.append(", RowNo, UploadUser, PeriodYear, PeriodLabel, QtyValue FROM dbo.BN_DemandMaintain");
            Object[] args = new Object[0];
            // 白名单账号（admin / 赵永晓 / 孙静 等）本来就不拥有业务行，
            // 个人视图若按 UploadUser 过滤会是空表 —— 他们在「个人」里就该看到并能维护全部数据。
            boolean selfShowsAll = !viewAll && canEditAll;
            if (!viewAll && !selfShowsAll) {
                sql.append(" WHERE UploadUser=?");
                args = new Object[]{uid};
            }
            sql.append(" ORDER BY RowNo, PeriodColNo");
            // 同一 RowNo 在不同提交人之间不保证唯一，用「提交人#行号」做分组键
            Map<String, Map<String, Object>> byRow = new LinkedHashMap<String, Map<String, Object>>();
            Map<String, Object[]> cellsByRow = new LinkedHashMap<String, Object[]>();
            for (Map<String, Object> dbRow : jdbc.queryForList(sql.toString(), args)) {
                String owner = stringOrEmpty(dbRow.get("UploadUser"));
                String rowKey = owner + "#" + stringOrEmpty(dbRow.get("RowNo"));
                Map<String, Object> row = byRow.get(rowKey);
                if (row == null) {
                    row = new LinkedHashMap<String, Object>();
                    row.put("rowNo", dbRow.get("RowNo"));
                    row.put("owner", owner);
                    for (String[] col : DEMAND_COLUMNS) {
                        row.put(col[0], dbRow.get(col[1]));
                    }
                    byRow.put(rowKey, row);
                    cellsByRow.put(rowKey, new Object[periodList.size()]);
                }
                Integer idx = colIndex.get(periodKey(dbRow.get("PeriodYear"), dbRow.get("PeriodLabel")));
                if (idx != null && idx.intValue() < periodList.size()) {
                    cellsByRow.get(rowKey)[idx.intValue()] = dbRow.get("QtyValue");
                }
            }
            for (Map.Entry<String, Map<String, Object>> e : byRow.entrySet()) {
                Map<String, Object> row = e.getValue();
                row.put("qty", new ArrayList<Object>(java.util.Arrays.asList(cellsByRow.get(e.getKey()))));
                rows.add(row);
            }
            String firstPeriodKey = periodList.isEmpty() ? "—"
                    : periodKey(periodList.get(0).get("year"), periodList.get(0).get("label"));
            System.out.println("[MpMaintainService] loadDemand uid=" + uid
                    + " viewAll=" + viewAll + " sqlRows=" + byRow.size()
                    + " periods=" + periodList.size()
                    + " colIndexSize=" + colIndex.size()
                    + " firstPeriodKey=" + firstPeriodKey
                    + (rows.isEmpty() ? " → 未匹配到任何行" : ""));
        } else {
            System.out.println("[MpMaintainService] loadDemand uid=" + uid + " viewAll=" + viewAll
                    + " SKIP tableExists=" + tableExists("BN_DemandMaintain")
                    + " colIndexEmpty=" + colIndex.isEmpty());
        }
        out.put("rows", rows);
        return out;
    }

    /**
     * 解析「个人 / 全部」视图。
     *
     * <p>默认一律进「个人」（页面打开就是个人），只有显式传 {@code scope=all} 才进全部。
     * 以前是「MC 人员进个人、其他人进全部」，导致 admin 等账号一进来就落在只读的全部视图。</p>
     */
    private static boolean resolveViewAll(String scope, boolean isMcPerson, boolean canEditAll) {
        String s = scope == null ? "" : scope.trim().toLowerCase(Locale.ROOT);
        return "all".equals(s);
    }

    /**
     * 表2 展示列。
     * <ul>
     *   <li>个人视图：7 个固定列（机种/项目号/PM/MC/工厂/PIC/类型），周区间从 H 列开始，<b>不含版本号</b>；</li>
     *   <li>全部视图：版本号放在<b>最前面（A 列）</b>，随后 7 个固定列，周区间从 I 列开始。</li>
     * </ul>
     */
    private static List<Map<String, Object>> demandColumns(boolean viewAll) {
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        if (viewAll) {
            // 全部视图：版本号放在第一列
            list.add(columnDef(new String[]{"versionNo", "VersionNo", "版本号"}));
        }
        for (String[] def : DEMAND_COLUMNS) {
            if ("versionNo".equals(def[0])) {
                continue;
            }
            list.add(columnDef(def));
        }
        return list;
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

    private static Map<String, Object> columnDef(String[] def) {
        Map<String, Object> col = new LinkedHashMap<String, Object>();
        col.put("key", def[0]);
        col.put("label", def[2]);
        return col;
    }

    private static List<Map<String, Object>> columnsOf(String[][] defs) {
        List<Map<String, Object>> list = new ArrayList<Map<String, Object>>();
        for (String[] def : defs) {
            list.add(columnDef(def));
        }
        return list;
    }

    private static String periodKey(Object year, Object label) {
        return intOf(year) + "|" + stringOrEmpty(label);
    }

    // ------------------------------------------------------------------ 保存

    /**
     * 表1 保存：**按机种增量更新**。
     *
     * <p>为什么不是整人全量替换：用户会经常把某个机种里的料号换掉/新增/删除，
     * 而页面可能只筛选了部分机种提交。所以按「本次提交涉及的机种」逐机种覆盖：</p>
     * <ol>
     *   <li>本次提交里出现的机种 → 先删掉这些机种的旧行，再写入新行
     *       （料号被替换/删除的，旧行自然消失；新增的，新行自动出现）；</li>
     *   <li>本次没提交的机种 → 一行不动，避免误删别人的数据。</li>
     * </ol>
     *
     * <p>机种为空的行无法定位范围，按「提交人」维度处理：只替换提交人自己的空机种行。</p>
     */
    @Transactional
    public Map<String, Object> saveBom(String user, List<Map<String, Object>> rows) {
        return saveBom(user, rows, null);
    }

    /**
     * @param viewAllService 可为 null；非 null 时全量账号可跨 MC 校验机种
     */
    @Transactional
    public Map<String, Object> saveBom(String user, List<Map<String, Object>> rows,
                                       PvaViewAllService viewAllService) {        String uid = requireUser(user);
        requireTable("BN_BomMaintain");
        Timestamp now = Timestamp.valueOf(LocalDateTime.now());
        // 版本号由后端按「年年年年月月W周」自动生成，每周只有一个版本
        String versionNo = weeklyVersionNo();

        // 1) 先收集本次提交涉及哪些机种（去重、保序）
        java.util.LinkedHashSet<String> submittedModels = new java.util.LinkedHashSet<String>();
        boolean hasBlankModel = false;
        for (Map<String, Object> row : safeRows(rows)) {
            if (row == null || isBlankRow(row, BOM_COLUMNS)) {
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

        // 1.5) 机种校验：BOM 的机种必须来自本人「光学投产汇总」，不允许只新增 BOM 不新增机种
        boolean canEditAll = viewAllService == null || viewAllService.isInventoryFullSubmitUser(uid);
        enforceBomModelsExist(uid, submittedModels, canEditAll);

        // 2) 行号：按机种分别从 1 开始（同机种连续，便于分组显示）
        Map<String, Integer> rowNoByModel = new LinkedHashMap<String, Integer>();
        int saved = 0;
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
            String model = stringOrEmpty(row.get("modelName"));
            Integer next = rowNoByModel.get(model);
            int rowNo = next == null ? 1 : next.intValue() + 1;
            rowNoByModel.put(model, Integer.valueOf(rowNo));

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

        // 3) 先删本次涉及的机种（按机种=全量覆盖，料号删除/替换都能生效），再插新值
        int deleted = 0;
        for (String model : submittedModels) {
            deleted += jdbc.update(
                    "DELETE FROM dbo.BN_BomMaintain WHERE UploadUser=? AND ModelName=?", uid, model);
        }
        if (hasBlankModel) {
            // 机种为空的行：只替换本人在「空机种」范围内的行
            deleted += jdbc.update("DELETE FROM dbo.BN_BomMaintain WHERE UploadUser=? "
                    + "AND (ModelName IS NULL OR LTRIM(RTRIM(ModelName))='')", uid);
        }
        if (!batchArgs.isEmpty()) {
            jdbc.batchUpdate(insertSql, batchArgs);
        }

        Map<String, Object> out = result("BN_BomMaintain", saved);
        // 只保留本周版本：本人其余行统一改写成当周版本号（不删数据）
        int purgedVersions = stampOtherVersions("BN_BomMaintain", versionNo,
                java.util.Collections.singletonList(uid));
        out.put("versionNo", versionNo);
        out.put("models", Integer.valueOf(submittedModels.size()));
        out.put("deleted", Integer.valueOf(deleted));
        out.put("stampedVersions", Integer.valueOf(purgedVersions));
        out.put("mode", "byModel");
        return out;
    }

    /**
     * BOM 机种必须已存在于「光学投产汇总」：
     * <ul>
     *   <li>光学投产里有、BOM 没有 → 允许（并非每个机种都要维护 BOM）；</li>
     *   <li>光学投产里没有、BOM 有 → 拒绝（不允许只加 BOM 不加机种，也不允许改机种名）；</li>
     *   <li>想新增机种 → 先在光学投产汇总里新增并提交，再来维护 BOM。</li>
     * </ul>
     */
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

    /** 本人可见的机种集合（全量账号看全表，普通 MC 只看自己）。 */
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

    /**
     * 表2 保存：按「机种 + 项目号 + 类型」主键覆盖。
     * <p>只提交前端筛选后的行 → 未提交的行原样保留，提交体积也更小。</p>
     * <p>已过去的时间区间（结束日 &lt; 今天）既不再写入，也会顺手把这部分旧记录删掉。</p>
     */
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
        if (!canEditAll && !isMcPerson) {
            throw new IllegalArgumentException("当前账号不是 MC 人员，只能查看，不能提交或修改");
        }

        LocalDate today = LocalDate.now();
        List<PeriodCol> cols = normalizePeriods(periods, today);

        // 主键去重：同一 (提交人 + 机种 + 项目号 + 类型) 只保留最后一行，避免重复写入
        Map<String, Map<String, Object>> byKey = new LinkedHashMap<String, Map<String, Object>>();
        Map<String, String[]> keys = new LinkedHashMap<String, String[]>();
        int line = 0;
        int duplicated = 0;
        List<Integer> foreignLines = new ArrayList<Integer>();
        List<String> foreignRows = new ArrayList<String>();
        for (Map<String, Object> row : safeRows(rows)) {
            if (row == null) {
                continue;
            }
            line++;
            String modelName = stringOrEmpty(row.get("modelName"));
            String projectCode = stringOrEmpty(row.get("projectCode"));
            String materialType = stringOrEmpty(row.get("materialType"));
            if (modelName.isEmpty() && projectCode.isEmpty() && materialType.isEmpty()) {
                continue; // 空行（没填主键）直接跳过
            }
            String mc = stringOrEmpty(row.get("mc"));
            String owner = uid;
            if (canEditAll) {
                if (!mc.isEmpty()) {
                    owner = mc;
                }
            } else if (!mc.isEmpty() && !mc.equalsIgnoreCase(uid)) {
                // 逐行收集，最后一次性报出来，避免用户改一行试一次
                foreignLines.add(Integer.valueOf(line));
                foreignRows.add("第 " + line + " 行：" + mc
                        + " / " + modelName + " / " + projectCode + " / " + materialType);
                continue;
            }
            String bizKey = bizKey(modelName, projectCode, materialType);
            String fullKey = owner + "\u0001" + bizKey;
            if (byKey.containsKey(fullKey)) {
                duplicated++;
            }
            byKey.put(fullKey, row);
            keys.put(fullKey, new String[]{owner, modelName, projectCode, materialType});
        }
        if (byKey.isEmpty()) {
            throw new IllegalArgumentException("筛选后没有可提交的数据行（机种 / 项目号 / 类型 至少填一个）");
        }
        // MC 归属校验：有别人的数据就整批拒绝（不静默跳过，避免误覆盖别人）
        if (!foreignLines.isEmpty()) {
            StringBuilder msg = new StringBuilder();
            msg.append("有 ").append(foreignLines.size()).append(" 行的 MC 不是你本人（")
                    .append(uid).append("），不能提交：");
            for (int i = 0; i < foreignRows.size() && i < 10; i++) {
                msg.append("\n").append(foreignRows.get(i));
            }
            if (foreignRows.size() > 10) {
                msg.append("\n…还有 ").append(foreignRows.size() - 10).append(" 行");
            }
            msg.append("\n请只保留 MC = ").append(uid).append(" 的行后再提交。");
            throw new IllegalArgumentException(msg.toString());
        }

        // 版本号要先算：它要读库里已有的 VersionNo 来决定是否加修订号（.2/.3…）
        java.util.LinkedHashSet<String> submitOwners = new java.util.LinkedHashSet<String>();
        for (String[] key : keys.values()) {
            submitOwners.add(key[0]);
        }
        String versionNo = nextVersionNoFor("BN_DemandMaintain", submitOwners);

        // 再按主键删掉旧值，写新值：未提交的行不受影响
        deleteByKeys(new ArrayList<String[]>(keys.values()));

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

        java.util.Set<String> owners = new java.util.LinkedHashSet<String>();
        int saved = 0;
        int rowNo = 0;
        for (Map.Entry<String, Map<String, Object>> e : byKey.entrySet()) {
            Map<String, Object> row = e.getValue();
            String[] key = keys.get(e.getKey());
            String owner = key[0];
            owners.add(owner);
            rowNo++;
            Object qtyObj = row.get("qty");
            List<?> qty = qtyObj instanceof List ? (List<?>) qtyObj : new ArrayList<Object>();
            for (PeriodCol col : cols) {
                Object val = col.srcIndex < qty.size() ? qty.get(col.srcIndex) : null;
                if (stringOrEmpty(val).isEmpty()) {
                    continue;
                }
                Object[] args = new Object[DEMAND_COLUMNS.length + 7];
                for (int c = 0; c < DEMAND_COLUMNS.length; c++) {
                    // 版本号列统一写自动生成值
                    args[c] = "VersionNo".equals(DEMAND_COLUMNS[c][1])
                            ? versionNo
                            : blankToNull(row.get(DEMAND_COLUMNS[c][0]));
                }
                args[DEMAND_COLUMNS.length] = Integer.valueOf(col.year);
                args[DEMAND_COLUMNS.length + 1] = col.label;
                args[DEMAND_COLUMNS.length + 2] = Integer.valueOf(col.colNo);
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
        // 清理已过去区间的历史记录（本次提交涉及的人）
        int purged = 0;
        for (String owner : owners) {
            purged += purgePastPeriods(owner, today);
        }
        Map<String, Object> out = result("BN_DemandMaintain", saved);
        out.put("versionNo", versionNo);
        // 只保留本周版本：这些提交人名下其余行统一改写成当周版本号（不删数据）
        int stampedVersions = stampOtherVersions("BN_DemandMaintain", versionNo, owners);
        out.put("stampedVersions", Integer.valueOf(stampedVersions));
        out.put("duplicated", Integer.valueOf(duplicated));
        out.put("purged", Integer.valueOf(purged));
        out.put("periods", Integer.valueOf(cols.size()));
        return out;
    }

    /** 一个期间列（含它在请求 qty 数组里的下标，用于对齐）。 */
    private static final class PeriodCol {
        final int year;
        final String label;
        final int colNo;
        final int srcIndex;

        PeriodCol(int year, String label, int colNo, int srcIndex) {
            this.year = year;
            this.label = label;
            this.colNo = colNo;
            this.srcIndex = srcIndex;
        }
    }

    /**
     * 规范化期间列：剔除今天之前已经结束的区间，剩下的重新编号 1..n。
     * 前端没传时按当前时间生成。
     */
    private static List<PeriodCol> normalizePeriods(List<Map<String, Object>> periods, LocalDate today) {
        List<PeriodCol> out = new ArrayList<PeriodCol>();
        if (periods != null && !periods.isEmpty()) {
            int colNo = 1;
            for (int i = 0; i < periods.size(); i++) {
                Map<String, Object> p = periods.get(i);
                if (p == null) {
                    continue;
                }
                String label = stringOrEmpty(p.get("label"));
                if (label.isEmpty()) {
                    continue;
                }
                int year = intOf(p.get("year"));
                LocalDate end = periodEndDate(Integer.valueOf(year), label);
                if (end != null && end.isBefore(today)) {
                    continue; // 已经过去的时间列，不再写入
                }
                out.add(new PeriodCol(year, label, colNo++, i));
            }
        }
        if (out.isEmpty()) {
            int idx = 0;
            for (MpPeriodGenerator.Period p : MpPeriodGenerator.buildDefault()) {
                out.add(new PeriodCol(p.year, p.label, idx + 1, idx));
                idx++;
            }
        }
        return out;
    }

    /** 按 (提交人 + 机种 + 项目号 + 类型) 批量删除，分块避免参数超限。 */
    private int deleteByKeys(List<String[]> keys) {
        int deleted = 0;
        int chunk = 120;
        for (int from = 0; from < keys.size(); from += chunk) {
            int to = Math.min(from + chunk, keys.size());
            StringBuilder sql = new StringBuilder("DELETE FROM dbo.BN_DemandMaintain WHERE ");
            List<Object> args = new ArrayList<Object>();
            for (int i = from; i < to; i++) {
                String[] k = keys.get(i);
                if (i > from) {
                    sql.append(" OR ");
                }
                sql.append("(UploadUser=? AND ISNULL(LTRIM(RTRIM(ModelName)),'')=? "
                        + "AND ISNULL(LTRIM(RTRIM(ProjectCode)),'')=? "
                        + "AND ISNULL(LTRIM(RTRIM(MaterialType)),'')=?)");
                args.add(k[0]);
                args.add(k[1]);
                args.add(k[2]);
                args.add(k[3]);
            }
            deleted += jdbc.update(sql.toString(), args.toArray());
        }
        return deleted;
    }

    /** 删掉某人名下「结束日 &lt; 今天」的区间记录。 */
    private int purgePastPeriods(String owner, LocalDate today) {        if (owner == null || owner.trim().isEmpty() || !tableExists("BN_DemandMaintain")) {
            return 0;
        }
        List<Map<String, Object>> pairs = jdbc.queryForList(
                "SELECT DISTINCT PeriodYear, PeriodLabel FROM dbo.BN_DemandMaintain WHERE UploadUser=?", owner);
        List<Object> args = new ArrayList<Object>();
        StringBuilder where = new StringBuilder();
        for (Map<String, Object> p : pairs) {
            String label = stringOrEmpty(p.get("PeriodLabel"));
            if (label.isEmpty()) {
                continue;
            }
            int year = intOf(p.get("PeriodYear"));
            LocalDate end = periodEndDate(Integer.valueOf(year), label);
            if (end == null || !end.isBefore(today)) {
                continue;
            }
            if (where.length() > 0) {
                where.append(" OR ");
            }
            where.append("(ISNULL(PeriodYear,0)=? AND ISNULL(PeriodLabel,'')=?)");
            args.add(Integer.valueOf(year));
            args.add(label);
        }
        if (where.length() == 0) {
            return 0;
        }
        args.add(0, owner);
        return jdbc.update("DELETE FROM dbo.BN_DemandMaintain WHERE UploadUser=? AND (" + where + ")",
                args.toArray());
    }

    private static String bizKey(String modelName, String projectCode, String materialType) {
        return modelName + "\u0001" + projectCode + "\u0001" + materialType;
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
