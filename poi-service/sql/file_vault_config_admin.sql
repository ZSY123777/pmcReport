-- 配置型超级管理员不入 file_vault_user：token.user_id 允许 NULL，并去掉外键
-- SQL Server · 可重复执行
-- 请用「执行脚本」(Execute SQL Script / Alt+X)

-- 1) 按固定名删外键（若存在）
IF OBJECT_ID(N'dbo.file_vault_token', N'U') IS NOT NULL
   AND OBJECT_ID(N'dbo.fk_file_vault_token_user', N'F') IS NOT NULL
BEGIN
    ALTER TABLE dbo.file_vault_token DROP CONSTRAINT fk_file_vault_token_user;
END
GO

-- 2) 若外键名不是默认名，按引用关系逐个删除
IF OBJECT_ID(N'dbo.file_vault_token', N'U') IS NOT NULL
   AND OBJECT_ID(N'dbo.file_vault_user', N'U') IS NOT NULL
BEGIN
    DECLARE @fk SYSNAME;
    DECLARE @dropSql NVARCHAR(500);

    WHILE EXISTS (
        SELECT 1
        FROM sys.foreign_keys fk
        WHERE fk.parent_object_id = OBJECT_ID(N'dbo.file_vault_token')
          AND fk.referenced_object_id = OBJECT_ID(N'dbo.file_vault_user')
    )
    BEGIN
        SELECT TOP (1) @fk = fk.name
        FROM sys.foreign_keys fk
        WHERE fk.parent_object_id = OBJECT_ID(N'dbo.file_vault_token')
          AND fk.referenced_object_id = OBJECT_ID(N'dbo.file_vault_user');

        SET @dropSql = N'ALTER TABLE dbo.file_vault_token DROP CONSTRAINT ['
            + REPLACE(@fk, N']', N']]') + N']';
        EXEC sp_executesql @dropSql;
    END
END
GO

-- 3) user_id 改为可空（配置超管 token 可不绑用户表行）
IF OBJECT_ID(N'dbo.file_vault_token', N'U') IS NOT NULL
   AND EXISTS (
       SELECT 1 FROM sys.columns
       WHERE object_id = OBJECT_ID(N'dbo.file_vault_token')
         AND name = N'user_id' AND is_nullable = 0
   )
BEGIN
    ALTER TABLE dbo.file_vault_token ALTER COLUMN user_id BIGINT NULL;
END
GO

-- 4) 清掉库里旧的 admin 用户行（改由配置超管登录）
IF OBJECT_ID(N'dbo.file_vault_user', N'U') IS NOT NULL
BEGIN
    DELETE FROM dbo.file_vault_token
    WHERE user_id IN (SELECT id FROM dbo.file_vault_user WHERE LOWER(username) = N'admin');
    DELETE FROM dbo.file_vault_user WHERE LOWER(username) = N'admin';
END
GO
