package com.pva.proddemand;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 网页明细展示：与逻辑明细 / 前端 linkDetailGrid 一致，在月年汇总前先写入公式格显示值。
 */
final class PpDetailDisplayLink {

    private PpDetailDisplayLink() {
    }

    @SuppressWarnings("unchecked")
    static void apply(Map<String, Object> grid, String versionNo) {
        applyForExport(grid, versionNo);
    }

    /**
     * 导出复用同一套联动：构造与页面等价的 rows/periodColumns，算完再落格。
     * @return key = rowNo|Item → key = periodKey → 展示值（已按页面规则算好，含 "-"）
     */
    static Map<String, Map<String, String>> computedValues(List<Map<String, Object>> rows,
                                                           List<Map<String, Object>> periodColumns,
                                                           Map<String, BigDecimal> yields, String versionNo) {
        Map<String, Map<String, String>> out = new LinkedHashMap<>();
        if (rows == null || rows.isEmpty()) {
            return out;
        }
        Map<String, Object> grid = new LinkedHashMap<>();
        grid.put("rows", rows);
        grid.put("periodColumns", periodColumns);
        Map<String, String> rawYields = new LinkedHashMap<>();
        for (Map.Entry<String, BigDecimal> e : yields.entrySet()) {
            if (e.getValue() != null) {
                rawYields.put(e.getKey(), e.getValue().stripTrailingZeros().toPlainString());
            }
        }
        grid.put("yieldRates", rawYields);
        applyForExport(grid, versionNo);
        for (Map<String, Object> row : rows) {
            String id = str(row.get("rowNo")) + "|" + str(row.get("Item"));
            Map<String, String> cells = new LinkedHashMap<>();
            for (Map<String, Object> col : periodColumns) {
                String key = str(col.get("key"));
                Object v = row.get(key);
                if (v != null) {
                    cells.put(key, str(v));
                }
            }
            out.put(id, cells);
        }
        return out;
    }

    private static void applyForExport(Map<String, Object> grid, String versionNo) {
        if (grid == null || versionNo == null) {
            return;
        }
        Object rowsObj = grid.get("rows");
        Object colsObj = grid.get("periodColumns");
        if (!(rowsObj instanceof List) || !(colsObj instanceof List)) {
            return;
        }
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rowsObj;
        List<Map<String, Object>> periodColumns = (List<Map<String, Object>>) colsObj;
        if (rows.isEmpty() || periodColumns.isEmpty()) {
            return;
        }
        PpVersionPeriodLayout.Context layout = PpVersionPeriodLayout.fromVersion(versionNo);
        // 与网页可编辑周、导入落库一致：editableFrom 及之后才做公式联动
        LocalDate today = PpWeekWindow.editableFrom(PpWeekWindow.today());
        List<WeekCol> weeks = weekColumns(periodColumns);
        if (weeks.isEmpty()) {
            return;
        }
        Map<String, BigDecimal> yields = parseYields((Map<String, String>) grid.get("yieldRates"));
        Map<String, Set<String>> manual = snapshotManual(rows, weeks, today);
        link(rows, weeks, yields, today, manual);
    }

    private static Map<String, BigDecimal> parseYields(Map<String, String> raw) {
        Map<String, BigDecimal> out = new LinkedHashMap<>();
        if (raw == null) {
            return out;
        }
        for (Map.Entry<String, String> e : raw.entrySet()) {
            BigDecimal v = parseQty(e.getValue());
            if (v != null) {
                out.put(e.getKey(), v);
            }
        }
        return out;
    }

