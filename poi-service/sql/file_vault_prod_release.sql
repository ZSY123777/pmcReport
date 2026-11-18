-- ============================================================
-- 文件库 生产发布（完整脚本 · 复制粘贴即可）
-- ============================================================
--
-- 用法：
--   1. 在 SSMS / DBeaver 中选中 BudgetDB
--   2. 全选本文件内容，复制粘贴到新查询窗口
--   3. 执行（F5）
--
-- 说明：
--   - 幂等，可重复执行，不删业务数据
--   - 新库、旧库升级均适用
--   - 执行完成后请重启 poi-service
--
-- USE BudgetDB;
-- GO
-- ============================================================

SET NOCOUNT ON;
PRINT N'========== 文件库 生产发布开始 ==========';
GO

/* ============================================================
   [1/7] 核心三表：category / item / version
   ============================================================ */
PRINT N'========== [1/7] 核心三表 ==========';
GO

IF OBJECT_ID(N'dbo.file_vault_category', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.file_vault_category (
        id              BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        name            NVARCHAR(80) NOT NULL,
        sort_order      INT NOT NULL CONSTRAINT DF_fv_cat_sort DEFAULT 0,
        created_at      DATETIME2 NOT NULL CONSTRAINT DF_fv_cat_created DEFAULT GETDATE(),
        CONSTRAINT uk_file_vault_category_name UNIQUE (name)
    );
    PRINT N'[OK] 已创建 dbo.file_vault_category';
END
ELSE
    PRINT N'[--] dbo.file_vault_category 已存在';
GO

IF OBJECT_ID(N'dbo.file_vault_category', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.file_vault_category', 'sort_order') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_category ADD sort_order INT NOT NULL CONSTRAINT DF_fv_cat_sort2 DEFAULT 0;
        PRINT N'[OK] 已追加 file_vault_category.sort_order';
    END
    IF COL_LENGTH('dbo.file_vault_category', 'created_at') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_category ADD created_at DATETIME2 NOT NULL CONSTRAINT DF_fv_cat_created2 DEFAULT GETDATE();
        PRINT N'[OK] 已追加 file_vault_category.created_at';
    END
END
GO

IF OBJECT_ID(N'dbo.file_vault_item', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.file_vault_item (
        id                  BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        category_id         BIGINT NULL,
        remark              NVARCHAR(500) NULL,
        current_version_no  INT NOT NULL CONSTRAINT DF_fv_item_ver DEFAULT 1,
        created_at          DATETIME2 NOT NULL CONSTRAINT DF_fv_item_created DEFAULT GETDATE(),
        updated_at          DATETIME2 NOT NULL CONSTRAINT DF_fv_item_updated DEFAULT GETDATE(),
        CONSTRAINT fk_file_vault_item_category FOREIGN KEY (category_id)
            REFERENCES dbo.file_vault_category (id)
    );
    CREATE INDEX idx_file_vault_item_category ON dbo.file_vault_item (category_id);
    CREATE INDEX idx_file_vault_item_updated ON dbo.file_vault_item (updated_at DESC);
    PRINT N'[OK] 已创建 dbo.file_vault_item';
END
ELSE
    PRINT N'[--] dbo.file_vault_item 已存在';
GO

IF OBJECT_ID(N'dbo.file_vault_item', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.file_vault_item', 'remark') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_item ADD remark NVARCHAR(500) NULL;
        PRINT N'[OK] 已追加 file_vault_item.remark';
    END
    IF COL_LENGTH('dbo.file_vault_item', 'current_version_no') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_item ADD current_version_no INT NOT NULL CONSTRAINT DF_fv_item_ver2 DEFAULT 1;
        PRINT N'[OK] 已追加 file_vault_item.current_version_no';
    END
    IF COL_LENGTH('dbo.file_vault_item', 'created_at') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_item ADD created_at DATETIME2 NOT NULL CONSTRAINT DF_fv_item_created2 DEFAULT GETDATE();
        PRINT N'[OK] 已追加 file_vault_item.created_at';
    END
    IF COL_LENGTH('dbo.file_vault_item', 'updated_at') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_item ADD updated_at DATETIME2 NOT NULL CONSTRAINT DF_fv_item_updated2 DEFAULT GETDATE();
        PRINT N'[OK] 已追加 file_vault_item.updated_at';
    END
END
GO

IF OBJECT_ID(N'dbo.file_vault_item', N'U') IS NOT NULL
BEGIN
    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_file_vault_item_category' AND object_id = OBJECT_ID(N'dbo.file_vault_item'))
    BEGIN
        CREATE INDEX idx_file_vault_item_category ON dbo.file_vault_item (category_id);
        PRINT N'[OK] 已创建索引 idx_file_vault_item_category';
    END
    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_file_vault_item_updated' AND object_id = OBJECT_ID(N'dbo.file_vault_item'))
    BEGIN
        CREATE INDEX idx_file_vault_item_updated ON dbo.file_vault_item (updated_at DESC);
        PRINT N'[OK] 已创建索引 idx_file_vault_item_updated';
    END
END
GO

IF OBJECT_ID(N'dbo.file_vault_version', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.file_vault_version (
        id              BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        item_id         BIGINT NOT NULL,
        version_no      INT NOT NULL,
        file_name       NVARCHAR(260) NOT NULL,
        content_type    NVARCHAR(120) NULL,
        file_data       VARBINARY(MAX) NOT NULL,
        file_size       BIGINT NOT NULL CONSTRAINT DF_fv_ver_size DEFAULT 0,
        operator        NVARCHAR(120) NULL,
        upload_note     NVARCHAR(500) NULL,
        created_at      DATETIME2 NOT NULL CONSTRAINT DF_fv_ver_created DEFAULT GETDATE(),
        CONSTRAINT fk_file_vault_version_item FOREIGN KEY (item_id)
            REFERENCES dbo.file_vault_item (id),
        CONSTRAINT uk_file_vault_version_item_ver UNIQUE (item_id, version_no)
    );
    CREATE INDEX idx_file_vault_version_item ON dbo.file_vault_version (item_id, version_no DESC);
    PRINT N'[OK] 已创建 dbo.file_vault_version';
END
ELSE
    PRINT N'[--] dbo.file_vault_version 已存在';
GO

IF OBJECT_ID(N'dbo.file_vault_version', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.file_vault_version', 'content_type') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_version ADD content_type NVARCHAR(120) NULL;
        PRINT N'[OK] 已追加 file_vault_version.content_type';
    END
    IF COL_LENGTH('dbo.file_vault_version', 'file_size') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_version ADD file_size BIGINT NOT NULL CONSTRAINT DF_fv_ver_size2 DEFAULT 0;
        PRINT N'[OK] 已追加 file_vault_version.file_size';
    END
    IF COL_LENGTH('dbo.file_vault_version', 'operator') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_version ADD operator NVARCHAR(120) NULL;
        PRINT N'[OK] 已追加 file_vault_version.operator';
    END
    IF COL_LENGTH('dbo.file_vault_version', 'upload_note') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_version ADD upload_note NVARCHAR(500) NULL;
        PRINT N'[OK] 已追加 file_vault_version.upload_note';
    END
    IF COL_LENGTH('dbo.file_vault_version', 'created_at') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_version ADD created_at DATETIME2 NOT NULL CONSTRAINT DF_fv_ver_created2 DEFAULT GETDATE();
        PRINT N'[OK] 已追加 file_vault_version.created_at';
    END
    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_file_vault_version_item' AND object_id = OBJECT_ID(N'dbo.file_vault_version'))
    BEGIN
        CREATE INDEX idx_file_vault_version_item ON dbo.file_vault_version (item_id, version_no DESC);
        PRINT N'[OK] 已创建索引 idx_file_vault_version_item';
    END
END
GO

PRINT N'========== [1/7] 核心三表 完成 ==========';
GO

/* ============================================================
   [2/7] 鉴权三表：user / token / login_log
   ============================================================ */
PRINT N'========== [2/7] 鉴权三表 ==========';
GO

IF OBJECT_ID(N'dbo.file_vault_user', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.file_vault_user (
        id              BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        username        NVARCHAR(80) NOT NULL,
        password        NVARCHAR(120) NOT NULL,
        enabled         BIT NOT NULL CONSTRAINT DF_fv_user_enabled DEFAULT 1,
        remark          NVARCHAR(500) NULL,
        userid          NVARCHAR(64) NULL,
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

PRINT N'========== [2/7] 鉴权三表 完成 ==========';
GO

/* ============================================================
   [3/7] 鉴权表字段追加（旧库升级）
   ============================================================ */
PRINT N'========== [3/7] 鉴权表字段追加 ==========';
GO

/* 配置型超级管理员：token 可不绑 file_vault_user（与 file_vault_config_admin.sql 一致） */
IF OBJECT_ID(N'dbo.file_vault_token', N'U') IS NOT NULL
   AND OBJECT_ID(N'dbo.fk_file_vault_token_user', N'F') IS NOT NULL
BEGIN
    ALTER TABLE dbo.file_vault_token DROP CONSTRAINT fk_file_vault_token_user;
    PRINT N'[OK] 已删除 fk_file_vault_token_user';
END
GO

IF OBJECT_ID(N'dbo.file_vault_token', N'U') IS NOT NULL
   AND OBJECT_ID(N'dbo.file_vault_user', N'U') IS NOT NULL
BEGIN
    DECLARE @fk_cfg SYSNAME;
    DECLARE @drop_cfg NVARCHAR(500);
    WHILE EXISTS (
        SELECT 1 FROM sys.foreign_keys fk
        WHERE fk.parent_object_id = OBJECT_ID(N'dbo.file_vault_token')
          AND fk.referenced_object_id = OBJECT_ID(N'dbo.file_vault_user')
    )
    BEGIN
        SELECT TOP (1) @fk_cfg = fk.name
        FROM sys.foreign_keys fk
        WHERE fk.parent_object_id = OBJECT_ID(N'dbo.file_vault_token')
          AND fk.referenced_object_id = OBJECT_ID(N'dbo.file_vault_user');
        SET @drop_cfg = N'ALTER TABLE dbo.file_vault_token DROP CONSTRAINT ['
            + REPLACE(@fk_cfg, N']', N']]') + N']';
        EXEC sp_executesql @drop_cfg;
        PRINT N'[OK] 已删除 token→user 外键';
    END
END
GO

IF OBJECT_ID(N'dbo.file_vault_token', N'U') IS NOT NULL
   AND EXISTS (
       SELECT 1 FROM sys.columns
       WHERE object_id = OBJECT_ID(N'dbo.file_vault_token')
         AND name = N'user_id' AND is_nullable = 0
   )
BEGIN
    ALTER TABLE dbo.file_vault_token ALTER COLUMN user_id BIGINT NULL;
    PRINT N'[OK] file_vault_token.user_id 已改为可空（配置超管）';
END
GO

IF OBJECT_ID(N'dbo.file_vault_user', N'U') IS NULL
BEGIN
    PRINT N'[!!] 跳过：file_vault_user 不存在';
END
ELSE
BEGIN
    IF COL_LENGTH('dbo.file_vault_user', 'password') IS NULL
       AND COL_LENGTH('dbo.file_vault_user', 'password_hash') IS NOT NULL
    BEGIN
        EXEC sp_rename 'dbo.file_vault_user.password_hash', 'password', 'COLUMN';
        ALTER TABLE dbo.file_vault_user ALTER COLUMN password NVARCHAR(120) NOT NULL;
        PRINT N'[OK] password_hash 已重命名为 password';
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
    IF COL_LENGTH('dbo.file_vault_user', 'userid') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_user ADD userid NVARCHAR(64) NULL;
        PRINT N'[OK] 已追加 file_vault_user.userid';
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

IF OBJECT_ID(N'dbo.file_vault_token', N'U') IS NULL
BEGIN
    PRINT N'[!!] 跳过：file_vault_token 不存在';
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

IF OBJECT_ID(N'dbo.file_vault_login_log', N'U') IS NOT NULL
   AND COL_LENGTH('dbo.file_vault_login_log', 'id') IS NULL
BEGIN
    DROP TABLE dbo.file_vault_login_log;
    PRINT N'[!!] login_log 无 id 列，已删除异常表（将重建空表）';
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

PRINT N'========== [3/7] 鉴权表字段追加 完成 ==========';
GO

/* ============================================================
   [4/7] 目录创建者 owner_username
   ============================================================ */
PRINT N'========== [4/7] 目录 owner_username ==========';
GO

IF OBJECT_ID(N'dbo.file_vault_category', N'U') IS NULL
BEGIN
    PRINT N'[!!] 错误：file_vault_category 不存在';
END
ELSE IF COL_LENGTH('dbo.file_vault_category', 'owner_username') IS NULL
BEGIN
    ALTER TABLE dbo.file_vault_category ADD owner_username NVARCHAR(80) NULL;
    PRINT N'[OK] 已追加 file_vault_category.owner_username';
END
ELSE
    PRINT N'[--] file_vault_category.owner_username 已存在';
GO

PRINT N'========== [4/7] 目录 owner_username 完成 ==========';
GO

/* ============================================================
   [5/7] 目录 ACL 权限表
   ============================================================ */
PRINT N'========== [5/7] 目录 ACL ==========';
GO

IF OBJECT_ID(N'dbo.file_vault_category', N'U') IS NOT NULL
   AND OBJECT_ID(N'dbo.file_vault_category_acl', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.file_vault_category_acl (
        id              BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        category_id     BIGINT NOT NULL,
        username        NVARCHAR(80) NOT NULL,
        can_upload      BIT NOT NULL CONSTRAINT DF_fv_acl_upload DEFAULT 0,
        can_download    BIT NOT NULL CONSTRAINT DF_fv_acl_download DEFAULT 1,
        can_move        BIT NOT NULL CONSTRAINT DF_fv_acl_move DEFAULT 0,
        can_replace     BIT NOT NULL CONSTRAINT DF_fv_acl_replace DEFAULT 0,
        can_delete      BIT NOT NULL CONSTRAINT DF_fv_acl_delete DEFAULT 0,
        can_copy        BIT NOT NULL CONSTRAINT DF_fv_acl_copy DEFAULT 0,
        created_at      DATETIME2 NOT NULL CONSTRAINT DF_fv_acl_created DEFAULT GETDATE(),
        CONSTRAINT fk_file_vault_category_acl_cat FOREIGN KEY (category_id)
            REFERENCES dbo.file_vault_category (id) ON DELETE CASCADE,
        CONSTRAINT uk_file_vault_category_acl UNIQUE (category_id, username)
    );
    CREATE INDEX idx_file_vault_category_acl_user ON dbo.file_vault_category_acl (username);
    PRINT N'[OK] 已创建 dbo.file_vault_category_acl';
END
ELSE IF OBJECT_ID(N'dbo.file_vault_category_acl', N'U') IS NOT NULL
    PRINT N'[--] dbo.file_vault_category_acl 已存在';
GO

IF OBJECT_ID(N'dbo.file_vault_category_acl', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.file_vault_category_acl', 'can_upload') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_category_acl ADD can_upload BIT NOT NULL CONSTRAINT DF_fv_acl_upload2 DEFAULT 0;
        PRINT N'[OK] 已追加 file_vault_category_acl.can_upload';
    END
    IF COL_LENGTH('dbo.file_vault_category_acl', 'can_download') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_category_acl ADD can_download BIT NOT NULL CONSTRAINT DF_fv_acl_download2 DEFAULT 1;
        PRINT N'[OK] 已追加 file_vault_category_acl.can_download';
    END
    IF COL_LENGTH('dbo.file_vault_category_acl', 'can_delete') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_category_acl ADD can_delete BIT NOT NULL CONSTRAINT DF_fv_acl_delete2 DEFAULT 0;
        PRINT N'[OK] 已追加 file_vault_category_acl.can_delete';
    END
    IF COL_LENGTH('dbo.file_vault_category_acl', 'can_copy') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_category_acl ADD can_copy BIT NOT NULL CONSTRAINT DF_fv_acl_copy2 DEFAULT 0;
        PRINT N'[OK] 已追加 file_vault_category_acl.can_copy';
    END
    IF COL_LENGTH('dbo.file_vault_category_acl', 'created_at') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_category_acl ADD created_at DATETIME2 NOT NULL CONSTRAINT DF_fv_acl_created2 DEFAULT GETDATE();
        PRINT N'[OK] 已追加 file_vault_category_acl.created_at';
    END
END
GO

IF OBJECT_ID(N'dbo.file_vault_category_acl', N'U') IS NOT NULL
   AND COL_LENGTH('dbo.file_vault_category_acl', 'can_move') IS NULL
BEGIN
    ALTER TABLE dbo.file_vault_category_acl ADD can_move BIT NOT NULL CONSTRAINT DF_fv_acl_move2 DEFAULT 0;
    PRINT N'[OK] 已追加 file_vault_category_acl.can_move';
END
GO

IF OBJECT_ID(N'dbo.file_vault_category_acl', N'U') IS NOT NULL
   AND COL_LENGTH('dbo.file_vault_category_acl', 'can_replace') IS NULL
BEGIN
    ALTER TABLE dbo.file_vault_category_acl ADD can_replace BIT NOT NULL CONSTRAINT DF_fv_acl_replace2 DEFAULT 0;
    PRINT N'[OK] 已追加 file_vault_category_acl.can_replace';
END
GO

IF OBJECT_ID(N'dbo.file_vault_category_acl', N'U') IS NOT NULL
   AND COL_LENGTH('dbo.file_vault_category_acl', 'can_edit') IS NOT NULL
   AND COL_LENGTH('dbo.file_vault_category_acl', 'can_move') IS NOT NULL
   AND COL_LENGTH('dbo.file_vault_category_acl', 'can_replace') IS NOT NULL
BEGIN
    -- 须动态 SQL：无 can_edit 列时，同批静态 UPDATE 会在编译期报 207
    EXEC(N'
        UPDATE dbo.file_vault_category_acl
        SET can_move = 1, can_replace = 1
        WHERE can_edit = 1 AND (can_move = 0 OR can_replace = 0);
    ');
    PRINT N'[OK] 已迁移 can_edit → can_move / can_replace';
END
GO

IF OBJECT_ID(N'dbo.file_vault_category_acl', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_file_vault_category_acl_user' AND object_id = OBJECT_ID(N'dbo.file_vault_category_acl'))
BEGIN
    CREATE INDEX idx_file_vault_category_acl_user ON dbo.file_vault_category_acl (username);
    PRINT N'[OK] 已创建索引 idx_file_vault_category_acl_user';
END
GO

PRINT N'========== [5/7] 目录 ACL 完成 ==========';
GO

/* ============================================================
   [6/7] 文件归属 owner_username + 历史回填
   ============================================================ */
PRINT N'========== [6/7] 文件 owner_username ==========';
GO

IF OBJECT_ID(N'dbo.file_vault_item', N'U') IS NULL
BEGIN
    PRINT N'[!!] 错误：file_vault_item 不存在';
END
ELSE IF COL_LENGTH('dbo.file_vault_item', 'owner_username') IS NULL
BEGIN
    ALTER TABLE dbo.file_vault_item ADD owner_username NVARCHAR(80) NULL;
    PRINT N'[OK] 已追加 file_vault_item.owner_username';
END
ELSE
    PRINT N'[--] file_vault_item.owner_username 已存在';
GO

IF OBJECT_ID(N'dbo.file_vault_item', N'U') IS NOT NULL
   AND COL_LENGTH('dbo.file_vault_item', 'owner_username') IS NOT NULL
   AND OBJECT_ID(N'dbo.file_vault_version', N'U') IS NOT NULL
BEGIN
    DECLARE @filled INT;

    UPDATE i
    SET i.owner_username = v.operator
    FROM dbo.file_vault_item i
    INNER JOIN dbo.file_vault_version v ON v.item_id = i.id AND v.version_no = 1
    WHERE i.owner_username IS NULL
      AND v.operator IS NOT NULL
      AND LTRIM(RTRIM(v.operator)) <> N'';

    SET @filled = @@ROWCOUNT;
    PRINT N'[OK] 已回填 owner_username 行数：' + CAST(@filled AS NVARCHAR(20));
END
GO

PRINT N'========== [6/7] 文件 owner_username 完成 ==========';
GO

/* ============================================================
   [7/7] 操作审计 + 回收站
   ============================================================ */
PRINT N'========== [7/7] 操作审计 + 回收站 ==========';
GO

IF OBJECT_ID(N'dbo.file_vault_item', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.file_vault_item', 'deleted_at') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_item ADD deleted_at DATETIME2 NULL;
        PRINT N'[OK] 已追加 file_vault_item.deleted_at';
    END
    IF COL_LENGTH('dbo.file_vault_item', 'deleted_by') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_item ADD deleted_by NVARCHAR(120) NULL;
        PRINT N'[OK] 已追加 file_vault_item.deleted_by';
    END
END
GO

IF OBJECT_ID(N'dbo.file_vault_item', N'U') IS NOT NULL
BEGIN
    IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_file_vault_item_deleted' AND object_id = OBJECT_ID(N'dbo.file_vault_item'))
    BEGIN
        CREATE INDEX idx_file_vault_item_deleted ON dbo.file_vault_item (deleted_at DESC)
            WHERE deleted_at IS NOT NULL;
        PRINT N'[OK] 已创建索引 idx_file_vault_item_deleted';
    END
END
GO

IF OBJECT_ID(N'dbo.file_vault_operation_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.file_vault_operation_log (
        id              BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY,
        item_id         BIGINT NULL,
        category_id     BIGINT NULL,
        action          NVARCHAR(32) NOT NULL,
        username        NVARCHAR(120) NOT NULL,
        file_name       NVARCHAR(260) NULL,
        detail          NVARCHAR(500) NULL,
        created_at      DATETIME2 NOT NULL CONSTRAINT DF_fv_oplog_created DEFAULT GETDATE()
    );
    CREATE INDEX idx_fv_oplog_created ON dbo.file_vault_operation_log (created_at DESC);
    CREATE INDEX idx_fv_oplog_item ON dbo.file_vault_operation_log (item_id, created_at DESC);
    CREATE INDEX idx_fv_oplog_user ON dbo.file_vault_operation_log (username, created_at DESC);
    PRINT N'[OK] 已创建 dbo.file_vault_operation_log';
END
ELSE
    PRINT N'[--] dbo.file_vault_operation_log 已存在';
GO

PRINT N'========== [7/7] 操作审计 + 回收站 完成 ==========';
GO

/* ============================================================
   自检
   ============================================================ */
PRINT N'--- file_vault_* 表清单 ---';
SELECT t.name AS tbl
FROM sys.tables t
WHERE t.name LIKE N'file_vault_%'
ORDER BY t.name;
GO

PRINT N'--- 关键字段检查 ---';
SELECT N'file_vault_category.owner_username' AS chk,
       CASE WHEN COL_LENGTH('dbo.file_vault_category', 'owner_username') IS NOT NULL THEN N'OK' ELSE N'缺失' END AS st
UNION ALL
SELECT N'file_vault_item.owner_username',
       CASE WHEN COL_LENGTH('dbo.file_vault_item', 'owner_username') IS NOT NULL THEN N'OK' ELSE N'缺失' END
UNION ALL
SELECT N'file_vault_category_acl',
       CASE WHEN OBJECT_ID(N'dbo.file_vault_category_acl', N'U') IS NOT NULL THEN N'OK' ELSE N'缺失' END
UNION ALL
SELECT N'file_vault_operation_log',
       CASE WHEN OBJECT_ID(N'dbo.file_vault_operation_log', N'U') IS NOT NULL THEN N'OK' ELSE N'缺失' END
UNION ALL
SELECT N'file_vault_item.deleted_at',
       CASE WHEN COL_LENGTH('dbo.file_vault_item', 'deleted_at') IS NOT NULL THEN N'OK' ELSE N'缺失' END
UNION ALL
SELECT N'file_vault_user.password',
       CASE WHEN COL_LENGTH('dbo.file_vault_user', 'password') IS NOT NULL THEN N'OK' ELSE N'缺失' END;
GO

PRINT N'========== 文件库 生产发布完成（请重启 poi-service）==========';
GO
