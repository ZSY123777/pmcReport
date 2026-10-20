-- =============================================================================
-- 定时任务运行日志（每次调度 / 立马执行一条）
-- 可重复执行
-- =============================================================================

IF OBJECT_ID(N'dbo.sys_scheduled_task_run', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sys_scheduled_task_run (
        id              BIGINT IDENTITY(1,1) NOT NULL,
        task_id         NVARCHAR(128)  NOT NULL,
        task_name       NVARCHAR(128)  NULL,
        trigger_type    NVARCHAR(32)   NOT NULL,
        triggered_by    NVARCHAR(128)  NULL,
        status          NVARCHAR(32)   NOT NULL,
        started_at      DATETIME2(3)   NOT NULL CONSTRAINT DF_sys_sched_run_started DEFAULT (SYSUTCDATETIME()),
        finished_at     DATETIME2(3)   NULL,
        duration_ms     BIGINT         NULL,
        message         NVARCHAR(1000) NULL,
        detail          NVARCHAR(MAX)  NULL,
        CONSTRAINT PK_sys_scheduled_task_run PRIMARY KEY (id)
    );
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_sys_scheduled_task_run_task_started'
      AND object_id = OBJECT_ID(N'dbo.sys_scheduled_task_run')
)
BEGIN
    CREATE INDEX IX_sys_scheduled_task_run_task_started
        ON dbo.sys_scheduled_task_run (task_id, started_at DESC, id DESC);
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_sys_scheduled_task_run_started'
      AND object_id = OBJECT_ID(N'dbo.sys_scheduled_task_run')
)
BEGIN
    CREATE INDEX IX_sys_scheduled_task_run_started
        ON dbo.sys_scheduled_task_run (started_at DESC);
END
GO
