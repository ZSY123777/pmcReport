package com.pva.proddemand;

import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/** 网页按 Excel Sheet 浏览：Beta/良率全版本可见；投产明细按 PC 过滤。 */
public class PpSheetBrowser {

    private static final String KIND_BETA = "beta";
    private static final String KIND_YIELD = "yield";
    private static final String KIND_DETAIL = "detail";

    private final JdbcTemplate jdbc;

    public PpSheetBrowser(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Map<String, Object>> listTabs(String uploadUser, String versionNo, String restrictPc) {
        List<Map<String, Object>> tabs = new ArrayList<>();
        List<String> types = distinctProjectTypes(uploadUser, versionNo);
        for (String pt : types) {
            Map<String, Object> t = new LinkedHashMap<>();
            t.put("key", tabKey(KIND_BETA, pt));
            t.put("name", displayProjectSheetName(pt));
            t.put("kind", KIND_BETA);
            tabs.add(t);
        }
        if (hasRows(KIND_YIELD, uploadUser, versionNo, restrictPc, null)) {
            Map<String, Object> y = new LinkedHashMap<>();
            y.put("key", KIND_YIELD);
            y.put("name", "良率");
            y.put("kind", KIND_YIELD);
            tabs.add(y);
        }
        if (hasRows(KIND_DETAIL, uploadUser, versionNo, restrictPc, null)) {
            Map<String, Object> d = new LinkedHashMap<>();
            d.put("key", KIND_DETAIL);
            d.put("name", "计划输入");
            d.put("kind", KIND_DETAIL);
            tabs.add(d);
        }
        return tabs;
    }

    public Map<String, Object> loadSheet(String uploadUser, String versionNo, String sheetKey, String restrictPc) {
        return loadSheet(uploadUser, versionNo, sheetKey, restrictPc, null, null);
    }

    public Map<String, Object> loadSheet(String uploadUser, String versionNo, String sheetKey, String restrictPc,
                                         Integer rowOffset, Integer rowLimit) {
        ParsedKey key = parseKey(sheetKey);
        if (key.kind.equals(KIND_BETA)) {
            return loadBeta(uploadUser, versionNo, key.projectType, restrictPc);
        }
        if (key.kind.equals(KIND_YIELD)) {
            return loadYield(uploadUser, versionNo, restrictPc, rowOffset, rowLimit);
        }
        if (key.kind.equals(KIND_DETAIL)) {
            return loadDetail(uploadUser, versionNo, restrictPc, rowOffset, rowLimit);
        }
        throw new IllegalArgumentException("未知 Sheet：" + sheetKey);
    }

    private Map<String, Object> loadBeta(String uploadUser, String versionNo, String projectType, String restrictPc) {
        List<Map<String, Object>> raw = queryKind(KIND_BETA, uploadUser, versionNo, restrictPc, projectType, null);
        return buildGrid(raw, betaFixedColumns(), "beta", null);
    }

    private Map<String, Object> loadYield(String uploadUser, String versionNo, String restrictPc,
                                          Integer rowOffset, Integer rowLimit) {
        return loadPaged(KIND_YIELD, uploadUser, versionNo, restrictPc, null, yieldFixedColumns(), "yield", rowOffset,
                rowLimit);
    }

    private Map<String, Object> loadDetail(String uploadUser, String versionNo, String restrictPc,
                                           Integer rowOffset, Integer rowLimit) {
        return loadPaged(KIND_DETAIL, uploadUser, versionNo, restrictPc, null, detailFixedColumns(), "detail",
                rowOffset, rowLimit);
    }

    private Map<String, Object> loadPaged(String kind, String uploadUser, String versionNo, String restrictPc,
                                          String projectType, List<Map<String, Object>> fixedCols, String sheetKind,
                                          Integer rowOffset, Integer rowLimit) {
        List<Map<String, Object>> periodCols = queryPeriodColumnDefs(kind, uploadUser, versionNo, restrictPc,
                projectType);
        if (rowLimit == null || rowLimit <= 0) {
            List<Map<String, Object>> raw = queryKind(kind, uploadUser, versionNo, restrictPc, projectType, null);
            Map<String, Object> grid = buildGrid(raw, fixedCols, sheetKind, periodCols);
            int total = countDistinctLines(kind, uploadUser, versionNo, restrictPc, projectType);
            grid.put("totalRowCount", total);
            grid.put("hasMoreRows", Boolean.FALSE);
            return grid;
        }
        int total = countDistinctLines(kind, uploadUser, versionNo, restrictPc, projectType);
        int offset = rowOffset == null ? 0 : Math.max(0, rowOffset);
        List<LineKey> lines = pageDistinctLines(kind, uploadUser, versionNo, restrictPc, projectType, offset,
                rowLimit);
        List<Map<String, Object>> raw = queryKind(kind, uploadUser, versionNo, restrictPc, projectType, lines);
        Map<String, Object> grid = buildGrid(raw, fixedCols, sheetKind, periodCols);
        grid.put("totalRowCount", total);
        grid.put("rowOffset", offset);
        grid.put("rowLimit", rowLimit);
        grid.put("hasMoreRows", Boolean.valueOf(offset + lines.size() < total));
        return grid;
    }

    private List<Map<String, Object>> queryKind(String kind, String uploadUser, String versionNo,
                                                String restrictPc, String projectType, List<LineKey> linePage) {
        String table;
        String valueCol;
        switch (kind) {
            case KIND_BETA:
                table = "PP_BetaRamp";
                valueCol = "QtyValue";
                break;
            case KIND_YIELD:
                table = "PP_Yield";
                valueCol = "YieldValue";
                break;
            case KIND_DETAIL:
                table = "PP_ProdDetail";
                valueCol = "QtyValue";
                break;
            default:
                throw new IllegalArgumentException(kind);
        }
        boolean betaProject = KIND_BETA.equals(kind) && projectType != null;
        String selectCols;
        if (KIND_BETA.equals(kind)) {
            selectCols = "RowNo, Item, ItemSort, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, "
                    + "LineType, ProcessStage, ProcessSub, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, "
                    + valueCol + " AS CellValue";
        } else if (KIND_YIELD.equals(kind)) {
            selectCols = "RowNo, Item, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, "
                    + "ProcessStage, ProcessSub, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, " + valueCol
                    + " AS CellValue";
        } else {
            selectCols = "RowNo, Item, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, "
                    + "ProcessStage, ProcessSub, PriorityLevel, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, "
                    + valueCol + " AS CellValue";
        }
        StringBuilder sql = new StringBuilder("SELECT " + selectCols + " FROM dbo." + table
                + " WHERE UploadUser=? AND VersionNo=?");
        List<Object> args = new ArrayList<>();
        args.add(uploadUser);
        args.add(versionNo);
        appendPcFilterForKind(sql, args, kind, restrictPc, uploadUser, versionNo);
        if (KIND_BETA.equals(kind) && projectType != null) {
            sql.append(" AND ProjectType=?");
            args.add(projectType);
        }
        appendLinePageFilter(sql, args, linePage);
        if (KIND_BETA.equals(kind)) {
            sql.append(" ORDER BY RowNo, ItemSort, PeriodColNo");
        } else {
            sql.append(" ORDER BY RowNo, Item, PeriodColNo");
        }
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    private Map<String, Object> buildGrid(List<Map<String, Object>> raw, List<Map<String, Object>> fixedCols,
                                          String sheetKind, List<Map<String, Object>> periodColumnsPreset) {
        Map<Integer, PeriodCol> periodMap = new TreeMap<>();
        Map<String, Map<String, Object>> rowMap = new LinkedHashMap<>();
        for (Map<String, Object> r : raw) {
            int colNo = intVal(r.get("PeriodColNo"));
            periodMap.putIfAbsent(colNo, periodOf(r));
            String rk = rowKey(r);
            Map<String, Object> row = rowMap.computeIfAbsent(rk, k -> metaRow(r, sheetKind));
            Object val = r.get("CellValue");
            if (val != null) {
                row.put(periodField(colNo),
                        KIND_YIELD.equals(sheetKind) ? formatPercent(val) : formatNum(val));
            }
        }
        List<Map<String, Object>> periodColumns;
        if (periodColumnsPreset != null && !periodColumnsPreset.isEmpty()) {
            periodColumns = periodColumnsPreset;
        } else {
            periodColumns = new ArrayList<>();
            for (PeriodCol pc : periodMap.values()) {
                periodColumns.add(periodColToMap(pc));
            }
        }
        List<Map<String, Object>> rows = new ArrayList<>(rowMap.values());
        rows.sort(Comparator.comparingInt(r -> intVal(r.get("rowNo"))));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("fixedColumns", fixedCols);
        out.put("periodColumns", periodColumns);
        out.put("rows", rows);
        out.put("rowCount", rows.size());
        out.put("sheetKind", sheetKind);
        if (KIND_YIELD.equals(sheetKind)) {
            out.put("valueFormat", "percent");
        }
        return out;
    }

    private static Map<String, Object> metaRow(Map<String, Object> r, String sheetKind) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rowNo", intVal(r.get("RowNo")));
        m.put("PC", str(r.get("PC")));
        m.put("ProductFamily", str(r.get("ProductFamily")));
        m.put("PM", str(r.get("PM")));
        m.put("ProjectName", str(r.get("ProjectName")));
        m.put("ProjectCode", str(r.get("ProjectCode")));
        m.put("BatchQty", formatNum(r.get("BatchQty")));
        m.put("LineType", str(r.get("LineType")));
        m.put("ProcessStage", str(r.get("ProcessStage")));
        m.put("ProcessSub", str(r.get("ProcessSub")));
        if (KIND_DETAIL.equals(sheetKind)) {
            m.put("PriorityLevel", str(r.get("PriorityLevel")));
        }
        m.put("Item", str(r.get("Item")));
        return m;
    }

    private static List<Map<String, Object>> betaFixedColumns() {
        return fixedColumns(false, false);
    }

    private static List<Map<String, Object>> yieldFixedColumns() {
        return fixedColumns(false, true);
    }

    private static List<Map<String, Object>> detailFixedColumns() {
        return fixedColumns(false, false);
    }

    /** 网页不展示 A~D「联结列」（Excel 内公式/索引用，导出仍保留）。 */
    private static List<Map<String, Object>> fixedColumns(boolean join, boolean hidePriority) {
        List<Map<String, Object>> cols = new ArrayList<>();
        if (join) {
            addCol(cols, "joinA", "联结A", 80);
            addCol(cols, "joinB", "联结B", 80);
            addCol(cols, "joinC", "联结C", 80);
            addCol(cols, "joinD", "联结D", 80);
        }
        addCol(cols, "PC", "PC", 88);
        addCol(cols, "ProductFamily", "产品组", 100);
        addCol(cols, "PM", "PM", 80);
        addCol(cols, "ProjectName", "项目名称", 160);
        addCol(cols, "ProjectCode", "项目代码", 110);
        addCol(cols, "BatchQty", "厂区", 72);
        addCol(cols, "LineType", "线别", 80);
        addCol(cols, "ProcessStage", "制程", 80);
        addCol(cols, "ProcessSub", "制程周期", 88);
        if (!hidePriority) {
            addCol(cols, "PriorityLevel", "优先级", 80);
        }
        addCol(cols, "Item", "Item", 100);
        return cols;
    }

    private static void addCol(List<Map<String, Object>> cols, String key, String label, int width) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("key", key);
        c.put("label", label);
        c.put("width", width);
        cols.add(c);
    }

