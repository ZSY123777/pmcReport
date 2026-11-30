-- =============================================================================
-- 端口保活：每个端口一行最新状态 + 每次巡检一条明细
-- 可重复执行
-- =============================================================================

IF OBJECT_ID(N'dbo.sys_port_status', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sys_port_status (
        port_key         NVARCHAR(32)  NOT NULL PRIMARY KEY,
        display_name     NVARCHAR(64)  NOT NULL,
        port             INT           NOT NULL,
        ok               BIT           NOT NULL,
        latency_ms       INT           NULL,
        error_text       NVARCHAR(400) NULL,
        down_count       INT           NOT NULL CONSTRAINT DF_sys_port_status_down DEFAULT (0),
        recovery_count   INT           NOT NULL CONSTRAINT DF_sys_port_status_rec DEFAULT (0),
        last_down_at     DATETIME2(0)  NULL,
        last_up_at       DATETIME2(0)  NULL,
        last_notified_at DATETIME2(0)  NULL,
        notify_note      NVARCHAR(200) NULL,
        updated_at       DATETIME2(0)  NOT NULL CONSTRAINT DF_sys_port_status_upd DEFAULT (SYSUTCDATETIME())
    );
END
GO

IF OBJECT_ID(N'dbo.sys_port_probe_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sys_port_probe_log (
        id          BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        checked_at  DATETIME2(0)  NOT NULL,
        port_key    NVARCHAR(32)  NOT NULL,
        port        INT           NOT NULL,
        ok          BIT           NOT NULL,
        latency_ms  INT           NULL,
        error_text  NVARCHAR(400) NULL
    );
END
GO

IF COL_LENGTH(N'dbo.sys_port_status', N'state') IS NULL
    ALTER TABLE dbo.sys_port_status ADD state NVARCHAR(16) NULL;
GO

IF COL_LENGTH(N'dbo.sys_port_probe_log', N'state') IS NULL
    ALTER TABLE dbo.sys_port_probe_log ADD state NVARCHAR(16) NULL;
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_sys_port_probe_checked'
      AND object_id = OBJECT_ID(N'dbo.sys_port_probe_log')
)
BEGIN
    CREATE INDEX IX_sys_port_probe_checked
        ON dbo.sys_port_probe_log (checked_at DESC, port_key);
END
GO
