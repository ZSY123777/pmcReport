-- =============================================================================
-- 飞书推送 Outbox：消息先落库，再立即消费 + 定时扫描；抢占领取保证幂等
-- 可重复执行
-- =============================================================================

IF OBJECT_ID(N'dbo.feishu_push_outbox', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.feishu_push_outbox (
        id                BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        biz_type          NVARCHAR(64)   NOT NULL
            CONSTRAINT DF_feishu_outbox_biz DEFAULT (N'outth_form'),
        event_key         NVARCHAR(64)   NULL,
        form_no           NVARCHAR(128)  NULL,
        channel           NVARCHAR(32)   NOT NULL,
        msg_type          NVARCHAR(16)   NOT NULL
            CONSTRAINT DF_feishu_outbox_msg DEFAULT (N'text'),
        payload_text      NVARCHAR(MAX)  NULL,
        creator_username  NVARCHAR(128)  NULL,
        -- 业务幂等键：同一业务消息只入队一次（pending/sending/sent 不重复）
        dedupe_key        NVARCHAR(200)  NOT NULL,
        status            NVARCHAR(32)   NOT NULL
            CONSTRAINT DF_feishu_outbox_status DEFAULT (N'pending'),
        retry_count       INT            NOT NULL
            CONSTRAINT DF_feishu_outbox_retry DEFAULT (0),
        max_retry         INT            NOT NULL
            CONSTRAINT DF_feishu_outbox_max_retry DEFAULT (3),
        next_retry_at     DATETIME2(0)   NULL,
        claim_token       NVARCHAR(64)   NULL,
        claimed_at        DATETIME2(0)   NULL,
        last_error        NVARCHAR(2000) NULL,
        alert_status      NVARCHAR(32)   NULL,
        alert_detail      NVARCHAR(1000) NULL,
        sent_at           DATETIME2(0)   NULL,
        created_at        DATETIME2(0)   NOT NULL
            CONSTRAINT DF_feishu_outbox_created DEFAULT (SYSUTCDATETIME()),
        updated_at        DATETIME2(0)   NOT NULL
            CONSTRAINT DF_feishu_outbox_updated DEFAULT (SYSUTCDATETIME())
    );
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'UX_feishu_push_outbox_dedupe'
      AND object_id = OBJECT_ID(N'dbo.feishu_push_outbox')
)
BEGIN
    CREATE UNIQUE INDEX UX_feishu_push_outbox_dedupe
        ON dbo.feishu_push_outbox (dedupe_key);
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_feishu_push_outbox_scan'
      AND object_id = OBJECT_ID(N'dbo.feishu_push_outbox')
)
BEGIN
    CREATE INDEX IX_feishu_push_outbox_scan
        ON dbo.feishu_push_outbox (status, next_retry_at, id);
END
GO
