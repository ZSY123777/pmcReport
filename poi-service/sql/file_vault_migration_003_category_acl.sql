-- ============================================================
-- 文件库 步骤 5 / 6：目录 ACL 权限表
-- 新建：file_vault_category_acl
-- 追加：can_move / can_replace（从旧版 can_edit 迁移）
-- 说明：
--   - 幂等，可重复执行
--   - 不删 ACL 旧记录；can_edit→can_move/can_replace 仅 UPDATE 空/0 的行
-- 前置：file_vault.sql + migration_002_category_owner.sql
-- 下一步：file_vault_migration_004_item_owner.sql
-- ============================================================

SET NOCOUNT ON;
PRINT N'========== [5/6] 目录 ACL migration_003 ==========';
GO

IF OBJECT_ID(N'dbo.file_vault_category', N'U') IS NULL
BEGIN
    PRINT N'[!!] 错误：file_vault_category 不存在，请先执行 file_vault.sql';
END
GO

-- ------------------------------------------------------------
-- 5.1 创建 ACL 表
-- ------------------------------------------------------------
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

-- ------------------------------------------------------------
-- 5.2 旧库缺列：can_upload / can_download / can_delete / can_copy / created_at
-- ------------------------------------------------------------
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

-- ------------------------------------------------------------
-- 5.3 追加 can_move / can_replace
-- ------------------------------------------------------------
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

-- ------------------------------------------------------------
-- 5.4 旧版 can_edit → can_move + can_replace（仅补全未赋权的行）
-- ------------------------------------------------------------
IF OBJECT_ID(N'dbo.file_vault_category_acl', N'U') IS NOT NULL
   AND COL_LENGTH('dbo.file_vault_category_acl', 'can_edit') IS NOT NULL
   AND COL_LENGTH('dbo.file_vault_category_acl', 'can_move') IS NOT NULL
   AND COL_LENGTH('dbo.file_vault_category_acl', 'can_replace') IS NOT NULL
BEGIN
    EXEC(N'
        UPDATE dbo.file_vault_category_acl
        SET can_move = 1, can_replace = 1
        WHERE can_edit = 1 AND (can_move = 0 OR can_replace = 0);
    ');
    PRINT N'[OK] 已迁移 can_edit → can_move / can_replace（已有 ACL 行保留，仅补权限）';
END
GO

IF OBJECT_ID(N'dbo.file_vault_category_acl', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'idx_file_vault_category_acl_user' AND object_id = OBJECT_ID(N'dbo.file_vault_category_acl'))
BEGIN
    CREATE INDEX idx_file_vault_category_acl_user ON dbo.file_vault_category_acl (username);
    PRINT N'[OK] 已创建索引 idx_file_vault_category_acl_user';
END
GO

PRINT N'========== [5/6] migration_003 完成 ==========';
GO
