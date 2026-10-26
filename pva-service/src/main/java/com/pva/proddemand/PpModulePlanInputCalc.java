package com.pva.proddemand;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

/**
 * Module 的 Plan Input：库里有数视为手改，直接参与对比。
 * 没有数则按光学 Plan Output 和制程周期算出来，再和上一版（手改或同样算出的数）比较。
 */
final class PpModulePlanInputCalc {

    private PpModulePlanInputCalc() {
    }

    static void fill(JdbcTemplate jdbc, String user, String version,
                     Map<String, Map<String, Object>> meta,
                     Map<String, Map<String, BigDecimal>> periods,
                     LocalDate from, LocalDate to) {
        if (jdbc == null || user == null || version == null || from == null || to == null || !from.isBefore(to)) {
            return;
        }
        LocalDate loadFrom = from.minusDays(140);
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, ProcessStage, "
                        + "ProcessSub, Item, PeriodDate, QtyValue FROM dbo.PP_ProdDetail "
                        + "WHERE UploadUser=? AND VersionNo=? AND PeriodKind='WEEK' AND PeriodDate>=? AND PeriodDate<? "
                        + "AND ((LOWER(Item) LIKE N'%plan%' AND (LOWER(Item) LIKE N'%input%' OR LOWER(Item) LIKE N'%output%')) "
                        + "OR (LOWER(Item) LIKE N'%real%' AND LOWER(Item) LIKE N'%input%'))",
                user, version, java.sql.Date.valueOf(loadFrom), java.sql.Date.valueOf(to));
        if (rows.isEmpty()) {
            return;
        }
        Map<String, BigDecimal> yields = loadYields(jdbc, user, version, loadFrom, to);
        LocalDate versionDay = PpUploadVersion.weekPeriodStart(version);
        if (versionDay == null) {
            versionDay = PpWeekWindow.today();
        }
        Map<String, Line> lines = new LinkedHashMap<>();
        TreeSet<LocalDate> dates = new TreeSet<>();
        for (Map<String, Object> r : rows) {
            LocalDate day = PpProdDetailDiff.toDate(r.get("PeriodDate"));
            if (day != null) {
                dates.add(day);
            }
            String key = PpDetailLineKey.of(r);
            Line line = lines.computeIfAbsent(key, k -> Line.from(r));
            if (day != null && r.get("QtyValue") != null) {
                line.manual.put(day, dec(r.get("QtyValue")));
            }
            if (line.cycle == null) {
                line.cycle = cycleOf(r.get("ProcessSub"));
            }
        }
        List<LocalDate> ordered = new ArrayList<>(dates);
        Map<String, List<Line>> buckets = new LinkedHashMap<>();
        for (Line line : lines.values()) {
            buckets.computeIfAbsent(line.projectLine, k -> new ArrayList<>()).add(line);
        }
        for (List<Line> list : buckets.values()) {
            fillBucket(list, ordered, yields, versionDay, from, to, meta, periods);
        }
    }

    private static void fillBucket(List<Line> list, List<LocalDate> ordered, Map<String, BigDecimal> yields,
                                   LocalDate versionDay, LocalDate from, LocalDate to,
                                   Map<String, Map<String, Object>> meta,
                                   Map<String, Map<String, BigDecimal>> periods) {
        List<Line> modules = new ArrayList<>();
        Line opticalPo = null;
        for (Line line : list) {
            if ("MOD".equals(line.process) && "PI".equals(line.item)) {
                modules.add(line);
            } else if ("OPT".equals(line.process) && "PO".equals(line.item) && baseline(line.factory)) {
                opticalPo = line;
            }
        }
        if (opticalPo == null || modules.isEmpty() || modules.size() > 2) {
            return;
        }
        Map<LocalDate, BigDecimal> optical = planOutput(opticalPo, sibling(list, opticalPo, "PI"),
                sibling(list, opticalPo, "RI"), ordered, yields, versionDay);
        Line base = null;
        for (Line mod : modules) {
            if (baseline(mod.factory)) {
                base = mod;
            }
        }
        for (LocalDate day : ordered) {
            if (day.isBefore(from) || !day.isBefore(to)) {
                continue;
            }
            if (modules.size() == 1) {
                putFormula(modules.get(0), day,
                        oneFactory(modules.get(0), opticalPo, optical, ordered, list, day), meta, periods);
            } else if (base != null) {
                Line other = modules.get(0) == base ? modules.get(1) : modules.get(0);
                boolean baseManual = base.manual.containsKey(day);
                boolean otherManual = other.manual.containsKey(day);
                if (!baseManual && !otherManual && sameFactory(base.factory, opticalPo.factory)) {
                    putFormula(base, day, optical.get(day), meta, periods);
                }
                if (!other.manual.containsKey(day) && (baseManual || periodsHas(periods, base, day))) {
                    BigDecimal opticalQty = sameFactory(other.factory, opticalPo.factory)
                            ? optical.get(day)
                            : optical.get(shift(ordered, day, cycle(other, list)));
                    BigDecimal baseQty = valueOf(base, day, periods);
                    if (opticalQty != null && baseQty != null) {
                        putFormula(other, day, opticalQty.subtract(baseQty), meta, periods);
                    }
                }
            }
        }
    }

    private static BigDecimal oneFactory(Line mod, Line opticalPo, Map<LocalDate, BigDecimal> optical,
                                        List<LocalDate> ordered, List<Line> list, LocalDate day) {
        if (sameFactory(mod.factory, opticalPo.factory)) {
            return optical.get(day);
        }
        return optical.get(shift(ordered, day, cycle(mod, list)));
    }

    private static void putFormula(Line line, LocalDate day, BigDecimal value,
                                   Map<String, Map<String, Object>> meta,
                                   Map<String, Map<String, BigDecimal>> periods) {
        if (line == null || day == null || value == null || line.manual.containsKey(day)) {
            return;
        }
        String key = line.key;
        meta.putIfAbsent(key, line.raw);
        periods.computeIfAbsent(key, k -> new HashMap<>()).putIfAbsent("W" + day, value);
    }

    private static boolean periodsHas(Map<String, Map<String, BigDecimal>> periods, Line line, LocalDate day) {
        Map<String, BigDecimal> map = periods.get(line.key);
        return line.manual.containsKey(day) || (map != null && map.containsKey("W" + day));
    }

    private static BigDecimal valueOf(Line line, LocalDate day, Map<String, Map<String, BigDecimal>> periods) {
        if (line.manual.containsKey(day)) {
            return line.manual.get(day);
        }
        Map<String, BigDecimal> map = periods.get(line.key);
        return map == null ? null : map.get("W" + day);
    }

    private static Map<LocalDate, BigDecimal> planOutput(Line po, Line pi, Line ri, List<LocalDate> ordered,
                                                        Map<String, BigDecimal> yields, LocalDate versionDay) {
        Map<LocalDate, BigDecimal> out = new HashMap<>();
        if (po == null) {
            return out;
        }
        int cycle = po.cycle == null ? 0 : po.cycle;
        for (int i = 0; i < ordered.size(); i++) {
            LocalDate day = ordered.get(i);
            if (po.manual.containsKey(day)) {
                out.put(day, po.manual.get(day));
                continue;
            }
            int src = i + cycle;
            if (src < 0 || src >= ordered.size()) {
                continue;
            }
            LocalDate shifted = ordered.get(src);
            if (!shifted.isAfter(versionDay)) {
                if (ri != null && ri.manual.containsKey(shifted)) {
                    out.put(day, ri.manual.get(shifted));
                }
            } else if (pi != null && pi.manual.containsKey(shifted)) {
                BigDecimal y = yieldAt(yields, po, shifted);
                if (y != null) {
                    out.put(day, pi.manual.get(shifted).multiply(y));
                }
            }
        }
        return out;
    }

    private static Line sibling(List<Line> list, Line po, String item) {
        for (Line line : list) {
            if (item.equals(line.item) && po.process.equals(line.process) && sameFactory(po.factory, line.factory)) {
                return line;
            }
        }
        return null;
    }

    private static int cycle(Line mod, List<Line> list) {
        for (Line line : list) {
            if ("MOD".equals(line.process) && "PO".equals(line.item) && sameFactory(mod.factory, line.factory)
                    && line.cycle != null) {
                return line.cycle;
            }
        }
        return mod.cycle == null ? 0 : mod.cycle;
    }

    private static LocalDate shift(List<LocalDate> ordered, LocalDate day, int cycle) {
        int i = ordered.indexOf(day);
        if (i < 0) {
            return null;
        }
        int j = i + cycle;
        if (j < 0 || j >= ordered.size()) {
            return null;
        }
        return ordered.get(j);
    }

    static Map<String, BigDecimal> yields(JdbcTemplate jdbc, String user, String version) {
        return loadYields(jdbc, user, version, LocalDate.of(2025, 1, 1), LocalDate.of(2028, 12, 31));
    }

    static BigDecimal yieldAtMeta(Map<String, BigDecimal> yields, Map<String, Object> po, LocalDate day) {
        return PpYieldMatch.lookup(yields, po, day);
    }

    private static BigDecimal yieldAt(Map<String, BigDecimal> yields, Line po, LocalDate day) {
        return yieldAtMeta(yields, po.raw, day);
    }

    private static BigDecimal scaleYield(BigDecimal n) {
        if (n.abs().compareTo(BigDecimal.ONE) > 0 && n.abs().compareTo(BigDecimal.valueOf(100)) <= 0) {
            return n.divide(BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP);
        }
        return n;
    }

    private static Map<String, BigDecimal> loadYields(JdbcTemplate jdbc, String user, String version,
                                                     LocalDate from, LocalDate to) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT JoinColB, ProjectName, ProjectCode, BatchQty, ProcessStage, PeriodDate, YieldValue "
                        + "FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=? AND PeriodKind='WEEK' "
                        + "AND PeriodDate>=? AND PeriodDate<? AND YieldValue IS NOT NULL",
                user, version, java.sql.Date.valueOf(from), java.sql.Date.valueOf(to));
        Map<String, BigDecimal> out = new HashMap<>();
        for (Map<String, Object> r : rows) {
            LocalDate day = PpProdDetailDiff.toDate(r.get("PeriodDate"));
            if (day == null) {
                continue;
            }
            BigDecimal v = dec(r.get("YieldValue"));
            if (v == null) {
                continue;
            }
            out.put(PpYieldMatch.rateKey(r, day), v);
        }
        return out;
    }

    static Integer cycleOf(Object raw) {
        if (raw == null) {
            return null;
        }
        String s = String.valueOf(raw).replace(",", "").replace("−", "-").trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(s).intValue();
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static boolean baseline(String factory) {
        return PpFactoryField.isBaselineFactory(factory);
    }

    private static boolean sameFactory(String a, String b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) {
            return false;
        }
        if (a.equalsIgnoreCase(b)) {
            return true;
        }
        return baseline(a) && baseline(b);
    }

    private static BigDecimal dec(Object o) {
        if (o instanceof BigDecimal) {
            return (BigDecimal) o;
        }
        if (o instanceof Number) {
            return BigDecimal.valueOf(((Number) o).doubleValue());
        }
        return null;
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static final class Line {
        final String key;
        final Map<String, Object> raw;
        final String process;
        final String item;
        final String factory;
        final String projectLine;
        final Map<LocalDate, BigDecimal> manual = new HashMap<>();
        Integer cycle;

        private Line(String key, Map<String, Object> raw) {
            this.key = key;
            this.raw = raw;
            this.process = PpModuleInputFormulas.processKind(raw.get("ProcessStage"));
            this.item = PpModuleInputFormulas.itemKind(raw.get("Item"));
            this.factory = PpFactoryField.factoryKey(raw.get("BatchQty"));
            this.projectLine = str(raw.get("ProjectName")).toLowerCase(Locale.ROOT) + "|"
                    + str(raw.get("ProjectCode")).toLowerCase(Locale.ROOT) + "|"
                    + str(raw.get("LineType")).toLowerCase(Locale.ROOT);
        }

        static Line from(Map<String, Object> raw) {
            return new Line(PpDetailLineKey.of(raw), raw);
        }
    }
}
