-- ============================================================
-- 文件库 步骤 1 / 6：核心三表（最初版本）
-- 表：file_vault_category / file_vault_item / file_vault_version
-- 说明：
--   - 幂等，可重复执行
--   - 不 DROP 表，不删数据
--   - 「未分类」不入 category 表；item.category_id 为 NULL 即未分类
--   - 后续字段（owner_username、ACL 等）见 migration 脚本
-- 下一步：file_vault_auth.sql
-- ============================================================

SET NOCOUNT ON;
PRINT N'========== [1/6] file_vault 核心三表 ==========';
GO

-- USE BudgetDB;
-- GO

-- ------------------------------------------------------------
-- 1.1 file_vault_category
-- ------------------------------------------------------------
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

-- ------------------------------------------------------------
-- 1.2 file_vault_item
-- ------------------------------------------------------------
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

-- ------------------------------------------------------------
-- 1.3 file_vault_version（含文件二进制，不删旧版本数据）
-- ------------------------------------------------------------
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

PRINT N'========== [1/6] file_vault 核心三表 完成 ==========';
GO
