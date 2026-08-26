-- 配置型超级管理员不入 file_vault_user：token.user_id 允许 NULL，并去掉外键
-- SQL Server · 可重复执行

IF OBJECT_ID(N'dbo.file_vault_token', N'U') IS NOT NULL
   AND OBJECT_ID(N'dbo.fk_file_vault_token_user', N'F') IS NOT NULL
    ALTER TABLE dbo.file_vault_token DROP CONSTRAINT fk_file_vault_token_user;
GO

-- 若外键名不是默认名，再按引用关系删除
DECLARE @sql NVARCHAR(MAX) = N'';
SELECT @sql = @sql + N'ALTER TABLE dbo.file_vault_token DROP CONSTRAINT [' + fk.name + N'];'
FROM sys.foreign_keys fk
WHERE fk.parent_object_id = OBJECT_ID(N'dbo.file_vault_token')
  AND fk.referenced_object_id = OBJECT_ID(N'dbo.file_vault_user');
IF LEN(@sql) > 0 EXEC sp_executesql @sql;
GO

IF OBJECT_ID(N'dbo.file_vault_token', N'U') IS NOT NULL
   AND EXISTS (
       SELECT 1 FROM sys.columns
       WHERE object_id = OBJECT_ID(N'dbo.file_vault_token')
         AND name = N'user_id' AND is_nullable = 0
   )
    ALTER TABLE dbo.file_vault_token ALTER COLUMN user_id BIGINT NULL;
GO

IF OBJECT_ID(N'dbo.file_vault_user', N'U') IS NOT NULL
BEGIN
    DELETE FROM dbo.file_vault_token
    WHERE user_id IN (SELECT id FROM dbo.file_vault_user WHERE LOWER(username) = N'admin');
    DELETE FROM dbo.file_vault_user WHERE LOWER(username) = N'admin';
END
GO
