-- ============================================================
-- 文件库 步骤 3 / 6：鉴权表字段追加（旧库升级）
-- 补齐内容：
--   file_vault_user   : password_hash→password 重命名、enabled/remark/login_count 等
--   file_vault_token  : status/client_ip/user_agent/login_ip/last_used_at/use_count 等
--   file_vault_login_log : 缺字段则 ALTER ADD；仅结构损坏（无 id）才 DROP 重建
-- 说明：
--   - 幂等，可重复执行
--   - 保留 user / token 全部旧数据
--   - login_log 重建时仅丢失日志，不影响文件与目录
-- 前置：file_vault_auth.sql
-- 下一步：file_vault_migration_002_category_owner.sql
-- ============================================================

SET NOCOUNT ON;
PRINT N'========== [3/6] 鉴权表字段追加 migration_001 ==========';
GO

-- ------------------------------------------------------------
-- 3.1 file_vault_user 缺字段补齐
-- ------------------------------------------------------------
IF OBJECT_ID(N'dbo.file_vault_user', N'U') IS NULL
BEGIN
    PRINT N'[!!] 跳过：file_vault_user 不存在，请先执行 file_vault_auth.sql';
END
ELSE
BEGIN
    IF COL_LENGTH('dbo.file_vault_user', 'password') IS NULL
       AND COL_LENGTH('dbo.file_vault_user', 'password_hash') IS NOT NULL
    BEGIN
        EXEC sp_rename 'dbo.file_vault_user.password_hash', 'password', 'COLUMN';
        ALTER TABLE dbo.file_vault_user ALTER COLUMN password NVARCHAR(120) NOT NULL;
        PRINT N'[OK] password_hash 已重命名为 password（旧密码数据保留）';
    END

    IF COL_LENGTH('dbo.file_vault_user', 'password') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_user ADD password NVARCHAR(120) NOT NULL CONSTRAINT DF_fv_user_pwd DEFAULT N'';
        PRINT N'[OK] 已追加 file_vault_user.password';
    END
    IF COL_LENGTH('dbo.file_vault_user', 'enabled') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_user ADD enabled BIT NOT NULL CONSTRAINT DF_fv_user_enabled2 DEFAULT 1;
        PRINT N'[OK] 已追加 file_vault_user.enabled';
    END
    IF COL_LENGTH('dbo.file_vault_user', 'remark') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_user ADD remark NVARCHAR(500) NULL;
        PRINT N'[OK] 已追加 file_vault_user.remark';
    END
    IF COL_LENGTH('dbo.file_vault_user', 'login_count') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_user ADD login_count INT NOT NULL CONSTRAINT DF_fv_user_lc DEFAULT 0;
        PRINT N'[OK] 已追加 file_vault_user.login_count';
    END
    IF COL_LENGTH('dbo.file_vault_user', 'last_login_at') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_user ADD last_login_at DATETIME2 NULL;
        PRINT N'[OK] 已追加 file_vault_user.last_login_at';
    END
    IF COL_LENGTH('dbo.file_vault_user', 'created_at') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_user ADD created_at DATETIME2 NOT NULL CONSTRAINT DF_fv_user_crt DEFAULT GETDATE();
        PRINT N'[OK] 已追加 file_vault_user.created_at';
    END
    IF COL_LENGTH('dbo.file_vault_user', 'updated_at') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_user ADD updated_at DATETIME2 NOT NULL CONSTRAINT DF_fv_user_upd DEFAULT GETDATE();
        PRINT N'[OK] 已追加 file_vault_user.updated_at';
    END
END
GO

-- ------------------------------------------------------------
-- 3.2 file_vault_token 缺字段补齐
-- ------------------------------------------------------------
IF OBJECT_ID(N'dbo.file_vault_token', N'U') IS NULL
BEGIN
    PRINT N'[!!] 跳过：file_vault_token 不存在，请先执行 file_vault_auth.sql';
END
ELSE
BEGIN
    IF COL_LENGTH('dbo.file_vault_token', 'status') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_token ADD status NVARCHAR(20) NOT NULL CONSTRAINT DF_fv_token_st DEFAULT N'active';
        PRINT N'[OK] 已追加 file_vault_token.status';
    END
    IF COL_LENGTH('dbo.file_vault_token', 'client_ip') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_token ADD client_ip NVARCHAR(64) NULL;
        PRINT N'[OK] 已追加 file_vault_token.client_ip';
    END
    IF COL_LENGTH('dbo.file_vault_token', 'user_agent') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_token ADD user_agent NVARCHAR(500) NULL;
        PRINT N'[OK] 已追加 file_vault_token.user_agent';
    END
    IF COL_LENGTH('dbo.file_vault_token', 'login_ip') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_token ADD login_ip NVARCHAR(64) NULL;
        PRINT N'[OK] 已追加 file_vault_token.login_ip';
    END
    IF COL_LENGTH('dbo.file_vault_token', 'login_at') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_token ADD login_at DATETIME2 NULL;
        PRINT N'[OK] 已追加 file_vault_token.login_at';
    END
    IF COL_LENGTH('dbo.file_vault_token', 'last_used_at') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_token ADD last_used_at DATETIME2 NULL;
        PRINT N'[OK] 已追加 file_vault_token.last_used_at';
    END
    IF COL_LENGTH('dbo.file_vault_token', 'use_count') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_token ADD use_count INT NOT NULL CONSTRAINT DF_fv_token_uc DEFAULT 0;
        PRINT N'[OK] 已追加 file_vault_token.use_count';
    END
    IF COL_LENGTH('dbo.file_vault_token', 'created_at') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_token ADD created_at DATETIME2 NOT NULL CONSTRAINT DF_fv_token_crt DEFAULT GETDATE();
        PRINT N'[OK] 已追加 file_vault_token.created_at';
    END

    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_file_vault_token_user' AND object_id = OBJECT_ID(N'dbo.file_vault_token'))
    BEGIN
        CREATE INDEX idx_file_vault_token_user ON dbo.file_vault_token (user_id);
        PRINT N'[OK] 已创建索引 idx_file_vault_token_user';
    END
    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_file_vault_token_status' AND object_id = OBJECT_ID(N'dbo.file_vault_token'))
    BEGIN
        CREATE INDEX idx_file_vault_token_status ON dbo.file_vault_token (status, last_used_at DESC);
        PRINT N'[OK] 已创建索引 idx_file_vault_token_status';
    END
