package com.poi.schema;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 日志列表查询公共能力：短超时、OFFSET/FETCH、有界 COUNT、禁止默认拉大字段。
 * 目标：单次列表接口 &lt; 3 秒。
 */
public final class LogQuerySupport {

    /** 查询语句超时（秒） */
    public static final int QUERY_TIMEOUT_SEC = 3;

    /** 单页最大条数 */
    public static final int MAX_PAGE_SIZE = 50;

    /** COUNT 上限：超过则返回该值并标记 truncated */
    public static final int COUNT_CAP = 5000;

    private LogQuerySupport() {
    }

    public static JdbcTemplate jdbc(DataSource ds) {
        JdbcTemplate jt = new JdbcTemplate(ds);
        jt.setQueryTimeout(QUERY_TIMEOUT_SEC);
        return jt;
    }

    public static int pageNo(int page) {
        return Math.max(page, 1);
    }

    public static int pageSize(int size) {
        return Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
    }

    public static long offset(int pageNo, int pageSize) {
        return (long) (pageNo - 1) * pageSize;
    }

    /**
     * 有界计数：只数到 COUNT_CAP，避免大表全扫。
     * @return [0]=显示用 total（可能被封顶），[1]=1 表示已封顶
     */
    public static long[] countCapped(DataSource ds, String fromAndWhere, Object... args) {
        String sql = "SELECT COUNT_BIG(1) FROM ("
                + " SELECT TOP (" + COUNT_CAP + ") 1 AS x FROM " + fromAndWhere
                + ") c";
        try (Connection conn = ds.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            conn.setNetworkTimeout(Runnable::run, QUERY_TIMEOUT_SEC * 1000);
            ps.setQueryTimeout(QUERY_TIMEOUT_SEC);
            for (int i = 0; i < args.length; i++) {
                ps.setObject(i + 1, args[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                long n = 0L;
                if (rs.next()) {
                    n = rs.getLong(1);
                }
                return new long[]{n, n >= COUNT_CAP ? 1L : 0L};
            }
        } catch (Exception e) {
            // 超时或失败时退回分区估算 / 0，不拖垮接口
            return new long[]{approxRows(ds, extractTableName(fromAndWhere)), 1L};
        }
    }

    /** 无过滤条件时用分区行数估算（毫秒级） */
    public static long approxRows(DataSource ds, String table) {
        if (!StringUtils.hasText(table)) return 0L;
        String sql = "SELECT SUM(row_count) FROM sys.dm_db_partition_stats "
                + "WHERE object_id = OBJECT_ID(?) AND index_id IN (0,1)";
        try {
            JdbcTemplate jt = jdbc(ds);
            Long n = jt.queryForObject(sql, Long.class, "dbo." + table.trim());
            return n == null ? 0L : n;
        } catch (Exception e) {
            return 0L;
        }
    }

    /**
     * OFFSET/FETCH 列表（按 id DESC）。columns 勿含 NVARCHAR(MAX) 大字段。
     */
    public static List<Map<String, Object>> pageByIdDesc(
            DataSource ds, String table, String columns, String whereSql,
            long offset, int limit, Object... args) {
        String sql = "SELECT " + columns + " FROM dbo." + table + " t "
                + (StringUtils.hasText(whereSql) ? whereSql : "")
                + " ORDER BY t.id DESC "
                + " OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
        List<Object> all = new ArrayList<>();
        if (args != null) {
            for (Object a : args) all.add(a);
        }
        all.add(offset);
        all.add(limit);
        return queryMaps(ds, sql, all.toArray());
    }

    public static List<Map<String, Object>> queryMaps(DataSource ds, String sql, Object... args) {
        List<Map<String, Object>> out = new ArrayList<>();
        try (Connection conn = ds.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            try {
                conn.setNetworkTimeout(Runnable::run, QUERY_TIMEOUT_SEC * 1000);
            } catch (Exception ignore) {
                /* 部分驱动不支持 */
            }
            ps.setQueryTimeout(QUERY_TIMEOUT_SEC);
            for (int i = 0; i < args.length; i++) {
                ps.setObject(i + 1, args[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData meta = rs.getMetaData();
                int cols = meta.getColumnCount();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int c = 1; c <= cols; c++) {
                        row.put(meta.getColumnLabel(c), rs.getObject(c));
                    }
                    out.add(row);
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("日志查询超时或失败（限 " + QUERY_TIMEOUT_SEC + " 秒）: " + e.getMessage(), e);
        }
        return out;
    }

    public static Map<String, Object> pageResult(int pageNo, int pageSize, long total,
                                                 boolean totalTruncated, List<Map<String, Object>> list) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("total", total);
        out.put("totalTruncated", totalTruncated);
        out.put("page", pageNo);
        out.put("size", pageSize);
        out.put("list", list);
        out.put("queryTimeoutSec", QUERY_TIMEOUT_SEC);
        return out;
    }

    public static String toCamel(String col) {
        if (!StringUtils.hasText(col) || !col.contains("_")) return col;
        StringBuilder sb = new StringBuilder();
        boolean up = false;
        for (char c : col.toCharArray()) {
            if (c == '_') {
                up = true;
                continue;
            }
            sb.append(up ? Character.toUpperCase(c) : c);
            up = false;
        }
        return sb.toString();
    }

    private static String extractTableName(String fromAndWhere) {
        if (!StringUtils.hasText(fromAndWhere)) return null;
        String s = fromAndWhere.trim();
        if (s.regionMatches(true, 0, "dbo.", 0, 4)) {
            s = s.substring(4);
        }
        int sp = s.indexOf(' ');
        return sp > 0 ? s.substring(0, sp).trim() : s;
    }

    /** 探测表是否存在（带超时） */
    public static boolean tableExists(DataSource ds, String table) {
        try {
            Integer n = jdbc(ds).queryForObject(
                    "SELECT COUNT(1) FROM sys.objects WHERE object_id = OBJECT_ID(?) AND type = 'U'",
                    Integer.class, "dbo." + table);
            return n != null && n > 0;
        } catch (Exception e) {
            return false;
        }
    }

    public static void applyStatementTimeout(Statement st) throws Exception {
        st.setQueryTimeout(QUERY_TIMEOUT_SEC);
    }
}
