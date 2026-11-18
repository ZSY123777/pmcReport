package com.pva.proddemand;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 版本冻结：新建版本 / 每周快照时，把「已关闭周」里还空着的公式值算出来落成数值。
 *
 * <p>口径（与页面公式一致，但只算一次、存死）：</p>
 * <ul>
 *   <li><b>Plan Output</b>：按制程周期（每颗行自己的 ProcessSub，如 -1/-4）回推源周，
 *       取源周的 <b>Real Input × 该周良率</b>。源周没有 Real Input 说明没实投，<b>保持空</b>，
 *       绝不拿 Plan Input 代替。</li>
 *   <li><b>Module Plan Input</b>：跟随光学 Plan Output 的联动结果一并落库。</li>
 * </ul>
 */
public final class PpWeekFreeze {

    private PpWeekFreeze() {
    }

    /**
     * @param frozenThrough 冻结边界（不含）：早于该日期的周视为已关闭
     * @return 写入的格数
     */
    public static int freezeClosedWeeks(JdbcTemplate jdbc, String uploadUser, String versionNo,
                                        LocalDate frozenThrough) {
        if (jdbc == null || uploadUser == null || versionNo == null || frozenThrough == null) {
            return 0;
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT RowNo, JoinColA, JoinColB, JoinColC, JoinColD, PC, ProductFamily, PM, ProjectName, "
                        + "ProjectCode, BatchQty, LineType, ProcessStage, ProcessSub, PriorityLevel, Item, "
                        + "PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, QtyValue "
                        + "FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? ORDER BY RowNo, PeriodColNo",
                uploadUser, versionNo);
        if (rows.isEmpty()) {
            return 0;
        }
        // 周列：列号 → 日期（升序，公式按周序回推）
        Map<Integer, LocalDate> weekDateByCol = new java.util.TreeMap<>();
        Map<Integer, Map<String, Object>> metaByRow = new LinkedHashMap<>();
        Map<Integer, Map<Integer, BigDecimal>> qtyByRowCol = new LinkedHashMap<>();
        Map<String, Map<Integer, BigDecimal>> qtyByProjectItem = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            int rowNo = intVal(r.get("RowNo"));
            metaByRow.putIfAbsent(rowNo, r);
            if (!PpPeriodHeader.KIND_WEEK.equals(str(r.get("PeriodKind")))) {
                continue;
            }
            int colNo = intVal(r.get("PeriodColNo"));
            LocalDate d = toLocalDate(r.get("PeriodDate"));
            if (d == null) {
                d = PpPeriodHeader.parseWeekLabel(str(r.get("PeriodLabel")));
            }
            if (colNo > 0 && d != null) {
                weekDateByCol.putIfAbsent(colNo, d);
            }
            BigDecimal q = dec(r.get("QtyValue"));
            if (q == null) {
                continue;
            }
            qtyByRowCol.computeIfAbsent(rowNo, k -> new HashMap<>()).put(colNo, q);
            qtyByProjectItem.computeIfAbsent(projectLineKey(r) + '\u0001' + str(r.get("Item")),
                    k -> new HashMap<>()).put(colNo, q);
        }
        if (weekDateByCol.isEmpty()) {
            return 0;
        }
        List<Integer> weekCols = new ArrayList<>(weekDateByCol.keySet());
        java.util.Collections.sort(weekCols);
        Map<String, BigDecimal> yields = loadYieldRates(jdbc, uploadUser, versionNo);

        Set<Integer> closedCols = new HashSet<>();
        for (Map.Entry<Integer, LocalDate> e : weekDateByCol.entrySet()) {
            if (e.getValue().isBefore(frozenThrough)) {
                closedCols.add(e.getKey());
            }
        }
        if (closedCols.isEmpty()) {
            return 0;
        }
        // 只冻「刚关闭的那一周」：越早的历史周要么导入时就有值，要么早已冻结，
        // 不再按现在的良率重算，避免覆盖导入的原始值。
        int justClosedCol = -1;
        LocalDate justClosedDate = null;
        for (int col : weekCols) {
            LocalDate d = weekDateByCol.get(col);
            if (d != null && d.isBefore(frozenThrough)
                    && (justClosedDate == null || d.isAfter(justClosedDate))) {
                justClosedDate = d;
                justClosedCol = col;
            }
        }
        if (justClosedCol <= 0) {
            return 0;
        }
        Set<Integer> freezeCols = new HashSet<>();
        freezeCols.add(justClosedCol);

