-- =============================================================================
-- 统一业务操作审计（权限 / 机种产销 / lplan / 物耗 / 预算 / 版本中控 等）
-- 可重复执行
-- =============================================================================

IF OBJECT_ID(N'dbo.sys_biz_audit_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sys_biz_audit_log (
        id            BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        module_key    NVARCHAR(64)  NOT NULL,
        action_key    NVARCHAR(64)  NOT NULL,
        actor         NVARCHAR(128) NULL,
        target_type   NVARCHAR(64)  NULL,
        target_id     NVARCHAR(256) NULL,
        summary       NVARCHAR(1000) NULL,
        detail_json   NVARCHAR(MAX) NULL,
        success       BIT           NOT NULL CONSTRAINT DF_sys_biz_audit_ok DEFAULT (1),
        error_message NVARCHAR(2000) NULL,
        created_at    DATETIME2(0)  NOT NULL CONSTRAINT DF_sys_biz_audit_created DEFAULT (SYSUTCDATETIME())
    );
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_sys_biz_audit_module_time'
      AND object_id = OBJECT_ID(N'dbo.sys_biz_audit_log')
)
BEGIN
    CREATE INDEX IX_sys_biz_audit_module_time
        ON dbo.sys_biz_audit_log (module_key, created_at DESC);
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_sys_biz_audit_created'
      AND object_id = OBJECT_ID(N'dbo.sys_biz_audit_log')
)
BEGIN
    CREATE INDEX IX_sys_biz_audit_created
        ON dbo.sys_biz_audit_log (created_at DESC);
END
GO
