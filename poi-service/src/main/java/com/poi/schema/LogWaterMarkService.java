package com.poi.schema;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 日志水位治理：超过保留天数的记录分批迁入同结构 {@code *_archive} 表，热表保持轻量。
 * 不物理丢弃；插入仍走异步。
 */
@Slf4j
@Service
public class LogWaterMarkService {

    @Autowired
    private DataSource dataSource;

    @Autowired
    private LogWaterMarkProperties properties;

    public Map<String, Object> archiveAll() {
        Map<String, Object> out = new LinkedHashMap<>();
        if (properties == null || !properties.isEnabled()) {
            out.put("enabled", false);
            return out;
        }
        int days = Math.max(1, properties.getArchiveDays());
        out.put("enabled", true);
        out.put("archiveDays", days);
        out.put("bizAudit", archiveTable("sys_biz_audit_log", "created_at", null,
                flagOn(properties.getBizAudit()), days));
        out.put("exceptions", archiveTable("sys_exception_log", "created_at", null,
                flagOn(properties.getExceptions()), days));
        out.put("schemaPatches", archiveTable("schema_patch_log", "applied_at", null,
                flagOn(properties.getSchemaPatches()), days));
        // outbox 只归档终态，保留 pending/sending 以免打断重试
        out.put("feishuOutbox", archiveTable("feishu_push_outbox", "created_at",
                "status IN ('sent','failed')",
                flagOn(properties.getFeishuOutbox()), days));
        return out;
    }

    /** 兼容旧调用名 */
    public Map<String, Object> trimAll() {
        return archiveAll();
    }

