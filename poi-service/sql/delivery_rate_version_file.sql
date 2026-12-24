-- 交付达成率：保存上传时的原文件，供按版本下载。可重复执行。

IF OBJECT_ID(N'dbo.delivery_rate_version', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.delivery_rate_version', N'file_bytes') IS NULL
BEGIN
    ALTER TABLE dbo.delivery_rate_version ADD file_bytes VARBINARY(MAX) NULL;
    PRINT 'delivery_rate_version.file_bytes 已添加';
END
GO

IF OBJECT_ID(N'dbo.delivery_rate_version', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.delivery_rate_version', N'file_size') IS NULL
BEGIN
    ALTER TABLE dbo.delivery_rate_version ADD file_size INT NULL;
    PRINT 'delivery_rate_version.file_size 已添加';
END
GO
