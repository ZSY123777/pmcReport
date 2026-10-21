package com.poi.schedule;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Repository;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Repository
public class ScheduledTaskRunRepository {

    private static final int KEEP_PER_TASK = 200;

    @Autowired
    private DataSource dataSource;

    private JdbcTemplate jt() {
        return new JdbcTemplate(dataSource);
    }

    public boolean tableReady() {
        Integer n = jt().queryForObject(
                "SELECT CASE WHEN OBJECT_ID(N'dbo.sys_scheduled_task_run', N'U') IS NULL THEN 0 ELSE 1 END",
                Integer.class);
        return n != null && n == 1;
    }

    public long insertRunning(String taskId, String taskName, String triggerType, String triggeredBy) {
        if (!tableReady()) {
            return -1L;
        }
        KeyHolder keys = new GeneratedKeyHolder();
        jt().update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO dbo.sys_scheduled_task_run "
                            + "(task_id, task_name, trigger_type, triggered_by, status, started_at) "
                            + "VALUES (?,?,?,?,N'running',SYSUTCDATETIME())",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, clip(taskId, 128));
            ps.setString(2, clip(taskName, 128));
            ps.setString(3, clip(triggerType, 32));
            ps.setString(4, clip(triggeredBy, 128));
            return ps;
        }, keys);
        Number key = keys.getKey();
        return key == null ? -1L : key.longValue();
    }

    public void finish(long runId, String status, String message, String detail, long durationMs) {
        if (!tableReady() || runId <= 0) {
            return;
        }
        jt().update(
                "UPDATE dbo.sys_scheduled_task_run SET status=?, finished_at=SYSUTCDATETIME(), "
                        + "duration_ms=?, message=?, detail=? WHERE id=?",
                clip(status, 32),
                durationMs,
                clip(message, 1000),
                detail,
                runId);
        // 按 task 保留最近 N 条
        try {
            String taskId = jt().queryForObject(
                    "SELECT task_id FROM dbo.sys_scheduled_task_run WHERE id=?",
                    String.class,
                    runId);
            if (StringUtils.hasText(taskId)) {
                trimOld(taskId);
            }
        } catch (Exception ignored) {
            /* ignore */
        }
    }

    /** 任务已结束后补记一条完整日志（高频任务慢成功 / 未先记 running 的失败）。 */
    public long insertFinished(
            String taskId,
            String taskName,
            String triggerType,
            String triggeredBy,
            String status,
            String message,
            String detail,
            long durationMs) {
        if (!tableReady()) {
            return -1L;
        }
        KeyHolder keys = new GeneratedKeyHolder();
        long dur = Math.max(0L, durationMs);
        jt().update(con -> {
            PreparedStatement ps = con.prepareStatement(
                    "INSERT INTO dbo.sys_scheduled_task_run "
                            + "(task_id, task_name, trigger_type, triggered_by, status, "
                            + "started_at, finished_at, duration_ms, message, detail) "
                            + "VALUES (?,?,?,?,?,"
                            + "DATEADD(MILLISECOND, -?, SYSUTCDATETIME()), SYSUTCDATETIME(), ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, clip(taskId, 128));
            ps.setString(2, clip(taskName, 128));
            ps.setString(3, clip(triggerType, 32));
            ps.setString(4, clip(triggeredBy, 128));
            ps.setString(5, clip(status, 32));
            ps.setLong(6, dur);
            ps.setLong(7, dur);
            ps.setString(8, clip(message, 1000));
            ps.setString(9, detail);
            return ps;
        }, keys);
        Number key = keys.getKey();
        long id = key == null ? -1L : key.longValue();
        if (id > 0) {
            trimOld(taskId);
        }
        return id;
    }

    private void trimOld(String taskId) {
        jt().update(
                "DELETE FROM dbo.sys_scheduled_task_run WHERE id IN ("
                        + "SELECT id FROM ("
                        + "  SELECT id, ROW_NUMBER() OVER (ORDER BY started_at DESC, id DESC) AS rn "
                        + "  FROM dbo.sys_scheduled_task_run WHERE task_id=?"
                        + ") t WHERE rn > ?"
                        + ")",
                taskId,
                KEEP_PER_TASK);
    }

    public Map<String, Object> findLatestByTaskId(String taskId) {
        if (!tableReady() || !StringUtils.hasText(taskId)) {
            return null;
        }
        try {
            return jt().queryForObject(
                    "SELECT TOP 1 id, task_id, task_name, trigger_type, triggered_by, status, "
                            + "started_at, finished_at, duration_ms, message "
                            + "FROM dbo.sys_scheduled_task_run WHERE task_id=? "
                            + "ORDER BY started_at DESC, id DESC",
                    SUMMARY_MAPPER,
                    taskId.trim());
        } catch (EmptyResultDataAccessException e) {
            return null;
        }
    }

    public Map<String, Object> list(String taskId, int page, int pageSize) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (!tableReady()) {
            out.put("items", Collections.emptyList());
            out.put("total", 0);
            out.put("page", page);
            out.put("pageSize", pageSize);
            return out;
        }
        int p = Math.max(1, page);
        int size = Math.min(200, Math.max(1, pageSize));
        int offset = (p - 1) * size;
        boolean filter = StringUtils.hasText(taskId);
        Integer total = filter
                ? jt().queryForObject(
                "SELECT COUNT(1) FROM dbo.sys_scheduled_task_run WHERE task_id=?",
                Integer.class,
                taskId.trim())
                : jt().queryForObject("SELECT COUNT(1) FROM dbo.sys_scheduled_task_run", Integer.class);
        List<Map<String, Object>> items = filter
                ? jt().query(
                "SELECT id, task_id, task_name, trigger_type, triggered_by, status, "
                        + "started_at, finished_at, duration_ms, message "
                        + "FROM dbo.sys_scheduled_task_run WHERE task_id=? "
                        + "ORDER BY started_at DESC, id DESC "
                        + "OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
                SUMMARY_MAPPER,
                taskId.trim(),
                offset,
                size)
                : jt().query(
                "SELECT id, task_id, task_name, trigger_type, triggered_by, status, "
                        + "started_at, finished_at, duration_ms, message "
                        + "FROM dbo.sys_scheduled_task_run "
                        + "ORDER BY started_at DESC, id DESC "
                        + "OFFSET ? ROWS FETCH NEXT ? ROWS ONLY",
                SUMMARY_MAPPER,
                offset,
                size);
        out.put("items", items);
        out.put("total", total == null ? 0 : total);
        out.put("page", p);
        out.put("pageSize", size);
        return out;
    }

    public Map<String, Object> findById(long id) {
        if (!tableReady() || id <= 0) {
            return null;
        }
        try {
            return jt().queryForObject(
                    "SELECT id, task_id, task_name, trigger_type, triggered_by, status, "
                            + "started_at, finished_at, duration_ms, message, detail "
                            + "FROM dbo.sys_scheduled_task_run WHERE id=?",
                    DETAIL_MAPPER,
                    id);
        } catch (EmptyResultDataAccessException e) {
            return null;
        }
    }

    private static String clip(String s, int max) {
        if (s == null) {
            return null;
        }
        String t = s.trim();
        if (t.length() <= max) {
            return t;
        }
        return t.substring(0, max);
    }

    private static String formatTs(Timestamp ts) {
        if (ts == null) {
            return null;
        }
        Instant i = ts.toInstant();
        return i.toString();
    }

    private static final RowMapper<Map<String, Object>> SUMMARY_MAPPER = new RowMapper<Map<String, Object>>() {
        @Override
        public Map<String, Object> mapRow(ResultSet rs, int rowNum) throws SQLException {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", rs.getLong("id"));
            m.put("taskId", rs.getString("task_id"));
            m.put("taskName", rs.getString("task_name"));
            m.put("triggerType", rs.getString("trigger_type"));
            m.put("triggeredBy", rs.getString("triggered_by"));
            m.put("status", rs.getString("status"));
            m.put("startedAt", formatTs(rs.getTimestamp("started_at")));
            m.put("finishedAt", formatTs(rs.getTimestamp("finished_at")));
            long d = rs.getLong("duration_ms");
            m.put("durationMs", rs.wasNull() ? null : d);
            m.put("message", rs.getString("message"));
            return m;
        }
    };

    private static final RowMapper<Map<String, Object>> DETAIL_MAPPER = new RowMapper<Map<String, Object>>() {
        @Override
        public Map<String, Object> mapRow(ResultSet rs, int rowNum) throws SQLException {
            Map<String, Object> m = SUMMARY_MAPPER.mapRow(rs, rowNum);
            m.put("detail", rs.getString("detail"));
            return m;
        }
    };
}
