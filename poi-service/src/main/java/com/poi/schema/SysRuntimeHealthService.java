package com.poi.schema;

import com.alibaba.druid.pool.DruidDataSource;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.config.DeployVersionProperties;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.io.InputStream;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryUsage;
import java.lang.management.RuntimeMXBean;
import java.lang.management.ThreadMXBean;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 系统记录中心实时态势：Agent / Executor / JVM / DB 池 /
 * HTTP RPS·延迟 / 慢 SQL / 任务队列 / 飞书推送 / 端口翻转。
 */
@Slf4j
@Service
public class SysRuntimeHealthService {

    private static final int HEALTH_TIMEOUT_MS = 2000;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired(required = false)
    private DeployVersionProperties deployVersionProperties;

    @Autowired(required = false)
    private SysRuntimeMetricService runtimeMetricService;

    @Autowired(required = false)
    private SysHttpTrafficMonitor httpTrafficMonitor;

    @Autowired(required = false)
    private SysSlowSqlLogService slowSqlLogService;

    @Autowired(required = false)
    private SysOpsQueueMonitor opsQueueMonitor;

    @Autowired(required = false)
    private SysPortFlipTracker portFlipTracker;

    @Autowired(required = false)
    private SysMonitorProperties monitorProperties;

    @Value("${server.port:8081}")
    private int serverPort;

    public Map<String, Object> snapshot() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("checkedAt", System.currentTimeMillis());
        Ports ports = readPorts();
        out.put("ports", mapOf(
                "poi", serverPort,
                "agent", ports.agent,
                "executor", ports.executor));

        Map<String, Object> ubuntu = timedFetch("http://127.0.0.1:" + ports.agent + "/health");
        Map<String, Object> windows = timedFetch("http://127.0.0.1:" + ports.executor + "/health");
        // agent health 常嵌套 windows；若 executor 直连失败但 agent 带回，补一层摘要
        if (!truthy(windows.get("ok")) && ubuntu.get("windows") instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> nested = (Map<String, Object>) ubuntu.get("windows");
            Map<String, Object> merged = new LinkedHashMap<>(windows);
            merged.put("viaAgent", true);
            merged.putAll(nested);
            if (truthy(nested.get("ok"))) {
                merged.put("ok", true);
            }
            windows = merged;
        }
        Map<String, Object> agentSum = summarizeAgent(ubuntu);
        Map<String, Object> winSum = summarizeExecutor(windows);
        Map<String, Object> jvm = jvmStats();
        Map<String, Object> database = databasePing();
        out.put("ubuntuAgent", agentSum);
        out.put("windowsExecutor", winSum);
        out.put("jvm", jvm);
        out.put("database", database);

        int winSec = monitorProperties != null ? monitorProperties.getHttpWindowSeconds() : 60;
        Map<String, Object> http = httpTrafficMonitor != null
                ? httpTrafficMonitor.snapshot(winSec)
                : mapOf("ok", false, "error", "monitor unavailable");
        out.put("http", http);

        Map<String, Object> slowSql = slowSqlLogService != null
                ? slowSqlLogService.snapshot()
                : mapOf("ok", false, "error", "monitor unavailable");
        out.put("slowSql", slowSql);

        Map<String, Object> jobs = opsQueueMonitor != null
                ? opsQueueMonitor.jobsSnapshot()
                : mapOf("ok", false);
        out.put("jobs", jobs);

        Map<String, Object> feishu = opsQueueMonitor != null
                ? opsQueueMonitor.feishuSnapshot()
                : mapOf("ok", false);
        out.put("feishu", feishu);

        if (portFlipTracker != null) {
            Object uptime = jvm.get("uptimeMs");
            if (uptime instanceof Number) {
                portFlipTracker.observePoiUptime(((Number) uptime).longValue());
            }
            out.put("portWatch", portFlipTracker.snapshot(
                    serverPort,
                    ports.agent,
                    ports.executor,
                    truthy(jvm.get("ok")),
                    truthy(agentSum.get("ok")),
                    truthy(winSum.get("ok"))));
        }

