package com.pva.mrp;

import com.microsoft.sqlserver.jdbc.SQLServerBulkCopy;
import com.microsoft.sqlserver.jdbc.SQLServerBulkCopyOptions;
import com.microsoft.sqlserver.jdbc.SQLServerConnection;
import com.pva.excel.PvaBulkData;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** 基础数据（库存/制程）BulkCopy：几万行秒级写入，替代逐行 batchUpdate。 */
final class MrpBaseDataBulkCopy {

    private static final int FLUSH_ROWS = 8000;

    private MrpBaseDataBulkCopy() {
    }

    static void write(JdbcTemplate jdbc, String table, List<String> columns,
            int[] jdbcTypes, int[] precision, int[] scale, List<Object[]> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        for (int from = 0; from < rows.size(); from += FLUSH_ROWS) {
            int to = Math.min(from + FLUSH_ROWS, rows.size());
            List<Object[]> chunk = new ArrayList<>(to - from);
            for (int i = from; i < to; i++) {
                chunk.add(normalizeRow(clipStrings(rows.get(i), precision)));
            }
            flushChunk(jdbc, table, columns, jdbcTypes, precision, scale, chunk);
        }
    }

    private static Object[] normalizeRow(Object[] row) {
        Object[] out = row.clone();
        if (out[0] instanceof String) {
            out[0] = UUID.fromString(((String) out[0]).trim());
        }
        return out;
    }

    /** 按列宽截断字符串，避免 BulkCopy/INSERT 因超长失败。 */
    static Object[] clipStrings(Object[] row, int[] precision) {
        Object[] out = row.clone();
        for (int i = 0; i < out.length && i < precision.length; i++) {
            if (out[i] instanceof String) {
                String s = (String) out[i];
                int max = precision[i];
                if (max > 0 && s.length() > max) {
                    out[i] = s.substring(0, max);
                }
            }
        }
        return out;
    }

    private static void flushChunk(JdbcTemplate jdbc, String table, List<String> columns,
            int[] jdbcTypes, int[] precision, int[] scale, List<Object[]> payload) {
        jdbc.execute((ConnectionCallback<Void>) conn -> {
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
                throw new IllegalStateException("BulkCopy " + table + ": " + ex.getMessage(), ex);
            }
            return null;
        });
    }

    /** 库存表列定义（与 mrp_stock_opo 一致）。 */
    static final List<String> STOCK_COLUMNS = Arrays.asList(
            "id", "plant", "material_no", "version", "material_desc", "machine_model",
            "storage_location", "location_desc", "mes_qc_qty", "stock_qty", "reserved_qty",
            "stock_summary", "intercompany_open_qty", "prpo_pending_qty", "rd_opr_qty",
            "po_executing_qty", "unit_price", "shipped_qty", "in_transit_qty", "so_open_qty",
            "eta_date", "import_date", "upload_batch", "source_file", "updated_by", "updated_at");

    static final int[] STOCK_TYPES = {
            microsoft.sql.Types.GUID, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR,
            Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.DECIMAL, Types.DECIMAL, Types.DECIMAL,
            Types.DECIMAL, Types.DECIMAL, Types.DECIMAL, Types.DECIMAL, Types.DECIMAL, Types.DECIMAL,
            Types.DECIMAL, Types.DECIMAL, Types.DECIMAL, Types.DATE, Types.DATE, Types.NVARCHAR,
            Types.NVARCHAR, Types.NVARCHAR, Types.TIMESTAMP
    };

    static final int[] STOCK_PRECISION = {
            36, 20, 50, 10, 500, 50, 50, 200, 18, 18, 18, 18, 18, 18, 18, 18, 18, 18, 18, 18,
            10, 10, 30, 200, 80, 23
    };

    static final int[] STOCK_SCALE = {
            0, 0, 0, 0, 0, 0, 0, 0, 4, 4, 4, 4, 4, 4, 4, 4, 6, 4, 4, 4, 0, 0, 0, 0, 0, 3
    };

    /** 制程表列定义（一行 = 项目组 × 制程 × 周次）。 */
    static final List<String> ROUTING_COLUMNS = Arrays.asList(
            "id", "machine_model", "project_name", "project_code", "pc", "prev_process",
            "main_process", "process_end_part", "process_plant", "cycle_weeks", "row_ord",
            "time_label", "bucket_start", "yield_rate",
            "upload_batch", "source_file", "updated_by", "updated_at");

    static final int[] ROUTING_TYPES = {
            microsoft.sql.Types.GUID, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR,
            Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.DECIMAL, Types.INTEGER,
            Types.NVARCHAR, Types.DATE, Types.DECIMAL,
            Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.TIMESTAMP
    };

    static final int[] ROUTING_PRECISION = {
            36, 200, 300, 50, 80, 50, 50, 200, 20, 4, 10,
            80, 10, 9,
            30, 200, 80, 23
    };

    static final int[] ROUTING_SCALE = {
            0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0,
            0, 0, 6,
            0, 0, 0, 3
    };
}
