-- BN_DemandSummary_Column：主键改为 (PeriodGroup, PeriodColNo)
-- 原因：PeriodColNo 是各产品组内的 Excel 列号；全局 PK(PeriodColNo) 拆月顺延时跨组撞键。
-- 本表无 UploadUser（列元数据全局一份），不适用「用户+列号」，用「产品组+列号」。
-- 可重复执行；建议在业务低峰执行。

IF OBJECT_ID(N'dbo.BN_DemandSummary_Column', N'U') IS NULL
BEGIN
    PRINT 'BN_DemandSummary_Column not found, skip.';
    RETURN;
END;

IF EXISTS (
    SELECT 1
    FROM sys.key_constraints k
    JOIN sys.index_columns ic ON k.parent_object_id = ic.object_id AND k.unique_index_id = ic.index_id
    JOIN sys.columns c ON c.object_id = ic.object_id AND c.column_id = ic.column_id
    WHERE k.parent_object_id = OBJECT_ID(N'dbo.BN_DemandSummary_Column')
      AND k.name = N'PK_BN_DemandSummary_Column'
      AND c.name = N'PeriodGroup'
      AND ic.key_ordinal = 1)
BEGIN
    PRINT 'PK already (PeriodGroup, PeriodColNo), skip.';
    RETURN;
END;

IF EXISTS (
    SELECT PeriodGroup, PeriodColNo, COUNT(*) AS cnt
    FROM dbo.BN_DemandSummary_Column
    GROUP BY PeriodGroup, PeriodColNo
    HAVING COUNT(*) > 1)
BEGIN
    RAISERROR(N'BN_DemandSummary_Column 存在 (PeriodGroup, PeriodColNo) 重复，请先清理后再改主键', 16, 1);
    RETURN;
END;

IF EXISTS (
    SELECT 1 FROM dbo.BN_DemandSummary_Column
    WHERE PeriodGroup IS NULL OR LTRIM(RTRIM(PeriodGroup)) = N'')
BEGIN
    RAISERROR(N'BN_DemandSummary_Column 存在 PeriodGroup 为空的行，请先补全后再改主键', 16, 1);
    RETURN;
END;

IF EXISTS (
    SELECT 1 FROM sys.key_constraints
    WHERE parent_object_id = OBJECT_ID(N'dbo.BN_DemandSummary_Column')
      AND name = N'PK_BN_DemandSummary_Column')
    ALTER TABLE dbo.BN_DemandSummary_Column DROP CONSTRAINT PK_BN_DemandSummary_Column;

IF EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N'dbo.BN_DemandSummary_Column')
      AND name = N'IX_BN_DemandSummary_Column_PeriodLabel')
    DROP INDEX IX_BN_DemandSummary_Column_PeriodLabel ON dbo.BN_DemandSummary_Column;

IF EXISTS (
    SELECT 1 FROM sys.columns
    WHERE object_id = OBJECT_ID(N'dbo.BN_DemandSummary_Column')
      AND name = N'PeriodGroup' AND is_nullable = 1)
    ALTER TABLE dbo.BN_DemandSummary_Column
        ALTER COLUMN PeriodGroup NVARCHAR(80) NOT NULL;

IF NOT EXISTS (
    SELECT 1 FROM sys.key_constraints
    WHERE parent_object_id = OBJECT_ID(N'dbo.BN_DemandSummary_Column')
      AND name = N'PK_BN_DemandSummary_Column')
    ALTER TABLE dbo.BN_DemandSummary_Column
        ADD CONSTRAINT PK_BN_DemandSummary_Column PRIMARY KEY CLUSTERED (PeriodGroup, PeriodColNo);

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE object_id = OBJECT_ID(N'dbo.BN_DemandSummary_Column')
      AND name = N'IX_BN_DemandSummary_Column_PeriodLabel')
    CREATE NONCLUSTERED INDEX IX_BN_DemandSummary_Column_PeriodLabel
        ON dbo.BN_DemandSummary_Column (PeriodLabel)
        INCLUDE (PeriodColNo, PeriodGroup, ColKind);

PRINT 'PK changed to (PeriodGroup, PeriodColNo).';
GO
