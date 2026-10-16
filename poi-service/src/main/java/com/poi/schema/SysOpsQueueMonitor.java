package com.poi.schema;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 大任务队列 + 飞书推送 24h 指标（查库，失败不抛）。
 */
@Slf4j
@Service
public class SysOpsQueueMonitor {

    @Autowired
    private DataSource dataSource;

    public Map<String, Object> jobsSnapshot() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        JdbcTemplate jt = jdbc();
        try {
            Map<String, Integer> batch = countByStatus(jt,
                    "SELECT status, COUNT(1) AS c FROM dbo.work_order_batch_job "
                            + "WHERE created_at >= DATEADD(day, -1, SYSDATETIME()) GROUP BY status");
            int pending = batch.getOrDefault("pending", 0) + batch.getOrDefault("queued", 0);
            int running = batch.getOrDefault("running", 0) + batch.getOrDefault("processing", 0);
            int failed = batch.getOrDefault("failed", 0) + batch.getOrDefault("error", 0);
            int success = batch.getOrDefault("success", 0) + batch.getOrDefault("done", 0)
                    + batch.getOrDefault("completed", 0);
            out.put("workOrderPending", pending);
            out.put("workOrderRunning", running);
            out.put("workOrderFailed24h", failed);
            out.put("workOrderSuccess24h", success);
            out.put("workOrderByStatus", batch);
        } catch (Exception e) {
            out.put("workOrderError", e.getMessage());
        }
        try {
            Integer agentPending = jt.queryForObject(
                    "SELECT COUNT(1) FROM dbo.agent_command WHERE status = N'pending'", Integer.class);
            out.put("agentPending", agentPending != null ? agentPending : 0);
        } catch (Exception e) {
            out.put("agentPending", null);
            out.put("agentError", e.getMessage());
        }
        try {
            List<Map<String, Object>> slowExcel = jt.queryForList(
                    "SELECT TOP 5 id, file_name AS name, elapsed_ms AS elapsedMs, upload_time AS createdAt "
                            + "FROM dbo.excel_files WHERE elapsed_ms IS NOT NULL AND elapsed_ms >= 2000 "
                            + "ORDER BY upload_time DESC");
            out.put("slowExcelRecent", slowExcel);
        } catch (Exception e) {
            out.put("slowExcelRecent", List.of());
        }
        int pending = num(out.get("workOrderPending")) + num(out.get("workOrderRunning"))
                + num(out.get("agentPending"));
        int failed = num(out.get("workOrderFailed24h"));
        out.put("backlog", pending);
        out.put("warn", pending > 0 || failed > 0);
        List<String> alerts = new ArrayList<>();
        if (pending > 0) alerts.add("backlog=" + pending);
        if (failed > 0) alerts.add("failed24h=" + failed);
        out.put("alerts", alerts);
        return out;
    }

    public Map<String, Object> feishuSnapshot() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        JdbcTemplate jt = jdbc();
        try {
            Map<String, Integer> by = countByStatus(jt,
                    "SELECT status, COUNT(1) AS c FROM dbo.feishu_push_outbox "
                            + "WHERE created_at >= DATEADD(hour, -24, SYSUTCDATETIME()) GROUP BY status");
            int sent = by.getOrDefault("sent", 0);
            int failed = by.getOrDefault("failed", 0);
            int pending = by.getOrDefault("pending", 0) + by.getOrDefault("sending", 0);
            int other = 0;
            for (Map.Entry<String, Integer> e : by.entrySet()) {
                String s = e.getKey() == null ? "" : e.getKey().toLowerCase();
                if (!"sent".equals(s) && !"failed".equals(s) && !"pending".equals(s) && !"sending".equals(s)) {
                    other += e.getValue();
                }
            }
            int total = sent + failed + pending + other;
            double failRate = total > 0 ? Math.round(failed * 1000.0 / total) / 10.0 : 0;
            out.put("sent24h", sent);
            out.put("failed24h", failed);
            out.put("pending", pending);
            out.put("other24h", other);
            out.put("total24h", total);
            out.put("failRatePct", failRate);
            out.put("byStatus", by);
        } catch (Exception e) {
            out.put("ok", false);
            out.put("error", e.getMessage());
        }
        try {
            Integer exhausted = jt.queryForObject(
                    "SELECT COUNT(1) FROM dbo.feishu_push_outbox "
                            + "WHERE created_at >= DATEADD(hour, -24, SYSUTCDATETIME()) "
                            + "AND status = N'failed' AND retry_count >= ISNULL(max_retry, 3)",
                    Integer.class);
            out.put("retryExhausted24h", exhausted != null ? exhausted : 0);
        } catch (Exception e) {
            out.put("retryExhausted24h", null);
        }
        int failed = num(out.get("failed24h"));
        int exhausted = num(out.get("retryExhausted24h"));
        out.put("warn", failed > 0 || exhausted > 0);
        List<String> alerts = new ArrayList<>();
        if (failed > 0) alerts.add("failed24h=" + failed);
        if (exhausted > 0) alerts.add("retryExhausted=" + exhausted);
        out.put("alerts", alerts);
        return out;
    }

    private JdbcTemplate jdbc() {
        JdbcTemplate jt = new JdbcTemplate(dataSource);
        jt.setQueryTimeout(2);
        return jt;
    }

    private static Map<String, Integer> countByStatus(JdbcTemplate jt, String sql) {
        Map<String, Integer> map = new LinkedHashMap<>();
        for (Map<String, Object> row : jt.queryForList(sql)) {
            String status = row.get("status") == null ? "unknown" : String.valueOf(row.get("status"));
            Object c = row.get("c");
            int n = c instanceof Number ? ((Number) c).intValue() : 0;
            map.put(status, n);
        }
        return map;
    }

    private static int num(Object o) {
        if (o instanceof Number) return ((Number) o).intValue();
        return 0;
    }
}
