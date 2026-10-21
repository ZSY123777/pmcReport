/* ============================================================
-- 登录 token 对齐：摘要 + 最近一次对齐时间
-- 成功对齐后续期；有差异时换发 token，不把人踢下线
============================================================ */
IF OBJECT_ID(N'dbo.file_vault_token', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.file_vault_token', 'align_digest') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_token ADD align_digest NVARCHAR(64) NULL;
        PRINT N'[OK] 已追加 file_vault_token.align_digest';
    END

    IF COL_LENGTH('dbo.file_vault_token', 'aligned_at') IS NULL
    BEGIN
        ALTER TABLE dbo.file_vault_token ADD aligned_at DATETIME2 NULL;
        PRINT N'[OK] 已追加 file_vault_token.aligned_at';
    END
END
ELSE
BEGIN
    PRINT N'[!!] 跳过：file_vault_token 不存在';
END
GO