END
GO

-- ------------------------------------------------------------
-- 3.3 file_vault_login_log：优先 ALTER ADD；结构损坏才 DROP 重建
-- ------------------------------------------------------------
IF OBJECT_ID(N'dbo.file_vault_login_log', N'U') IS NOT NULL
   AND COL_LENGTH('dbo.file_vault_login_log', 'id') IS NULL
BEGIN
    DROP TABLE dbo.file_vault_login_log;
    PRINT N'[!!] login_log 无 id 列，已删除异常表（将重建空表，旧日志无法恢复）';
END
GO

IF OBJECT_ID(N'dbo.file_vault_login_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.file_vault_login_log (
        id              BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        user_id         BIGINT NULL,
        username        NVARCHAR(80) NULL,
        action          NVARCHAR(40) NOT NULL,
        success         BIT NOT NULL CONSTRAINT DF_fv_log_ok DEFAULT 0,
        token           NVARCHAR(64) NULL,
        client_ip       NVARCHAR(64) NULL,
        user_agent      NVARCHAR(500) NULL,
        request_uri     NVARCHAR(260) NULL,
        message         NVARCHAR(500) NULL,
        created_at      DATETIME2 NOT NULL CONSTRAINT DF_fv_log_created DEFAULT GETDATE()
    );
    CREATE INDEX idx_file_vault_login_log_time ON dbo.file_vault_login_log (created_at DESC);
    CREATE INDEX idx_file_vault_login_log_user ON dbo.file_vault_login_log (username, created_at DESC);
    PRINT N'[OK] 已创建 dbo.file_vault_login_log';
END
ELSE
BEGIN
    IF COL_LENGTH('dbo.file_vault_login_log', 'user_id') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_login_log ADD user_id BIGINT NULL;
        PRINT N'[OK] 已追加 file_vault_login_log.user_id';
    END
    IF COL_LENGTH('dbo.file_vault_login_log', 'username') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_login_log ADD username NVARCHAR(80) NULL;
        PRINT N'[OK] 已追加 file_vault_login_log.username';
    END
    IF COL_LENGTH('dbo.file_vault_login_log', 'action') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_login_log ADD action NVARCHAR(40) NOT NULL CONSTRAINT DF_fv_log_action DEFAULT N'unknown';
        PRINT N'[OK] 已追加 file_vault_login_log.action';
    END
    IF COL_LENGTH('dbo.file_vault_login_log', 'success') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_login_log ADD success BIT NOT NULL CONSTRAINT DF_fv_log_ok2 DEFAULT 0;
        PRINT N'[OK] 已追加 file_vault_login_log.success';
    END
    IF COL_LENGTH('dbo.file_vault_login_log', 'token') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_login_log ADD token NVARCHAR(64) NULL;
        PRINT N'[OK] 已追加 file_vault_login_log.token';
    END
    IF COL_LENGTH('dbo.file_vault_login_log', 'client_ip') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_login_log ADD client_ip NVARCHAR(64) NULL;
        PRINT N'[OK] 已追加 file_vault_login_log.client_ip';
    END
    IF COL_LENGTH('dbo.file_vault_login_log', 'user_agent') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_login_log ADD user_agent NVARCHAR(500) NULL;
        PRINT N'[OK] 已追加 file_vault_login_log.user_agent';
    END
    IF COL_LENGTH('dbo.file_vault_login_log', 'request_uri') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_login_log ADD request_uri NVARCHAR(260) NULL;
        PRINT N'[OK] 已追加 file_vault_login_log.request_uri';
    END
    IF COL_LENGTH('dbo.file_vault_login_log', 'message') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_login_log ADD message NVARCHAR(500) NULL;
        PRINT N'[OK] 已追加 file_vault_login_log.message';
    END
    IF COL_LENGTH('dbo.file_vault_login_log', 'created_at') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_login_log ADD created_at DATETIME2 NOT NULL CONSTRAINT DF_fv_log_created2 DEFAULT GETDATE();
        PRINT N'[OK] 已追加 file_vault_login_log.created_at';
    END

    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_file_vault_login_log_time' AND object_id = OBJECT_ID(N'dbo.file_vault_login_log'))
    BEGIN
        CREATE INDEX idx_file_vault_login_log_time ON dbo.file_vault_login_log (created_at DESC);
        PRINT N'[OK] 已创建索引 idx_file_vault_login_log_time';
    END
    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_file_vault_login_log_user' AND object_id = OBJECT_ID(N'dbo.file_vault_login_log'))
    BEGIN
        CREATE INDEX idx_file_vault_login_log_user ON dbo.file_vault_login_log (username, created_at DESC);
        PRINT N'[OK] 已创建索引 idx_file_vault_login_log_user';
    END
END
GO

PRINT N'========== [3/6] migration_001 完成 ==========';
GO
