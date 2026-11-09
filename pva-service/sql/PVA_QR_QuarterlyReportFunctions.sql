/*==============================================================================
  季度报告锁板 — 标量函数（注意：以下为 FUNCTION，不是 TABLE）

  与 PVA_QuarterlyReportSummary_BuildProc.sql 内联定义一致；可单独在 ProjMTR 先执行，
  再部署存储过程。未执行本文件时，SSMS 会报「找不到 AnalysisListGroup」。

    dbo.PVA_QR_AnalysisListGroup   — 清单 ProductGroup4 → ListGroup
    dbo.PVA_QR_ListGroupOfProjectKey — 清单行匹配（同 backfill）+ AnalysisListGroup
    dbo.PVA_QR_FeeProductGroup     — 四组 PPT 桶（1.6T&0.8T 等）
    dbo.PVA_QR_ThMergeBase         — stripThaiNameSuffix（-TH、泰国）
    dbo.PVA_QR_IsThaiProjectKey    — 是否泰国线项目名
    dbo.PVA_QR_ProjMergeMatch      — 项目合并规则名 ↔ 物耗项目名
==============================================================================*/

IF OBJECT_ID(N'dbo.PVA_QR_ProjMergeMatch', N'FN') IS NOT NULL DROP FUNCTION dbo.PVA_QR_ProjMergeMatch;
GO
IF OBJECT_ID(N'dbo.PVA_QR_FeeProductGroup', N'FN') IS NOT NULL DROP FUNCTION dbo.PVA_QR_FeeProductGroup;
GO
IF OBJECT_ID(N'dbo.PVA_QR_ListGroupOfProjectKey', N'FN') IS NOT NULL DROP FUNCTION dbo.PVA_QR_ListGroupOfProjectKey;
GO
IF OBJECT_ID(N'dbo.PVA_QR_IsThaiProjectKey', N'FN') IS NOT NULL DROP FUNCTION dbo.PVA_QR_IsThaiProjectKey;
GO
IF OBJECT_ID(N'dbo.PVA_QR_ThMergeBase', N'FN') IS NOT NULL DROP FUNCTION dbo.PVA_QR_ThMergeBase;
GO
IF OBJECT_ID(N'dbo.PVA_QR_AnalysisListGroup', N'FN') IS NOT NULL DROP FUNCTION dbo.PVA_QR_AnalysisListGroup;
GO

CREATE FUNCTION dbo.PVA_QR_AnalysisListGroup (@ProductGroup4 NVARCHAR(400))
RETURNS NVARCHAR(200)
AS
BEGIN
    DECLARE @t NVARCHAR(400) = LTRIM(RTRIM(ISNULL(@ProductGroup4, N'')));
    IF @t = N'' OR @t IN (N'NA', N'N/A')
        RETURN N'其他';
    IF @t LIKE N'%成研%'
        RETURN N'其他';
    RETURN @t;
END;
GO

CREATE FUNCTION dbo.PVA_QR_ThMergeBase (@Name NVARCHAR(500))
RETURNS NVARCHAR(500)
AS
BEGIN
    DECLARE @t NVARCHAR(500) = LTRIM(RTRIM(ISNULL(@Name, N'')));
    IF @t = N''
        RETURN @t;
    IF LEN(@t) > 3 AND UPPER(RIGHT(@t, 3)) = N'-TH'
        RETURN LTRIM(RTRIM(LEFT(@t, LEN(@t) - 3)));
    IF LEN(@t) > 2 AND RIGHT(@t, 2) = N'泰国'
        RETURN LTRIM(RTRIM(LEFT(@t, LEN(@t) - 2)));
    IF LEN(@t) > 3 AND RIGHT(@t, 3) = N'/TH'
        RETURN LTRIM(RTRIM(LEFT(@t, LEN(@t) - 3)));
    RETURN @t;
END;
GO

CREATE FUNCTION dbo.PVA_QR_IsThaiProjectKey (@Name NVARCHAR(500))
RETURNS BIT
AS
BEGIN
    DECLARE @t NVARCHAR(500) = LTRIM(RTRIM(ISNULL(@Name, N'')));
    IF @t = N''
        RETURN 0;
    IF LEN(@t) >= 3 AND UPPER(RIGHT(@t, 3)) = N'-TH'
        RETURN 1;
    IF RIGHT(@t, 2) = N'泰国'
        RETURN 1;
    IF LEN(@t) >= 3 AND RIGHT(@t, 3) = N'/TH'
        RETURN 1;
    RETURN 0;
END;
GO

