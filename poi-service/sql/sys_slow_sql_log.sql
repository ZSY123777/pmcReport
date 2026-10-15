-- =============================================================================
-- 慢 SQL 落库（默认阈值 2s；由 MyBatis 拦截器异步写入）
-- 可重复执行
-- =============================================================================

IF OBJECT_ID(N'dbo.sys_slow_sql_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sys_slow_sql_log (
        id            BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        elapsed_ms    INT           NOT NULL,
        mapper_id     NVARCHAR(256) NULL,
        sql_text      NVARCHAR(2000) NULL,
        request_path  NVARCHAR(512) NULL,
        created_at    DATETIME2(0)  NOT NULL CONSTRAINT DF_sys_slow_sql_created DEFAULT (SYSUTCDATETIME())
    );
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_sys_slow_sql_created'
      AND object_id = OBJECT_ID(N'dbo.sys_slow_sql_log')
)
BEGIN
    CREATE INDEX IX_sys_slow_sql_created
        ON dbo.sys_slow_sql_log (created_at DESC);
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_sys_slow_sql_elapsed'
      AND object_id = OBJECT_ID(N'dbo.sys_slow_sql_log')
)
BEGIN
    CREATE INDEX IX_sys_slow_sql_elapsed
        ON dbo.sys_slow_sql_log (elapsed_ms DESC, created_at DESC);
END
GO
