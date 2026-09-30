package com.pva.bottleneck;

import com.microsoft.sqlserver.jdbc.SQLServerBulkCopy;
import com.microsoft.sqlserver.jdbc.SQLServerBulkCopyOptions;
import com.microsoft.sqlserver.jdbc.SQLServerConnection;
import com.pva.excel.PvaBulkData;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 瓶颈明细大批量写入：SQL Server BulkCopy + 表锁，比 batchUpdate 快一个数量级。
 */
public class BnBulkInserter {

    static final int FLUSH_ROWS = 6000;
    private static final BigDecimal DECIMAL_MAX = new BigDecimal("999999999999.999999");
    private static final BigDecimal DECIMAL_MIN = DECIMAL_MAX.negate();

    private final JdbcTemplate jdbcTemplate;
    private final String table;
    private final List<String> columns;
    private final int[] jdbcTypes;
    private final int[] precision;
    private final int[] scale;
    private final List<Object[]> buffer = new ArrayList<Object[]>();

    BnBulkInserter(JdbcTemplate jdbcTemplate, String table, String[] columns, int[] jdbcTypes) {
        this.jdbcTemplate = jdbcTemplate;
        this.table = table;
        this.columns = Arrays.asList(columns);
        this.jdbcTypes = jdbcTypes;
        this.precision = new int[jdbcTypes.length];
        this.scale = new int[jdbcTypes.length];
        for (int i = 0; i < jdbcTypes.length; i++) {
            String col = columns[i];
            int t = jdbcTypes[i];
            if (t == Types.NVARCHAR) {
                precision[i] = BnColumnMeta.nvarcharLength(col);
            } else if (t == Types.DECIMAL) {
                precision[i] = 18;
                scale[i] = BnColumnMeta.decimalScale(col);
            } else if (t == Types.TIMESTAMP || t == microsoft.sql.Types.DATETIME) {
                precision[i] = 23;
                scale[i] = 3;
            } else if (t == Types.INTEGER) {
                precision[i] = 0;
                scale[i] = 0;
            } else {
                precision[i] = 0;
                scale[i] = 0;
            }
        }
    }

    public void add(Object... row) {
        if (row.length != columns.size()) {
            throw new IllegalStateException(table + " 列数不匹配：期望 " + columns.size() + "，实际 " + row.length);
        }
        Object[] normalized = new Object[row.length];
        for (int i = 0; i < row.length; i++) {
            normalized[i] = normalizeValue(jdbcTypes[i], precision[i], scale[i], row[i]);
        }
        buffer.add(normalized);
        if (buffer.size() >= FLUSH_ROWS) {
            flush(false);
        }
    }

    private static Object normalizeValue(int jdbcType, int prec, int sc, Object val) {
        if (val == null) {
            return null;
        }
        if (jdbcType == Types.NVARCHAR && val instanceof String) {
            String s = (String) val;
            if (prec > 0 && s.length() > prec) {
                return s.substring(0, prec);
            }
            return s;
        }
        if (jdbcType == Types.DECIMAL) {
            BigDecimal d = toDecimal(val);
            if (d == null) {
                return null;
            }
            int scale = sc > 0 ? sc : 6;
            d = d.setScale(scale, RoundingMode.HALF_UP).stripTrailingZeros();
            if (d.compareTo(DECIMAL_MAX) > 0) {
                return DECIMAL_MAX;
            }
            if (d.compareTo(DECIMAL_MIN) < 0) {
                return DECIMAL_MIN;
            }
            return d;
        }
        return val;
    }

    private static BigDecimal toDecimal(Object val) {
        if (val instanceof BigDecimal) {
            return (BigDecimal) val;
        }
        if (val instanceof Long || val instanceof Integer || val instanceof Short || val instanceof Byte) {
            return BigDecimal.valueOf(((Number) val).longValue());
        }
        if (val instanceof Number) {
            double n = ((Number) val).doubleValue();
            if (Double.isNaN(n) || Double.isInfinite(n)) {
                return null;
            }
            return new BigDecimal(Double.toString(n));
        }
        if (val instanceof String) {
            String s = ((String) val).trim().replace(",", "");
            if (s.isEmpty() || "-".equals(s)) {
                return null;
            }
            try {
                return new BigDecimal(s);
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        return null;
    }

    public int finish() {
        flush(true);
        return written;
    }

    private int written = 0;

    private void flush(boolean force) {
        if (buffer.isEmpty() || (!force && buffer.size() < FLUSH_ROWS)) {
            return;
        }
        final List<Object[]> payload = new ArrayList<Object[]>(buffer);
        buffer.clear();
        Integer n = jdbcTemplate.execute((ConnectionCallback<Integer>) conn -> {
            Connection nativeConn = conn;
            if (conn.isWrapperFor(SQLServerConnection.class)) {
                nativeConn = conn.unwrap(SQLServerConnection.class);
            }
            SQLServerBulkCopyOptions options = new SQLServerBulkCopyOptions();
            options.setBulkCopyTimeout(900);
            options.setBatchSize(8000);
            options.setKeepNulls(true);
            options.setTableLock(true);
            options.setUseInternalTransaction(false);
            PvaBulkData bulkData = new PvaBulkData(columns, jdbcTypes, precision, scale, payload);
            try (SQLServerBulkCopy bulk = new SQLServerBulkCopy(nativeConn)) {
                bulk.setBulkCopyOptions(options);
                bulk.setDestinationTableName("dbo." + table);
                for (int i = 0; i < columns.size(); i++) {
                    bulk.addColumnMapping(i + 1, columns.get(i));
                }
                bulk.writeToServer(bulkData);
            } catch (SQLException ex) {
                throw new IllegalStateException("BulkCopy " + table + " 列=" + columns + ": " + ex.getMessage(), ex);
            }
            return payload.size();
        });
        written += n == null ? 0 : n;
    }

    static int[] types(int count, int type) {
        int[] out = new int[count];
        for (int i = 0; i < count; i++) {
            out[i] = type;
        }
        return out;
    }

    public static int[] mix(int... types) {
        return types;
    }
}