        // 1) Plan Output：源周 Real Input × 良率
        Map<Integer, BigDecimal> frozenPoByRowCol = new LinkedHashMap<>();
        for (Map.Entry<Integer, Map<String, Object>> e : metaByRow.entrySet()) {
            int rowNo = e.getKey();
            Map<String, Object> meta = e.getValue();
            if (!"PO".equals(PpModuleInputFormulas.itemKind(meta.get("Item")))) {
                continue;
            }
            Map<Integer, BigDecimal> ri = qtyByProjectItem.getOrDefault(
                    projectLineKey(meta) + '\u0001' + "Real Input", java.util.Collections.emptyMap());
            int cycle = cycleOf(meta.get("ProcessSub"), findPoCycle(metaByRow, meta));
            for (int destCol : weekCols) {
                if (!freezeCols.contains(destCol)) {
                    continue;
                }
                if (qtyByRowCol.getOrDefault(rowNo, Map.of()).get(destCol) != null) {
                    continue;
                }
                Integer srcCol = shiftWeek(weekCols, destCol, cycle);
                if (srcCol == null) {
                    continue;
                }
                BigDecimal realIn = ri.get(srcCol);
                if (realIn == null) {
                    // 源周没有实投：保持空，不用 Plan Input 顶替
                    continue;
                }
                LocalDate srcDate = weekDateByCol.get(srcCol);
                BigDecimal y = PpYieldMatch.lookup(yields, meta, srcDate);
                // 规则：OUTPUT = 输入 × 良率，Real Input 同样要乘良率
                BigDecimal out = (y == null) ? null : realIn.multiply(y).setScale(4, RoundingMode.HALF_UP);
                if (out != null) {
                    frozenPoByRowCol.put(rowNo * 100000 + destCol, out);
                }
            }
        }

        // 2) Module Plan Input：跟随光学 Plan Output（同厂取同周，异厂按周期偏移）
        Map<Integer, BigDecimal> frozenModByRowCol = new LinkedHashMap<>();
        Map<String, List<Map<String, Object>>> byLine = new LinkedHashMap<>();
        for (Map<String, Object> m : metaByRow.values()) {
            byLine.computeIfAbsent(projectLineKey(m), k -> new ArrayList<>()).add(m);
        }
        for (List<Map<String, Object>> list : byLine.values()) {
            Map<String, Object> optical = null;
            List<Map<String, Object>> modules = new ArrayList<>();
            for (Map<String, Object> m : list) {
                String item = PpModuleInputFormulas.itemKind(m.get("Item"));
                String proc = PpModuleInputFormulas.processKind(m.get("ProcessStage"));
                if ("OPT".equals(proc) && "PO".equals(item)
                        && PpFactoryField.isBaselineFactory(PpFactoryField.factoryKey(m.get("BatchQty")))) {
                    optical = m;
                } else if ("MOD".equals(proc) && "PI".equals(item)) {
                    modules.add(m);
                }
            }
            if (optical == null || modules.isEmpty()) {
                continue;
            }
            int opticalRow = intVal(optical.get("RowNo"));
            for (Map<String, Object> mod : modules) {
                int modRow = intVal(mod.get("RowNo"));
                Map<String, Object> modPo = findModPo(list, mod);
                int cycle = cycleOf(modPo != null ? modPo.get("ProcessSub") : mod.get("ProcessSub"), 0);
                boolean sameFactory = sameFactory(mod.get("BatchQty"), optical.get("BatchQty"));
                for (int destCol : weekCols) {
                    if (!freezeCols.contains(destCol)) {
                        continue;
                    }
                    if (qtyByRowCol.getOrDefault(modRow, Map.of()).get(destCol) != null) {
                        continue;
                    }
                    Integer srcCol = sameFactory ? Integer.valueOf(destCol) : shiftWeek(weekCols, destCol, cycle);
                    if (srcCol == null) {
                        continue;
                    }
                    BigDecimal v = frozenPoByRowCol.get(opticalRow * 100000 + srcCol);
                    if (v == null) {
                        v = qtyByRowCol.getOrDefault(opticalRow, Map.of()).get(srcCol);
                    }
                    if (v != null) {
                        frozenModByRowCol.put(modRow * 100000 + destCol, v);
                    }
                }
            }
        }