    private List<String> distinctProjectTypes(String uploadUser, String versionNo) {
        StringBuilder sql = new StringBuilder(
                "SELECT DISTINCT ProjectType FROM dbo.PP_BetaRamp WHERE UploadUser=? AND VersionNo=?");
        List<Object> args = new ArrayList<>();
        args.add(uploadUser);
        args.add(versionNo);
        sql.append(" ORDER BY ProjectType");
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        List<String> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            String pt = str(r.get("ProjectType"));
            if (!pt.isEmpty()) {
                out.add(pt);
            }
        }
        return out;
    }

    private boolean hasRows(String kind, String uploadUser, String versionNo, String restrictPc, String projectType) {
        String table = KIND_BETA.equals(kind) ? "PP_BetaRamp" : (KIND_YIELD.equals(kind) ? "PP_Yield" : "PP_ProdDetail");
        StringBuilder sql = new StringBuilder(
                "SELECT COUNT(1) FROM dbo." + table + " WHERE UploadUser=? AND VersionNo=?");
        List<Object> args = new ArrayList<>();
        args.add(uploadUser);
        args.add(versionNo);
        appendPcFilterForKind(sql, args, kind, restrictPc, uploadUser, versionNo);
        if (KIND_BETA.equals(kind) && projectType != null) {
            sql.append(" AND ProjectType=?");
            args.add(projectType);
        }
        Integer n = jdbc.queryForObject(sql.toString(), Integer.class, args.toArray());
        return n != null && n > 0;
    }

    private int countDistinctLines(String kind, String uploadUser, String versionNo, String restrictPc,
                                   String projectType) {
        String table = tableForKind(kind);
        StringBuilder sql = new StringBuilder("SELECT COUNT(1) FROM (SELECT DISTINCT RowNo, Item FROM dbo.")
                .append(table).append(" WHERE UploadUser=? AND VersionNo=?");
        List<Object> args = new ArrayList<>();
        args.add(uploadUser);
        args.add(versionNo);
        appendScopeFilters(kind, sql, args, uploadUser, versionNo, restrictPc, projectType);
        sql.append(") d");
        Integer n = jdbc.queryForObject(sql.toString(), Integer.class, args.toArray());
        return n == null ? 0 : n;
    }

    private List<LineKey> pageDistinctLines(String kind, String uploadUser, String versionNo, String restrictPc,
                                             String projectType, int offset, int limit) {
        if (limit <= 0) {
            return Collections.emptyList();
        }
        String table = tableForKind(kind);
        StringBuilder sql = new StringBuilder("SELECT RowNo, Item FROM (SELECT DISTINCT RowNo, Item FROM dbo.")
                .append(table).append(" WHERE UploadUser=? AND VersionNo=?");
        List<Object> args = new ArrayList<>();
        args.add(uploadUser);
        args.add(versionNo);
        appendScopeFilters(kind, sql, args, uploadUser, versionNo, restrictPc, projectType);
        sql.append(") d ORDER BY RowNo, Item OFFSET ? ROWS FETCH NEXT ? ROWS ONLY");
        args.add(offset);
        args.add(limit);
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        List<LineKey> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            out.add(new LineKey(intVal(r.get("RowNo")), str(r.get("Item"))));
        }
        return out;
    }

    private List<Map<String, Object>> queryPeriodColumnDefs(String kind, String uploadUser, String versionNo,
                                                            String restrictPc, String projectType) {
        String table = tableForKind(kind);
        StringBuilder sql = new StringBuilder(
                "SELECT DISTINCT PeriodColNo, PeriodKind, PeriodLabel, PeriodDate FROM dbo." + table
                        + " WHERE UploadUser=? AND VersionNo=?");
        List<Object> args = new ArrayList<>();
        args.add(uploadUser);
        args.add(versionNo);
        appendScopeFilters(kind, sql, args, uploadUser, versionNo, restrictPc, projectType);
        sql.append(" ORDER BY PeriodColNo");
        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        List<Map<String, Object>> cols = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            cols.add(periodColToMap(periodOf(r)));
        }
        return cols;
    }

    private static Map<String, Object> periodColToMap(PeriodCol pc) {
        Map<String, Object> col = new LinkedHashMap<>();
        col.put("key", periodField(pc.colNo));
        col.put("label", pc.label);
        col.put("kind", pc.kind);
        if (pc.periodDate != null) {
            col.put("periodDate", pc.periodDate.toString());
        }
        return col;
    }

    private static void appendScopeFilters(String kind, StringBuilder sql, List<Object> args, String uploadUser,
                                           String versionNo, String restrictPc, String projectType) {
        appendPcFilterForKind(sql, args, kind, restrictPc, uploadUser, versionNo);
        if (KIND_BETA.equals(kind) && projectType != null) {
            sql.append(" AND ProjectType=?");
            args.add(projectType);
        }
    }

    private static void appendLinePageFilter(StringBuilder sql, List<Object> args, List<LineKey> linePage) {
        if (linePage == null || linePage.isEmpty()) {
            if (linePage != null) {
                sql.append(" AND 1=0");
            }
            return;
        }
        sql.append(" AND (");
        for (int i = 0; i < linePage.size(); i++) {
            if (i > 0) {
                sql.append(" OR ");
            }
            sql.append("(RowNo=? AND Item=?)");
            LineKey lk = linePage.get(i);
            args.add(lk.rowNo);
            args.add(lk.item);
        }
        sql.append(")");
    }

    private static String tableForKind(String kind) {
        if (KIND_BETA.equals(kind)) {
            return "PP_BetaRamp";
        }
        if (KIND_YIELD.equals(kind)) {
            return "PP_Yield";
        }
        return "PP_ProdDetail";
    }

    private static void appendPcFilterForKind(StringBuilder sql, List<Object> args, String kind, String restrictPc,
                                              String uploadUser, String versionNo) {
        if (KIND_DETAIL.equals(kind)) {
            appendPcFilter(sql, args, restrictPc);
            return;
        }
        if (KIND_YIELD.equals(kind)) {
            PpPlanScope.appendYieldPcScope(sql, args, uploadUser, versionNo, restrictPc);
        }
    }

    private static void appendPcFilter(StringBuilder sql, List<Object> args, String restrictPc) {
        if (restrictPc == null) {
            return;
        }
        if (restrictPc.isEmpty()) {
            sql.append(" AND 1=0");
            return;
        }
        sql.append(" AND LOWER(LTRIM(RTRIM(ISNULL(PC, N'')))) = ?");
        args.add(restrictPc.trim().toLowerCase(Locale.ROOT));
    }

    private static String tabKey(String kind, String projectType) {
        if (KIND_BETA.equals(kind)) {
            return KIND_BETA + ":" + projectType;
        }
        return kind;
    }

    private static String displayProjectSheetName(String projectType) {
        if (projectType == null || projectType.isEmpty()) {
            return "项目类型";
        }
        if (projectType.contains("项目")) {
            return projectType;
        }
        return projectType + "项目";
    }

    private static ParsedKey parseKey(String sheetKey) {
        if (sheetKey == null || sheetKey.trim().isEmpty()) {
            throw new IllegalArgumentException("缺少 sheetKey");
        }
        String k = sheetKey.trim();
        if (KIND_YIELD.equals(k) || KIND_DETAIL.equals(k)) {
            ParsedKey p = new ParsedKey();
            p.kind = k;
            return p;
        }
        if (k.startsWith(KIND_BETA + ":")) {
            ParsedKey p = new ParsedKey();
            p.kind = KIND_BETA;
            p.projectType = k.substring((KIND_BETA + ":").length());
            return p;
        }
        throw new IllegalArgumentException("无效 sheetKey：" + sheetKey);
    }

    private static String rowKey(Map<String, Object> r) {
        return intVal(r.get("RowNo")) + "|" + str(r.get("Item"));
    }

    private static String periodField(int colNo) {
        return "p" + colNo;
    }

    private static PeriodCol periodOf(Map<String, Object> r) {
        PeriodCol pc = new PeriodCol();
        pc.colNo = intVal(r.get("PeriodColNo"));
        pc.kind = str(r.get("PeriodKind"));
        String label = str(r.get("PeriodLabel"));
        if (label.isEmpty()) {
            LocalDate d = toLocalDate(r.get("PeriodDate"));
            if (d != null) {
                label = PpPeriodHeader.formatWeekLabel(d);
            } else {
                label = "列" + pc.colNo;
            }
        }
        pc.label = label;
        pc.periodDate = toLocalDate(r.get("PeriodDate"));
        return pc;
    }

    private static int intVal(Object o) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(o));
        } catch (Exception e) {
            return 0;
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static String formatNum(Object o) {
        if (o == null) {
            return "";
        }
        if (o instanceof BigDecimal) {
            return ((BigDecimal) o).stripTrailingZeros().toPlainString();
        }
        if (o instanceof Number) {
            return BigDecimal.valueOf(((Number) o).doubleValue()).stripTrailingZeros().toPlainString();
        }
        return String.valueOf(o);
    }

    /** Excel 良率多为 0~1 小数；已是 95 这类则直接加 %。 */
    private static String formatPercent(Object o) {
        BigDecimal b = toDecimal(o);
        if (b == null) {
            return "";
        }
        if (b.compareTo(BigDecimal.ZERO) == 0) {
            return "0%";
        }
        BigDecimal display = b.abs().compareTo(BigDecimal.ONE) <= 0 ? b.multiply(BigDecimal.valueOf(100)) : b;
        return display.stripTrailingZeros().toPlainString() + "%";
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

    private static LocalDate toLocalDate(Object o) {
        if (o instanceof LocalDate) {
            return (LocalDate) o;
        }
        if (o instanceof Date) {
            return ((Date) o).toLocalDate();
        }
        return null;
    }

    private static final class ParsedKey {
        String kind;
        String projectType;
    }

    private static final class PeriodCol {
        int colNo;
        String kind;
        String label;
        LocalDate periodDate;
    }

    private static final class LineKey {
        final int rowNo;
        final String item;

        LineKey(int rowNo, String item) {
            this.rowNo = rowNo;
            this.item = item == null ? "" : item;
        }
    }
}
