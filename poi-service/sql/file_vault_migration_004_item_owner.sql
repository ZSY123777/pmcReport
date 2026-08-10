-- ============================================================
-- 文件库 步骤 6 / 6：文件归属人字段 + 历史回填
-- 追加：file_vault_item.owner_username
-- 回填：owner_username 为 NULL 的行，用首版 version.operator 填充
-- 说明：
--   - 幂等，可重复执行
--   - UPDATE 仅作用于 owner_username IS NULL 的行，不覆盖已有归属
--   - 不删文件、不删版本
-- 前置：file_vault.sql + file_vault_version 表
-- ============================================================

SET NOCOUNT ON;
PRINT N'========== [6/6] 文件 owner_username migration_004 ==========';
GO

IF OBJECT_ID(N'dbo.file_vault_item', N'U') IS NULL
BEGIN
    PRINT N'[!!] 错误：file_vault_item 不存在，请先执行 file_vault.sql';
END
ELSE IF COL_LENGTH('dbo.file_vault_item', 'owner_username') IS NULL
BEGIN
    ALTER TABLE dbo.file_vault_item ADD owner_username NVARCHAR(80) NULL;
    PRINT N'[OK] 已追加 file_vault_item.owner_username';
END
ELSE
    PRINT N'[--] file_vault_item.owner_username 已存在';
GO

-- 历史回填：只填 NULL，保留已有值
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
    PRINT N'[OK] 已回填 owner_username 行数：' + CAST(@filled AS NVARCHAR(20)) + N'（仅 NULL 行，不覆盖已有）';
END
GO

PRINT N'========== [6/6] migration_004 完成 ==========';
GO
