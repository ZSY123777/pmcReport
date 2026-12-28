package com.poi.schedule;

import com.poi.feishu.AgentFeishuPushJob;
import com.poi.feishu.BudgetNotifyJob;
import com.poi.feishu.FeishuPushFailRetryJob;
import com.poi.feishu.FeishuPushOutboxJob;
import com.poi.rddemand.RdDemandWatchJob;
import com.poi.schema.LogWaterMarkJob;
import com.poi.schedule.ScheduledTaskConfigRepository.ScheduledTaskConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.annotation.PreDestroy;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 按库表配置动态调度 poi-service 内置任务（替代各 Job 上的 {@code @Scheduled}）。
 */
@Slf4j
@Service
@Order(200)
public class ScheduledTaskSchedulerService implements ApplicationRunner {

    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    private final Map<String, ScheduledFuture<?>> futures = new ConcurrentHashMap<>();
    private final Map<String, AtomicBoolean> manualRunning = new ConcurrentHashMap<>();

    @Autowired
    private ScheduledTaskConfigRepository repository;

    @Autowired
    private ScheduledTaskRunRepository runRepository;

    @Autowired
    private Environment environment;

    @Autowired(required = false)
    private LogWaterMarkJob logWaterMarkJob;

    @Autowired(required = false)
    private BudgetNotifyJob budgetNotifyJob;

    @Autowired(required = false)
    private AgentFeishuPushJob agentFeishuPushJob;

    @Autowired(required = false)
    private FeishuPushOutboxJob feishuPushOutboxJob;

    @Autowired(required = false)
    private FeishuPushFailRetryJob feishuPushFailRetryJob;

    @Autowired(required = false)
    private RdDemandWatchJob rdDemandWatchJob;

    @Autowired(required = false)
    private MaterialCostAnalysisSyncJob materialCostAnalysisSyncJob;

    @Autowired(required = false)
    private SysPortKeepaliveJob sysPortKeepaliveJob;

    @Autowired(required = false)
    private MtrViewMirrorJob mtrViewMirrorJob;

    @Autowired(required = false)
    private PvaAutoFetchRemoteJob pvaAutoFetchRemoteJob;

    public ScheduledTaskSchedulerService() {
        scheduler.setPoolSize(4);
        scheduler.setThreadNamePrefix("sys-sched-");
        scheduler.setRemoveOnCancelPolicy(true);
        scheduler.initialize();
    }

    /**
     * 立刻异步执行一次（不改启停状态）。仅本进程可调度的任务。
     */
    public Map<String, Object> runNow(String taskId, String operator) {
        ScheduledTaskDefinition def = ScheduledTaskDefinitions.byId().get(taskId);
        if (def == null) {
            throw new IllegalArgumentException("未知定时任务: " + taskId);
        }
        if (!def.locallySchedulable) {
            throw new IllegalArgumentException("跨服务任务不能在本页立刻执行，请到对应服务触发");
        }
        Runnable runnable = resolveRunnable(taskId);
        if (runnable == null) {
            throw new IllegalStateException("任务 Bean 不可用，无法执行");
        }
        AtomicBoolean flag = manualRunning.computeIfAbsent(taskId, k -> new AtomicBoolean(false));
        if (!flag.compareAndSet(false, true)) {
            throw new IllegalStateException("该任务正在执行中，请稍后再试");
        }
        String by = StringUtils.hasText(operator) ? operator.trim() : "manual";
        scheduler.execute(() -> {
            try {
                wrap(taskId, runnable, "manual", by).run();
            } finally {
                flag.set(false);
            }
        });
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("taskId", taskId);
        out.put("name", def.defaultName);
        out.put("triggered", true);
        out.put("message", "已触发立刻执行（后台运行，可在「运行日志」查看结果）");
        return out;
    }

