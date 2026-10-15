-- =============================================================================
-- 飞书推送 Outbox：补全发送结果与收件人，便于「推送记录」审计
-- 可重复执行
-- =============================================================================

IF COL_LENGTH(N'dbo.feishu_push_outbox', N'result_detail') IS NULL
BEGIN
    ALTER TABLE dbo.feishu_push_outbox
        ADD result_detail NVARCHAR(2000) NULL;
END
GO

IF COL_LENGTH(N'dbo.feishu_push_outbox', N'recipients') IS NULL
BEGIN
    ALTER TABLE dbo.feishu_push_outbox
        ADD recipients NVARCHAR(2000) NULL;
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_feishu_push_outbox_history'
      AND object_id = OBJECT_ID(N'dbo.feishu_push_outbox')
)
BEGIN
    CREATE INDEX IX_feishu_push_outbox_history
        ON dbo.feishu_push_outbox (created_at DESC, id DESC);
END
GO
