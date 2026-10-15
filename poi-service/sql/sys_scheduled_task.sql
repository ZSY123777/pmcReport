-- =============================================================================
-- 定时任务可编辑配置（名称 / 说明 / 调度 / 启停）
-- 可重复执行
-- =============================================================================

IF OBJECT_ID(N'dbo.sys_scheduled_task', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sys_scheduled_task (
        task_id           NVARCHAR(128)  NOT NULL,
        display_name      NVARCHAR(128)  NOT NULL,
        description       NVARCHAR(500)  NULL,
        schedule_type     NVARCHAR(32)   NOT NULL,
        cron_expression   NVARCHAR(128)  NULL,
        interval_ms       BIGINT         NULL,
        initial_delay_ms  BIGINT         NULL,
        enabled           BIT            NOT NULL CONSTRAINT DF_sys_sched_enabled DEFAULT (1),
        updated_by        NVARCHAR(128)  NULL,
        updated_at        DATETIME2(0)   NOT NULL CONSTRAINT DF_sys_sched_updated DEFAULT (SYSUTCDATETIME()),
        CONSTRAINT PK_sys_scheduled_task PRIMARY KEY (task_id)
    );
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_sys_scheduled_task_enabled'
      AND object_id = OBJECT_ID(N'dbo.sys_scheduled_task')
)
BEGIN
    CREATE INDEX IX_sys_scheduled_task_enabled
        ON dbo.sys_scheduled_task (enabled, updated_at DESC);
END
GO