    @Override
    public void run(ApplicationArguments args) {
        // 等 schema-patch 后稍作重试
        for (int i = 0; i < 10; i++) {
            if (repository.tableReady()) {
                break;
            }
            try {
                Thread.sleep(500L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
        if (!repository.tableReady()) {
            log.warn("sys_scheduled_task 表未就绪，跳过动态调度注册");
            return;
        }
        seedDefaults();
        for (ScheduledTaskDefinition def : ScheduledTaskDefinitions.all()) {
            if (def.locallySchedulable) {
                reschedule(def.id);
            }
        }
        log.info("定时任务动态调度已注册 {} 项", futures.size());
    }

    public synchronized void reschedule(String taskId) {
        cancel(taskId);
        ScheduledTaskDefinition def = ScheduledTaskDefinitions.byId().get(taskId);
        if (def == null || !def.locallySchedulable) {
            return;
        }
        ScheduledTaskConfig cfg = repository.findById(taskId);
        if (cfg == null) {
            cfg = seedOne(def);
        }
        if (!cfg.enabled) {
            log.info("定时任务已暂停，不调度: {}", taskId);
            return;
        }
        Runnable runnable = resolveRunnable(taskId);
        if (runnable == null) {
            log.warn("定时任务 Bean 不可用，跳过调度: {}", taskId);
            return;
        }
        try {
            ScheduledFuture<?> future;
            if ("cron".equals(cfg.scheduleType)) {
                String expr = StringUtils.hasText(cfg.cronExpression) ? cfg.cronExpression : resolveDefaultCron(def);
                // 显式北京时间，避免生产 JVM 默认 UTC 时预算/飞书等 cron 偏 8 小时
                future = scheduler.schedule(
                        wrap(taskId, runnable, "schedule", "scheduler"),
                        new CronTrigger(expr, TimeZone.getTimeZone("Asia/Shanghai")));
            } else {
                long interval = cfg.intervalMs != null ? cfg.intervalMs : (def.defaultIntervalMs != null ? def.defaultIntervalMs : 8000L);
                long initial = cfg.initialDelayMs != null ? cfg.initialDelayMs
                        : (def.defaultInitialDelayMs != null ? def.defaultInitialDelayMs : 0L);
                Date start = new Date(System.currentTimeMillis() + Math.max(0L, initial));
                if ("fixedRate".equals(cfg.scheduleType)) {
                    future = scheduler.scheduleAtFixedRate(wrap(taskId, runnable, "schedule", "scheduler"), start, interval);
                } else {
                    future = scheduler.scheduleWithFixedDelay(wrap(taskId, runnable, "schedule", "scheduler"), start, interval);
                }
            }
            futures.put(taskId, future);
            log.info("定时任务已调度: {} type={} label={}", taskId, cfg.scheduleType,
                    "cron".equals(cfg.scheduleType) ? cfg.cronExpression : cfg.intervalMs);
        } catch (Exception e) {
            log.error("定时任务调度失败 {}: {}", taskId, e.getMessage());
        }
    }

    private Runnable wrap(String taskId, Runnable runnable, String triggerType, String triggeredBy) {
        return () -> {
            ScheduledTaskDefinition def = ScheduledTaskDefinitions.byId().get(taskId);
            String taskName = def == null ? taskId : def.defaultName;
            ScheduledTaskConfig cfg = repository.findById(taskId);
            if (cfg != null && StringUtils.hasText(cfg.displayName)) {
                taskName = cfg.displayName;
            }
            boolean highFreq = def != null && ("fixedDelay".equals(def.scheduleType) || "fixedRate".equals(def.scheduleType));
            boolean manual = "manual".equals(triggerType);
            long started = System.currentTimeMillis();
            long runId = -1L;
            // 高频成功日志会刷库：调度触发的短成功默认不写；手动 / 失败 / 慢任务必写
            boolean startLogged = false;
            try {
                if (manual || !highFreq) {
                    runId = runRepository.insertRunning(taskId, taskName, triggerType, triggeredBy);
                    startLogged = runId > 0;
                }
                runnable.run();
                long ms = System.currentTimeMillis() - started;
                if (startLogged) {
                    runRepository.finish(runId, "success", "执行成功", null, ms);
                } else if (ms >= 5000L) {
                    runRepository.insertFinished(
                            taskId, taskName, triggerType, triggeredBy,
                            "success", "执行成功（耗时偏长）", null, ms);
                }
            } catch (Exception e) {
                long ms = System.currentTimeMillis() - started;
                String msg = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                log.warn("定时任务执行异常 {}: {}", taskId, msg);
                String detail = stackOf(e);
                if (startLogged && runId > 0) {
                    runRepository.finish(runId, "failed", msg, detail, ms);
                } else {
                    runRepository.insertFinished(
                            taskId, taskName, triggerType, triggeredBy,
                            "failed", msg, detail, ms);
                }
            }
        };
    }

    private static String stackOf(Throwable e) {
        StringBuilder sb = new StringBuilder();
        Throwable cur = e;
        int depth = 0;
        while (cur != null && depth < 6) {
            sb.append(cur.getClass().getName()).append(": ").append(cur.getMessage()).append('\n');
            StackTraceElement[] st = cur.getStackTrace();
            int n = Math.min(st.length, 20);
            for (int i = 0; i < n; i++) {
                sb.append("  at ").append(st[i]).append('\n');
            }
            cur = cur.getCause();
            depth++;
            if (cur != null) {
                sb.append("Caused by:\n");
            }
        }
        String s = sb.toString();
        return s.length() > 20000 ? s.substring(0, 20000) : s;
    }

    private void cancel(String taskId) {
        ScheduledFuture<?> f = futures.remove(taskId);
        if (f != null) {
            f.cancel(false);
        }
    }

    private Runnable resolveRunnable(String taskId) {
        switch (taskId) {
            case "LogWaterMarkJob#run":
                return logWaterMarkJob == null ? null : logWaterMarkJob::run;
            case "BudgetNotifyJob#sendBudgetDigestOnSchedule":
                return budgetNotifyJob == null ? null : budgetNotifyJob::sendBudgetDigestOnSchedule;
            case "AgentFeishuPushJob#pushExportedFiles":
                return agentFeishuPushJob == null ? null : agentFeishuPushJob::pushExportedFiles;
            case "FeishuPushOutboxJob#scanOutbox":
                return feishuPushOutboxJob == null ? null : feishuPushOutboxJob::scanOutbox;
            case "FeishuPushFailRetryJob#consumeRetries":
                return feishuPushFailRetryJob == null ? null : feishuPushFailRetryJob::consumeRetries;
            case "RdDemandWatchJob#scanOnce":
                return rdDemandWatchJob == null ? null : rdDemandWatchJob::scanOnce;
            case "MaterialCostAnalysisSyncJob#scanOnce":
                return materialCostAnalysisSyncJob == null ? null : materialCostAnalysisSyncJob::scanOnce;
            case "SysPortKeepaliveJob#scanOnce":
                return sysPortKeepaliveJob == null ? null : sysPortKeepaliveJob::scanOnce;
            case "PvaAutoFetchRemoteJob#runMaterialMasterOnce":
                return pvaAutoFetchRemoteJob == null ? null : pvaAutoFetchRemoteJob::runMaterialMasterOnce;
            case "PvaAutoFetchRemoteJob#syncLocationOwnerOnce":
                return pvaAutoFetchRemoteJob == null ? null : pvaAutoFetchRemoteJob::syncLocationOwnerOnce;
            case "PvaAutoFetchRemoteJob#runSapInventoryOnce":
                return pvaAutoFetchRemoteJob == null ? null : pvaAutoFetchRemoteJob::runSapInventoryOnce;
            case "MtrViewMirrorJob#run":
                return mtrViewMirrorJob == null ? null : mtrViewMirrorJob::run;
            default:
                return null;
        }
    }

    private void seedDefaults() {
        for (ScheduledTaskDefinition def : ScheduledTaskDefinitions.all()) {
            ScheduledTaskConfig existing = repository.findById(def.id);
            if (existing == null) {
                seedOne(def);
                continue;
            }
            // 库存抓取从每周一改为每天：仅迁移旧默认 cron，不覆盖页面上改过的其它表达式
            if ("PvaAutoFetchRemoteJob#runSapInventoryOnce".equals(def.id)
                    && "0 15 7 * * MON".equals(existing.cronExpression)) {
                existing.cronExpression = resolveDefaultCron(def);
                existing.description = def.defaultDescription;
                existing.updatedBy = "system";
                repository.upsert(existing);
            }
        }
    }

    private ScheduledTaskConfig seedOne(ScheduledTaskDefinition def) {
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
        repository.upsert(cfg);
        return cfg;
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

    @PreDestroy
    public void shutdown() {
        for (String id : futures.keySet()) {
            cancel(id);
        }
        scheduler.shutdown();
    }
}
