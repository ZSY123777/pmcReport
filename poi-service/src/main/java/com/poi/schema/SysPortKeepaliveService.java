package com.poi.schema;

import com.alibaba.druid.pool.DruidDataSource;
import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.poi.config.DeployVersionProperties;
import com.poi.rddemand.RdDemandProperties;
import com.poi.service.DeployNotifyConfigService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.annotation.PostConstruct;
import javax.sql.DataSource;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 端口保活看正式环境，不看开发机自己的端口。
 * 同一份正式环境巡检写入当前库，并在打开了生产库复制时再写一份到正式库。
 * 系统记录中心「端口」里看最近几次巡检。办公网只放行 80 时，先走站点反代确认
 * nginx / poi / pva；18080、18081、18082 由正式机 /poi-api/test/listen-ports 回传。
 * 未监听时私信版本中控「部署私信通知」收件人：掉线当次发，持续未恢复每 30 分钟再发一次。
 */
@Slf4j
@Service
public class SysPortKeepaliveService {

    private static final ZoneId BEIJING = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int RETENTION_DAYS = 14;

    @Autowired
    private DataSource dataSource;

    @Autowired(required = false)
    private RdDemandProperties rdDemandProperties;

    @Autowired(required = false)
    private DeployNotifyConfigService deployNotifyConfigService;

    @Autowired(required = false)
    private DeployVersionProperties deployVersionProperties;

    @Autowired(required = false)
    private SysRuntimeMetricService runtimeMetricService;

    @Value("${server.port:8081}")
    private int serverPort;

    @Value("${pva.base-url:http://127.0.0.1:8082/pva-api}")
    private String pvaBaseUrl;

    @Value("${port-keepalive.connect-timeout-ms:800}")
    private int connectTimeoutMs;

    @Value("${port-keepalive.remind-minutes:30}")
    private int remindMinutes;

    @Value("${port-keepalive.frontend-port:8091}")
    private int frontendPort;

    @Value("${port-keepalive.nginx-port:80}")
    private int nginxPort;

    @Value("${port-keepalive.mfa-port:18082}")
    private int mfaPort;

    /** 空则在本进程所在机器探 127.0.0.1（正式机自己）。开发机配成正式机 IP。 */
    @Value("${port-keepalive.host:}")
    private String probeHost;

    @Value("${port-keepalive.base-url:}")
    private String probeBaseUrl;

    private volatile Map<String, Object> cache;
    private volatile boolean tableReady;
    private volatile JdbcTemplate mirrorJdbc;

    @PostConstruct
    public void init() {
        tryEnsureTables();
    }

    /** 定时任务入口。页面轮询不要调这个。 */
    public void scanOnce() {
        if (!tryEnsureTables()) {
            log.warn("端口保活：表未就绪，本轮跳过");
            return;
        }
        long now = System.currentTimeMillis();
        Timestamp nowTs = new Timestamp(now);
        Map<String, Prev> prevByKey = loadPrev();
        List<Probe> probes = isRemote()
                ? probeProduction(prevByKey, now)
                : probeLoopback(prevByKey, now);

        List<Probe> toAlert = new ArrayList<Probe>();
        List<Probe> recovered = new ArrayList<Probe>();
        long remindMs = Math.max(1, remindMinutes) * 60_000L;
        for (Probe probe : probes) {
            if ("down".equals(probe.state) && shouldAlert(probe, remindMs, now)) {
                toAlert.add(probe);
            } else if ("up".equals(probe.state) && probe.prevKnown && "down".equals(probe.prevState)) {
                recovered.add(probe);
            }
        }

        String downNote = "";
        String upNote = "";
        if (!toAlert.isEmpty()) {
            downNote = dispatch(buildDownText(toAlert, now), "未监听");
        }
        if (!recovered.isEmpty()) {
            upNote = dispatch(buildUpText(recovered, now), "已恢复");
        }

        writeRound(jdbc(), probes, nowTs, toAlert, recovered, downNote, upNote, now);
        mirrorRound(probes, nowTs, toAlert, recovered, downNote, upNote, now);
        Map<String, Object> view = buildView(probes, now, joinNotes(downNote, upNote));
        cache = view;
        sampleMetric(view);
        log.info("端口巡检 对象={} 在听 {} / 未听 {} / 未测 {}",
                isRemote() ? probeHost : "127.0.0.1",
                countState(probes, "up"), countState(probes, "down"), countState(probes, "unknown"));
    }

