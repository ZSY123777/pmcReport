-- 【一次性历史清理】修复 sqlcmd 手测误删反引号导致的脏数据（4/14/7 等）
-- 正常拆月走 BN_SplitMonthForUser，库内直接生成周标签，不需要本脚本
-- 可重复执行（已有反引号则跳过）

CREATE OR ALTER FUNCTION dbo.BN_RepairWeekRangeLabel(@label NVARCHAR(80))
RETURNS NVARCHAR(80)
AS
BEGIN
    IF @label IS NULL OR LTRIM(RTRIM(@label)) = N''
        RETURN @label;

    IF CHARINDEX(NCHAR(96), @label) > 0
       OR CHARINDEX(N'~', @label) > 0
       OR CHARINDEX(N'～', @label) > 0
        RETURN @label;

    DECLARE @slash1 INT = CHARINDEX(N'/', @label);
    IF @slash1 <= 1
        RETURN @label;

    DECLARE @month NVARCHAR(10) = LEFT(@label, @slash1 - 1);
    IF TRY_CAST(@month AS INT) IS NULL
        RETURN @label;

    DECLARE @rest NVARCHAR(80) = SUBSTRING(@label, @slash1 + 1, 80);
    DECLARE @slash2 INT = CHARINDEX(N'/', @rest);
    IF @slash2 <= 0
        RETURN @label;

    DECLARE @monthPos INT = CHARINDEX(@month, @rest);
    IF @monthPos <= 1
        RETURN @label;

    DECLARE @dayStart NVARCHAR(10) = LEFT(@rest, @monthPos - 1);
    DECLARE @dayEnd NVARCHAR(80) = SUBSTRING(@rest, @monthPos + LEN(@month) + 1, 80);

    IF @dayStart = N'' OR @dayEnd = N'' OR TRY_CAST(@dayStart AS INT) IS NULL OR TRY_CAST(@dayEnd AS INT) IS NULL
        RETURN @label;

    RETURN @month + N'/' + @dayStart + NCHAR(96) + @month + N'/' + @dayEnd;
END;
GO

DECLARE @fixed INT = 0;

UPDATE dbo.BN_ProdPlan
SET PeriodLabel = dbo.BN_RepairWeekRangeLabel(PeriodLabel)
WHERE PeriodLabel <> dbo.BN_RepairWeekRangeLabel(PeriodLabel);
SET @fixed = @fixed + @@ROWCOUNT;

UPDATE dbo.BN_RdDemand
SET PeriodLabel = dbo.BN_RepairWeekRangeLabel(PeriodLabel)
WHERE PeriodLabel <> dbo.BN_RepairWeekRangeLabel(PeriodLabel);
SET @fixed = @fixed + @@ROWCOUNT;

UPDATE dbo.BN_ArrivalPlan
SET PeriodLabel = dbo.BN_RepairWeekRangeLabel(PeriodLabel)
WHERE PeriodLabel <> dbo.BN_RepairWeekRangeLabel(PeriodLabel);
SET @fixed = @fixed + @@ROWCOUNT;

UPDATE dbo.BN_DemandSummary_Column
SET PeriodLabel = dbo.BN_RepairWeekRangeLabel(PeriodLabel)
WHERE PeriodLabel <> dbo.BN_RepairWeekRangeLabel(PeriodLabel);
SET @fixed = @fixed + @@ROWCOUNT;

UPDATE dbo.BN_DemandSummary
SET PeriodLabel = dbo.BN_RepairWeekRangeLabel(PeriodLabel)
WHERE PeriodLabel <> dbo.BN_RepairWeekRangeLabel(PeriodLabel);
SET @fixed = @fixed + @@ROWCOUNT;

IF OBJECT_ID(N'dbo.BN_PeriodSplitMeta', N'U') IS NOT NULL
BEGIN
    UPDATE dbo.BN_PeriodSplitMeta
    SET Week1Label = dbo.BN_RepairWeekRangeLabel(Week1Label),
        Week2Label = dbo.BN_RepairWeekRangeLabel(Week2Label),
        Week3Label = dbo.BN_RepairWeekRangeLabel(Week3Label),
        Week4Label = dbo.BN_RepairWeekRangeLabel(Week4Label)
    WHERE Week1Label <> dbo.BN_RepairWeekRangeLabel(Week1Label)
       OR Week2Label <> dbo.BN_RepairWeekRangeLabel(Week2Label)
       OR Week3Label <> dbo.BN_RepairWeekRangeLabel(Week3Label)
       OR Week4Label <> dbo.BN_RepairWeekRangeLabel(Week4Label);
    SET @fixed = @fixed + @@ROWCOUNT;
END;

PRINT CONCAT('BN_RepairWeekRangeLabels fixed rows: ', @fixed);
GO
