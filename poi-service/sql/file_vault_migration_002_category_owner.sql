-- ============================================================
-- 文件库 步骤 4 / 6：目录创建者字段
-- 追加：file_vault_category.owner_username
-- 说明：
--   - 幂等，可重复执行
--   - 仅 ADD 可空列，不修改已有目录名/文件数据
--   - 旧目录 owner_username 保持 NULL（视为 legacy 开放目录）
-- 前置：file_vault.sql
-- 下一步：file_vault_migration_003_category_acl.sql
-- ============================================================

SET NOCOUNT ON;
PRINT N'========== [4/6] 目录 owner_username migration_002 ==========';
GO

IF OBJECT_ID(N'dbo.file_vault_category', N'U') IS NULL
BEGIN
    PRINT N'[!!] 错误：file_vault_category 不存在，请先执行 file_vault.sql';
END
ELSE IF COL_LENGTH('dbo.file_vault_category', 'owner_username') IS NULL
BEGIN
    ALTER TABLE dbo.file_vault_category ADD owner_username NVARCHAR(80) NULL;
    PRINT N'[OK] 已追加 file_vault_category.owner_username（旧目录该列为 NULL，数据保留）';
END
ELSE
    PRINT N'[--] file_vault_category.owner_username 已存在';
GO

PRINT N'========== [4/6] migration_002 完成 ==========';
GO
