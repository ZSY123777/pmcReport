-- ============================================================
-- 文件库用户表：追加飞书 open_id（userid）
-- 表：dbo.file_vault_user
-- 说明：存储飞书用户 open_id（ou_ 开头），用于私信 / @ 推送
-- 幂等，可重复执行
-- ============================================================

SET NOCOUNT ON;
PRINT N'========== file_vault_user.userid migration_006 ==========';
GO

IF OBJECT_ID(N'dbo.file_vault_user', N'U') IS NULL
BEGIN
    PRINT N'[!!] 错误：file_vault_user 不存在';
END
ELSE IF COL_LENGTH('dbo.file_vault_user', 'userid') IS NULL
BEGIN
    ALTER TABLE dbo.file_vault_user ADD userid NVARCHAR(64) NULL;
    PRINT N'[OK] 已追加 file_vault_user.userid';
END
ELSE
    PRINT N'[--] file_vault_user.userid 已存在';
GO

-- 可选：为战思宇回填已知 open_id（按需修改 username / userid）
-- UPDATE dbo.file_vault_user
-- SET userid = N'ou_747a5381635b3d042bd209570c611de4'
-- WHERE LTRIM(RTRIM(username)) = N'战思宇' AND (userid IS NULL OR LTRIM(RTRIM(userid)) = N'');

PRINT N'========== migration_006 完成 ==========';
GO