    private static Map<String, Set<String>> snapshotManual(List<Map<String, Object>> rows, List<WeekCol> weeks,
                                                          LocalDate benchmark) {
        Map<String, Set<String>> manual = new HashMap<>();
        for (Map<String, Object> row : rows) {
            String id = rowId(row);
            boolean formulaRow = isFormulaQtyRow(row);
            @SuppressWarnings("unchecked")
            Map<String, String> notes = (Map<String, String>) row.get("notes");
            for (WeekCol w : weeks) {
                BigDecimal q = parseQty(row.get(w.key));
                if (q == null) {
                    continue;
                }
                if (formulaRow) {
                    boolean noted = notes != null && notes.containsKey(w.key)
                            && !str(notes.get(w.key)).isEmpty();
                    // 库内实际值或批注：展示导入/手填数，不用公式联动覆盖
                    if (noted || q != null) {
                        manual.computeIfAbsent(id, k -> new HashSet<>()).add(w.key);
                    }
                } else {
                    manual.computeIfAbsent(id, k -> new HashSet<>()).add(w.key);
                }
            }
        }
        return manual;
    }

    private static boolean isFormulaQtyRow(Map<String, Object> row) {
        String item = PpModuleInputFormulas.itemKind(row == null ? null : row.get("Item"));
        String proc = PpModuleInputFormulas.processKind(row == null ? null : row.get("ProcessStage"));
        if ("PO".equals(item)) {
            return true;
        }
        return "PI".equals(item) && "MOD".equals(proc);
    }

