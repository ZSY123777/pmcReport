package com.poi.schema;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.annotation.PostConstruct;
import javax.sql.DataSource;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 运行态势指标采样：供驾驶舱折线图（JVM 堆%、探活延迟等）及按日 min/max/avg。
 */
@Slf4j
@Service
public class SysRuntimeMetricService {

    private static final String TABLE = "sys_runtime_metric_sample";
    private static final long MIN_SAMPLE_INTERVAL_MS = 60_000L;
    private static final int RETENTION_DAYS = 14;
    private static final DateTimeFormatter DAY_FMT = DateTimeFormatter.ISO_LOCAL_DATE;

    @Autowired
    private DataSource dataSource;

    private final AtomicBoolean tableReady = new AtomicBoolean(false);
    private final AtomicLong lastSampleAt = new AtomicLong(0);

    @PostConstruct
    public void init() {
        tryEnsureTable();
    }

    /** 由 runtime-health 快照调用：节流写入 */
    public void sampleFromSnapshot(Map<String, Object> snapshot) {
        if (snapshot == null || snapshot.isEmpty()) return;
        long now = System.currentTimeMillis();
        long prev = lastSampleAt.get();
        if (now - prev < MIN_SAMPLE_INTERVAL_MS) return;
        if (!lastSampleAt.compareAndSet(prev, now)) return;
        if (!tryEnsureTable()) return;

        Timestamp ts = new Timestamp(now);
        try {
            Map<String, Object> jvm = asMap(snapshot.get("jvm"));
            Map<String, Object> win = asMap(snapshot.get("windowsExecutor"));
            Map<String, Object> ubu = asMap(snapshot.get("ubuntuAgent"));
            Map<String, Object> db = asMap(snapshot.get("database"));
            Map<String, Object> http = asMap(snapshot.get("http"));
            Map<String, Object> slow = asMap(snapshot.get("slowSql"));
            Map<String, Object> jobs = asMap(snapshot.get("jobs"));
            Map<String, Object> feishu = asMap(snapshot.get("feishu"));
            insert(ts, "jvm", "heapPct", num(jvm.get("heapUsedPct")));
            insert(ts, "jvm", "heapUsedMb", num(jvm.get("heapUsedMb")));
            insert(ts, "jvm", "threadCount", num(jvm.get("threadCount")));
            insert(ts, "jvm", "gcTimeMs", num(jvm.get("gcTimeMs")));
            insert(ts, "win", "latencyMs", num(win.get("latencyMs")));
            insert(ts, "ubu", "latencyMs", num(ubu.get("latencyMs")));
            insert(ts, "db", "latencyMs", num(db.get("latencyMs")));
            insert(ts, "db", "active", num(db.get("active")));
            insert(ts, "db", "waitThreadCount", num(db.get("waitThreadCount")));
            insert(ts, "http", "rps", num(http.get("rps")));
            insert(ts, "http", "p95Ms", num(http.get("p95Ms")));
            insert(ts, "http", "errorRatePct", num(http.get("errorRatePct")));
            insert(ts, "sql", "count15m", num(slow.get("count15m")));
            insert(ts, "jobs", "backlog", num(jobs.get("backlog")));
            insert(ts, "push", "failRatePct", num(feishu.get("failRatePct")));
            insert(ts, "push", "failed24h", num(feishu.get("failed24h")));
        } catch (Exception e) {
            log.debug("runtime metric sample skip: {}", e.getMessage());
        }
    }

