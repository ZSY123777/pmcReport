package com.poi.schema;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.annotation.PostConstruct;
import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 慢 SQL：内存近期列表 + 异步落库 {@code sys_slow_sql_log}。
 */
@Slf4j
@Service
public class SysSlowSqlLogService {

    private static final int RECENT_CAP = 40;
    private static final String TABLE = "sys_slow_sql_log";

    @Autowired
    private DataSource dataSource;

    @Autowired
    private SysMonitorProperties properties;

    @Autowired(required = false)
    @Qualifier("feishuNotifyExecutor")
    private Executor asyncExecutor;

    private final ConcurrentLinkedDeque<Map<String, Object>> recent = new ConcurrentLinkedDeque<>();
    private final AtomicInteger count15m = new AtomicInteger();
    private final AtomicLong lastTrimAt = new AtomicLong(0);
    private final AtomicBoolean tableReady = new AtomicBoolean(false);
    private final ConcurrentLinkedDeque<Long> hitTimes = new ConcurrentLinkedDeque<>();

    @PostConstruct
    public void init() {
        tryEnsureTable();
    }

    public void recordAsync(long elapsedMs, String mapperId, String sqlText, String requestPath) {
        long threshold = Math.max(100L, properties.getSlowSqlMs());
        if (elapsedMs < threshold) return;
        // 避免监控自身写库形成环
        if (sqlText != null && sqlText.toLowerCase().contains("sys_slow_sql_log")) return;
        if (mapperId != null && mapperId.contains("sys_slow_sql")) return;

        Map<String, Object> row = new LinkedHashMap<>();
        row.put("elapsedMs", elapsedMs);
        row.put("mapperId", trim(mapperId, 256));
        row.put("sqlText", trim(sqlText, 2000));
        row.put("requestPath", trim(requestPath, 512));
        row.put("createdAt", System.currentTimeMillis());
        recent.addFirst(row);
        while (recent.size() > RECENT_CAP) {
            recent.pollLast();
        }
        long now = System.currentTimeMillis();
        hitTimes.addLast(now);
        trimHits(now);
        count15m.set(hitTimes.size());

        Runnable task = () -> {
            try {
                persist(elapsedMs, mapperId, sqlText, requestPath);
            } catch (Exception e) {
                log.debug("慢 SQL 落库跳过: {}", e.getMessage());
            }
        };
        if (asyncExecutor != null) {
            try {
                asyncExecutor.execute(task);
                return;
            } catch (Exception ignore) { /* fall through */ }
        }
        try {
            task.run();
        } catch (Exception ignore) { /* swallow */ }
    }

    public Map<String, Object> snapshot() {
        trimHits(System.currentTimeMillis());
        Map<String, Object> out = new LinkedHashMap<>();
        int c = hitTimes.size();
        count15m.set(c);
        out.put("ok", true);
        out.put("thresholdMs", properties.getSlowSqlMs());
        out.put("count15m", c);
        out.put("warn", c > 0);
        List<Map<String, Object>> list = new ArrayList<>(recent);
        out.put("recent", list);
        if (!list.isEmpty()) {
            out.put("latestElapsedMs", list.get(0).get("elapsedMs"));
            out.put("latestMapper", list.get(0).get("mapperId"));
        }
        List<String> alerts = new ArrayList<>();
        if (c > 0) alerts.add("slowSql15m=" + c);
        out.put("alerts", alerts);
        return out;
    }

    private void persist(long elapsedMs, String mapperId, String sqlText, String requestPath) {
        if (!tryEnsureTable()) return;
        new JdbcTemplate(dataSource).update(
                "INSERT INTO dbo." + TABLE + " (elapsed_ms, mapper_id, sql_text, request_path) VALUES (?,?,?,?)",
                (int) Math.min(elapsedMs, Integer.MAX_VALUE),
                trim(mapperId, 256),
                trim(sqlText, 2000),
                trim(requestPath, 512));
    }

    private void trimHits(long now) {
        long prev = lastTrimAt.get();
        if (now - prev < 5_000L && !lastTrimAt.compareAndSet(prev, now) && prev != 0) {
            // 仍清理队头
        }
        long since = now - 15 * 60_000L;
        while (true) {
            Long head = hitTimes.peekFirst();
            if (head == null || head >= since) break;
            hitTimes.pollFirst();
        }
    }

    private boolean tryEnsureTable() {
        if (tableReady.get()) return true;
        synchronized (this) {
            if (tableReady.get()) return true;
            try {
                JdbcTemplate jt = new JdbcTemplate(dataSource);
                jt.execute(
                        "IF OBJECT_ID('dbo." + TABLE + "', 'U') IS NULL BEGIN "
                                + "CREATE TABLE dbo." + TABLE + " ("
                                + "id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY, "
                                + "elapsed_ms INT NOT NULL, "
                                + "mapper_id NVARCHAR(256) NULL, "
                                + "sql_text NVARCHAR(2000) NULL, "
                                + "request_path NVARCHAR(512) NULL, "
                                + "created_at DATETIME2(0) NOT NULL CONSTRAINT DF_sys_slow_sql_created DEFAULT (SYSUTCDATETIME())"
                                + "); "
                                + "CREATE INDEX IX_sys_slow_sql_created ON dbo." + TABLE + " (created_at DESC); "
                                + "END");
                tableReady.set(true);
                return true;
            } catch (Exception e) {
                log.warn("ensure {} failed: {}", TABLE, e.getMessage());
                return false;
            }
        }
    }

    private static String trim(String v, int max) {
        if (!StringUtils.hasText(v)) return null;
        String t = v.trim().replaceAll("\\s+", " ");
        return t.length() <= max ? t : t.substring(0, max);
    }
}