CREATE FUNCTION dbo.PVA_QR_ListGroupOfProjectKey (@ProjectKey NVARCHAR(500))
RETURNS NVARCHAR(200)
AS
BEGIN
    DECLARE @kn NVARCHAR(500) = LTRIM(RTRIM(ISNULL(@ProjectKey, N'')));
    IF @kn = N''
        RETURN dbo.PVA_QR_AnalysisListGroup(NULL);

    DECLARE @knTh NVARCHAR(500) = REPLACE(@kn, N'/TH', N'-TH');
    DECLARE @knSlash NVARCHAR(500) = REPLACE(@kn, N'-TH', N'/TH');
    DECLARE @knBase NVARCHAR(500) = dbo.PVA_QR_ThMergeBase(@kn);
    DECLARE @pg NVARCHAR(400);

    SELECT TOP (1) @pg = p.ProductGroup4
    FROM dbo.PVA_ProjectList AS p WITH (NOLOCK)
    WHERE LTRIM(RTRIM(p.ProjectName)) = @kn
       OR LTRIM(RTRIM(p.ProjectNameMerged)) = @kn
       OR LTRIM(RTRIM(p.ProjectCode)) = @kn
       OR LTRIM(RTRIM(p.ProjectNo)) = @kn
       OR LTRIM(RTRIM(p.ProjectAlias)) = @kn
       OR LTRIM(RTRIM(p.ProjectNameMerged)) = @knTh
       OR LTRIM(RTRIM(p.ProjectName)) = @knTh
       OR LTRIM(RTRIM(p.ProjectNameMerged)) = @knSlash
       OR LTRIM(RTRIM(p.ProjectName)) = @knSlash
       OR (@knBase <> N'' AND (LTRIM(RTRIM(p.ProjectName)) = @knBase OR LTRIM(RTRIM(p.ProjectNameMerged)) = @knBase))
       OR (@knBase <> N'' AND (
            LTRIM(RTRIM(p.ProjectName)) IN (@knBase + N'-TH', @knBase + N'/TH', @knBase + N'泰国')
            OR LTRIM(RTRIM(p.ProjectNameMerged)) IN (@knBase + N'-TH', @knBase + N'/TH', @knBase + N'泰国')
       ))
    ORDER BY
        CASE
            WHEN LTRIM(RTRIM(p.ProjectName)) = @kn THEN 0
            WHEN LTRIM(RTRIM(p.ProjectNameMerged)) = @kn THEN 1
            WHEN LTRIM(RTRIM(p.ProjectNameMerged)) = @knTh THEN 2
            WHEN LTRIM(RTRIM(p.ProjectName)) = @knTh THEN 3
            WHEN LTRIM(RTRIM(p.ProjectNameMerged)) = @knSlash THEN 4
            WHEN LTRIM(RTRIM(p.ProjectName)) = @knSlash THEN 5
            WHEN @knBase <> N'' AND LTRIM(RTRIM(p.ProjectName)) = @knBase THEN 6
            WHEN @knBase <> N'' AND LTRIM(RTRIM(p.ProjectNameMerged)) = @knBase THEN 7
            WHEN LTRIM(RTRIM(p.ProjectCode)) = @kn THEN 8
            WHEN LTRIM(RTRIM(p.ProjectNo)) = @kn THEN 9
            WHEN LTRIM(RTRIM(p.ProjectAlias)) = @kn THEN 10
            ELSE 99
        END;

    RETURN dbo.PVA_QR_AnalysisListGroup(@pg);
END;
GO

CREATE FUNCTION dbo.PVA_QR_FeeProductGroup (@Pg NVARCHAR(200))
RETURNS NVARCHAR(100)
AS
BEGIN
    DECLARE @t NVARCHAR(200) = LTRIM(RTRIM(ISNULL(@Pg, N'')));
    IF @t IN (N'', N'NA', N'N/A')
        RETURN N'预研&其他';
    IF @t = N'成研' OR @t LIKE N'成研%'
        RETURN N'预研&其他';
    IF @t LIKE N'1.6T%' OR @t LIKE N'0.8T%' OR @t IN (N'1.6T', N'0.8T', N'1.6T/0.8T')
        RETURN N'1.6T&0.8T';
    IF @t LIKE N'800G%' OR @t LIKE N'AOC%'
        RETURN N'800G&AOC';
    IF @t LIKE N'400G%' OR @t LIKE N'200G%'
        RETURN N'400G&200G';
    IF @t LIKE N'预研%' OR @t LIKE N'其他%'
        RETURN N'预研&其他';
    RETURN N'预研&其他';
END;
GO

CREATE FUNCTION dbo.PVA_QR_ProjMergeMatch (@Token NVARCHAR(500), @Proj NVARCHAR(500))
RETURNS BIT
AS
BEGIN
    DECLARE @t NVARCHAR(500) = LTRIM(RTRIM(ISNULL(@Token, N'')));
    DECLARE @p NVARCHAR(500) = LTRIM(RTRIM(ISNULL(@Proj, N'')));
    IF @t = N'' OR @p = N''
        RETURN 0;
    IF @p = @t
        RETURN 1;
    IF UPPER(@p) = UPPER(@t)
        RETURN 1;
    IF REPLACE(@p, N'/TH', N'-TH') = REPLACE(@t, N'/TH', N'-TH')
        RETURN 1;
    DECLARE @tb NVARCHAR(500) = dbo.PVA_QR_ThMergeBase(@t);
    DECLARE @pb NVARCHAR(500) = dbo.PVA_QR_ThMergeBase(@p);
    IF @tb <> N'' AND @pb = @tb
        RETURN 1;
    IF @p = @tb + N'/TH' OR REPLACE(@p, N'/TH', N'-TH') = @tb + N'-TH'
        RETURN 1;
    IF @t = @pb + N'/TH' OR REPLACE(@t, N'/TH', N'-TH') = @pb + N'-TH'
        RETURN 1;
    IF @p = @tb OR @p = @tb + N'泰国' OR @t = @pb OR @t = @pb + N'泰国'
        RETURN 1;
    RETURN 0;
END;
GO
