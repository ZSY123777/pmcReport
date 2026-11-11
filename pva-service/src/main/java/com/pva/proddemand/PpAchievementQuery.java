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
        // 达成率周 = 版本日的下一周锚点（本版本规划周）的前一格。
        // 例：202611W1 版本日 11.5 → 规划周 11.8 → 达成率看 11.1；202611W2 版本日 11.12 → 规划周 11.15 → 看 11.8。
        // 之前用 editableFrom 算周四日期（如 10-29），与 PeriodDate 的 1/8/15/22 网格永远对不上，结果恒为空。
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

    /** 下一周锚点：该日期之后（不含当天）的第一个 1/8/15/22 格。 */
    static LocalDate nextWeekAnchor(LocalDate day) {
        if (day == null) {
            return null;
        }
        for (int dom : new int[]{1, 8, 15, 22}) {
            LocalDate cand = day.withDayOfMonth(dom);
            if (cand.isAfter(day)) {
                return cand;
            }
        }
        return day.plusMonths(1).withDayOfMonth(1);
    }

    /** 达成率周：版本日 → 本版本规划周（版本日后第一个周锚点）→ 它的前一格。 */
    public static LocalDate targetWeek(String versionNo) {
        LocalDate versionDay = PpUploadVersion.weekPeriodStart(versionNo);
        if (versionDay == null) {
            return null;
        }
        LocalDate versionWeek = nextWeekAnchor(versionDay);
        return weekAnchorOf(versionWeek.minusDays(1));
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