    public Map<String, Object> status() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", properties != null && properties.isEnabled());
        out.put("archiveDays", properties == null ? 30 : properties.getArchiveDays());
        out.put("bizAudit", tableStatus("sys_biz_audit_log", flagOn(properties.getBizAudit())));
        out.put("exceptions", tableStatus("sys_exception_log", flagOn(properties.getExceptions())));
        out.put("schemaPatches", tableStatus("schema_patch_log", flagOn(properties.getSchemaPatches())));
        out.put("feishuOutbox", tableStatus("feishu_push_outbox", flagOn(properties.getFeishuOutbox())));
        return out;
    }

    private boolean flagOn(LogWaterMarkProperties.TableFlag flag) {
        return flag == null || flag.isEnabled();
    }

    private Map<String, Object> tableStatus(String table, boolean enabled) {
        Map<String, Object> m = new LinkedHashMap<>();
        String arch = table + "_archive";
        m.put("table", table);
        m.put("archiveTable", arch);
        m.put("enabled", enabled);
        m.put("hotApproxRows", LogQuerySupport.approxRows(dataSource, table));
        m.put("archiveApproxRows", LogQuerySupport.tableExists(dataSource, arch)
                ? LogQuerySupport.approxRows(dataSource, arch) : 0L);
        m.put("archiveDays", properties.getArchiveDays());
        return m;
    }

    private Map<String, Object> archiveTable(String table, String timeColumn, String extraWhere,
                                            boolean enabled, int archiveDays) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("table", table);
        result.put("archiveTable", table + "_archive");
        long moved = 0L;
        try {
            if (!enabled) {
                result.put("moved", 0);
                result.put("skipped", "disabled");
                return result;
            }
            if (!LogQuerySupport.tableExists(dataSource, table)) {
                result.put("moved", 0);
                result.put("skipped", "table_missing");
                return result;
            }
            if (!StringUtils.hasText(timeColumn)) {
                result.put("moved", 0);
                result.put("skipped", "no_time_column");
                return result;
            }
            ensureArchiveTable(table);
            int batch = Math.max(100, properties.getBatchSize());
            int maxBatches = Math.max(1, properties.getMaxBatchesPerTable());
            String whereExtra = StringUtils.hasText(extraWhere) ? (" AND (" + extraWhere + ")") : "";
            List<String> cols = listColumns(table);
            if (cols.isEmpty() || !cols.contains("id")) {
                result.put("moved", 0);
                result.put("skipped", "no_columns");
                return result;
            }
            for (int i = 0; i < maxBatches; i++) {
                long n = moveBatch(table, timeColumn, whereExtra, archiveDays, batch, cols);
                moved += n;
                if (n < batch) break;
            }
        } catch (Exception e) {
            log.warn("日志归档失败 table={}: {}", table, e.getMessage());
            result.put("error", e.getMessage());
        }
        result.put("moved", moved);
        if (moved > 0) {
            log.info("日志归档 table={} -> {}_archive moved={}", table, table, moved);
        }
        return result;
    }

    private void ensureArchiveTable(String liveTable) {
        String arch = liveTable + "_archive";
        JdbcTemplate jt = new JdbcTemplate(dataSource);
        if (!LogQuerySupport.tableExists(dataSource, arch)) {
            jt.execute("SELECT * INTO dbo." + arch + " FROM dbo." + liveTable + " WHERE 1 = 0");
        }
        Boolean hasArchivedAt = jt.queryForObject(
                "SELECT CASE WHEN EXISTS ("
                        + " SELECT 1 FROM sys.columns "
                        + " WHERE object_id = OBJECT_ID(N'dbo." + arch + "') AND name = N'archived_at'"
                        + ") THEN 1 ELSE 0 END",
                Boolean.class);
        if (hasArchivedAt == null || !hasArchivedAt) {
            jt.execute("ALTER TABLE dbo." + arch
                    + " ADD archived_at datetime2 NOT NULL CONSTRAINT DF_" + arch
                    + "_archived_at DEFAULT SYSUTCDATETIME()");
        }
    }

    private List<String> listColumns(String table) {
        JdbcTemplate jt = new JdbcTemplate(dataSource);
        return jt.query(
                "SELECT c.name FROM sys.columns c "
                        + "WHERE c.object_id = OBJECT_ID(N'dbo." + table + "') "
                        + "ORDER BY c.column_id",
                (rs, i) -> rs.getString(1));
    }

    private long moveBatch(String table, String timeColumn, String whereExtra,
                           int archiveDays, int batch, List<String> cols) {
        String arch = table + "_archive";
        String colList = cols.stream().map(c -> "[" + c + "]").collect(Collectors.joining(", "));
        String selectCols = cols.stream().map(c -> "s.[" + c + "]").collect(Collectors.joining(", "));
        JdbcTemplate jt = new JdbcTemplate(dataSource);
        // 先取一批 id，再 IDENTITY_INSERT 写入归档表，最后从热表删除
        String sql = ""
                + "DECLARE @ids TABLE (id BIGINT PRIMARY KEY); "
                + "INSERT INTO @ids(id) "
                + "SELECT TOP (" + batch + ") id FROM dbo." + table + " WITH (READPAST) "
                + "WHERE [" + timeColumn + "] < DATEADD(day, -?, SYSUTCDATETIME()) "
                + whereExtra + " "
                + "ORDER BY id; "
                + "DECLARE @cnt INT = (SELECT COUNT(1) FROM @ids); "
                + "IF @cnt > 0 "
                + "BEGIN "
                + "  SET IDENTITY_INSERT dbo." + arch + " ON; "
                + "  INSERT INTO dbo." + arch + " (" + colList + ", [archived_at]) "
                + "  SELECT " + selectCols + ", SYSUTCDATETIME() "
                + "  FROM dbo." + table + " s "
                + "  INNER JOIN @ids i ON s.id = i.id "
                + "  WHERE NOT EXISTS (SELECT 1 FROM dbo." + arch + " a WHERE a.id = s.id); "
                + "  SET IDENTITY_INSERT dbo." + arch + " OFF; "
                + "  DELETE s FROM dbo." + table + " s INNER JOIN @ids i ON s.id = i.id; "
                + "END; "
                + "SELECT @cnt;";
        Long n = jt.queryForObject(sql, Long.class, archiveDays);
        return n == null ? 0L : n;
    }
}
