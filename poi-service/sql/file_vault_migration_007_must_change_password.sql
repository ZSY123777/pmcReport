-- file_vault_user.must_change_password（幂等）

SET NOCOUNT ON;
PRINT N'========== file_vault_user.must_change_password migration_007 ==========';
GO

IF OBJECT_ID(N'dbo.file_vault_user', N'U') IS NULL
BEGIN
    PRINT N'[!!] 错误：file_vault_user 不存在';
END
ELSE IF COL_LENGTH('dbo.file_vault_user', 'must_change_password') IS NULL
BEGIN
    ALTER TABLE dbo.file_vault_user ADD must_change_password BIT NOT NULL
        CONSTRAINT DF_file_vault_user_must_change_pwd DEFAULT (1);
    PRINT N'[OK] 已追加 file_vault_user.must_change_password';
END
ELSE
    PRINT N'[--] file_vault_user.must_change_password 已存在';
GO

IF COL_LENGTH('dbo.file_vault_user', 'must_change_password') IS NOT NULL
BEGIN
    UPDATE dbo.file_vault_user
    SET must_change_password = 1
    WHERE (
            password IS NULL
            OR (
                password NOT LIKE N'$2a$%'
                AND password NOT LIKE N'$2b$%'
                AND password NOT LIKE N'$2y$%'
            )
          );
END
GO

PRINT N'========== migration_007 完成 ==========';
GO
