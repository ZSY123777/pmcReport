package com.pva.arrivalplanbitable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Repository
public class ArrivalPlanBitableStore {

    private static final Logger log = LoggerFactory.getLogger(ArrivalPlanBitableStore.class);

    private final JdbcTemplate jdbc;

    public ArrivalPlanBitableStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void ensureTables() {
        if (!tableExists("PVA_ArrivalPlanBitable")) {
            jdbc.execute(
                    "IF OBJECT_ID(N'dbo.PVA_ArrivalPlanBitable', N'U') IS NULL "
                            + "CREATE TABLE dbo.PVA_ArrivalPlanBitable ("
                            + "Id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY, "
                            + "FeishuRecordId NVARCHAR(64) NULL, "
                            + "PartNo NVARCHAR(80) NOT NULL, "
                            + "PlanYear INT NOT NULL, "
                            + "PeriodLabel NVARCHAR(40) NOT NULL, "
                            + "Quantity DECIMAL(18,4) NOT NULL DEFAULT 0, "
                            + "SyncBatchId NVARCHAR(40) NOT NULL, "
                            + "SyncedAt DATETIME NOT NULL DEFAULT GETDATE())");
        } else {
            upgradeDataTableIfNeeded();
        }
        if (!tableExists("PVA_ArrivalPlanBitable_SyncLog")) {
            jdbc.execute(
                    "IF OBJECT_ID(N'dbo.PVA_ArrivalPlanBitable_SyncLog', N'U') IS NULL "
                            + "CREATE TABLE dbo.PVA_ArrivalPlanBitable_SyncLog ("
                            + "Id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY, "
                            + "SyncBatchId NVARCHAR(40) NOT NULL, "
                            + "TriggerType NVARCHAR(20) NOT NULL, "
                            + "TriggeredBy NVARCHAR(80) NULL, "
                            + "Status NVARCHAR(20) NOT NULL, "
                            + "RowFetched INT NOT NULL DEFAULT 0, "
                            + "RowStored INT NOT NULL DEFAULT 0, "
                            + "RowSkipped INT NOT NULL DEFAULT 0, "
                            + "Message NVARCHAR(1000) NULL, "
                            + "StartedAt DATETIME NOT NULL, "
                            + "FinishedAt DATETIME NULL, "
                            + "DurationMs BIGINT NULL)");
        }
        log.info("PVA_ArrivalPlanBitable 表结构已就绪（年份 + 归属时间）");
    }

    private void upgradeDataTableIfNeeded() {
        if (!columnExists("PVA_ArrivalPlanBitable", "PlanYear")) {
            jdbc.execute("ALTER TABLE dbo.PVA_ArrivalPlanBitable ADD PlanYear INT NULL");
        }
        if (!columnExists("PVA_ArrivalPlanBitable", "PeriodLabel")) {
            jdbc.execute("ALTER TABLE dbo.PVA_ArrivalPlanBitable ADD PeriodLabel NVARCHAR(40) NULL");
        }
        if (columnExists("PVA_ArrivalPlanBitable", "ArrivalDate")) {
            try {
                jdbc.execute("ALTER TABLE dbo.PVA_ArrivalPlanBitable ALTER COLUMN ArrivalDate DATE NULL");
            } catch (Exception ex) {
                log.debug("ArrivalDate 改可空跳过: {}", ex.getMessage());
            }
        }
    }

    @Transactional
    public void replaceAll(String batchId, List<ArrivalPlanBitableRow> rows, LocalDateTime syncedAt) {
        ensureTables();
        jdbc.update("DELETE FROM dbo.PVA_ArrivalPlanBitable");
        if (!rows.isEmpty()) {
            jdbc.batchUpdate(
                    "INSERT INTO dbo.PVA_ArrivalPlanBitable "
                            + "(FeishuRecordId, PartNo, PlanYear, PeriodLabel, Quantity, SyncBatchId, SyncedAt) "
                            + "VALUES (?,?,?,?,?,?,?)",
                    rows,
                    300,
                    (ps, row) -> {
                        ps.setString(1, row.recordId);
                        ps.setString(2, row.partNo);
                        ps.setInt(3, row.planYear);
                        ps.setString(4, row.periodLabel);
                        ps.setBigDecimal(5, row.quantity);
                        ps.setString(6, batchId);
                        ps.setTimestamp(7, Timestamp.valueOf(syncedAt));
                    });
        }
    }

