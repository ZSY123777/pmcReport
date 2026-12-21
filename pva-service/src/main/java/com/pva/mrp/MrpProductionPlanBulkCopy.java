package com.pva.mrp;

import com.microsoft.sqlserver.jdbc.SQLServerBulkCopy;
import com.microsoft.sqlserver.jdbc.SQLServerBulkCopyOptions;
import com.microsoft.sqlserver.jdbc.SQLServerConnection;
import com.pva.excel.PvaBulkData;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** mrp_production_plan 机种产销长表 BulkCopy 写入（替代逐批 INSERT）。 */
final class MrpProductionPlanBulkCopy {

    private static final String TABLE = "mrp_production_plan";
    private static final int FLUSH_ROWS = 8000;

    private static final String[] COLUMNS = {
            "Id", "UploadBatch", "SourceKind", "FileId", "PeriodKey", "SourceFile",
            "SuiteSeq", "MetricSlot", "SuiteAnchorExcelRow", "PeriodColOrd", "ExcelRow",
            "Dept", "Rate", "Pc", "ProjectCode", "RdZhPc", "SmMm", "Platform", "MajorModel",
            "ModelDpMrp", "Customer", "Config", "LastMonthOpenWo", "WipModuleOutput",
            "ModuleStock", "VimStock", "OpenSalesPo", "TotalYield", "TotalCycle", "PicVersion",
            "Multiplier", "SalesForecastPlant",
            "SalesForecastQty", "BottleneckQty", "OpticsYield", "ModuleYield", "OpticsCycle", "ModuleCycle",
            "OpticsPlant1000", "OpticsPlant2000", "OpticsPlant5000", "OpticsPlant6000",
            "OpticsPlantHuaiAn", "OpticsPlantVietnam",
            "ModulePlant1000", "ModulePlant2000", "ModulePlant5000", "ModulePlant6000",
            "ModulePlantHuaiAn", "ModulePlantVietnam",
            "Metric", "TimeLabel", "BucketStart", "BucketType",
            "PlanQty", "ValueRaw", "ItemType", "UploadTime", "UpdatedBy", "UpdatedAt"
    };

    private static final int[] JDBC_TYPES = {
            microsoft.sql.Types.GUID, Types.NVARCHAR, Types.NVARCHAR, Types.INTEGER, Types.NVARCHAR, Types.NVARCHAR,
            Types.INTEGER, Types.SMALLINT, Types.INTEGER, Types.INTEGER, Types.INTEGER,
            Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR,
            Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR,
            Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR, Types.DECIMAL,
            Types.NVARCHAR, Types.NVARCHAR, Types.NVARCHAR,
            // 销售预测 / 瓶颈物料 / 良率 / 周期
            Types.DECIMAL, Types.DECIMAL, Types.DECIMAL, Types.DECIMAL, Types.DECIMAL, Types.DECIMAL,
            // 12 个投产厂别占比
            Types.DECIMAL, Types.DECIMAL, Types.DECIMAL, Types.DECIMAL,
            Types.DECIMAL, Types.DECIMAL,
            Types.DECIMAL, Types.DECIMAL, Types.DECIMAL, Types.DECIMAL,
            Types.DECIMAL, Types.DECIMAL,
            Types.NVARCHAR, Types.NVARCHAR, Types.DATE, Types.NVARCHAR,
            Types.DECIMAL, Types.NVARCHAR, Types.NVARCHAR, Types.TIMESTAMP, Types.NVARCHAR,
            Types.TIMESTAMP
    };

    /** BulkCopy 不允许 precision=0（GUID/DATE/INT 须给有效长度）。 */
    private static final int[] PRECISION = {
            36, 30, 30, 10, 20, 200,
            10, 5, 10, 10, 10,
            80, 200, 50, 50, 50, 50, 50, 50, 80,
            100, 500, 50, 50, 50, 50, 50, 500, 8, 50,
            50, 20,
            // 销售预测 DECIMAL(18,4) / 瓶颈物料 DECIMAL(18,4) / 良率 DECIMAL(9,6) / 周期 DECIMAL(8,2)
            18, 18, 9, 9, 8, 8,
            // 12 个投产厂别占比 DECIMAL(9,6)
            9, 9, 9, 9, 9, 9,
            9, 9, 9, 9, 9, 9,
            120, 80, 10, 10,
            18, 500, 50, 23, 80, 23
    };

    private static final int[] SCALE = {
            0, 0, 0, 0, 0, 0,
            0, 0, 0, 0, 0,
            0, 0, 0, 0, 0, 0, 0, 0, 0,
            0, 0, 0, 0, 0, 0, 0, 0, 2, 0,
            0, 0,
            // 销售预测 / 瓶颈物料 / 良率 / 周期
            4, 4, 6, 6, 2, 2,
            // 12 个投产厂别占比
            6, 6, 6, 6, 6, 6,
            6, 6, 6, 6, 6, 6,
            0, 0, 0, 0,
            4, 0, 0, 3, 0, 3
    };

    /** 按列名定位 DATETIME 列，避免手写索引与列清单错位。 */
    private static final int IDX_UPLOAD_TIME = Arrays.asList(COLUMNS).indexOf("UploadTime");
    private static final int IDX_UPDATED_AT = Arrays.asList(COLUMNS).indexOf("UpdatedAt");

    private MrpProductionPlanBulkCopy() {
    }

    static void writeAll(JdbcTemplate jdbc, List<Object[]> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        List<String> colList = Arrays.asList(COLUMNS);
        for (int from = 0; from < rows.size(); from += FLUSH_ROWS) {
            int to = Math.min(from + FLUSH_ROWS, rows.size());
            List<Object[]> chunk = new ArrayList<>(to - from);
            for (int i = from; i < to; i++) {
                chunk.add(normalizeRow(rows.get(i)));
            }
            flushChunk(jdbc, colList, chunk);
        }
    }

    private static Object[] normalizeRow(Object[] row) {
        Object[] out = row.clone();
        if (out[0] instanceof String) {
            out[0] = UUID.fromString(((String) out[0]).trim());
        }
        normalizeDateTimeColumn(out, IDX_UPLOAD_TIME);
        normalizeDateTimeColumn(out, IDX_UPDATED_AT);
        return out;
    }

    private static void normalizeDateTimeColumn(Object[] row, int index) {
        if (row[index] instanceof Timestamp) {
            Timestamp ts = (Timestamp) row[index];
            row[index] = new Timestamp((ts.getTime() / 1000L) * 1000L);
        }
    }

    private static void flushChunk(JdbcTemplate jdbc, List<String> columns, List<Object[]> payload) {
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
            PvaBulkData bulkData = new PvaBulkData(columns, JDBC_TYPES, PRECISION, SCALE, payload);
            try (SQLServerBulkCopy bulk = new SQLServerBulkCopy(nativeConn)) {
                bulk.setBulkCopyOptions(options);
                bulk.setDestinationTableName("dbo." + TABLE);
                for (int i = 0; i < columns.size(); i++) {
                    bulk.addColumnMapping(i + 1, columns.get(i));
                }
                bulk.writeToServer(bulkData);
            } catch (SQLException ex) {
                throw new IllegalStateException("BulkCopy " + TABLE + ": " + ex.getMessage(), ex);
            }
            return null;
        });
    }
}