SET NOCOUNT ON;
DECLARE @v nvarchar(20) = '202611W3';

PRINT '=== 良率样例（光学，最近日期）===';
SELECT TOP 10 ProjectName, ProjectCode, ProcessStage, PeriodDate, YieldValue
FROM dbo.PP_Yield
WHERE VersionNo=@v AND PeriodKind='WEEK' AND ProcessStage LIKE N'%ѧ%'
ORDER BY PeriodDate DESC;

PRINT '=== 良率有值行数 vs 总行数 ===';
SELECT COUNT(*) AS total_week_cells, COUNT(YieldValue) AS with_yield
FROM dbo.PP_Yield
WHERE VersionNo=@v AND PeriodKind='WEEK';

PRINT '=== 明细 Plan Input 有值的项目（最近周）===';
SELECT TOP 10 d.ProjectName, d.ProjectCode, d.ProcessStage, d.PeriodDate, d.QtyValue
FROM dbo.PP_ProdDetail d
WHERE d.VersionNo=@v AND d.PeriodKind='WEEK' AND d.Item=N'Plan Input'
  AND d.PeriodDate >= '2026-11-15'
ORDER BY d.PeriodDate DESC;

PRINT '=== 该项目在良率表是否有同一日期数据 ===';
SELECT COUNT(*) AS yield_match
FROM dbo.PP_Yield y
WHERE y.VersionNo=@v AND y.PeriodKind='WEEK' AND y.PeriodDate >= '2026-11-15'
  AND y.YieldValue IS NOT NULL;