        if (runtimeMetricService != null) {
            try {
                runtimeMetricService.sampleFromSnapshot(out);
            } catch (Exception e) {
                log.debug("metric sample: {}", e.getMessage());
            }
        }
        return out;
    }

    private Map<String, Object> summarizeAgent(Map<String, Object> raw) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", truthy(raw.get("ok")));
        m.put("role", raw.getOrDefault("role", "ubuntu-agent"));
        m.put("latencyMs", raw.get("latencyMs"));
        m.put("error", raw.get("error"));
        m.put("deployVersion", raw.get("deployVersion") != null ? raw.get("deployVersion") : raw.get("version"));
        m.put("raw", raw);
        return m;
    }

    private Map<String, Object> summarizeExecutor(Map<String, Object> raw) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ok", truthy(raw.get("ok")));
        m.put("role", raw.getOrDefault("role", "windows-executor"));
        m.put("latencyMs", raw.get("latencyMs"));
        m.put("playwright", raw.get("playwright"));
        m.put("error", raw.get("error"));
        m.put("viaAgent", raw.get("viaAgent"));
        m.put("raw", raw);
        return m;
    }

    private Map<String, Object> jvmStats() {
        Map<String, Object> m = new LinkedHashMap<>();
        try {
            RuntimeMXBean rt = ManagementFactory.getRuntimeMXBean();
            MemoryMXBean mem = ManagementFactory.getMemoryMXBean();
            ThreadMXBean threads = ManagementFactory.getThreadMXBean();
            MemoryUsage heap = mem.getHeapMemoryUsage();
            long used = heap.getUsed();
            long max = heap.getMax() > 0 ? heap.getMax() : heap.getCommitted();
            double pct = max > 0 ? (used * 100.0 / max) : 0;
            m.put("ok", true);
            m.put("uptimeMs", rt.getUptime());
            m.put("startTime", rt.getStartTime());
            m.put("heapUsedMb", roundMb(used));
            m.put("heapMaxMb", roundMb(max));
            m.put("heapUsedPct", Math.round(pct * 10) / 10.0);
            m.put("threadCount", threads.getThreadCount());
            m.put("peakThreadCount", threads.getPeakThreadCount());
            m.put("javaVersion", System.getProperty("java.version"));

            long gcCount = 0;
            long gcTimeMs = 0;
            for (GarbageCollectorMXBean gc : ManagementFactory.getGarbageCollectorMXBeans()) {
                long c = gc.getCollectionCount();
                long t = gc.getCollectionTime();
                if (c > 0) gcCount += c;
                if (t > 0) gcTimeMs += t;
            }
            m.put("gcCount", gcCount);
            m.put("gcTimeMs", gcTimeMs);

            double oldPct = -1;
            for (MemoryPoolMXBean pool : ManagementFactory.getMemoryPoolMXBeans()) {
                String name = pool.getName() == null ? "" : pool.getName();
                if (name.contains("Old") || name.contains("Tenured")) {
                    MemoryUsage u = pool.getUsage();
                    if (u != null && u.getMax() > 0) {
                        oldPct = Math.round(u.getUsed() * 1000.0 / u.getMax()) / 10.0;
                        m.put("oldGenUsedMb", roundMb(u.getUsed()));
                        m.put("oldGenMaxMb", roundMb(u.getMax()));
                        break;
                    }
                }
            }
            if (oldPct >= 0) {
                m.put("oldGenUsedPct", oldPct);
            }

            double heapWarn = monitorProperties != null ? monitorProperties.getHeapWarnPct() : 85.0;
            int threadWarn = monitorProperties != null ? monitorProperties.getThreadWarn() : 300;
            List<String> alerts = new ArrayList<>();
            if (pct >= heapWarn) alerts.add("heap>=" + heapWarn + "%");
            if (threads.getThreadCount() >= threadWarn) alerts.add("threads>=" + threadWarn);
            if (oldPct >= heapWarn) alerts.add("oldGen>=" + heapWarn + "%");
            m.put("alerts", alerts);
            m.put("warn", !alerts.isEmpty());
        } catch (Exception e) {
            m.put("ok", false);
            m.put("error", e.getMessage());
        }
        return m;
    }

    private Map<String, Object> databasePing() {
        Map<String, Object> m = new LinkedHashMap<>();
        long t0 = System.nanoTime();
        try {
            JdbcTemplate jt = new JdbcTemplate(dataSource);
            jt.setQueryTimeout(2);
            Integer one = jt.queryForObject("SELECT 1", Integer.class);
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            m.put("ok", one != null && one == 1);
            m.put("latencyMs", ms);
            try {
                String db = jt.queryForObject("SELECT DB_NAME()", String.class);
                m.put("database", db);
            } catch (Exception ignore) {
                m.put("database", "BudgetDB");
            }
        } catch (Exception e) {
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            m.put("ok", false);
            m.put("latencyMs", ms);
            m.put("error", e.getMessage());
        }
        attachPoolStats(m);
        return m;
    }

    private void attachPoolStats(Map<String, Object> m) {
        try {
            DataSource ds = dataSource;
            if (ds instanceof DruidDataSource) {
                DruidDataSource druid = (DruidDataSource) ds;
                int active = druid.getActiveCount();
                int max = druid.getMaxActive();
                int pooling = druid.getPoolingCount();
                long waitThread = druid.getWaitThreadCount();
                long waitCount = druid.getNotEmptyWaitCount();
                m.put("poolType", "druid");
                m.put("active", active);
                m.put("maxActive", max);
                m.put("pooling", pooling);
                m.put("waitThreadCount", waitThread);
                m.put("notEmptyWaitCount", waitCount);
                double usage = max > 0 ? Math.round(active * 1000.0 / max) / 10.0 : 0;
                m.put("activePct", usage);
                List<String> alerts = new ArrayList<>();
                if (waitThread > 0) alerts.add("waitThread=" + waitThread);
                if (max > 0 && active * 100.0 / max >= 85) alerts.add("pool>=" + 85 + "%");
                m.put("poolAlerts", alerts);
                m.put("poolWarn", !alerts.isEmpty());
                if (!alerts.isEmpty()) {
                    m.put("warn", true);
                }
            } else {
                m.put("poolType", ds != null ? ds.getClass().getSimpleName() : "none");
            }
        } catch (Exception e) {
            m.put("poolError", e.getMessage());
        }
    }

    private Map<String, Object> timedFetch(String url) {
        long t0 = System.nanoTime();
        Map<String, Object> body = fetchHealth(url);
        long ms = (System.nanoTime() - t0) / 1_000_000L;
        body.put("latencyMs", ms);
        return body;
    }

    private Map<String, Object> fetchHealth(String url) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(HEALTH_TIMEOUT_MS);
            conn.setReadTimeout(HEALTH_TIMEOUT_MS);
            int code = conn.getResponseCode();
            InputStream stream = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String body = readUtf8(stream);
            if (code >= 400) {
                Map<String, Object> err = new LinkedHashMap<>();
                err.put("ok", false);
                err.put("error", "HTTP " + code);
                return err;
            }
            if (!StringUtils.hasText(body)) {
                Map<String, Object> ok = new LinkedHashMap<>();
                ok.put("ok", true);
                return ok;
            }
            JsonNode node = objectMapper.readTree(body);
            @SuppressWarnings("unchecked")
            Map<String, Object> map = objectMapper.convertValue(node, Map.class);
            if (map == null) {
                map = new LinkedHashMap<>();
                map.put("ok", true);
            }
            return map;
        } catch (Exception e) {
            Map<String, Object> err = new LinkedHashMap<>();
            err.put("ok", false);
            err.put("error", e.getMessage());
            return err;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private Ports readPorts() {
        int executor = 18080;
        int agent = 18081;
        Path envFile = agentDir().resolve(".env");
        if (Files.isRegularFile(envFile)) {
            try {
                for (String line : Files.readAllLines(envFile, StandardCharsets.UTF_8)) {
                    String trimmed = line.trim();
                    if (trimmed.isEmpty() || trimmed.startsWith("#") || !trimmed.contains("=")) {
                        continue;
                    }
                    int idx = trimmed.indexOf('=');
                    String key = trimmed.substring(0, idx).trim();
                    String val = trimmed.substring(idx + 1).trim();
                    if ("EXECUTOR_PORT".equals(key) && StringUtils.hasText(val)) {
                        executor = parsePort(val, executor);
                    } else if ("AGENT_PORT".equals(key) && StringUtils.hasText(val)) {
                        agent = parsePort(val, agent);
                    }
                }
            } catch (Exception e) {
                log.debug("读取 agent .env 端口失败: {}", e.getMessage());
            }
        }
        return new Ports(executor, agent);
    }

    private Path agentDir() {
        if (deployVersionProperties != null && StringUtils.hasText(deployVersionProperties.getAgentDir())) {
            return Paths.get(deployVersionProperties.getAgentDir().trim());
        }
        return Paths.get("d:/report/desktop-agent");
    }

    private static int parsePort(String val, int fallback) {
        try {
            return Integer.parseInt(val.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static boolean truthy(Object v) {
        if (v instanceof Boolean) {
            return (Boolean) v;
        }
        if (v == null) {
            return false;
        }
        return "true".equalsIgnoreCase(String.valueOf(v)) || "1".equals(String.valueOf(v));
    }

    private static double roundMb(long bytes) {
        return Math.round(bytes / 1024.0 / 1024.0 * 10) / 10.0;
    }

    private static String readUtf8(InputStream stream) throws java.io.IOException {
        if (stream == null) {
            return "";
        }
        byte[] buf = new byte[4096];
        StringBuilder sb = new StringBuilder();
        int n;
        while ((n = stream.read(buf)) >= 0) {
            sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
        }
        stream.close();
        return sb.toString();
    }

    private static Map<String, Object> mapOf(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }

    private static final class Ports {
        final int executor;
        final int agent;

        Ports(int executor, int agent) {
            this.executor = executor;
            this.agent = agent;
        }
    }
}