    private void writeRound(JdbcTemplate jt, List<Probe> probes, Timestamp nowTs,
                            List<Probe> toAlert, List<Probe> recovered,
                            String downNote, String upNote, long now) {
        for (Probe probe : probes) {
            String note = "";
            Timestamp notifiedAt = probe.prevNotifiedAt;
            if (contains(toAlert, probe.key)) {
                note = trim(downNote, 200);
                notifiedAt = nowTs;
            } else if ("down".equals(probe.state) && probe.prevKnown && "down".equals(probe.prevState)) {
                note = "未恢复，" + remindMinutes + " 分钟内不重复私信";
            } else if (contains(recovered, probe.key)) {
                note = trim(upNote, 200);
            }
            saveStatus(jt, probe, nowTs, notifiedAt, note);
            insertLog(jt, probe, nowTs);
        }
        dropStale(jt, probes);
        prune(jt, now);
    }

    /** 本地巡检再抄一份到正式库，正式环境的系统记录中心读的是那一份。 */
    private void mirrorRound(List<Probe> probes, Timestamp nowTs,
                             List<Probe> toAlert, List<Probe> recovered,
                             String downNote, String upNote, long now) {
        if (!mirrorEnabled()) {
            return;
        }
        try {
            JdbcTemplate mirror = mirrorJdbc();
            ensureTables(mirror);
            writeRound(mirror, probes, nowTs, toAlert, recovered, downNote, upNote, now);
        } catch (Exception e) {
            log.warn("端口巡检写入正式库失败: {}", e.getMessage());
        }
    }

    private boolean mirrorEnabled() {
        return rdDemandProperties != null
                && rdDemandProperties.getProdCopy() != null
                && rdDemandProperties.getProdCopy().isEnabled()
                && StringUtils.hasText(rdDemandProperties.getProdCopy().getUrl());
    }

    private JdbcTemplate mirrorJdbc() {
        if (mirrorJdbc != null) {
            return mirrorJdbc;
        }
        synchronized (this) {
            if (mirrorJdbc != null) {
                return mirrorJdbc;
            }
            RdDemandProperties.ProdCopy cfg = rdDemandProperties.getProdCopy();
            DruidDataSource ds = new DruidDataSource();
            ds.setDriverClassName("com.microsoft.sqlserver.jdbc.SQLServerDriver");
            ds.setUrl(cfg.getUrl().trim());
            ds.setUsername(cfg.getUsername());
            ds.setPassword(cfg.getPassword());
            ds.setInitialSize(0);
            ds.setMinIdle(0);
            ds.setMaxActive(2);
            ds.setMaxWait(20000);
            ds.setBreakAfterAcquireFailure(true);
            ds.setConnectionErrorRetryAttempts(0);
            ds.setTestWhileIdle(true);
            ds.setValidationQuery("SELECT 1");
            ds.setName("portKeepaliveProd");
            JdbcTemplate jt = new JdbcTemplate(ds);
            jt.setQueryTimeout(5);
            mirrorJdbc = jt;
            return jt;
        }
    }

    private List<Map<String, Object>> recentLogs() {
        List<Map<String, Object>> logs = new ArrayList<Map<String, Object>>();
        try {
            List<Map<String, Object>> rows = jdbc().queryForList(
                    "SELECT TOP 36 checked_at, port_key, port, state, ok, error_text "
                            + "FROM dbo.sys_port_probe_log ORDER BY checked_at DESC, port_key");
            for (Map<String, Object> row : rows) {
                Map<String, Object> line = new LinkedHashMap<String, Object>();
                Timestamp at = timestamp(row.get("checked_at"));
                line.put("time", at == null ? "" : formatBeijing(at.getTime()));
                line.put("key", row.get("port_key"));
                line.put("port", row.get("port"));
                Object state = row.get("state");
                String stateText = state == null ? "" : String.valueOf(state);
                if (!StringUtils.hasText(stateText)) {
                    stateText = bit(row.get("ok")) ? "up" : "down";
                }
                line.put("state", stateText);
                Object err = row.get("error_text");
                line.put("error", err == null ? "" : String.valueOf(err));
                logs.add(line);
            }
        } catch (Exception e) {
            log.debug("读取端口巡检记录失败: {}", e.getMessage());
        }
        return logs;
    }

