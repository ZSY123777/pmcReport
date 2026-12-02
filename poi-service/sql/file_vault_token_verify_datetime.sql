-- 配置超管登录报「varbinary → datetime2」时：在 ProjMTR 查列类型并补齐缺失字段
-- 执行：SSMS 连 10.168.0.104 ProjMTR，Alt+X 整文件执行

IF OBJECT_ID(N'dbo.file_vault_token', N'U') IS NULL
BEGIN
    PRINT N'[!!] 无 dbo.file_vault_token，请先执行 file_vault_prod_release.sql';
    RETURN;
END
GO

-- 1) 列出各列类型（login_at / last_used_at / created_at / aligned_at 应为 datetime / datetime2）
SELECT c.column_id, c.name AS col_name, ty.name AS type_name, c.max_length, c.is_nullable
FROM sys.columns c
JOIN sys.types ty ON c.user_type_id = ty.user_type_id
WHERE c.object_id = OBJECT_ID(N'dbo.file_vault_token')
ORDER BY c.column_id;
GO

-- 2) 与线上一致：缺字段则补（与 file_vault_token_align.sql 相同）
IF COL_LENGTH('dbo.file_vault_token', 'align_digest') IS NULL
BEGIN
    ALTER TABLE dbo.file_vault_token ADD align_digest NVARCHAR(64) NULL;
    PRINT N'[OK] 已追加 align_digest';
END
IF COL_LENGTH('dbo.file_vault_token', 'aligned_at') IS NULL
BEGIN
    ALTER TABLE dbo.file_vault_token ADD aligned_at DATETIME2 NULL;
    PRINT N'[OK] 已追加 aligned_at';
END
IF COL_LENGTH('dbo.file_vault_token', 'login_at') IS NULL
BEGIN
    ALTER TABLE dbo.file_vault_token ADD login_at DATETIME2 NULL;
    PRINT N'[OK] 已追加 login_at';
END
IF COL_LENGTH('dbo.file_vault_token', 'last_used_at') IS NULL
BEGIN
    ALTER TABLE dbo.file_vault_token ADD last_used_at DATETIME2 NULL;
    PRINT N'[OK] 已追加 last_used_at';
END
IF COL_LENGTH('dbo.file_vault_token', 'created_at') IS NULL
BEGIN
    ALTER TABLE dbo.file_vault_token ADD created_at DATETIME2 NOT NULL
        CONSTRAINT DF_fv_token_crt_fix DEFAULT SYSUTCDATETIME();
    PRINT N'[OK] 已追加 created_at';
END
GO

-- 3) user_id 可空（配置超管 token）
IF EXISTS (
    SELECT 1 FROM sys.columns
    WHERE object_id = OBJECT_ID(N'dbo.file_vault_token')
      AND name = N'user_id' AND is_nullable = 0
)
BEGIN
    IF OBJECT_ID(N'dbo.fk_file_vault_token_user', N'F') IS NOT NULL
        ALTER TABLE dbo.file_vault_token DROP CONSTRAINT fk_file_vault_token_user;
    ALTER TABLE dbo.file_vault_token ALTER COLUMN user_id BIGINT NULL;
    PRINT N'[OK] user_id 已改为可空';
END
GO