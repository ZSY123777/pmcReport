package com.pva.proddemand;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Locale;
import java.util.TreeSet;

/** 投产明细差异对比：现版 vs 上一版，按 PC+项目+Item+线别/制程 等业务键对齐行，仅输出周数量有变动的行。 */
public class PpProdDetailDiff {

    /** 固定：差值 = 现版 − 上一版（正值增、负值减）。 */
    public static final String DIFF_RULE = "只对比 Plan Input。差值 = 现版 − 上一版（正值标绿，负值标红）";

    private static final String PLAN_INPUT_SQL =
            " AND LOWER(Item) LIKE N'%plan%' AND LOWER(Item) LIKE N'%input%' "
                    + "AND LOWER(Item) NOT LIKE N'%output%' ";

    private final JdbcTemplate jdbc;

    public PpProdDetailDiff(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** 导出对比 sheet：每行只展开该行现/上版出现的周列，避免整库周历上百列拖慢 POI。 */
    public enum WeekColumns {
        CALENDAR,
        ROW_WEEKS
    }

    public Map<String, Object> compute(String user, String curVersion, String compareVersion) {
        return compute(user, curVersion, compareVersion, null, WeekColumns.CALENDAR);
    }

    public Map<String, Object> compute(String user, String curVersion, String compareVersion, String restrictPc) {
        return compute(user, curVersion, compareVersion, restrictPc, WeekColumns.CALENDAR);
    }

    /** 导出 Excel 对比摘要（不算全量 diff 行，避免拖慢导出）。 */
    public static Map<String, Object> exportSummary(String curVersion, String compareVersion) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("currentVersion", curVersion);
        out.put("compareVersion", compareVersion);
        out.put("totalChanged", "—");
        out.put("totalNet", BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP));
        if (compareVersion == null || compareVersion.isEmpty()) {
            out.put("expectedCompareVersion", PpVersionCompare.expectedPrevious(curVersion));
            out.put("message", "库内暂无可对比的上一版投产明细（已尝试推算周次及最近已上传版本）");
        }
        return out;
    }

    public Map<String, Object> compute(String user, String curVersion, String compareVersion, String restrictPc,
                                       WeekColumns weekColumns) {
        return compute(user, curVersion, compareVersion, restrictPc, weekColumns, null);
    }

    public Map<String, Object> compute(String user, String curVersion, String compareVersion, String restrictPc,
                                       WeekColumns weekColumns, LocalDate minWeekInclusive) {
        return compute(user, curVersion, compareVersion, restrictPc, weekColumns, minWeekInclusive, null);
    }

    public Map<String, Object> compute(String user, String curVersion, String compareVersion, String restrictPc,
                                       WeekColumns weekColumns, LocalDate minWeekInclusive,
                                       LocalDate maxWeekInclusive) {
        Map<String, Object> empty = emptyResult(curVersion, compareVersion);
        if (minWeekInclusive != null) {
            empty.put("minWeekStart", minWeekInclusive.toString());
        }
        if (compareVersion == null || compareVersion.isEmpty()) {
            String expect = PpVersionCompare.expectedPrevious(curVersion);
            empty.put("expectedCompareVersion", expect);
            empty.put("message", "库内暂无可对比的上一版投产明细（已尝试推算周次及最近已上传版本）");
            return empty;
        }

        Map<String, Map<String, Object>> curMeta = new HashMap<>();
        Map<String, Map<String, BigDecimal>> curPeriods = new HashMap<>();
        Map<String, Map<String, Object>> prevMeta = new HashMap<>();
        Map<String, Map<String, BigDecimal>> prevPeriods = new HashMap<>();
        loadVersion(user, curVersion, curMeta, curPeriods, restrictPc);
        String compareUploadUser = resolveUploadUserForVersion(compareVersion, user);
        loadVersion(compareUploadUser, compareVersion, prevMeta, prevPeriods, restrictPc);

        WeekColumns cols = weekColumns == null ? WeekColumns.CALENDAR : weekColumns;
        List<LocalDate> allWeekOrder = cols == WeekColumns.CALENDAR
                ? new ArrayList<>(loadAllWeekDates(user, curVersion, compareUploadUser, compareVersion, restrictPc))
                : new ArrayList<>();
        if (minWeekInclusive != null) {
            allWeekOrder.removeIf(d -> d.isBefore(minWeekInclusive));
        }
        if (maxWeekInclusive != null) {
            allWeekOrder.removeIf(d -> d.isAfter(maxWeekInclusive));
        }

        TreeSet<String> allKeys = new TreeSet<>();
        allKeys.addAll(curMeta.keySet());
        allKeys.addAll(prevMeta.keySet());
        allKeys.addAll(curPeriods.keySet());
        allKeys.addAll(prevPeriods.keySet());

        Set<LocalDate> changedWeeks = new LinkedHashSet<>();
        List<Map<String, Object>> diffRows = new ArrayList<>();
        int totalChanged = 0;
        BigDecimal totalNet = BigDecimal.ZERO;

        for (String key : allKeys) {
            Map<String, Object> curM = curMeta.get(key);
            Map<String, Object> prevM = prevMeta.get(key);
            Map<String, Object> metaPick = curM != null ? curM : prevM;
            if (metaPick == null) {
                continue;
            }
            if (!PpPlanScope.pcMatches(restrictPc, metaPick.get("PC"))) {
                continue;
            }
            Map<String, BigDecimal> curP = curPeriods.getOrDefault(key, Map.of());
            Map<String, BigDecimal> prevP = prevPeriods.getOrDefault(key, Map.of());

            boolean hasDiff = false;
            BigDecimal netDiff = BigDecimal.ZERO;
            Map<String, Map<String, BigDecimal>> weekCells = new LinkedHashMap<>();

            TreeSet<LocalDate> rowWeeks = new TreeSet<>();
            for (String wk : curP.keySet()) {
                rowWeeks.add(LocalDate.parse(wk.substring(1)));
            }
            for (String wk : prevP.keySet()) {
                rowWeeks.add(LocalDate.parse(wk.substring(1)));
            }

            for (LocalDate w : rowWeeks) {
                if (minWeekInclusive != null && w.isBefore(minWeekInclusive)) {
                    continue;
                }
                if (maxWeekInclusive != null && w.isAfter(maxWeekInclusive)) {
                    continue;
                }
                String wk = "W" + w;
                BigDecimal c = curP.get(wk);
                BigDecimal p = prevP.get(wk);
                BigDecimal d = (c == null ? BigDecimal.ZERO : c).subtract(p == null ? BigDecimal.ZERO : p);
                if (d.compareTo(BigDecimal.ZERO) == 0) {
                    continue;
                }
                hasDiff = true;
                netDiff = netDiff.add(d);
                changedWeeks.add(w);
                Map<String, BigDecimal> cell = new LinkedHashMap<>();
                cell.put("prev", scale(p));
                cell.put("cur", scale(c));
                cell.put("diff", scale(d));
                weekCells.put(wk, cell);
            }

            if (!hasDiff) {
                continue;
            }
            Iterable<LocalDate> padWeeks = cols == WeekColumns.CALENDAR ? allWeekOrder : rowWeeks;
            for (LocalDate w : padWeeks) {
                if (minWeekInclusive != null && w.isBefore(minWeekInclusive)) {
                    continue;
                }
                if (maxWeekInclusive != null && w.isAfter(maxWeekInclusive)) {
                    continue;
                }
                String wk = "W" + w;
                if (weekCells.containsKey(wk)) {
                    continue;
                }
                BigDecimal c = curP.get(wk);
                BigDecimal p = prevP.get(wk);
                Map<String, BigDecimal> cell = new LinkedHashMap<>();
                cell.put("prev", scale(p));
                cell.put("cur", scale(c));
                cell.put("diff", scale((c == null ? BigDecimal.ZERO : c).subtract(p == null ? BigDecimal.ZERO : p)));
                weekCells.put(wk, cell);
            }
            totalChanged++;
            totalNet = totalNet.add(netDiff);

            Map<String, Object> row = new LinkedHashMap<>();
            row.put("key", key);
            row.put("rowNo", metaPick.get("RowNo"));
            row.put("meta", PpProdDetailDiffMeta.snapshot(metaPick));
            row.put("netDiff", netDiff.setScale(4, RoundingMode.HALF_UP));
            row.put("weekCells", weekCells);
            diffRows.add(row);
        }

        diffRows.sort((a, b) -> Integer.compare(rowNoOf(a), rowNoOf(b)));
        PpProdDetailDiffMeta.fillDownProjectMeta(diffRows);

        List<LocalDate> weekOrder;
        if (cols == WeekColumns.CALENDAR) {
            weekOrder = allWeekOrder.isEmpty() ? new ArrayList<>(changedWeeks) : allWeekOrder;
            if (weekOrder.isEmpty()) {
                weekOrder = new ArrayList<>(changedWeeks);
                weekOrder.sort(LocalDate::compareTo);
            }
        } else {
            TreeSet<LocalDate> exportWeeks = new TreeSet<>(changedWeeks);
            for (Map<String, Object> row : diffRows) {
                @SuppressWarnings("unchecked")
                Map<String, Map<String, BigDecimal>> wc =
                        (Map<String, Map<String, BigDecimal>>) row.get("weekCells");
                if (wc == null) {
                    continue;
                }
                for (String wk : wc.keySet()) {
                    if (wk != null && wk.startsWith("W")) {
                        exportWeeks.add(LocalDate.parse(wk.substring(1)));
                    }
                }
            }
            weekOrder = new ArrayList<>(exportWeeks);
        }
        List<String> weekKeys = new ArrayList<>();
        List<String> weekLabels = new ArrayList<>();
        if (minWeekInclusive != null) {
            weekOrder.removeIf(d -> d.isBefore(minWeekInclusive));
        }
        if (maxWeekInclusive != null) {
            weekOrder.removeIf(d -> d.isAfter(maxWeekInclusive));
        }
        for (LocalDate w : weekOrder) {
            weekKeys.add("W" + w);
            weekLabels.add(PpPeriodHeader.formatWeekLabel(w));
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("currentVersion", curVersion);
        if (minWeekInclusive != null) {
            out.put("minWeekStart", minWeekInclusive.toString());
        }
        out.put("compareVersion", compareVersion);
        out.put("expectedCompareVersion", PpVersionCompare.expectedPrevious(curVersion));
        out.put("diffRule", DIFF_RULE);
        out.put("totalChanged", totalChanged);
        out.put("totalNet", totalNet.setScale(4, RoundingMode.HALF_UP));
        out.put("weekKeys", weekKeys);
        out.put("weeks", weekLabels);
        out.put("rows", diffRows);
        return out;
    }

    /** 两版投产明细出现的全部周列（导出对比 sheet 全列展示）。 */
    private List<LocalDate> loadAllWeekDates(String curUser, String curVersion, String compareUser,
                                             String compareVersion, String restrictPc) {
        TreeSet<LocalDate> weeks = new TreeSet<>();
        addWeekDatesForVersion(weeks, curUser, curVersion, restrictPc);
        addWeekDatesForVersion(weeks, compareUser, compareVersion, restrictPc);
        return new ArrayList<>(weeks);
    }

    private void addWeekDatesForVersion(TreeSet<LocalDate> weeks, String user, String ver, String restrictPc) {
        if (ver == null || ver.isEmpty() || user == null || user.isEmpty()) {
            return;
        }
        List<Object> args = new ArrayList<>();
        args.add(user);
        args.add(ver);
        addPcArg(args, restrictPc);
        List<java.sql.Date> dates = jdbc.queryForList(
                "SELECT DISTINCT PeriodDate FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? "
                        + "AND PeriodKind='WEEK' AND PeriodDate IS NOT NULL " + pcFilterSql(restrictPc)
                        + " ORDER BY PeriodDate",
                java.sql.Date.class, args.toArray());
        for (java.sql.Date d : dates) {
            if (d != null) {
                weeks.add(d.toLocalDate());
            }
        }
    }

    private String resolveUploadUserForVersion(String versionNo, String fallbackUser) {
        String u = PpPlanScope.uploadUserForVersion(jdbc, versionNo);
        if (u != null && !u.isEmpty()) {
            return u;
        }
        return fallbackUser;
    }

    private void loadVersion(String user, String version,
                             Map<String, Map<String, Object>> meta,
                             Map<String, Map<String, BigDecimal>> periods,
                             String restrictPc) {
        String pcSql = pcFilterSql(restrictPc);
        List<Object> metaArgs = new ArrayList<>();
        metaArgs.add(user);
        metaArgs.add(version);
        addPcArg(metaArgs, restrictPc);
        List<Map<String, Object>> metaRows = jdbc.queryForList(
                "SELECT RowNo, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, "
                        + "ProcessStage, ProcessSub, PriorityLevel, Item FROM ("
                        + " SELECT RowNo, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, "
                        + "ProcessStage, ProcessSub, PriorityLevel, Item, "
                        + "ROW_NUMBER() OVER (PARTITION BY "
                        + "LTRIM(RTRIM(ISNULL(PC, N''))), "
                        + "LTRIM(RTRIM(ISNULL(ProductFamily, N''))), "
                        + "LTRIM(RTRIM(ISNULL(PM, N''))), "
                        + "LTRIM(RTRIM(ISNULL(ProjectName, N''))), "
                        + "LTRIM(RTRIM(ISNULL(ProjectCode, N''))), "
                        + "LTRIM(RTRIM(ISNULL(CONVERT(NVARCHAR(40), BatchQty), N''))), "
                        + "LTRIM(RTRIM(ISNULL(LineType, N''))), "
                        + "LTRIM(RTRIM(ISNULL(ProcessStage, N''))), "
                        + "LTRIM(RTRIM(Item)) "
                        + "ORDER BY RowNo) AS rn "
                        + "FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? AND PeriodKind='WEEK' "
                        + PLAN_INPUT_SQL
                        + pcSql
                        + ") t WHERE rn=1",
                metaArgs.toArray());
        for (Map<String, Object> r : metaRows) {
            meta.put(keyOf(r), r);
        }
        fillPriority(meta, user, version, restrictPc);

        List<Object> qtyArgs = new ArrayList<>();
        qtyArgs.add(user);
        qtyArgs.add(version);
        addPcArg(qtyArgs, restrictPc);
        List<Map<String, Object>> qtyRows = jdbc.queryForList(
                "SELECT PC, ProductFamily, PM, ProjectCode, ProjectName, Item, LineType, ProcessStage, ProcessSub, "
                        + "PriorityLevel, BatchQty, PeriodDate, QtyValue "
                        + "FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? AND PeriodKind='WEEK' "
                        + "AND QtyValue IS NOT NULL AND PeriodDate IS NOT NULL " + PLAN_INPUT_SQL + pcSql,
                qtyArgs.toArray());
        for (Map<String, Object> r : qtyRows) {
            String key = keyOf(r);
            LocalDate d = toDate(r.get("PeriodDate"));
            BigDecimal qty = dec(r.get("QtyValue"));
            if (d == null || qty == null) {
                continue;
            }
            Map<String, BigDecimal> weekMap = periods.computeIfAbsent(key, k -> new HashMap<>());
            String wk = "W" + d;
            weekMap.merge(wk, qty, BigDecimal::add);
        }
    }

    private static int rowNoOf(Map<String, Object> row) {
        Object n = row.get("rowNo");
        if (n instanceof Number) {
            return ((Number) n).intValue();
        }
        return 0;
    }

    private static Map<String, Object> emptyResult(String curVersion, String compareVersion) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("currentVersion", curVersion);
        out.put("compareVersion", compareVersion);
        out.put("totalChanged", 0);
        out.put("totalNet", BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP));
        out.put("weekKeys", List.of());
        out.put("weeks", List.of());
        out.put("rows", List.of());
        out.put("diffRule", DIFF_RULE);
        return out;
    }

    private static BigDecimal scale(BigDecimal v) {
        if (v == null) {
            return BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP);
        }
        return v.setScale(4, RoundingMode.HALF_UP);
    }

    /** 优先级以同一厂区、线别、制程上有值的那一行为准，不拿别的 Item 或别的项目去填。 */
    private void fillPriority(Map<String, Map<String, Object>> meta, String user, String version, String restrictPc) {
        if (meta.isEmpty()) {
            return;
        }
        List<Object> args = new ArrayList<>();
        args.add(user);
        args.add(version);
        addPcArg(args, restrictPc);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT PC, ProjectCode, ProjectName, LineType, ProcessStage, BatchQty, PriorityLevel FROM ("
                        + " SELECT PC, ProjectCode, ProjectName, LineType, ProcessStage, BatchQty, PriorityLevel, "
                        + "ROW_NUMBER() OVER (PARTITION BY "
                        + "LTRIM(RTRIM(ISNULL(PC, N''))), "
                        + "COALESCE(NULLIF(LTRIM(RTRIM(ProjectCode)), N''), LTRIM(RTRIM(ProjectName))), "
                        + "LTRIM(RTRIM(ISNULL(LineType, N''))), "
                        + "LTRIM(RTRIM(ISNULL(ProcessStage, N''))), "
                        + "LTRIM(RTRIM(ISNULL(CONVERT(NVARCHAR(40), BatchQty), N''))) "
                        + "ORDER BY CASE WHEN NULLIF(LTRIM(RTRIM(ISNULL(PriorityLevel, N''))), N'') IS NULL THEN 1 ELSE 0 END, "
                        + "RowNo) AS rn "
                        + "FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? " + pcFilterSql(restrictPc)
                        + ") t WHERE rn=1 AND NULLIF(LTRIM(RTRIM(ISNULL(PriorityLevel, N''))), N'') IS NOT NULL",
                args.toArray());
        Map<String, String> byTrio = new HashMap<>();
        for (Map<String, Object> r : rows) {
            byTrio.put(priorityTrio(r), str(r.get("PriorityLevel")));
        }
        for (Map<String, Object> row : meta.values()) {
            if (!str(row.get("PriorityLevel")).isEmpty()) {
                continue;
            }
            String p = byTrio.get(priorityTrio(row));
            if (p != null && !p.isEmpty()) {
                row.put("PriorityLevel", p);
            }
        }
    }

    private static String priorityTrio(Map<String, Object> r) {
        String code = str(r.get("ProjectCode"));
        String project = code.isEmpty() ? str(r.get("ProjectName")) : code;
        return String.join("\u0001",
                normKey(str(r.get("PC"))),
                normKey(project),
                normKey(str(r.get("LineType"))),
                normKey(str(r.get("ProcessStage"))),
                normKey(str(r.get("BatchQty"))));
    }

    /** 跨版本对齐：与 PC 回导相同的 8 固定字段 + Item。 */
    private static String keyOf(Map<String, Object> r) {
        return PpDetailLineKey.of(r);
    }

    private static String normKey(String s) {
        if (s == null) {
            return "";
        }
        return s.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static BigDecimal dec(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof BigDecimal) {
            return (BigDecimal) o;
        }
        if (o instanceof Number) {
            return BigDecimal.valueOf(((Number) o).doubleValue());
        }
        try {
            return new BigDecimal(str(o));
        } catch (Exception e) {
            return null;
        }
    }

    private static String pcFilterSql(String restrictPc) {
        if (restrictPc == null) {
            return "";
        }
        if (restrictPc.isEmpty()) {
            return " AND 1=0 ";
        }
        return " AND " + PpPlanScope.PC_MATCH_SQL + " ";
    }

    private static void addPcArg(List<Object> args, String restrictPc) {
        if (restrictPc != null && !restrictPc.isEmpty()) {
            PpPlanScope.addPcMatchArgs(args, restrictPc);
        }
    }

    static LocalDate toDate(Object o) {
        if (o instanceof Date) {
            return ((Date) o).toLocalDate();
        }
        if (o instanceof java.util.Date) {
            return ((java.util.Date) o).toInstant()
                    .atZone(java.time.ZoneId.systemDefault()).toLocalDate();
        }
        return null;
    }
}
