-- ============================================================
-- 飞书 OAuth 登录用户档案（幂等）
-- 与现有 file_vault_user 密码账号暂不对齐；登录时按需挂一个 vault 会话账号
-- ============================================================

SET NOCOUNT ON;
PRINT N'========== feishu_oauth_user ==========';
GO

IF OBJECT_ID(N'dbo.feishu_oauth_user', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.feishu_oauth_user (
        id                BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        union_id          NVARCHAR(128) NULL,
        open_id           NVARCHAR(128) NOT NULL,
        user_id           NVARCHAR(128) NULL,
        name              NVARCHAR(128) NULL,
        en_name           NVARCHAR(128) NULL,
        avatar_url        NVARCHAR(512) NULL,
        email             NVARCHAR(256) NULL,
        enterprise_email  NVARCHAR(256) NULL,
        mobile            NVARCHAR(64)  NULL,
        employee_no       NVARCHAR(64)  NULL,
        raw_json          NVARCHAR(MAX) NULL,
        vault_user_id     BIGINT NULL,
        last_login_at     DATETIME2(0) NULL,
        created_at        DATETIME2(0) NOT NULL CONSTRAINT DF_feishu_oauth_user_created DEFAULT (SYSUTCDATETIME()),
        updated_at        DATETIME2(0) NOT NULL CONSTRAINT DF_feishu_oauth_user_updated DEFAULT (SYSUTCDATETIME())
    );
    CREATE UNIQUE INDEX UX_feishu_oauth_user_open_id ON dbo.feishu_oauth_user (open_id);
    CREATE UNIQUE INDEX UX_feishu_oauth_user_union_id
        ON dbo.feishu_oauth_user (union_id)
        WHERE union_id IS NOT NULL;
    CREATE INDEX IX_feishu_oauth_user_vault ON dbo.feishu_oauth_user (vault_user_id);
    PRINT N'[OK] 已创建 feishu_oauth_user';
END
ELSE
    PRINT N'[--] feishu_oauth_user 已存在';
GO

PRINT N'========== feishu_oauth_user 完成 ==========';
GO