    /** 系统记录中心读最近一次巡检，不在这里重新连端口。 */
    public Map<String, Object> latestView() {
        Map<String, Object> current = cache;
        if (current != null) {
            return current;
        }
        if (!tryEnsureTables()) {
            return emptyView("表未就绪");
        }
        Map<String, Object> loaded = loadViewFromDb();
        cache = loaded;
        return loaded;
    }

    private String dispatch(String text, String kind) {
        if (deployNotifyConfigService == null) {
            return kind + "：私信服务不可用";
        }
        try {
            Map<String, Object> result = deployNotifyConfigService.notifyPortAlert(text);
            if (Boolean.TRUE.equals(result.get("skipped"))) {
                Object reason = result.get("reason");
                return kind + "未发私信：" + (reason == null ? "已跳过" : reason);
            }
            return kind + "已私信 " + result.get("sent") + "/" + result.get("expected");
        } catch (Exception e) {
            log.warn("端口保活私信失败: {}", e.getMessage());
            return kind + "私信失败：" + trim(e.getMessage(), 120);
        }
    }

    private String buildDownText(List<Probe> downs, long now) {
        StringBuilder sb = new StringBuilder();
        sb.append("【端口保活】未监听\n");
        sb.append("环境：正式机");
        if (isRemote()) {
            sb.append(" ").append(probeHost.trim());
        }
        sb.append("\n");
        sb.append("时间：").append(formatBeijing(now)).append("\n");
        for (Probe probe : downs) {
            sb.append("· ").append(probe.name).append(" :").append(probe.port);
            if (StringUtils.hasText(probe.error)) {
                sb.append(" ").append(trim(probe.error, 80));
            }
            sb.append("\n");
        }
        sb.append("记录在系统记录中心 → 端口。持续未恢复每 ")
                .append(remindMinutes).append(" 分钟再报一次。");
        return sb.toString();
    }

    private String buildUpText(List<Probe> ups, long now) {
        StringBuilder sb = new StringBuilder();
        sb.append("【端口保活】已恢复\n");
        sb.append("环境：Ubuntu 正式\n");
        sb.append("时间：").append(formatBeijing(now)).append("\n");
        for (Probe probe : ups) {
            sb.append("· ").append(probe.name).append(" :").append(probe.port).append("\n");
        }
        return sb.toString().trim();
    }

    private boolean shouldAlert(Probe probe, long remindMs, long now) {
        if (!probe.prevKnown || !"down".equals(probe.prevState)) {
            return true;
        }
        if (probe.prevNotifiedAt == null) {
            return true;
        }
        return now - probe.prevNotifiedAt.getTime() >= remindMs;
    }

    /** 正式机本机探测，给 /test/listen-ports 和正式机上的定时任务用。 */
    public Map<String, Object> loopbackReport() {
        long now = System.currentTimeMillis();
        List<Probe> probes = probeLoopback(new LinkedHashMap<String, Prev>(), now);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("host", "127.0.0.1");
        out.put("ports", toPortRows(probes));
        return out;
    }

    private boolean isRemote() {
        return StringUtils.hasText(probeHost);
    }

    private String productionBase() {
        if (StringUtils.hasText(probeBaseUrl)) {
            String base = probeBaseUrl.trim();
            while (base.endsWith("/")) {
                base = base.substring(0, base.length() - 1);
            }
            return base;
        }
        return "http://" + probeHost.trim();
    }

    private List<Probe> probeProduction(Map<String, Prev> prevByKey, long now) {
        List<Probe> onBox = fetchListenPorts(prevByKey, now);
        if (onBox != null && !onBox.isEmpty()) {
            return onBox;
        }
        String base = productionBase();
        List<Probe> list = new ArrayList<Probe>();
        list.add(httpProbe("nginx", "站点入口 nginx", nginxPort, base + "/", prevByKey, now));
        list.add(httpProbe("poi", "poi-service", serverPort, base + "/poi-api/test/health", prevByKey, now));
        int pvaPort = portFromUrl(pvaBaseUrl, 8082);
        list.add(httpProbe("pva", "pva-service", pvaPort, base + "/pva-api/", prevByKey, now));
        String hidden = "办公网访问不到这个端口，正式机尚未提供本机探测";
        list.add(unknownProbe("executor", "Executor", 18080, hidden, prevByKey, now));
        list.add(unknownProbe("agent", "Agent", 18081, hidden, prevByKey, now));
        list.add(unknownProbe("mfa", "MFA", mfaPort, hidden, prevByKey, now));
        return list;
    }

