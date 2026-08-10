-- ============================================================
-- 文件库 步骤 2 / 6：鉴权三表（最初版本）
-- 表：file_vault_user / file_vault_token / file_vault_login_log
-- 说明：
--   - 幂等，可重复执行
--   - 不 DROP 业务表；login_log 仅结构损坏时才重建（见 migration_001）
--   - 首账号由应用启动时 bootstrap 自动创建（表为空时）
-- 前置：file_vault.sql（无强依赖，可单独执行）
-- 下一步：file_vault_migration_001_auth_upgrade.sql
-- ============================================================

SET NOCOUNT ON;
PRINT N'========== [2/6] file_vault_auth 鉴权三表 ==========';
GO

-- ------------------------------------------------------------
-- 2.1 file_vault_user
-- ------------------------------------------------------------
IF OBJECT_ID(N'dbo.file_vault_user', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.file_vault_user (
        id              BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        username        NVARCHAR(80) NOT NULL,
        password        NVARCHAR(120) NOT NULL,
        enabled         BIT NOT NULL CONSTRAINT DF_fv_user_enabled DEFAULT 1,
        remark          NVARCHAR(500) NULL,
        login_count     INT NOT NULL DEFAULT 0,
        last_login_at   DATETIME2 NULL,
        created_at      DATETIME2 NOT NULL CONSTRAINT DF_fv_user_created DEFAULT GETDATE(),
        updated_at      DATETIME2 NOT NULL DEFAULT GETDATE(),
        CONSTRAINT uk_file_vault_user_name UNIQUE (username)
    );
    PRINT N'[OK] 已创建 dbo.file_vault_user';
END
ELSE
    PRINT N'[--] dbo.file_vault_user 已存在';
GO

-- ------------------------------------------------------------
-- 2.2 file_vault_token
-- ------------------------------------------------------------
IF OBJECT_ID(N'dbo.file_vault_token', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.file_vault_token (
        id              BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        token           NVARCHAR(64) NOT NULL,
        user_id         BIGINT NOT NULL,
        username        NVARCHAR(80) NOT NULL,
        status          NVARCHAR(20) NOT NULL CONSTRAINT DF_fv_token_status DEFAULT N'active',
        client_ip       NVARCHAR(64) NULL,
        user_agent      NVARCHAR(500) NULL,
        login_ip        NVARCHAR(64) NULL,
        login_at        DATETIME2 NOT NULL CONSTRAINT DF_fv_token_login_at DEFAULT GETDATE(),
        last_used_at    DATETIME2 NULL,
        use_count       INT NOT NULL DEFAULT 0,
        created_at      DATETIME2 NOT NULL CONSTRAINT DF_fv_token_created DEFAULT GETDATE(),
        CONSTRAINT uk_file_vault_token UNIQUE (token),
        CONSTRAINT fk_file_vault_token_user FOREIGN KEY (user_id)
            REFERENCES dbo.file_vault_user (id)
    );
    CREATE INDEX idx_file_vault_token_user ON dbo.file_vault_token (user_id);
    CREATE INDEX idx_file_vault_token_status ON dbo.file_vault_token (status, last_used_at DESC);
    PRINT N'[OK] 已创建 dbo.file_vault_token';
END
ELSE
    PRINT N'[--] dbo.file_vault_token 已存在';
GO

-- ------------------------------------------------------------
-- 2.3 file_vault_login_log
-- ------------------------------------------------------------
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
    PRINT N'[--] dbo.file_vault_login_log 已存在';
GO

PRINT N'========== [2/6] file_vault_auth 鉴权三表 完成 ==========';
GO