    public long startSyncLog(String batchId, String triggerType, String triggeredBy, LocalDateTime startedAt) {
        ensureTables();
        jdbc.update(
                "INSERT INTO dbo.PVA_ArrivalPlanBitable_SyncLog "
                        + "(SyncBatchId, TriggerType, TriggeredBy, Status, StartedAt) VALUES (?,?,?,?,?)",
                batchId, triggerType, triggeredBy, "RUNNING", Timestamp.valueOf(startedAt));
        Long id = jdbc.queryForObject(
                "SELECT MAX(Id) FROM dbo.PVA_ArrivalPlanBitable_SyncLog WHERE SyncBatchId=?",
                Long.class, batchId);
        return id == null ? 0L : id;
    }

    public void finishSyncLog(long logId, String status, int fetched, int stored, int skipped,
                              String message, LocalDateTime finishedAt, long durationMs) {
        jdbc.update(
                "UPDATE dbo.PVA_ArrivalPlanBitable_SyncLog SET Status=?, RowFetched=?, RowStored=?, "
                        + "RowSkipped=?, Message=?, FinishedAt=?, DurationMs=? WHERE Id=?",
                status, fetched, stored, skipped, message, Timestamp.valueOf(finishedAt), durationMs, logId);
    }

    public List<ArrivalPlanBitableRow> loadAll() {
        ensureTables();
        if (!columnExists("PVA_ArrivalPlanBitable", "PlanYear")) {
            return new ArrayList<>();
        }
        return jdbc.query(
                "SELECT FeishuRecordId, PartNo, PlanYear, PeriodLabel, Quantity "
                        + "FROM dbo.PVA_ArrivalPlanBitable "
                        + "WHERE PlanYear IS NOT NULL AND PeriodLabel IS NOT NULL",
                (rs, i) -> new ArrivalPlanBitableRow(
                        rs.getString("FeishuRecordId"),
                        rs.getString("PartNo"),
                        rs.getInt("PlanYear"),
                        rs.getString("PeriodLabel"),
                        rs.getBigDecimal("Quantity")));
    }

    public Map<String, Object> lastSync() {
        ensureTables();
        List<Map<String, Object>> list = jdbc.queryForList(
                "SELECT TOP 1 SyncBatchId, Status, RowFetched, RowStored, RowSkipped, Message, "
                        + "StartedAt, FinishedAt, DurationMs FROM dbo.PVA_ArrivalPlanBitable_SyncLog "
                        + "WHERE Status IN ('OK','FAIL') ORDER BY StartedAt DESC");
        if (list.isEmpty()) {
            Map<String, Object> empty = new LinkedHashMap<>();
            empty.put("synced", false);
            return empty;
        }
        return list.get(0);
    }

    public int rowCount() {
        ensureTables();
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM dbo.PVA_ArrivalPlanBitable", Integer.class);
        return n == null ? 0 : n;
    }

    /** 当天已成功同步次数（用于导出文件名序号 01、02…）。 */
    public int successfulSyncCountToday() {
        ensureTables();
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM dbo.PVA_ArrivalPlanBitable_SyncLog "
                        + "WHERE Status = 'OK' AND StartedAt >= CAST(CAST(GETDATE() AS DATE) AS DATETIME) "
                        + "AND StartedAt < DATEADD(day, 1, CAST(CAST(GETDATE() AS DATE) AS DATETIME))",
                Integer.class);
        return n == null ? 0 : n;
    }

    private boolean tableExists(String name) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_NAME=?",
                Integer.class, name);
        return n != null && n > 0;
    }

    private boolean columnExists(String table, String column) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(*) FROM INFORMATION_SCHEMA.COLUMNS "
                        + "WHERE TABLE_NAME=? AND COLUMN_NAME=?",
                Integer.class, table, column);
        return n != null && n > 0;
    }

    static final class ArrivalPlanBitableRow {
        final String recordId;
        final String partNo;
        final int planYear;
        final String periodLabel;
        final BigDecimal quantity;

        ArrivalPlanBitableRow(String recordId, String partNo, int planYear, String periodLabel, BigDecimal quantity) {
            this.recordId = recordId == null ? "" : recordId.trim();
            this.partNo = partNo == null ? "" : partNo.trim();
            this.planYear = planYear;
            this.periodLabel = periodLabel == null ? "" : periodLabel.trim();
            this.quantity = quantity == null ? BigDecimal.ZERO : quantity;
        }
    }
}