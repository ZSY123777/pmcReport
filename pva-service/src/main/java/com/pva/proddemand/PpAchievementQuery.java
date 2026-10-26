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

/** 达成率：与汇总页 Sheet 一致，只查本版本、版本周上一周的 Plan/Real Input。 */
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
        LocalDate versionDay = PpUploadVersion.weekPeriodStart(versionNo);
        if (versionDay == null) {
            versionDay = PpWeekWindow.today();
        }
        LocalDate target = PpWeekWindow.editableFrom(versionDay);
        if (target == null) {
            return List.of();
        }
        StringBuilder sql = new StringBuilder(
                "SELECT PC, ProjectName, BatchQty, LineType, ProcessStage, Item, QtyValue FROM dbo.PP_ProdDetail "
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
        return lines;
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
}