        int written = 0;
        for (Map<String, Object> r : rows) {
            if (!PpPeriodHeader.KIND_WEEK.equals(str(r.get("PeriodKind")))) {
                continue;
            }
            int rowNo = intVal(r.get("RowNo"));
            int colNo = intVal(r.get("PeriodColNo"));
            if (!freezeCols.contains(colNo)) {
                continue;
            }
            if (qtyByRowCol.getOrDefault(rowNo, Map.of()).get(colNo) != null) {
                continue;
            }
            String key = str(r.get("Item"));
            BigDecimal v = null;
            if ("Plan Output".equalsIgnoreCase(key)) {
                v = frozenPoByRowCol.get(rowNo * 100000 + colNo);
            } else if ("Plan Input".equalsIgnoreCase(key)
                    && "MOD".equals(PpModuleInputFormulas.processKind(r.get("ProcessStage")))) {
                v = frozenModByRowCol.get(rowNo * 100000 + colNo);
            }
            if (v == null) {
                continue;
            }
            int n = jdbc.update(
                    "UPDATE dbo.PP_ProdDetail SET QtyValue=? WHERE UploadUser=? AND VersionNo=? AND RowNo=? "
                            + "AND PeriodColNo=? AND Item=? AND PeriodKind='WEEK' AND QtyValue IS NULL",
                    v, uploadUser, versionNo, rowNo, colNo, key);
            written += Math.max(n, 0);
        }
        return written;
    }

    private static Map<String, Object> findModPo(List<Map<String, Object>> list, Map<String, Object> mod) {
        String fac = PpFactoryField.factoryKey(mod.get("BatchQty"));
        for (Map<String, Object> r : list) {
            if ("MOD".equals(PpModuleInputFormulas.processKind(r.get("ProcessStage")))
                    && "PO".equals(PpModuleInputFormulas.itemKind(r.get("Item")))
                    && fac.equalsIgnoreCase(PpFactoryField.factoryKey(r.get("BatchQty")))) {
                return r;
            }
        }
        return null;
    }

    /** 该组 Plan Output 的制程周期（本行为空时取同组任意行）。 */
    private static int findPoCycle(Map<Integer, Map<String, Object>> metaByRow, Map<String, Object> meta) {
        Integer own = PpModulePlanInputCalc.cycleOf(meta.get("ProcessSub"));
        if (own != null) {
            return own;
        }
        String line = projectLineKey(meta);
        for (Map<String, Object> m : metaByRow.values()) {
            if (!projectLineKey(m).equals(line)) {
                continue;
            }
            Integer n = PpModulePlanInputCalc.cycleOf(m.get("ProcessSub"));
            if (n != null) {
                return n;
            }
        }
        return 0;
    }

    private static int cycleOf(Object raw, int fallback) {
        Integer n = PpModulePlanInputCalc.cycleOf(raw);
        return n == null ? fallback : n;
    }

    /** 按周序列偏移：cycle 为负表示回推若干周。 */
    private static Integer shiftWeek(List<Integer> weekCols, int col, int cycle) {
        int idx = weekCols.indexOf(col);
        if (idx < 0) {
            return null;
        }
        int target = idx + cycle;
        if (target < 0 || target >= weekCols.size()) {
            return null;
        }
        return weekCols.get(target);
    }

    private static Map<String, BigDecimal> loadYieldRates(JdbcTemplate jdbc, String uploadUser, String versionNo) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        for (Map<String, Object> r : jdbc.queryForList(
                "SELECT PC, ProjectName, ProjectCode, BatchQty, ProcessStage, LineType, PeriodDate, YieldValue "
                        + "FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=? AND PeriodKind='WEEK'",
                uploadUser, versionNo)) {
            LocalDate d = toLocalDate(r.get("PeriodDate"));
            BigDecimal y = dec(r.get("YieldValue"));
            if (d == null || y == null) {
                continue;
            }
            out.putIfAbsent(PpYieldMatch.rateKey(r, d), y);
            String pn = str(r.get("ProjectName"));
            if (!pn.isEmpty()) {
                out.putIfAbsent("B:" + pn + "|" + d, y);
            }
        }
        return out;
    }

    private static String projectLineKey(Map<String, Object> row) {
        return str(row.get("ProjectName")) + "|" + str(row.get("ProjectCode")) + "|"
                + str(row.get("LineType"));
    }

    private static boolean sameFactory(Object a, Object b) {
        String x = PpFactoryField.factoryKey(a);
        String y = PpFactoryField.factoryKey(b);
        if (x.isEmpty() || y.isEmpty()) {
            return false;
        }
        if (x.equalsIgnoreCase(y)) {
            return true;
        }
        return PpFactoryField.isBaselineFactory(x) && PpFactoryField.isBaselineFactory(y);
    }

    private static LocalDate toLocalDate(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof java.sql.Date) {
            return ((java.sql.Date) o).toLocalDate();
        }
        if (o instanceof java.sql.Timestamp) {
            return ((java.sql.Timestamp) o).toLocalDateTime().toLocalDate();
        }
        try {
            return LocalDate.parse(String.valueOf(o).trim().substring(0, 10));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static int intVal(Object o) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return Integer.parseInt(str(o));
        } catch (RuntimeException ex) {
            return 0;
        }
    }

    private static BigDecimal dec(Object o) {
        if (o instanceof BigDecimal) {
            return (BigDecimal) o;
        }
        if (o == null) {
            return null;
        }
        try {
            return new BigDecimal(String.valueOf(o).trim());
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }
}