    private static void link(List<Map<String, Object>> rows, List<WeekCol> weeks, Map<String, BigDecimal> yields,
                             LocalDate today, Map<String, Set<String>> manual) {
        Map<String, List<Map<String, Object>>> trios = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            trios.computeIfAbsent(trioKey(row), k -> new ArrayList<>()).add(row);
        }
        writePo(trios, weeks, yields, today, manual);
        linkModuleInputs(rows, weeks, today, manual);
        writePo(trios, weeks, yields, today, manual);
    }

    private static void writePo(Map<String, List<Map<String, Object>>> trios, List<WeekCol> weeks,
                                Map<String, BigDecimal> yields, LocalDate today, Map<String, Set<String>> manual) {
        for (List<Map<String, Object>> list : trios.values()) {
            Map<String, Object> pi = findItem(list, "PI");
            Map<String, Object> ri = findItem(list, "RI");
            Map<String, Object> po = findItem(list, "PO");
            if (po == null) {
                continue;
            }
            int cycle = cycleOfGroup(list, po);
            for (int i = 0; i < weeks.size(); i++) {
                WeekCol col = weeks.get(i);
                // 过去周 Plan Output 只展示库内/导入实际值，不做 RI/PI 联动
                if (col.date != null && today != null && !col.date.isAfter(today)) {
                    continue;
                }
                int src = i + cycle;
                if (src < 0 || src >= weeks.size()) {
                    continue;
                }
                WeekCol srcCol = weeks.get(src);
                LocalDate shifted = srcCol.date;
                if (shifted == null) {
                    continue;
                }
                Object val = "-";
                // 规则：OUTPUT = 输入 × 良率。输入按源周是否已发生选择：
                // 已发生用 Real Input，未发生用 Plan Input；两者都要乘良率。
                BigDecimal y = PpYieldMatch.lookup(yields, po, shifted);
                if (!shifted.isAfter(today)) {
                    BigDecimal n = ri == null ? null : qtyAt(ri, srcCol.key);
                    val = (n == null || y == null) ? "-" : formatNum(n.multiply(y));
                } else {
                    BigDecimal n = pi == null ? null : qtyAt(pi, srcCol.key);
                    val = (n == null || y == null) ? "-" : formatNum(n.multiply(y));
                }
                setIfFormula(po, col.key, val, manual);
            }
        }
    }

    private static void linkModuleInputs(List<Map<String, Object>> rows, List<WeekCol> weeks, LocalDate today,
                                           Map<String, Set<String>> manual) {
        Map<String, List<Map<String, Object>>> buckets = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            buckets.computeIfAbsent(projectLineKey(row), k -> new ArrayList<>()).add(row);
        }
        for (List<Map<String, Object>> list : buckets.values()) {
            List<Map<String, Object>> modules = new ArrayList<>();
            Map<String, Object> optical = null;
            for (Map<String, Object> r : list) {
                if ("MOD".equals(processKind(r)) && "PI".equals(itemKind(r))) {
                    modules.add(r);
                } else if ("OPT".equals(processKind(r)) && "PO".equals(itemKind(r))
                        && PpFactoryField.isBaselineFactory(PpFactoryField.factoryKey(r.get("BatchQty")))) {
                    optical = r;
                }
            }
            if (optical == null || modules.isEmpty() || modules.size() > 2) {
                continue;
            }
            Map<String, Object> base = null;
            for (Map<String, Object> m : modules) {
                if (PpFactoryField.isBaselineFactory(PpFactoryField.factoryKey(m.get("BatchQty")))) {
                    base = m;
                    break;
                }
            }
            for (Map<String, Object> mod : modules) {
                Map<String, Object> modPo = findModPo(list, mod);
                // ProcessSub 为空时 cycleOf 返回 null，不可直接拆箱
                Integer cycleObj = cycleOf(modPo != null ? modPo : mod);
                int cycle = cycleObj != null ? cycleObj.intValue() : 0;
                if (modules.size() == 1) {
                    for (int i = 0; i < weeks.size(); i++) {
                        WeekCol col = weeks.get(i);
                        if (col.date != null && today != null && !col.date.isAfter(today)) {
                            continue;
                        }
                        Object val = "-";
                        if (sameFactory(mod.get("BatchQty"), optical.get("BatchQty"))) {
                            BigDecimal n = qtyAt(optical, col.key);
                            val = n == null ? "-" : formatNum(n);
                        } else {
                            int src = i + cycle;
                            if (src >= 0 && src < weeks.size()) {
                                BigDecimal n = qtyAt(optical, weeks.get(src).key);
                                val = n == null ? "-" : formatNum(n);
                            }
                        }
                        setIfFormula(mod, col.key, val, manual);
                    }
                } else if (base != null && modules.size() == 2) {
                    Map<String, Object> other = modules.get(0) == base ? modules.get(1) : modules.get(0);
                    for (int i = 0; i < weeks.size(); i++) {
                        WeekCol col = weeks.get(i);
                        if (col.date != null && today != null && !col.date.isAfter(today)) {
                            continue;
                        }
                        boolean baseManual = isManual(base, col.key, manual);
                        boolean otherManual = other != null && isManual(other, col.key, manual);
                        if (!baseManual && other != null && !otherManual
                                && sameFactory(base.get("BatchQty"), optical.get("BatchQty"))) {
                            BigDecimal n = qtyAt(optical, col.key);
                            setIfFormula(base, col.key, n == null ? "-" : formatNum(n), manual);
                        }
                        if (other != null && !otherManual && !baseManual) {
                            int src = i + cycle;
                            BigDecimal opt = qtyAt(optical, col.key);
                            BigDecimal baseN = qtyAt(base, col.key);
                            if (opt != null && baseN != null && sameFactory(base.get("BatchQty"), optical.get("BatchQty"))) {
                                setIfFormula(other, col.key, formatNum(opt.subtract(baseN)), manual);
                            }
                        }
                    }
                }
            }
        }
    }

    private static Map<String, Object> findModPo(List<Map<String, Object>> list, Map<String, Object> mod) {
        String fac = PpFactoryField.factoryKey(mod.get("BatchQty"));
        for (Map<String, Object> r : list) {
            if ("MOD".equals(processKind(r)) && "PO".equals(itemKind(r))
                    && fac.equalsIgnoreCase(PpFactoryField.factoryKey(r.get("BatchQty")))) {
                return r;
            }
        }
        return null;
    }

    private static void setIfFormula(Map<String, Object> row, String key, Object val, Map<String, Set<String>> manual) {
        if (row == null || key == null || isManual(row, key, manual)) {
            return;
        }
        row.put(key, val);
    }

    private static boolean isManual(Map<String, Object> row, String key, Map<String, Set<String>> manual) {
        Set<String> s = manual.get(rowId(row));
        return s != null && s.contains(key);
    }

    private static BigDecimal qtyAt(Map<String, Object> row, String key) {
        return parseQty(row.get(key));
    }

    private static int cycleOfGroup(List<Map<String, Object>> list, Map<String, Object> po) {
        Integer n = cycleOf(po);
        if (n != null) {
            return n;
        }
        for (Map<String, Object> r : list) {
            n = cycleOf(r);
            if (n != null) {
                return n;
            }
        }
        return 0;
    }

    private static Integer cycleOf(Map<String, Object> row) {
        return PpModulePlanInputCalc.cycleOf(row == null ? null : row.get("ProcessSub"));
    }

    private static Map<String, Object> findItem(List<Map<String, Object>> list, String item) {
        for (Map<String, Object> r : list) {
            if (item.equals(itemKind(r))) {
                return r;
            }
        }
        return null;
    }

    /** 与前端 TRIO_KEYS / trioKey 一致，避免同一项目多行混算 Plan Output。 */
    private static String trioKey(Map<String, Object> row) {
        return str(row.get("PC")) + "\u0001" + str(row.get("ProductFamily")) + "\u0001"
                + str(row.get("PM")) + "\u0001" + str(row.get("ProjectName")) + "\u0001"
                + str(row.get("ProjectCode")) + "\u0001" + str(row.get("BatchQty")) + "\u0001"
                + str(row.get("LineType")) + "\u0001" + str(row.get("ProcessStage"));
    }

    private static String projectLineKey(Map<String, Object> row) {
        return str(row.get("ProjectName")) + "|" + str(row.get("ProjectCode")) + "|" + str(row.get("LineType"));
    }

    private static String rowId(Map<String, Object> row) {
        return str(row.get("rowNo")) + "|" + str(row.get("Item"));
    }

    private static String itemKind(Map<String, Object> row) {
        return PpModuleInputFormulas.itemKind(row == null ? null : row.get("Item"));
    }

    private static String processKind(Map<String, Object> row) {
        return PpModuleInputFormulas.processKind(row == null ? null : row.get("ProcessStage"));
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

    private static List<WeekCol> weekColumns(List<Map<String, Object>> periodColumns) {
        List<WeekCol> out = new ArrayList<>();
        for (Map<String, Object> col : periodColumns) {
            if (!"WEEK".equalsIgnoreCase(str(col.get("kind")))) {
                continue;
            }
            LocalDate d = weekDate(col);
            if (d == null) {
                continue;
            }
            out.add(new WeekCol(str(col.get("key")), d));
        }
        return out;
    }

    private static LocalDate weekDate(Map<String, Object> col) {
        LocalDate fromIso = toLocalDate(col.get("periodDate"));
        LocalDate fromLabel = PpPeriodHeader.parseWeekLabel(str(col.get("labelFull")));
        if (fromLabel == null) {
            fromLabel = PpPeriodHeader.parseWeekLabel(str(col.get("label")));
        }
        if (fromLabel != null && fromIso != null && fromLabel.getYear() != fromIso.getYear()) {
            return fromLabel;
        }
        return fromLabel != null ? fromLabel : fromIso;
    }

    private static LocalDate toLocalDate(Object o) {
        if (o == null) {
            return null;
        }
        try {
            return LocalDate.parse(String.valueOf(o).trim().substring(0, 10));
        } catch (Exception ex) {
            return null;
        }
    }

    private static BigDecimal parseQty(Object raw) {
        if (raw == null) {
            return null;
        }
        String t = String.valueOf(raw).trim().replace(",", "");
        if (t.isEmpty() || "-".equals(t)) {
            return null;
        }
        try {
            return new BigDecimal(t);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String formatNum(BigDecimal n) {
        if (n == null) {
            return "";
        }
        if (n.compareTo(BigDecimal.ZERO) == 0) {
            return "-";
        }
        BigDecimal s = n.stripTrailingZeros();
        if (s.scale() <= 0) {
            return s.toPlainString();
        }
        return s.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static final class WeekCol {
        final String key;
        final LocalDate date;

        WeekCol(String key, LocalDate date) {
            this.key = key;
            this.date = date;
        }
    }
}
