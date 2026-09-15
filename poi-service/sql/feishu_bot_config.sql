-- 飞书机器人全配置（机器人 / 推送群 / 绑定 / 消息模板）
-- 开发库 BudgetDB / 生产库 ProjMTR，在目标库执行一次

IF NOT EXISTS (SELECT 1 FROM sys.tables WHERE name = 'feishu_bot')
BEGIN
    CREATE TABLE dbo.feishu_bot (
        id            BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        bot_key       NVARCHAR(64)  NOT NULL,
        name          NVARCHAR(128) NOT NULL,
        purpose       NVARCHAR(500) NULL,
        app_id        NVARCHAR(128) NOT NULL,
        app_secret    NVARCHAR(256) NOT NULL,
        feature_code  NVARCHAR(64)  NULL,
        enabled       BIT           NOT NULL CONSTRAINT DF_feishu_bot_enabled DEFAULT 1,
        sort_order    INT           NOT NULL CONSTRAINT DF_feishu_bot_sort DEFAULT 0,
        created_at    DATETIME2     NOT NULL CONSTRAINT DF_feishu_bot_created DEFAULT SYSDATETIME(),
        updated_at    DATETIME2     NOT NULL CONSTRAINT DF_feishu_bot_updated DEFAULT SYSDATETIME(),
        CONSTRAINT UK_feishu_bot_key UNIQUE (bot_key)
    );
    CREATE INDEX IX_feishu_bot_feature ON dbo.feishu_bot(feature_code);
END
GO

-- 艾特人配置（可重复执行）
IF COL_LENGTH('dbo.feishu_bot', 'at_mentions_json') IS NULL
BEGIN
    ALTER TABLE dbo.feishu_bot ADD at_mentions_json NVARCHAR(MAX) NULL;
END
GO

-- 推送内容通道：JSON 数组，如 ["text","image","dm"]；空/NULL 表示文字+图片（兼容旧数据）
IF COL_LENGTH('dbo.feishu_bot', 'push_channels_json') IS NULL
BEGIN
    ALTER TABLE dbo.feishu_bot ADD push_channels_json NVARCHAR(200) NULL;
END
GO

-- 私信事项：JSON 数组，如 ["created","status"]；勾选「私信个人」时用
IF COL_LENGTH('dbo.feishu_bot', 'dm_events_json') IS NULL
BEGIN
    ALTER TABLE dbo.feishu_bot ADD dm_events_json NVARCHAR(500) NULL;
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.tables WHERE name = 'feishu_chat')
BEGIN
    CREATE TABLE dbo.feishu_chat (
        id          BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        chat_id     NVARCHAR(128) NOT NULL,
        name        NVARCHAR(256) NULL,
        remark      NVARCHAR(500) NULL,
        created_at  DATETIME2     NOT NULL CONSTRAINT DF_feishu_chat_created DEFAULT SYSDATETIME(),
        updated_at  DATETIME2     NOT NULL CONSTRAINT DF_feishu_chat_updated DEFAULT SYSDATETIME(),
        CONSTRAINT UK_feishu_chat_chat_id UNIQUE (chat_id)
    );
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.tables WHERE name = 'feishu_bot_chat')
BEGIN
    CREATE TABLE dbo.feishu_bot_chat (
        id         BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        bot_id     BIGINT NOT NULL,
        chat_pk    BIGINT NOT NULL,
        selected   BIT    NOT NULL CONSTRAINT DF_feishu_bot_chat_selected DEFAULT 1,
        created_at DATETIME2 NOT NULL CONSTRAINT DF_feishu_bot_chat_created DEFAULT SYSDATETIME(),
        CONSTRAINT UK_feishu_bot_chat UNIQUE (bot_id, chat_pk)
    );
    CREATE INDEX IX_feishu_bot_chat_bot ON dbo.feishu_bot_chat(bot_id);
    CREATE INDEX IX_feishu_bot_chat_chat ON dbo.feishu_bot_chat(chat_pk);
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.tables WHERE name = 'feishu_bot_template')
BEGIN
    CREATE TABLE dbo.feishu_bot_template (
        id         BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        bot_id     BIGINT NOT NULL,
        event_key  NVARCHAR(64) NOT NULL,
        content    NVARCHAR(MAX) NULL,
        updated_at DATETIME2 NOT NULL CONSTRAINT DF_feishu_bot_tpl_updated DEFAULT SYSDATETIME(),
        CONSTRAINT UK_feishu_bot_template UNIQUE (bot_id, event_key)
    );
    CREATE INDEX IX_feishu_bot_template_bot ON dbo.feishu_bot_template(bot_id);
END
GO