    /**
     * @param component jvm|win|ubu|db
     * @param metric    heapPct|latencyMs|...
     * @param hours     最近 N 小时点序（默认 24）
     * @param days      按日汇总天数（默认 7）
     */
    public Map<String, Object> query(String component, String metric, int hours, int days) {
        Map<String, Object> out = new LinkedHashMap<>();
        String comp = normalizeComponent(component);
        String met = normalizeMetric(comp, metric);
        int h = Math.min(168, Math.max(1, hours <= 0 ? 24 : hours));
        int d = Math.min(30, Math.max(1, days <= 0 ? 7 : days));
        out.put("component", comp);
        out.put("metric", met);
        out.put("unit", unitOf(met));

        if (!tryEnsureTable()) {
            out.put("series", List.of());
            out.put("daily", List.of());
            out.put("summary", emptySummary());
            out.put("ready", false);
            return out;
        }

        JdbcTemplate jt = new JdbcTemplate(dataSource);
        jt.setQueryTimeout(3);
        Timestamp sinceSeries = new Timestamp(System.currentTimeMillis() - h * 3600_000L);
        Timestamp sinceDaily = Timestamp.valueOf(LocalDate.now().minusDays(d - 1L).atStartOfDay());

        List<Map<String, Object>> series = new ArrayList<>();
        try {
            List<Map<String, Object>> rows = jt.queryForList(
                    "SELECT sampled_at, value_num FROM dbo." + TABLE
                            + " WHERE component = ? AND metric = ? AND sampled_at >= ?"
                            + " ORDER BY sampled_at ASC",
                    comp, met, sinceSeries);
            for (Map<String, Object> r : rows) {
                Map<String, Object> p = new LinkedHashMap<>();
                Object at = r.get("sampled_at");
                long ms = toEpochMs(at);
                p.put("t", ms);
                p.put("label", formatClock(ms));
                p.put("v", round1(num(r.get("value_num"))));
                series.add(p);
            }
        } catch (Exception e) {
            log.warn("query series failed: {}", e.getMessage());
        }
        out.put("series", series);

        List<Map<String, Object>> daily = new ArrayList<>();
        try {
            // SQL Server：按本地日期汇总
            List<Map<String, Object>> rows = jt.queryForList(
                    "SELECT CONVERT(date, sampled_at) AS d,"
                            + " MIN(value_num) AS vmin, MAX(value_num) AS vmax, AVG(value_num) AS vavg,"
                            + " COUNT(1) AS cnt"
                            + " FROM dbo." + TABLE
                            + " WHERE component = ? AND metric = ? AND sampled_at >= ?"
                            + " GROUP BY CONVERT(date, sampled_at)"
                            + " ORDER BY d ASC",
                    comp, met, sinceDaily);
            for (Map<String, Object> r : rows) {
                Map<String, Object> p = new LinkedHashMap<>();
                p.put("day", String.valueOf(r.get("d")));
                p.put("min", round1(num(r.get("vmin"))));
                p.put("max", round1(num(r.get("vmax"))));
                p.put("avg", round1(num(r.get("vavg"))));
                p.put("count", r.get("cnt"));
                daily.add(p);
            }
        } catch (Exception e) {
            log.warn("query daily failed: {}", e.getMessage());
        }
        out.put("daily", daily);

        Map<String, Object> summary = emptySummary();
        if (!series.isEmpty()) {
            double min = Double.POSITIVE_INFINITY;
            double max = Double.NEGATIVE_INFINITY;
            double sum = 0;
            for (Map<String, Object> p : series) {
                double v = num(p.get("v"));
                if (v < min) min = v;
                if (v > max) max = v;
                sum += v;
            }
            summary.put("min", round1(min));
            summary.put("max", round1(max));
            summary.put("avg", round1(sum / series.size()));
            summary.put("latest", series.get(series.size() - 1).get("v"));
            summary.put("points", series.size());
        } else if (!daily.isEmpty()) {
            Map<String, Object> last = daily.get(daily.size() - 1);
            summary.put("min", last.get("min"));
            summary.put("max", last.get("max"));
            summary.put("avg", last.get("avg"));
            summary.put("latest", last.get("avg"));
            summary.put("points", last.get("count"));
        }
        out.put("summary", summary);
        out.put("ready", true);

        // 偶尔清理过期
        if (Math.random() < 0.05) {
            try {
                jt.update("DELETE FROM dbo." + TABLE + " WHERE sampled_at < ?",
                        Timestamp.valueOf(LocalDate.now().minusDays(RETENTION_DAYS).atStartOfDay()));
            } catch (Exception ignore) { /* ignore */ }
        }
        return out;
    }

    /** 定时巡检写入，不走页面采样的 60 秒节流。 */
    public void recordGauge(String component, String metric, double value) {
        if (!tryEnsureTable()) return;
        try {
            insert(new Timestamp(System.currentTimeMillis()), component, metric, value);
        } catch (Exception e) {
            log.debug("record gauge {} {}: {}", component, metric, e.getMessage());
        }
    }

