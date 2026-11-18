package com.pva.proddemand;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 达成率（<97%）：与汇总页 Tab 同源。按版本日（周四）推出本版本规划周，看它的上一周实投 < 理论×97% 的行。 */
public final class PpAchievementQuery {

    public static final class Line {
        public final String pc;
        public final String projectName;
        public final String batchQty;
        public final String lineType;
        public final String processStage;
        public final LocalDate weekDate;
        public final BigDecimal planInput;
        public final BigDecimal realInput;

        Line(String pc, String projectName, String batchQty, String lineType, String processStage,
             LocalDate weekDate, BigDecimal planInput, BigDecimal realInput) {
            this.pc = pc;
            this.projectName = projectName;
            this.batchQty = batchQty;
            this.lineType = lineType;
            this.processStage = processStage;
            this.weekDate = weekDate;
            this.planInput = planInput;
            this.realInput = realInput;
        }

        public Map<String, Object> toGridRow() {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("PC", pc);
            row.put("ProjectName", projectName);
            row.put("BatchQty", batchQty);
            row.put("LineType", lineType);
            row.put("ProcessStage", processStage);
            row.put("WeekLabel", weekDate == null ? "" : weekDate.toString());
            row.put("PlanInput", planInput.stripTrailingZeros().toPlainString());
            row.put("RealInput", realInput.stripTrailingZeros().toPlainString());
            row.put("Rate", realInput.multiply(BigDecimal.valueOf(100))
                    .divide(planInput, 1, RoundingMode.HALF_UP).toPlainString() + "%");
            return row;
        }
    }

    private PpAchievementQuery() {
    }

    public static List<Line> load(JdbcTemplate jdbc, String uploadUser, String versionNo, String restrictPc) {
        if (jdbc == null || uploadUser == null || uploadUser.isEmpty() || versionNo == null || versionNo.isEmpty()) {
            return List.of();
        }
        // 达成率周（历史边界）= 版本周周一所在的 1/8/15/22 周锚点。
        // 例：202611W1 版本日 11.5 → 周一 11.2 → 11.1；202610W1 版本日 10.1 → 周一 9.28 → 9.22。
        LocalDate target = targetWeek(versionNo);
        if (target == null) {
            return List.of();
        }
        StringBuilder sql = new StringBuilder(
                "SELECT PC, ProjectName, BatchQty, LineType, ProcessStage, Item, PeriodDate, QtyValue FROM dbo.PP_ProdDetail "
                        + "WHERE UploadUser=? AND VersionNo=? AND PeriodKind='WEEK' AND PeriodDate=? "
                        + "AND ((LOWER(Item) LIKE N'%plan%' AND LOWER(Item) LIKE N'%input%' AND LOWER(Item) NOT LIKE N'%output%') "
                        + "OR (LOWER(Item) LIKE N'%real%' AND LOWER(Item) LIKE N'%input%' AND LOWER(Item) NOT LIKE N'%output%'))");
        List<Object> args = new ArrayList<>();
        args.add(uploadUser);
        args.add(versionNo);
        args.add(java.sql.Date.valueOf(target));
        appendPcFilter(sql, args, restrictPc);
        List<Map<String, Object>> raw = jdbc.queryForList(sql.toString(), args.toArray());
        Map<String, BigDecimal> plan = new LinkedHashMap<>();
        Map<String, BigDecimal> real = new LinkedHashMap<>();
        Map<String, Map<String, Object>> meta = new LinkedHashMap<>();
        for (Map<String, Object> r : raw) {
            String key = str(r.get("PC")) + "|" + str(r.get("ProjectName")) + "|" + str(r.get("BatchQty"))
                    + "|" + str(r.get("LineType")) + "|" + str(r.get("ProcessStage"));
            meta.putIfAbsent(key, r);
            String item = str(r.get("Item")).toLowerCase(Locale.ROOT);
            BigDecimal qty = toDecimal(r.get("QtyValue"));
            if (item.contains("real")) {
                real.merge(key, qty == null ? BigDecimal.ZERO : qty, BigDecimal::add);
            } else if (qty != null) {
                plan.merge(key, qty, BigDecimal::add);
            }
        }
        fillModulePlanTheory(jdbc, uploadUser, versionNo, target, plan, meta);
        List<Line> lines = new ArrayList<>();
        for (Map.Entry<String, Map<String, Object>> e : meta.entrySet()) {
            BigDecimal planQty = plan.get(e.getKey());
            if (!PpAchievementSheet.include(planQty, real.get(e.getKey()))) {
                continue;
            }
            BigDecimal realQty = real.get(e.getKey());
            if (realQty == null) {
                realQty = BigDecimal.ZERO;
            }
            Map<String, Object> src = e.getValue();
            lines.add(new Line(
                    str(src.get("PC")),
                    str(src.get("ProjectName")),
                    PpFactoryField.excelText(src.get("BatchQty")),
                    str(src.get("LineType")),
                    str(src.get("ProcessStage")),
                    target,
                    planQty,
                    realQty));
        }
        lines.sort(java.util.Comparator
                .comparing((Line l) -> l.pc)
                .thenComparing(l -> l.projectName));
        return lines;
    }

