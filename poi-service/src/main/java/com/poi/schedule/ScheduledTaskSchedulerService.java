package com.poi.schedule;

import com.poi.feishu.AgentFeishuPushJob;
import com.poi.feishu.BudgetNotifyJob;
import com.poi.feishu.FeishuPushFailRetryJob;
import com.poi.feishu.FeishuPushOutboxJob;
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
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;

/**
 * 按库表配置动态调度 poi-service 内置任务（替代各 Job 上的 {@code @Scheduled}）。
 */
@Slf4j
@Service
@Order(200)
public class ScheduledTaskSchedulerService implements ApplicationRunner {

    private final ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    private final Map<String, ScheduledFuture<?>> futures = new ConcurrentHashMap<>();

    @Autowired
    private ScheduledTaskConfigRepository repository;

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

    public ScheduledTaskSchedulerService() {
        scheduler.setPoolSize(4);
        scheduler.setThreadNamePrefix("sys-sched-");
        scheduler.setRemoveOnCancelPolicy(true);
        scheduler.initialize();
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
                future = scheduler.schedule(wrap(taskId, runnable), new CronTrigger(expr));
            } else {
                long interval = cfg.intervalMs != null ? cfg.intervalMs : (def.defaultIntervalMs != null ? def.defaultIntervalMs : 8000L);
                long initial = cfg.initialDelayMs != null ? cfg.initialDelayMs
                        : (def.defaultInitialDelayMs != null ? def.defaultInitialDelayMs : 0L);
                Date start = new Date(System.currentTimeMillis() + Math.max(0L, initial));
                if ("fixedRate".equals(cfg.scheduleType)) {
                    future = scheduler.scheduleAtFixedRate(wrap(taskId, runnable), start, interval);
                } else {
                    future = scheduler.scheduleWithFixedDelay(wrap(taskId, runnable), start, interval);
                }
            }
            futures.put(taskId, future);
            log.info("定时任务已调度: {} type={} label={}", taskId, cfg.scheduleType,
                    "cron".equals(cfg.scheduleType) ? cfg.cronExpression : cfg.intervalMs);
        } catch (Exception e) {
            log.error("定时任务调度失败 {}: {}", taskId, e.getMessage());
        }
    }

    private Runnable wrap(String taskId, Runnable runnable) {
        return () -> {
            try {
                runnable.run();
            } catch (Exception e) {
                log.warn("定时任务执行异常 {}: {}", taskId, e.getMessage());
            }
        };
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
            default:
                return null;
        }
    }

    private void seedDefaults() {
        for (ScheduledTaskDefinition def : ScheduledTaskDefinitions.all()) {
            if (repository.findById(def.id) == null) {
                seedOne(def);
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
