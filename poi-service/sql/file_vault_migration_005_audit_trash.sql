-- ============================================================
-- 文件库 步骤 7 / 7：操作审计 + 回收站（软删除）
--   - file_vault_item.deleted_at / deleted_by
--   - file_vault_operation_log
-- 幂等，可重复执行
-- ============================================================

SET NOCOUNT ON;
PRINT N'========== [7/7] 操作审计 + 回收站 ==========';
GO

-- 7.1 回收站字段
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

-- 7.2 操作审计表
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
