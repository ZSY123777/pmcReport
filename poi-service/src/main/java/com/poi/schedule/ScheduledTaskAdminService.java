package com.poi.schedule;

import com.poi.schedule.ScheduledTaskConfigRepository.ScheduledTaskConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ScheduledTaskAdminService {

    @Autowired
    private ScheduledTaskConfigRepository repository;

    @Autowired
    private Environment environment;

    @Autowired(required = false)
    private ScheduledTaskSchedulerService schedulerService;

    @Autowired
    private ScheduledTaskRunRepository runRepository;

    public Map<String, Object> list() {
        ensureDefaults();
        Map<String, ScheduledTaskConfig> saved = repository.findAllMap();
        List<Map<String, Object>> items = new ArrayList<>();
        for (ScheduledTaskDefinition def : ScheduledTaskDefinitions.all()) {
            items.add(toRow(def, saved.get(def.id)));
        }
        items.sort(Comparator
                .comparing((Map<String, Object> m) -> String.valueOf(m.get("service")))
                .thenComparing(m -> String.valueOf(m.get("name"))));

        int running = 0;
        int paused = 0;
        int cron = 0;
        int interval = 0;
        for (Map<String, Object> row : items) {
            if (Boolean.TRUE.equals(row.get("enabled"))) {
                running++;
            } else {
                paused++;
            }
            String type = String.valueOf(row.get("scheduleType"));
            if ("cron".equals(type)) {
                cron++;
            } else if ("fixedDelay".equals(type) || "fixedRate".equals(type)) {
                interval++;
            }
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("total", items.size());
        summary.put("active", running);
        summary.put("inactive", paused);
        summary.put("cron", cron);
        summary.put("interval", interval);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items);
        out.put("summary", summary);
        return out;
    }

    public Map<String, Object> update(String taskId, Map<String, Object> body, String operator) {
        ScheduledTaskDefinition def = ScheduledTaskDefinitions.require(taskId);
        ensureDefault(def);
        ScheduledTaskConfig cfg = repository.findById(taskId);
        if (cfg == null) {
            cfg = defaultConfig(def);
        }

        if (body.containsKey("name")) {
            String name = trimTo(body.get("name"), 128);
            if (!StringUtils.hasText(name)) {
                throw new IllegalArgumentException("任务名称不能为空");
            }
            cfg.displayName = name;
        }
        if (body.containsKey("description")) {
            cfg.description = trimTo(body.get("description"), 500);
        }
        if (body.containsKey("scheduleType")) {
            String st = String.valueOf(body.get("scheduleType")).trim();
            if (!"cron".equals(st) && !"fixedDelay".equals(st) && !"fixedRate".equals(st)) {
                throw new IllegalArgumentException("不支持的调度类型: " + st);
            }
            cfg.scheduleType = st;
        }
        if (body.containsKey("expression") || body.containsKey("cronExpression")) {
            Object raw = body.containsKey("cronExpression") ? body.get("cronExpression") : body.get("expression");
            String expr = raw == null ? null : String.valueOf(raw).trim();
            if ("cron".equals(cfg.scheduleType)) {
                if (!StringUtils.hasText(expr)) {
                    throw new IllegalArgumentException("Cron 表达式不能为空");
                }
                validateCron(expr);
                cfg.cronExpression = expr;
            }
        }
        if (body.containsKey("intervalMs")) {
            Long ms = toLong(body.get("intervalMs"));
            if (ms == null || ms < 1000L) {
                throw new IllegalArgumentException("间隔至少 1000 毫秒");
            }
            cfg.intervalMs = ms;
        }
        if (body.containsKey("initialDelayMs")) {
            Long ms = toLong(body.get("initialDelayMs"));
            cfg.initialDelayMs = ms == null ? 0L : Math.max(0L, ms);
        }
        if (body.containsKey("enabled")) {
            cfg.enabled = Boolean.TRUE.equals(body.get("enabled"))
                    || "true".equalsIgnoreCase(String.valueOf(body.get("enabled")))
                    || "1".equals(String.valueOf(body.get("enabled")));
        }

        // 类型切换时补齐字段
        if ("cron".equals(cfg.scheduleType)) {
            if (!StringUtils.hasText(cfg.cronExpression)) {
                cfg.cronExpression = resolveDefaultCron(def);
            }
            validateCron(cfg.cronExpression);
        } else {
            if (cfg.intervalMs == null) {
                cfg.intervalMs = def.defaultIntervalMs != null ? def.defaultIntervalMs : 8000L;
            }
            if (cfg.initialDelayMs == null) {
                cfg.initialDelayMs = def.defaultInitialDelayMs != null ? def.defaultInitialDelayMs : 0L;
            }
        }

        cfg.updatedBy = operator;
        repository.upsert(cfg);
        if (def.locallySchedulable && schedulerService != null) {
            schedulerService.reschedule(taskId);
        }
        return toRow(def, cfg);
    }

    public Map<String, Object> setEnabled(String taskId, boolean enabled, String operator) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("enabled", enabled);
        return update(taskId, body, operator);
    }

    /** 立刻执行一次；仅本进程可调度的任务。 */
    public Map<String, Object> runNow(String taskId, String operator) {
        ScheduledTaskDefinition def = ScheduledTaskDefinitions.require(taskId);
        if (!def.locallySchedulable) {
            throw new IllegalArgumentException("跨服务任务不能在本页立刻执行");
        }
        if (schedulerService == null) {
            throw new IllegalStateException("调度服务不可用");
        }
        Map<String, Object> out = schedulerService.runNow(taskId, operator);
        out.put("operator", operator);
        return out;
    }

    public Map<String, Object> listRuns(String taskId, Integer page, Integer pageSize) {
        return runRepository.list(taskId, page == null ? 1 : page, pageSize == null ? 50 : pageSize);
    }

    public Map<String, Object> getRun(long runId) {
        Map<String, Object> row = runRepository.findById(runId);
        if (row == null) {
            throw new IllegalArgumentException("运行记录不存在");
        }
        return row;
    }

    private void ensureDefaults() {
        if (!repository.tableReady()) {
            return;
        }
        for (ScheduledTaskDefinition def : ScheduledTaskDefinitions.all()) {
            ensureDefault(def);
        }
    }

    private void ensureDefault(ScheduledTaskDefinition def) {
        if (!repository.tableReady()) {
            return;
        }
        if (repository.findById(def.id) != null) {
            return;
        }
        repository.upsert(defaultConfig(def));
    }

    private ScheduledTaskConfig defaultConfig(ScheduledTaskDefinition def) {
        ScheduledTaskConfig cfg = new ScheduledTaskConfig();
        cfg.taskId = def.id;
        cfg.displayName = def.defaultName;
        cfg.description = def.defaultDescription;
        cfg.scheduleType = def.scheduleType;
        cfg.cronExpression = "cron".equals(def.scheduleType) ? resolveDefaultCron(def) : null;
        cfg.intervalMs = def.defaultIntervalMs;
        cfg.initialDelayMs = def.defaultInitialDelayMs;
        cfg.enabled = resolvePropertyEnabled(def);
        cfg.updatedBy = "system";
        return cfg;
    }

    private Map<String, Object> toRow(ScheduledTaskDefinition def, ScheduledTaskConfig cfg) {
        if (cfg == null) {
            cfg = defaultConfig(def);
        }
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", def.id);
        row.put("name", cfg.displayName);
        row.put("description", cfg.description);
        row.put("service", def.service);
        row.put("className", def.className);
        row.put("methodName", def.methodName);
        row.put("groupName", def.groupName);
        row.put("scheduleType", cfg.scheduleType);
        row.put("expression", cfg.cronExpression);
        row.put("cronExpression", cfg.cronExpression);
        row.put("intervalMs", cfg.intervalMs);
        row.put("initialDelayMs", cfg.initialDelayMs);
        row.put("scheduleLabel", buildLabel(cfg));
        row.put("enabled", cfg.enabled);
        row.put("editable", true);
        row.put("locallySchedulable", def.locallySchedulable);
        row.put("active", cfg.enabled);
        if (!def.locallySchedulable) {
            row.put("status", cfg.enabled ? "跨服务（仅元数据）" : "已暂停（仅元数据）");
        } else {
            row.put("status", cfg.enabled ? "运行中" : "已暂停");
        }
        row.put("updatedBy", cfg.updatedBy);
        row.put("updatedAt", cfg.updatedAt == null ? null : cfg.updatedAt.toString());
        row.put("source", "config");
        Map<String, Object> last = runRepository.findLatestByTaskId(def.id);
        if (last != null) {
            row.put("lastRunId", last.get("id"));
            row.put("lastRunStatus", last.get("status"));
            row.put("lastRunAt", last.get("startedAt"));
            row.put("lastRunDurationMs", last.get("durationMs"));
            row.put("lastRunMessage", last.get("message"));
            row.put("lastRunTriggerType", last.get("triggerType"));
        } else {
            row.put("lastRunId", null);
            row.put("lastRunStatus", null);
            row.put("lastRunAt", null);
            row.put("lastRunDurationMs", null);
            row.put("lastRunMessage", null);
            row.put("lastRunTriggerType", null);
        }
        return row;
    }

    private String buildLabel(ScheduledTaskConfig cfg) {
        if ("cron".equals(cfg.scheduleType)) {
            return cfg.cronExpression;
        }
        String prefix = cfg.scheduleType + "=" + cfg.intervalMs + "ms";
        if (cfg.initialDelayMs != null && cfg.initialDelayMs > 0) {
            return prefix + ", initialDelay=" + cfg.initialDelayMs + "ms";
        }
        return prefix;
    }

    private String resolveDefaultCron(ScheduledTaskDefinition def) {
        if (StringUtils.hasText(def.cronProperty)) {
            String v = environment.getProperty(def.cronProperty);
            if (StringUtils.hasText(v)) {
                return v.trim();
            }
        }
        return def.defaultCron;
    }

    private boolean resolvePropertyEnabled(ScheduledTaskDefinition def) {
        if (!StringUtils.hasText(def.enabledProperty)) {
            return def.enabledDefault;
        }
        return environment.getProperty(def.enabledProperty, Boolean.class, def.enabledDefault);
    }

    private static void validateCron(String expr) {
        try {
            CronExpression.parse(expr);
        } catch (Exception e) {
            throw new IllegalArgumentException("Cron 表达式无效: " + expr);
        }
    }

    private static Long toLong(Object v) {
        if (v == null) return null;
        if (v instanceof Number) return ((Number) v).longValue();
        String s = String.valueOf(v).trim();
        if (!StringUtils.hasText(s)) return null;
        return Long.parseLong(s);
    }

    private static String trimTo(Object v, int max) {
        if (v == null) return null;
        String s = String.valueOf(v).trim();
        if (s.length() <= max) return s;
        return s.substring(0, max);
    }
}
