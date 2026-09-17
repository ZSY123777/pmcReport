-- =============================================================================
-- 生产一次性补丁：2026-09-15 飞书通知（可重复执行）
-- 库：生产 ProjMTR（或当前环境目标库）
-- 来源：今日外发泰国飞书异步推送 / 私信事项 / 失败堆积
--
-- 仅需执行本文件即可，勿再拆跑其它当日 SQL。
-- =============================================================================

-- 1) 推送内容通道：["text","image","dm"]
IF COL_LENGTH('dbo.feishu_bot', 'push_channels_json') IS NULL
BEGIN
    ALTER TABLE dbo.feishu_bot ADD push_channels_json NVARCHAR(200) NULL;
END
GO

-- 2) 私信事项勾选：["created","status","split","merge","deleted"]
IF COL_LENGTH('dbo.feishu_bot', 'dm_events_json') IS NULL
BEGIN
    ALTER TABLE dbo.feishu_bot ADD dm_events_json NVARCHAR(500) NULL;
END
GO

-- 3) 推送失败堆积表（异步推送失败落库 + 告警）
IF OBJECT_ID(N'dbo.feishu_push_fail_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.feishu_push_fail_log (
        id              BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        biz_type        NVARCHAR(64)  NOT NULL CONSTRAINT DF_feishu_push_fail_biz DEFAULT (N'outth_form'),
        event_key       NVARCHAR(64)  NULL,
        form_no         NVARCHAR(128) NULL,
        payload_text    NVARCHAR(MAX) NULL,
        error_message   NVARCHAR(2000) NULL,
        alert_status    NVARCHAR(32)  NOT NULL CONSTRAINT DF_feishu_push_fail_alert DEFAULT (N'pending'),
        alert_detail    NVARCHAR(1000) NULL,
        created_at      DATETIME2(0)  NOT NULL CONSTRAINT DF_feishu_push_fail_created DEFAULT (SYSUTCDATETIME())
    );
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_feishu_push_fail_log_created'
      AND object_id = OBJECT_ID(N'dbo.feishu_push_fail_log')
)
BEGIN
    CREATE INDEX IX_feishu_push_fail_log_created
        ON dbo.feishu_push_fail_log (created_at DESC);
END
GO

-- 4) 失败重试：通道 / 已重试次数 / 下次消费时间（三次间隔 1 分钟，全失败才告警）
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