    private List<Probe> fetchListenPorts(Map<String, Prev> prevByKey, long now) {
        HttpResult http = httpGet(productionBase() + "/poi-api/test/listen-ports");
        if (http.code != 200 || !StringUtils.hasText(http.body)) {
            return null;
        }
        try {
            JSONObject root = JSON.parseObject(http.body);
            if (root == null || root.getIntValue("code") != 200) {
                return null;
            }
            JSONObject data = root.getJSONObject("data");
            JSONArray ports = data == null ? null : data.getJSONArray("ports");
            if (ports == null || ports.isEmpty()) {
                return null;
            }
            List<Probe> list = new ArrayList<Probe>();
            for (int i = 0; i < ports.size(); i++) {
                JSONObject row = ports.getJSONObject(i);
                if (row == null) continue;
                String state = row.getBooleanValue("ok") ? "up" : "down";
                if ("unknown".equals(row.getString("state"))) {
                    state = "unknown";
                }
                list.add(finish(row.getString("key"), row.getString("name"), row.getIntValue("port"),
                        state, row.getInteger("latencyMs"), row.getString("error"), prevByKey, now));
            }
            return list;
        } catch (Exception e) {
            log.warn("解析正式机端口回传失败: {}", e.getMessage());
            return null;
        }
    }

    private List<Probe> probeLoopback(Map<String, Prev> prevByKey, long now) {
        Ports agentPorts = readAgentPorts();
        int pvaPort = portFromUrl(pvaBaseUrl, 8082);
        List<Probe> list = new ArrayList<Probe>();
        list.add(tcpProbe("nginx", "站点入口 nginx", nginxPort, "127.0.0.1", prevByKey, now));
        list.add(tcpProbe("poi", "poi-service", serverPort, "127.0.0.1", prevByKey, now));
        list.add(tcpProbe("pva", "pva-service", pvaPort, "127.0.0.1", prevByKey, now));
        list.add(tcpProbe("executor", "Executor", agentPorts.executor, "127.0.0.1", prevByKey, now));
        list.add(tcpProbe("agent", "Agent", agentPorts.agent, "127.0.0.1", prevByKey, now));
        // MFA（maa-rpa :18082）只在 Windows 上跑：ubuntu-agent 的 use_maa_engine()
        // 在非 Windows 直接返回 false，Linux 的 start.sh 也从来没起过它。
        // 非 Windows 直接不列这一项，否则会永远 down，巡检每 30 分钟误报一次。
        if (mfaAvailableOnThisHost()) {
            list.add(tcpProbe("mfa", "MFA", mfaPort, "127.0.0.1", prevByKey, now));
        }
        return list;
    }

    /** MFA 引擎（maa-rpa :18082）只有 Windows 主机会起。 */
    private static boolean mfaAvailableOnThisHost() {
        String os = System.getProperty("os.name", "");
        return os != null && os.toLowerCase(java.util.Locale.ROOT).contains("windows");
    }

    private Probe httpProbe(String key, String name, int port, String url, Map<String, Prev> prevByKey, long now) {
        HttpResult http = httpGet(url);
        if (http.code > 0) {
            return finish(key, name, port, "up", http.latencyMs, null, prevByKey, now);
        }
        return finish(key, name, port, "down", http.latencyMs, http.error, prevByKey, now);
    }