    private void insert(Timestamp ts, String component, String metric, Double value) {
        if (value == null || value.isNaN() || value.isInfinite()) return;
        JdbcTemplate jt = new JdbcTemplate(dataSource);
        jt.update(
                "INSERT INTO dbo." + TABLE + " (sampled_at, component, metric, value_num) VALUES (?,?,?,?)",
                ts, component, metric, value);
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
                                + "sampled_at DATETIME2 NOT NULL, "
                                + "component VARCHAR(16) NOT NULL, "
                                + "metric VARCHAR(32) NOT NULL, "
                                + "value_num FLOAT NOT NULL"
                                + "); "
                                + "CREATE INDEX IX_" + TABLE + "_comp_met_at "
                                + "ON dbo." + TABLE + " (component, metric, sampled_at); "
                                + "END");
                tableReady.set(true);
                return true;
            } catch (Exception e) {
                log.warn("ensure {} failed: {}", TABLE, e.getMessage());
                return false;
            }
        }
    }

    private static Map<String, Object> emptySummary() {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("min", null);
        s.put("max", null);
        s.put("avg", null);
        s.put("latest", null);
        s.put("points", 0);
        return s;
    }

    private static String normalizeComponent(String c) {
        if (!StringUtils.hasText(c)) return "jvm";
        String x = c.trim().toLowerCase();
        if ("windows".equals(x) || "executor".equals(x)) return "win";
        if ("ubuntu".equals(x) || "agent".equals(x)) return "ubu";
        if ("database".equals(x) || "pool".equals(x)) return "db";
        if ("slowsql".equals(x) || "slow".equals(x)) return "sql";
        if ("feishu".equals(x) || "feishu-push".equals(x)) return "push";
        if ("job".equals(x) || "queue".equals(x)) return "jobs";
        if ("win".equals(x) || "ubu".equals(x) || "jvm".equals(x) || "db".equals(x)
                || "http".equals(x) || "sql".equals(x) || "jobs".equals(x) || "push".equals(x)
                || "port".equals(x)) {
            return x;
        }
        return "jvm";
    }

    private static String normalizeMetric(String component, String metric) {
        if (StringUtils.hasText(metric)) {
            String m = metric.trim();
            if ("heapUsedPct".equalsIgnoreCase(m) || "heap".equalsIgnoreCase(m)) return "heapPct";
            if ("latency".equalsIgnoreCase(m)) return "latencyMs";
            if ("errorRate".equalsIgnoreCase(m)) return "errorRatePct";
            if ("failRate".equalsIgnoreCase(m)) return "failRatePct";
            if ("slowCount".equalsIgnoreCase(m)
                    || ("count".equalsIgnoreCase(m) && "sql".equals(component))) {
                return "count15m";
            }
            return m;
        }
        switch (component) {
            case "jvm":
                return "heapPct";
            case "http":
                return "rps";
            case "sql":
                return "count15m";
            case "jobs":
                return "backlog";
            case "push":
                return "failRatePct";
            case "port":
                return "downCount";
            case "db":
                return "latencyMs";
            default:
                return "latencyMs";
        }
    }

    private static String unitOf(String metric) {
        if ("heapPct".equals(metric) || "errorRatePct".equals(metric) || "failRatePct".equals(metric)
                || "activePct".equals(metric)) {
            return "%";
        }
        if ("heapUsedMb".equals(metric)) return "MB";
        if ("latencyMs".equals(metric) || "p95Ms".equals(metric) || "gcTimeMs".equals(metric)) return "ms";
        if ("rps".equals(metric)) return "req/s";
        if ("threadCount".equals(metric) || "count15m".equals(metric) || "backlog".equals(metric)
                || "active".equals(metric) || "waitThreadCount".equals(metric) || "failed24h".equals(metric)) {
            return "";
        }
        return "";
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object o) {
        if (o instanceof Map) return (Map<String, Object>) o;
        return Map.of();
    }

    private static Double num(Object o) {
        if (o == null) return null;
        if (o instanceof Number) return ((Number) o).doubleValue();
        try {
            return Double.parseDouble(String.valueOf(o));
        } catch (Exception e) {
            return null;
        }
    }

    private static double round1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }

    private static long toEpochMs(Object at) {
        if (at instanceof Timestamp) return ((Timestamp) at).getTime();
        if (at instanceof java.util.Date) return ((java.util.Date) at).getTime();
        if (at instanceof Instant) return ((Instant) at).toEpochMilli();
        return System.currentTimeMillis();
    }

    private static String formatClock(long ms) {
        return Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
                .toLocalTime().withSecond(0).withNano(0).toString();
    }
}
