package com.poi.mtrpart;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.servlet.http.HttpServletResponse;
import javax.sql.DataSource;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PMC 主库四张料号副本表的只读查询。表名、列名只认白名单。
 */
@Service
public class MtrMirrorQueryService {

    static final String EMPTY_TOKEN = "";
    private static final int OPTION_LIMIT = 200;
    private static final int MAX_FILTER_VALUES = 1;

    private static final Map<String, TableDef> TABLES;

    static {
        Map<String, TableDef> map = new LinkedHashMap<String, TableDef>();
        map.put("project", new TableDef("project", "mtr_mirror_project_relation", "项目关系",
                "MtrId", "PartNo", "ProjId", "ProjCode", "ProjName", "ProjOwnerID", "name", "jobnum"));
        map.put("basic", new TableDef("basic", "mtr_mirror_basic_info", "物料基础",
                "ID", "PartNo", "VerID", "WfVerID", "Rev", "IntRev", "InECX", "Summary", "DescTxt",
                "Phase", "Status", "InternalPN", "ExtPN"));
        map.put("mpn", new TableDef("mpn", "mtr_mirror_mpn_relation", "制造商料号",
                "MtrId", "MtrPartNo", "MtrRev", "M1_MtrId", "M1_PartNo", "M1_Rev",
                "VendorID", "SupplierSN", "SupplierName", "VendorPN"));
        map.put("revs", new TableDef("revs", "mtr_mirror_all_mtr_revs", "物料版本",
                "ID", "RlsPartNo", "PartNo", "Unit", "ProductGroup", "VerCnt", "MtrVerID", "RsrvLong",
                "CatID", "CatName", "CatRvInt", "CatRvStr", "MTRGroupID", "GrpCode", "MtrGroup", "Rev",
                "IntRev", "MtrID", "RsrvStr", "BeginSID", "EndSID", "DataSheetID", "DsStatus",
                "MvNewRsrvStr", "MvNewRsrvInt", "Summary", "DescTxt", "ExtSummary", "CreateUser",
                "CreateTime", "VendorName", "InternalPN", "ExtPN", "VerPhaseID", "SerialID", "ModifyTime",
                "InECX", "VerStID", "VerSt", "PhaName", "DispPhaName", "VerPhaSeq", "SVID", "ModifyUser",
                "ModifyRmk", "HasWkg", "MQEID", "SQEID", "CtrlTyp", "IsBOM", "IsSapPN", "IsSeriesHome",
                "mvRsrvLong", "NewRsrvLong", "VendorSN", "RoHs", "MtrRsrvStr", "PurchaseType", "ChangeNO",
                "CatCNName", "DSFlag"));
        TABLES = Collections.unmodifiableMap(map);
    }

    private final JdbcTemplate jdbc;
    private final ConcurrentHashMap<String, Map<String, ColKind>> columnKinds =
            new ConcurrentHashMap<String, Map<String, ColKind>>();

    public MtrMirrorQueryService(DataSource dataSource) {
        this.jdbc = new JdbcTemplate(dataSource);
        this.jdbc.setQueryTimeout(600);
    }

