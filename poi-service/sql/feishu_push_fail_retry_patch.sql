-- =============================================================================
-- 飞书推送失败重试：三次间隔 1 分钟重复消费，全失败才私信告警（可重复执行）
-- 库：BudgetDB / ProjMTR
-- =============================================================================

IF COL_LENGTH('dbo.feishu_push_fail_log', 'channel') IS NULL
BEGIN
    ALTER TABLE dbo.feishu_push_fail_log ADD channel NVARCHAR(32) NULL;
END
GO

IF COL_LENGTH('dbo.feishu_push_fail_log', 'retry_count') IS NULL
BEGIN
    ALTER TABLE dbo.feishu_push_fail_log ADD retry_count INT NOT NULL
        CONSTRAINT DF_feishu_push_fail_retry DEFAULT (0);
END
GO

IF COL_LENGTH('dbo.feishu_push_fail_log', 'next_retry_at') IS NULL
BEGIN
    ALTER TABLE dbo.feishu_push_fail_log ADD next_retry_at DATETIME2(0) NULL;
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_feishu_push_fail_log_retry'
      AND object_id = OBJECT_ID(N'dbo.feishu_push_fail_log')
)
BEGIN
    CREATE INDEX IX_feishu_push_fail_log_retry
        ON dbo.feishu_push_fail_log (alert_status, next_retry_at);
END
GO