    /**
     * Module 的 Plan Input 在库里没有行（导出表里是公式：光学 Plan Output × 良率，按厂区/周期推）。
     * 与导出/较上一版同源的 {@link PpModulePlanInputCalc} 补理论值；库里有手填的组不覆盖。
     */
    private static void fillModulePlanTheory(JdbcTemplate jdbc, String uploadUser, String versionNo, LocalDate target,
                                             Map<String, BigDecimal> plan, Map<String, Map<String, Object>> meta) {
        Map<String, Map<String, Object>> theoryMeta = new LinkedHashMap<>();
        Map<String, Map<String, BigDecimal>> theoryPeriods = new LinkedHashMap<>();
        PpModulePlanInputCalc.fill(jdbc, uploadUser, versionNo, theoryMeta, theoryPeriods,
                target, target.plusDays(1));
        String weekKey = "W" + target;
        for (Map.Entry<String, Map<String, BigDecimal>> e : theoryPeriods.entrySet()) {
            BigDecimal theory = e.getValue().get(weekKey);
            if (theory == null) {
                continue;
            }
            Map<String, Object> raw = theoryMeta.get(e.getKey());
            if (raw == null) {
                continue;
            }
            String stage = str(raw.get("ProcessStage")).toLowerCase(Locale.ROOT);
            String item = str(raw.get("Item")).toLowerCase(Locale.ROOT);
            if (!stage.contains("mod") && !str(raw.get("ProcessStage")).contains("Module")) {
                continue;
            }
            if (!item.contains("plan")) {
                continue;
            }
            String key = groupKey(raw.get("PC"), raw.get("ProjectName"), raw.get("BatchQty"),
                    raw.get("LineType"), raw.get("ProcessStage"));
            if (plan.containsKey(key)) {
                continue;
            }
            plan.put(key, theory);
            meta.putIfAbsent(key, raw);
        }
    }

    private static String groupKey(Object pc, Object project, Object batch, Object line, Object stage) {
        return str(pc) + "|" + str(project) + "|" + str(batch) + "|" + str(line) + "|" + str(stage);
    }

    /** 周锚点（1/8/15/22 号）：该日期所在周的锚点。 */
    static LocalDate weekAnchorOf(LocalDate day) {
        if (day == null) {
            return null;
        }
        int dom = day.getDayOfMonth();
        int anchorDom = dom >= 23 ? 22 : dom >= 15 ? 15 : dom >= 8 ? 8 : 1;
        return day.withDayOfMonth(anchorDom);
    }

    /** 达成率周（历史边界）：版本周周一（版本周四-3 天）所在的 1/8/15/22 周锚点。 */
    public static LocalDate targetWeek(String versionNo) {
        LocalDate versionDay = PpUploadVersion.weekPeriodStart(versionNo);
        if (versionDay == null) {
            return null;
        }
        // 例：202611W1 版本日 11.5 → 周一 11.2 → 11.1；202611W2 11.12 → 11.9 → 11.8；
        //     202610W1 10.1 → 9.28 → 9.22；202610W5 10.29 → 10.26 → 10.22。
        return weekAnchorOf(versionDay.minusDays(3));
    }

    /**
     * 版本相对历史周：≤ 该版本上传周周一所在周锚点（含）。
     * 例：上传 202611W2（本周四 11.12）时 11.8 及之前都是历史；上传 202611W1 时 11.1 及之前是历史。
     */
    public static boolean isHistoricalForVersion(LocalDate weekDate, String versionNo) {
        if (weekDate == null) {
            return false;
        }
        LocalDate boundary = targetWeek(versionNo);
        if (boundary == null) {
            return PpWeekWindow.isHistoricalWeek(weekDate);
        }
        return !weekDate.isAfter(boundary);
    }

    /** 上一周锚点：当前周锚点前一个 1/8/15/22 格（跨月正确回退）。 */
    static LocalDate previousWeekAnchor(LocalDate day) {
        LocalDate current = weekAnchorOf(day);
        if (current == null) {
            return null;
        }
        return weekAnchorOf(current.minusDays(1));
    }

    private static void appendPcFilter(StringBuilder sql, List<Object> args, String restrictPc) {
        if (restrictPc == null) {
            return;
        }
        if (restrictPc.isEmpty()) {
            sql.append(" AND 1=0");
            return;
        }
        sql.append(" AND ").append(PpPlanScope.PC_MATCH_SQL);
        PpPlanScope.addPcMatchArgs(args, restrictPc);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static BigDecimal toDecimal(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof BigDecimal) {
            return (BigDecimal) o;
        }
        if (o instanceof Number) {
            return BigDecimal.valueOf(((Number) o).doubleValue());
        }
        String t = String.valueOf(o).trim().replace("%", "").replace(",", "");
        if (t.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(t);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static LocalDate toDate(Object o) {
        if (o instanceof java.sql.Date) {
            return ((java.sql.Date) o).toLocalDate();
        }
        if (o instanceof java.util.Date) {
            return new java.sql.Date(((java.util.Date) o).getTime()).toLocalDate();
        }
        if (o == null) {
            return null;
        }
        try {
            return LocalDate.parse(String.valueOf(o).trim());
        } catch (RuntimeException ex) {
            return null;
        }
    }
}