    private Probe tcpProbe(String key, String name, int port, String host, Map<String, Prev> prevByKey, long now) {
        long t0 = System.nanoTime();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), Math.max(200, connectTimeoutMs));
            int ms = (int) ((System.nanoTime() - t0) / 1_000_000L);
            return finish(key, name, port, "up", ms, null, prevByKey, now);
        } catch (Exception e) {
            int ms = (int) ((System.nanoTime() - t0) / 1_000_000L);
            String err = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            return finish(key, name, port, "down", ms, err, prevByKey, now);
        }
    }

    private Probe unknownProbe(String key, String name, int port, String error, Map<String, Prev> prevByKey, long now) {
        return finish(key, name, port, "unknown", null, error, prevByKey, now);
    }

    private Probe finish(String key, String name, int port, String state, Integer latencyMs, String error,
                         Map<String, Prev> prevByKey, long now) {
        Probe probe = new Probe();
        probe.key = key;
        probe.name = StringUtils.hasText(name) ? name : key;
        probe.port = port;
        probe.state = state;
        probe.ok = "up".equals(state);
        probe.latencyMs = latencyMs;
        probe.error = trim(error, 400);
        Prev prev = prevByKey.get(key);
        if (prev != null) {
            probe.prevKnown = true;
            probe.prevState = prev.state;
            probe.downCount = prev.downCount;
            probe.recoveryCount = prev.recoveryCount;
            probe.prevNotifiedAt = prev.lastNotifiedAt;
            probe.lastDownAt = prev.lastDownAt;
            probe.lastUpAt = prev.lastUpAt;
        }
        Timestamp ts = new Timestamp(now);
        if ("up".equals(state)) {
            probe.lastUpAt = ts;
            if (probe.prevKnown && "down".equals(probe.prevState)) {
                probe.recoveryCount++;
            }
        } else if ("down".equals(state)) {
            probe.lastDownAt = ts;
            if (!probe.prevKnown || !"down".equals(probe.prevState)) {
                probe.downCount++;
            }
        }
        return probe;
    }

    private HttpResult httpGet(String url) {
        HttpResult result = new HttpResult();
        HttpURLConnection conn = null;
        long t0 = System.nanoTime();
        try {
            conn = (HttpURLConnection) new URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(4000);
            conn.setInstanceFollowRedirects(false);
            result.code = conn.getResponseCode();
            result.latencyMs = (int) ((System.nanoTime() - t0) / 1_000_000L);
            InputStream stream = result.code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            result.body = readLimited(stream, 8000);
            return result;
        } catch (Exception e) {
            result.code = 0;
            result.latencyMs = (int) ((System.nanoTime() - t0) / 1_000_000L);
            result.error = trim(e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage(), 400);
            return result;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private Map<String, Prev> loadPrev() {
        Map<String, Prev> map = new LinkedHashMap<String, Prev>();
        try {
            List<Map<String, Object>> rows = jdbc().queryForList(
                    "SELECT port_key, ok, state, down_count, recovery_count, last_down_at, last_up_at, last_notified_at "
                            + "FROM dbo.sys_port_status");
            for (Map<String, Object> row : rows) {
                Prev prev = new Prev();
                prev.ok = bit(row.get("ok"));
                Object state = row.get("state");
                prev.state = state == null || !StringUtils.hasText(String.valueOf(state))
                        ? (prev.ok ? "up" : "down")
                        : String.valueOf(state);
                prev.downCount = integer(row.get("down_count"));
                prev.recoveryCount = integer(row.get("recovery_count"));
                prev.lastDownAt = timestamp(row.get("last_down_at"));
                prev.lastUpAt = timestamp(row.get("last_up_at"));
                prev.lastNotifiedAt = timestamp(row.get("last_notified_at"));
                map.put(String.valueOf(row.get("port_key")), prev);
            }
        } catch (Exception e) {
            log.warn("读取端口状态失败: {}", e.getMessage());
        }
        return map;
    }

    private void saveStatus(JdbcTemplate jt, Probe probe, Timestamp now, Timestamp notifiedAt, String note) {
        Integer n = jt.queryForObject(
                "SELECT COUNT(1) FROM dbo.sys_port_status WHERE port_key = ?",
                Integer.class, probe.key);
        if (n != null && n > 0) {
            jt.update(
                    "UPDATE dbo.sys_port_status SET display_name=?, port=?, ok=?, state=?, latency_ms=?, error_text=?, "
                            + "down_count=?, recovery_count=?, last_down_at=?, last_up_at=?, last_notified_at=?, "
                            + "notify_note=?, updated_at=? WHERE port_key=?",
                    probe.name, probe.port, probe.ok, probe.state, probe.latencyMs, blankToNull(probe.error),
                    probe.downCount, probe.recoveryCount, probe.lastDownAt, probe.lastUpAt, notifiedAt,
                    blankToNull(note), now, probe.key);
        } else {
            jt.update(
                    "INSERT INTO dbo.sys_port_status (port_key, display_name, port, ok, state, latency_ms, error_text, "
                            + "down_count, recovery_count, last_down_at, last_up_at, last_notified_at, notify_note, updated_at) "
                            + "VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?)",
                    probe.key, probe.name, probe.port, probe.ok, probe.state, probe.latencyMs, blankToNull(probe.error),
                    probe.downCount, probe.recoveryCount, probe.lastDownAt, probe.lastUpAt, notifiedAt,
                    blankToNull(note), now);
        }
    }

    private void insertLog(JdbcTemplate jt, Probe probe, Timestamp now) {
        jt.update(
                "INSERT INTO dbo.sys_port_probe_log (checked_at, port_key, port, ok, state, latency_ms, error_text) "
                        + "VALUES (?,?,?,?,?,?,?)",
                now, probe.key, probe.port, probe.ok, probe.state, probe.latencyMs, blankToNull(probe.error));
    }

    private void prune(JdbcTemplate jt, long now) {
        try {
            Timestamp cutoff = new Timestamp(now - RETENTION_DAYS * 24L * 3600_000L);
            jt.update("DELETE FROM dbo.sys_port_probe_log WHERE checked_at < ?", cutoff);
        } catch (Exception e) {
            log.debug("清理端口巡检明细失败: {}", e.getMessage());
        }
    }

    private Map<String, Object> loadViewFromDb() {
        try {
            List<Map<String, Object>> rows = jdbc().queryForList(
                    "SELECT port_key, display_name, port, ok, state, latency_ms, error_text, down_count, recovery_count, "
                            + "notify_note, updated_at FROM dbo.sys_port_status ORDER BY port");
            if (rows.isEmpty()) {
                return emptyView(null);
            }
            List<Probe> probes = new ArrayList<Probe>();
            long checkedAt = 0L;
            StringBuilder notes = new StringBuilder();
            for (Map<String, Object> row : rows) {
                Probe probe = new Probe();
                probe.key = String.valueOf(row.get("port_key"));
                probe.name = String.valueOf(row.get("display_name"));
                probe.port = integer(row.get("port"));
                probe.ok = bit(row.get("ok"));
                Object state = row.get("state");
                probe.state = state == null || !StringUtils.hasText(String.valueOf(state))
                        ? (probe.ok ? "up" : "down")
                        : String.valueOf(state);
                probe.ok = "up".equals(probe.state);
                Object latency = row.get("latency_ms");
                probe.latencyMs = latency instanceof Number ? ((Number) latency).intValue() : null;
                Object err = row.get("error_text");
                probe.error = err == null ? null : String.valueOf(err);
                probe.downCount = integer(row.get("down_count"));
                probe.recoveryCount = integer(row.get("recovery_count"));
                probes.add(probe);
                Timestamp updated = timestamp(row.get("updated_at"));
                if (updated != null && updated.getTime() > checkedAt) {
                    checkedAt = updated.getTime();
                }
                Object note = row.get("notify_note");
                if (note != null && StringUtils.hasText(String.valueOf(note))) {
                    if (notes.length() > 0) notes.append("；");
                    notes.append(note);
                }
            }
            return buildView(probes, checkedAt, notes.toString());
        } catch (Exception e) {
            log.warn("加载端口巡检结果失败: {}", e.getMessage());
            return emptyView(e.getMessage());
        }
    }

    private Map<String, Object> buildView(List<Probe> probes, long checkedAt, String notifyNote) {
        List<Map<String, Object>> ports = new ArrayList<Map<String, Object>>();
        List<String> downNames = new ArrayList<String>();
        int down = 0;
        int unknown = 0;
        for (Probe probe : probes) {
            if (!StringUtils.hasText(probe.state)) {
                probe.state = probe.ok ? "up" : "down";
            }
            ports.add(portRow(probe));
            if ("down".equals(probe.state)) {
                down++;
                downNames.add(probe.name + " :" + probe.port);
            } else if ("unknown".equals(probe.state)) {
                unknown++;
            }
        }
        String note = notifyNote;
        if (!StringUtils.hasText(note)) {
            if (down > 0) {
                note = "";
            } else if (unknown > 0) {
                note = "站点已通；内网端口等正式机回传";
            } else {
                note = "正式环境都在听";
            }
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("ok", down == 0 && unknown == 0 && !ports.isEmpty());
        out.put("warn", down > 0 || unknown > 0);
        out.put("checkedAt", checkedAt > 0 ? checkedAt : null);
        out.put("checkedAtText", checkedAt > 0 ? formatBeijing(checkedAt) : null);
        out.put("intervalMinutes", 5);
        out.put("downCount", down);
        out.put("unknownCount", unknown);
        out.put("downNames", downNames.isEmpty() ? "" : join(downNames));
        out.put("host", isRemote() ? probeHost.trim() : "127.0.0.1");
        out.put("target", isRemote() ? "生产" : "本机");
        out.put("notifyNote", note);
        out.put("storedIn", mirrorEnabled() ? "本地库和正式库" : "当前库");
        out.put("logs", recentLogs());
        out.put("ports", ports);
        out.put("judge", isRemote() ? "prod" : "loopback");
        return out;
    }

    private static Map<String, Object> portRow(Probe probe) {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("key", probe.key);
        row.put("name", probe.name);
        row.put("port", probe.port);
        row.put("ok", "up".equals(probe.state));
        row.put("state", probe.state);
        row.put("latencyMs", probe.latencyMs);
        row.put("error", probe.error);
        row.put("downCount", probe.downCount);
        row.put("recoveryCount", probe.recoveryCount);
        return row;
    }

    private static List<Map<String, Object>> toPortRows(List<Probe> probes) {
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (Probe probe : probes) {
            rows.add(portRow(probe));
        }
        return rows;
    }

    private Map<String, Object> emptyView(String error) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("ok", false);
        out.put("warn", false);
        out.put("checkedAt", null);
        out.put("ports", new ArrayList<Object>());
        out.put("logs", new ArrayList<Object>());
        out.put("downCount", 0);
        out.put("notifyNote", error);
        out.put("error", error);
        return out;
    }

    private void sampleMetric(Map<String, Object> view) {
        if (runtimeMetricService == null || view == null || view.get("checkedAt") == null) return;
        Object down = view.get("downCount");
        if (!(down instanceof Number)) return;
        runtimeMetricService.recordGauge("port", "downCount", ((Number) down).doubleValue());
    }

    private Ports readAgentPorts() {
        int executor = 18080;
        int agent = 18081;
        Path envFile = agentDir().resolve(".env");
        if (!Files.isRegularFile(envFile)) {
            return new Ports(executor, agent);
        }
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
                } else if ("MFA_PORT".equals(key) && StringUtils.hasText(val)) {
                    mfaPort = parsePort(val, mfaPort);
                }
            }
        } catch (Exception e) {
            log.debug("读取 agent .env 端口失败: {}", e.getMessage());
        }
        return new Ports(executor, agent);
    }

    private Path agentDir() {
        if (deployVersionProperties != null && StringUtils.hasText(deployVersionProperties.getAgentDir())) {
            return Paths.get(deployVersionProperties.getAgentDir().trim());
        }
        return Paths.get("d:/report/desktop-agent");
    }

    private int portFromUrl(String url, int fallback) {
        if (!StringUtils.hasText(url)) return fallback;
        try {
            int port = new java.net.URL(url.trim()).getPort();
            return port > 0 ? port : fallback;
        } catch (Exception e) {
            return fallback;
        }
    }

    private boolean tryEnsureTables() {
        if (tableReady) return true;
        synchronized (this) {
            if (tableReady) return true;
            try {
                ensureTables(jdbc());
                tableReady = true;
                return true;
            } catch (Exception e) {
                log.warn("创建端口保活表失败: {}", e.getMessage());
                return false;
            }
        }
    }

    private void ensureTables(JdbcTemplate jt) {
        jt.execute(
                        "IF OBJECT_ID(N'dbo.sys_port_status', N'U') IS NULL "
                                + "CREATE TABLE dbo.sys_port_status ("
                                + " port_key NVARCHAR(32) NOT NULL PRIMARY KEY,"
                                + " display_name NVARCHAR(64) NOT NULL,"
                                + " port INT NOT NULL,"
                                + " ok BIT NOT NULL,"
                                + " latency_ms INT NULL,"
                                + " error_text NVARCHAR(400) NULL,"
                                + " down_count INT NOT NULL CONSTRAINT DF_sys_port_status_down DEFAULT (0),"
                                + " recovery_count INT NOT NULL CONSTRAINT DF_sys_port_status_rec DEFAULT (0),"
                                + " last_down_at DATETIME2(0) NULL,"
                                + " last_up_at DATETIME2(0) NULL,"
                                + " last_notified_at DATETIME2(0) NULL,"
                                + " notify_note NVARCHAR(200) NULL,"
                                + " updated_at DATETIME2(0) NOT NULL CONSTRAINT DF_sys_port_status_upd DEFAULT (SYSUTCDATETIME())"
                                + ")");
        jt.execute(
                        "IF OBJECT_ID(N'dbo.sys_port_probe_log', N'U') IS NULL "
                                + "CREATE TABLE dbo.sys_port_probe_log ("
                                + " id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,"
                                + " checked_at DATETIME2(0) NOT NULL,"
                                + " port_key NVARCHAR(32) NOT NULL,"
                                + " port INT NOT NULL,"
                                + " ok BIT NOT NULL,"
                                + " latency_ms INT NULL,"
                                + " error_text NVARCHAR(400) NULL"
                                + ")");
        jt.execute(
                        "IF COL_LENGTH('dbo.sys_port_status', 'state') IS NULL "
                                + "ALTER TABLE dbo.sys_port_status ADD state NVARCHAR(16) NULL");
        jt.execute(
                        "IF COL_LENGTH('dbo.sys_port_probe_log', 'state') IS NULL "
                                + "ALTER TABLE dbo.sys_port_probe_log ADD state NVARCHAR(16) NULL");
    }

    private JdbcTemplate jdbc() {
        JdbcTemplate jt = new JdbcTemplate(dataSource);
        jt.setQueryTimeout(3);
        return jt;
    }

    private void dropStale(JdbcTemplate jt, List<Probe> probes) {
        if (probes.isEmpty()) return;
        StringBuilder marks = new StringBuilder();
        List<Object> args = new ArrayList<Object>();
        for (Probe probe : probes) {
            if (marks.length() > 0) marks.append(',');
            marks.append('?');
            args.add(probe.key);
        }
        try {
            jt.update("DELETE FROM dbo.sys_port_status WHERE port_key NOT IN (" + marks + ")", args.toArray());
        } catch (Exception e) {
            log.debug("清理过期端口行失败: {}", e.getMessage());
        }
    }

    private static String readLimited(InputStream stream, int max) throws java.io.IOException {
        if (stream == null) return "";
        byte[] buf = new byte[1024];
        StringBuilder sb = new StringBuilder();
        int n;
        while ((n = stream.read(buf)) >= 0 && sb.length() < max) {
            sb.append(new String(buf, 0, n, StandardCharsets.UTF_8));
        }
        stream.close();
        return sb.length() <= max ? sb.toString() : sb.substring(0, max);
    }

    private static String formatBeijing(long epochMs) {
        return Instant.ofEpochMilli(epochMs).atZone(BEIJING).format(TIME_FMT);
    }

    private static boolean contains(List<Probe> list, String key) {
        for (Probe probe : list) {
            if (key.equals(probe.key)) return true;
        }
        return false;
    }

    private static int countState(List<Probe> probes, String state) {
        int n = 0;
        for (Probe probe : probes) {
            if (state.equals(probe.state)) n++;
        }
        return n;
    }

    private static String joinNotes(String a, String b) {
        if (!StringUtils.hasText(a)) return b == null ? "" : b;
        if (!StringUtils.hasText(b)) return a;
        return a + "；" + b;
    }

    private static String join(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (sb.length() > 0) sb.append("、");
            sb.append(part);
        }
        return sb.toString();
    }

    private static String trim(String s, int max) {
        if (s == null) return "";
        String t = s.trim();
        return t.length() <= max ? t : t.substring(0, max);
    }

    private static String blankToNull(String s) {
        return StringUtils.hasText(s) ? s : null;
    }

    private static boolean bit(Object v) {
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof Number) return ((Number) v).intValue() != 0;
        return false;
    }

    private static int integer(Object v) {
        if (v instanceof Number) return ((Number) v).intValue();
        return 0;
    }

    private static Timestamp timestamp(Object v) {
        if (v instanceof Timestamp) return (Timestamp) v;
        if (v instanceof java.util.Date) return new Timestamp(((java.util.Date) v).getTime());
        return null;
    }

    private static int parsePort(String val, int fallback) {
        try {
            return Integer.parseInt(val.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static final class HttpResult {
        int code;
        int latencyMs;
        String body;
        String error;
    }

    private static final class Ports {
        final int executor;
        final int agent;

        Ports(int executor, int agent) {
            this.executor = executor;
            this.agent = agent;
        }
    }

    private static final class Prev {
        boolean ok;
        String state;
        int downCount;
        int recoveryCount;
        Timestamp lastDownAt;
        Timestamp lastUpAt;
        Timestamp lastNotifiedAt;
    }

    private static final class Probe {
        String key;
        String name;
        int port;
        boolean ok;
        String state;
        Integer latencyMs;
        String error;
        boolean prevKnown;
        String prevState;
        int downCount;
        int recoveryCount;
        Timestamp prevNotifiedAt;
        Timestamp lastDownAt;
        Timestamp lastUpAt;
    }
}
