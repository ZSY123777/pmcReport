/* 修复锁板报错 557：函数内不能 EXEC sp_executesql。
   在 ProjMTR 执行本脚本后重试锁板。完整定义见 PVA_QuarterlyReportSummary_BuildProc.sql */
SET NOCOUNT ON;
GO

IF OBJECT_ID(N'dbo.PVA_QR_LatestVersionAtOrBefore', N'FN') IS NOT NULL
    DROP FUNCTION dbo.PVA_QR_LatestVersionAtOrBefore;
GO

CREATE FUNCTION dbo.PVA_QR_LatestVersionAtOrBefore (
    @TableName SYSNAME,
    @VersionNo CHAR(6)
)
RETURNS CHAR(6)
AS
BEGIN
    DECLARE @v CHAR(6) = NULL;
    DECLARE @vn CHAR(6) = LTRIM(RTRIM(@VersionNo));

    IF @TableName = N'PVA_RdInventory'
        SELECT @v = MAX(LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))))
        FROM dbo.PVA_RdInventory WITH (NOLOCK)
        WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) <= @vn;
    ELSE IF @TableName = N'PVA_Opo'
        SELECT @v = MAX(LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))))
        FROM dbo.PVA_Opo WITH (NOLOCK)
        WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) <= @vn;
    ELSE IF @TableName = N'PVA_Wip'
        SELECT @v = MAX(LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))))
        FROM dbo.PVA_Wip WITH (NOLOCK)
        WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) <= @vn;
    ELSE IF @TableName = N'PVA_DoWip'
        SELECT @v = MAX(LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))))
        FROM dbo.PVA_DoWip WITH (NOLOCK)
        WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) <= @vn;
    ELSE IF @TableName = N'PVA_RdConsume'
        SELECT @v = MAX(LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))))
        FROM dbo.PVA_RdConsume WITH (NOLOCK)
        WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) <= @vn;
    ELSE IF @TableName = N'PVA_Pr'
        SELECT @v = MAX(LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))))
        FROM dbo.PVA_Pr WITH (NOLOCK)
        WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) <= @vn;
    ELSE IF @TableName = N'PVA_BomCatalog'
        SELECT @v = MAX(LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))))
        FROM dbo.PVA_BomCatalog WITH (NOLOCK)
        WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) <= @vn;
    ELSE IF @TableName = N'PVA_EvbBom'
        SELECT @v = MAX(LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))))
        FROM dbo.PVA_EvbBom WITH (NOLOCK)
        WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) <= @vn;
    ELSE IF @TableName = N'SAP_MAINMATERIAL'
        SELECT @v = MAX(LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))))
        FROM dbo.SAP_MAINMATERIAL WITH (NOLOCK)
        WHERE LTRIM(RTRIM(CONVERT(VARCHAR(6), VersionNo))) <= @vn;

    RETURN @v;
END;
GO