    public Map<String, Object> query(String tableKey, MtrMirrorQueryRequest req) {
        TableDef table = requireTable(tableKey);
        ensureReady(table);
        int pageSize = normalizePageSize(req == null ? null : req.getPageSize());
        int page = req == null || req.getPage() == null || req.getPage().intValue() < 1
                ? 1 : req.getPage().intValue();
        SqlWhere where = buildWhere(table, req, null);
        Integer total = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo." + table.table + where.sql,
                Integer.class,
                where.args.toArray());
        int totalCount = total == null ? 0 : total.intValue();
        int offset = (page - 1) * pageSize;
        List<Object> args = new ArrayList<Object>(where.args);
        args.add(Integer.valueOf(offset));
        args.add(Integer.valueOf(pageSize));
        String sql = "SELECT " + table.selectList() + " FROM dbo." + table.table + where.sql
                + " ORDER BY " + table.quote(table.columns[0])
                + " OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
        List<Map<String, String>> rows = jdbc.query(sql, args.toArray(), (rs, rowNum) -> readRow(rs, table));
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("title", table.title);
        out.put("columns", Arrays.asList(table.columns));
        out.put("page", Integer.valueOf(page));
        out.put("pageSize", Integer.valueOf(pageSize));
        out.put("total", Integer.valueOf(totalCount));
        out.put("rows", rows);
        return out;
    }

    public Map<String, Object> options(String tableKey, MtrMirrorQueryRequest req) {
        TableDef table = requireTable(tableKey);
        ensureReady(table);
        String column = req == null ? null : req.getColumn();
        if (!table.hasColumn(column)) {
            throw new IllegalArgumentException("列名无效");
        }
        SqlWhere where = buildWhere(table, req, column);
        String search = req.getSearch() == null ? "" : req.getSearch().trim();
        StringBuilder sql = new StringBuilder();
        sql.append("SELECT DISTINCT TOP ").append(OPTION_LIMIT + 1).append(" ")
                .append(table.quote(column)).append(" AS v FROM dbo.").append(table.table)
                .append(where.sql);
        List<Object> args = new ArrayList<Object>(where.args);
        if (!search.isEmpty()) {
            sql.append(where.sql.isEmpty() ? " WHERE " : " AND ");
            sql.append(likeExpr(table, column)).append(" LIKE ? ESCAPE '\\'");
            args.add("%" + escapeLike(search) + "%");
        }
        sql.append(" ORDER BY ").append(table.quote(column));
        List<String> values = jdbc.query(sql.toString(), args.toArray(), (rs, rowNum) -> formatCell(rs.getObject("v")));
        boolean truncated = values.size() > OPTION_LIMIT;
        if (truncated) {
            values = new ArrayList<String>(values.subList(0, OPTION_LIMIT));
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("column", column);
        out.put("values", values);
        out.put("truncated", Boolean.valueOf(truncated));
        return out;
    }

    public void exportAll(String tableKey, MtrMirrorQueryRequest req, HttpServletResponse response) throws Exception {
        TableDef table = requireTable(tableKey);
        ensureReady(table);
        String fileName = table.title + ".xlsx";
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8.name()).replace("+", "%20");
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encoded);
        SXSSFWorkbook wb = new SXSSFWorkbook(200);
        wb.setCompressTempFiles(true);
        try {
            Sheet sheet = wb.createSheet(table.title);
            Row header = sheet.createRow(0);
            for (int i = 0; i < table.columns.length; i++) {
                header.createCell(i).setCellValue(table.columns[i]);
            }
            final int[] rowIndex = new int[] {1};
            jdbc.query("SELECT " + table.selectList() + " FROM dbo." + table.table
                            + " ORDER BY " + table.quote(table.columns[0]),
                    (ResultSet rs) -> {
                        while (rs.next()) {
                            Row row = sheet.createRow(rowIndex[0]++);
                            Map<String, String> data = readRow(rs, table);
                            for (int c = 0; c < table.columns.length; c++) {
                                row.createCell(c).setCellValue(data.get(table.columns[c]));
                            }
                        }
                        return null;
                    });
            OutputStream out = response.getOutputStream();
            wb.write(out);
            out.flush();
        } finally {
            wb.dispose();
            wb.close();
        }
    }

    private void ensureReady(TableDef table) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(1) FROM sys.tables WHERE name = ?",
                Integer.class,
                table.table);
        if (n == null || n.intValue() <= 0) {
            throw new IllegalArgumentException(table.title + "尚未复制到主库");
        }
        columnKinds(table);
    }

    private TableDef requireTable(String tableKey) {
        TableDef table = TABLES.get(tableKey == null ? "" : tableKey.trim());
        if (table == null) {
            throw new IllegalArgumentException("未知查询表");
        }
        return table;
    }

    private static int normalizePageSize(Integer pageSize) {
        if (pageSize != null && (pageSize.intValue() == 100 || pageSize.intValue() == 200 || pageSize.intValue() == 500)) {
            return pageSize.intValue();
        }
        return 100;
    }

    private SqlWhere buildWhere(TableDef table, MtrMirrorQueryRequest req, String skipColumn) {
        SqlWhere where = new SqlWhere();
        Map<String, String> likes = req == null ? null : req.getLikes();
        Map<String, List<String>> filters = req == null ? null : req.getFilters();
        StringBuilder sql = new StringBuilder();
        if (likes != null) {
            for (Map.Entry<String, String> entry : likes.entrySet()) {
                String column = entry.getKey();
                if (!table.hasColumn(column) || (skipColumn != null && skipColumn.equals(column))) {
                    continue;
                }
                String text = entry.getValue() == null ? "" : entry.getValue().trim();
                if (text.isEmpty()) {
                    continue;
                }
                sql.append(sql.length() == 0 ? " WHERE " : " AND ");
                sql.append(likeExpr(table, column)).append(" LIKE ? ESCAPE '\\'");
                where.args.add("%" + escapeLike(text) + "%");
            }
        }
        if (filters == null || filters.isEmpty()) {
            where.sql = sql.toString();
            return where;
        }
        for (Map.Entry<String, List<String>> entry : filters.entrySet()) {
            String column = entry.getKey();
            if (!table.hasColumn(column) || (skipColumn != null && skipColumn.equals(column))) {
                continue;
            }
            List<String> raw = entry.getValue();
            if (raw == null) {
                continue;
            }
            LinkedHashSet<String> values = new LinkedHashSet<String>();
            boolean includeEmpty = false;
            for (int i = 0; i < raw.size(); i++) {
                String v = raw.get(i);
                if (v == null || v.isEmpty()) {
                    includeEmpty = true;
                } else {
                    values.add(v);
                }
            }
            if (!includeEmpty && values.isEmpty()) {
                sql.append(sql.length() == 0 ? " WHERE " : " AND ");
                sql.append("1 = 0");
                continue;
            }
            if (values.size() > MAX_FILTER_VALUES) {
                throw new IllegalArgumentException("单列筛选请输入关键字或只选一项");
            }
            sql.append(sql.length() == 0 ? " WHERE " : " AND ");
            if (includeEmpty && values.isEmpty()) {
                sql.append(emptyPredicate(table, column));
            } else if (!values.isEmpty() && !includeEmpty) {
                sql.append(equalExpr(table, column)).append(" = ?");
                where.args.add(bindValue(kindOf(table, column), values.iterator().next()));
            } else {
                sql.append("(").append(emptyPredicate(table, column)).append(" OR ")
                        .append(equalExpr(table, column)).append(" = ?)");
                where.args.add(bindValue(kindOf(table, column), values.iterator().next()));
            }
        }
        where.sql = sql.toString();
        return where;
    }

    private String emptyPredicate(TableDef table, String column) {
        ColKind kind = kindOf(table, column);
        String quoted = table.quote(column);
        if (kind == ColKind.STRING) {
            return "(" + quoted + " IS NULL OR " + quoted + " = N'')";
        }
        return quoted + " IS NULL";
    }

    private String equalExpr(TableDef table, String column) {
        if (kindOf(table, column) == ColKind.DATETIME) {
            return likeExpr(table, column);
        }
        return table.quote(column);
    }

    private String likeExpr(TableDef table, String column) {
        ColKind kind = kindOf(table, column);
        String quoted = table.quote(column);
        if (kind == ColKind.STRING) {
            return quoted;
        }
        if (kind == ColKind.DATETIME) {
            return "CONVERT(NVARCHAR(30), " + quoted + ", 121)";
        }
        return "CONVERT(NVARCHAR(50), " + quoted + ")";
    }

    private Object bindValue(ColKind kind, String value) {
        if (kind == ColKind.NUMBER) {
            try {
                if (value.indexOf('.') >= 0) {
                    return Double.valueOf(value);
                }
                return Long.valueOf(value);
            } catch (NumberFormatException ex) {
                return value;
            }
        }
        if (kind == ColKind.BIT) {
            if ("1".equals(value) || "true".equalsIgnoreCase(value)) {
                return Integer.valueOf(1);
            }
            if ("0".equals(value) || "false".equalsIgnoreCase(value)) {
                return Integer.valueOf(0);
            }
        }
        return value;
    }

    private ColKind kindOf(TableDef table, String column) {
        Map<String, ColKind> kinds = columnKinds(table);
        ColKind kind = kinds.get(column);
        return kind == null ? ColKind.STRING : kind;
    }

    private Map<String, ColKind> columnKinds(TableDef table) {
        Map<String, ColKind> cached = columnKinds.get(table.table);
        if (cached != null) {
            return cached;
        }
        Map<String, ColKind> loaded = new LinkedHashMap<String, ColKind>();
        jdbc.query(
                "SELECT c.name, t.name AS typ FROM sys.columns c "
                        + "JOIN sys.types t ON c.user_type_id = t.user_type_id "
                        + "WHERE c.object_id = OBJECT_ID(?)",
                new Object[] {"dbo." + table.table},
                (rs) -> {
                    while (rs.next()) {
                        String name = rs.getString("name");
                        if (table.hasColumn(name)) {
                            loaded.put(name, ColKind.fromSqlType(rs.getString("typ")));
                        }
                    }
                    return null;
                });
        if (!loaded.isEmpty()) {
            columnKinds.put(table.table, loaded);
        }
        return loaded;
    }

    private static String quoteIdent(String column) {
        return "[" + column.replace("]", "]]") + "]";
    }

    private static String escapeLike(String text) {
        return text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_").replace("[", "\\[");
    }

    private static Map<String, String> readRow(ResultSet rs, TableDef table) throws java.sql.SQLException {
        Map<String, String> row = new LinkedHashMap<String, String>();
        for (int i = 0; i < table.columns.length; i++) {
            String col = table.columns[i];
            row.put(col, formatCell(rs.getObject(col)));
        }
        return row;
    }

    private static String formatCell(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof Timestamp) {
            return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS").format((Timestamp) value);
        }
        if (value instanceof Date) {
            return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS").format((Date) value);
        }
        return String.valueOf(value);
    }

    private enum ColKind {
        STRING, NUMBER, BIT, DATETIME;

        static ColKind fromSqlType(String typ) {
            if (typ == null) {
                return STRING;
            }
            String t = typ.toLowerCase();
            if ("bit".equals(t)) {
                return BIT;
            }
            if ("date".equals(t) || "datetime".equals(t) || "datetime2".equals(t)
                    || "smalldatetime".equals(t) || "datetimeoffset".equals(t) || "time".equals(t)) {
                return DATETIME;
            }
            if ("bigint".equals(t) || "int".equals(t) || "smallint".equals(t) || "tinyint".equals(t)
                    || "decimal".equals(t) || "numeric".equals(t) || "float".equals(t)
                    || "real".equals(t) || "money".equals(t) || "smallmoney".equals(t)) {
                return NUMBER;
            }
            return STRING;
        }
    }

    private static final class SqlWhere {
        String sql = "";
        final List<Object> args = new ArrayList<Object>();
    }

    private static final class TableDef {
        final String key;
        final String table;
        final String title;
        final String[] columns;
        final LinkedHashSet<String> columnSet;

        TableDef(String key, String table, String title, String... columns) {
            this.key = key;
            this.table = table;
            this.title = title;
            this.columns = columns;
            this.columnSet = new LinkedHashSet<String>(Arrays.asList(columns));
        }

        boolean hasColumn(String column) {
            return column != null && columnSet.contains(column);
        }

        String quote(String column) {
            return quoteIdent(column);
        }

        String selectList() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < columns.length; i++) {
                if (i > 0) {
                    sb.append(',');
                }
                sb.append(quoteIdent(columns[i]));
            }
            return sb.toString();
        }
    }
}
