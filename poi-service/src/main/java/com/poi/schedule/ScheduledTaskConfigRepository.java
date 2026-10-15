package com.poi.schedule;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Repository
public class ScheduledTaskConfigRepository {

    @Autowired
    private DataSource dataSource;

    private JdbcTemplate jt() {
        return new JdbcTemplate(dataSource);
    }

    public boolean tableReady() {
        Integer n = jt().queryForObject(
                "SELECT CASE WHEN OBJECT_ID(N'dbo.sys_scheduled_task', N'U') IS NULL THEN 0 ELSE 1 END",
                Integer.class);
        return n != null && n == 1;
    }

    public Map<String, ScheduledTaskConfig> findAllMap() {
        if (!tableReady()) {
            return Collections.emptyMap();
        }
        List<ScheduledTaskConfig> rows = jt().query(
                "SELECT task_id, display_name, description, schedule_type, cron_expression, "
                        + "interval_ms, initial_delay_ms, enabled, updated_by, updated_at "
                        + "FROM dbo.sys_scheduled_task",
                ROW_MAPPER);
        Map<String, ScheduledTaskConfig> map = new HashMap<>();
        for (ScheduledTaskConfig row : rows) {
            map.put(row.taskId, row);
        }
        return map;
    }

    public ScheduledTaskConfig findById(String taskId) {
        if (!tableReady() || !StringUtils.hasText(taskId)) {
            return null;
        }
        try {
            return jt().queryForObject(
                    "SELECT task_id, display_name, description, schedule_type, cron_expression, "
                            + "interval_ms, initial_delay_ms, enabled, updated_by, updated_at "
                            + "FROM dbo.sys_scheduled_task WHERE task_id = ?",
                    ROW_MAPPER,
                    taskId.trim());
        } catch (EmptyResultDataAccessException e) {
            return null;
        }
    }

    public void upsert(ScheduledTaskConfig cfg) {
        if (!tableReady()) {
            throw new IllegalStateException("表 sys_scheduled_task 尚未就绪，请重启后端等待 schema-patch");
        }
        int n = jt().update(
                "UPDATE dbo.sys_scheduled_task SET "
                        + "display_name=?, description=?, schedule_type=?, cron_expression=?, "
                        + "interval_ms=?, initial_delay_ms=?, enabled=?, updated_by=?, updated_at=SYSUTCDATETIME() "
                        + "WHERE task_id=?",
                cfg.displayName,
                cfg.description,
                cfg.scheduleType,
                cfg.cronExpression,
                cfg.intervalMs,
                cfg.initialDelayMs,
                cfg.enabled ? 1 : 0,
                cfg.updatedBy,
                cfg.taskId);
        if (n == 0) {
            jt().update(
                    "INSERT INTO dbo.sys_scheduled_task "
                            + "(task_id, display_name, description, schedule_type, cron_expression, "
                            + "interval_ms, initial_delay_ms, enabled, updated_by) "
                            + "VALUES (?,?,?,?,?,?,?,?,?)",
                    cfg.taskId,
                    cfg.displayName,
                    cfg.description,
                    cfg.scheduleType,
                    cfg.cronExpression,
                    cfg.intervalMs,
                    cfg.initialDelayMs,
                    cfg.enabled ? 1 : 0,
                    cfg.updatedBy);
        }
    }

    private static final RowMapper<ScheduledTaskConfig> ROW_MAPPER = new RowMapper<ScheduledTaskConfig>() {
        @Override
        public ScheduledTaskConfig mapRow(ResultSet rs, int rowNum) throws SQLException {
            ScheduledTaskConfig c = new ScheduledTaskConfig();
            c.taskId = rs.getString("task_id");
            c.displayName = rs.getString("display_name");
            c.description = rs.getString("description");
            c.scheduleType = rs.getString("schedule_type");
            c.cronExpression = rs.getString("cron_expression");
            long interval = rs.getLong("interval_ms");
            c.intervalMs = rs.wasNull() ? null : interval;
            long initial = rs.getLong("initial_delay_ms");
            c.initialDelayMs = rs.wasNull() ? null : initial;
            c.enabled = rs.getBoolean("enabled");
            c.updatedBy = rs.getString("updated_by");
            Timestamp ts = rs.getTimestamp("updated_at");
            c.updatedAt = ts == null ? null : ts.toInstant();
            return c;
        }
    };

    public static final class ScheduledTaskConfig {
        public String taskId;
        public String displayName;
        public String description;
        public String scheduleType;
        public String cronExpression;
        public Long intervalMs;
        public Long initialDelayMs;
        public boolean enabled = true;
        public String updatedBy;
        public Instant updatedAt;
    }
}
