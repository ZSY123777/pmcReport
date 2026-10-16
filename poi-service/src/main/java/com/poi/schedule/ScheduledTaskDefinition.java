package com.poi.schedule;

/**
 * 系统内置定时任务目录项（代码登记，运行配置落库覆盖）。
 */
public final class ScheduledTaskDefinition {

    public final String id;
    public final String defaultName;
    public final String defaultDescription;
    public final String service;
    public final String className;
    public final String methodName;
    public final String groupName;
    public final String scheduleType;
    public final String cronProperty;
    public final String defaultCron;
    public final Long defaultIntervalMs;
    public final Long defaultInitialDelayMs;
    public final String enabledProperty;
    public final boolean enabledDefault;
    /** 是否由本进程动态调度（poi-service）；跨服务仅存元数据 */
    public final boolean locallySchedulable;

    private ScheduledTaskDefinition(
            String id,
            String defaultName,
            String defaultDescription,
            String service,
            String className,
            String methodName,
            String groupName,
            String scheduleType,
            String cronProperty,
            String defaultCron,
            Long defaultIntervalMs,
            Long defaultInitialDelayMs,
            String enabledProperty,
            boolean enabledDefault,
            boolean locallySchedulable) {
        this.id = id;
        this.defaultName = defaultName;
        this.defaultDescription = defaultDescription;
        this.service = service;
        this.className = className;
        this.methodName = methodName;
        this.groupName = groupName;
        this.scheduleType = scheduleType;
        this.cronProperty = cronProperty;
        this.defaultCron = defaultCron;
        this.defaultIntervalMs = defaultIntervalMs;
        this.defaultInitialDelayMs = defaultInitialDelayMs;
        this.enabledProperty = enabledProperty;
        this.enabledDefault = enabledDefault;
        this.locallySchedulable = locallySchedulable;
    }

    static ScheduledTaskDefinition cron(
            String id, String name, String description, String service,
            String className, String methodName, String groupName,
            String cronProperty, String defaultCron,
            String enabledProperty, boolean enabledDefault,
            boolean locallySchedulable) {
        return new ScheduledTaskDefinition(id, name, description, service, className, methodName, groupName,
                "cron", cronProperty, defaultCron, null, null, enabledProperty, enabledDefault, locallySchedulable);
    }

    static ScheduledTaskDefinition fixedDelay(
            String id, String name, String description, String service,
            String className, String methodName, String groupName,
            long intervalMs, long initialDelayMs,
            String enabledProperty, boolean enabledDefault,
            boolean locallySchedulable) {
        return new ScheduledTaskDefinition(id, name, description, service, className, methodName, groupName,
                "fixedDelay", null, null, intervalMs, initialDelayMs, enabledProperty, enabledDefault, locallySchedulable);
    }
}
