/*==============================================================================
  dbo.PVA_QuarterlyFeePgRule -- project dist TOP rules (ProjMTR, run whole file)

  Columns: BudgetYear, BucketLabel, TopSort(1-5), ProjectSummary, ProjectMerge
==============================================================================*/

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PVA_QuarterlyFeePgRule
    (
        Id             BIGINT         IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_PVA_QuarterlyFeePgRule PRIMARY KEY,
        BudgetYear     INT            NOT NULL,
        BucketLabel    NVARCHAR(100)  NOT NULL,
        TopSort        INT            NOT NULL,
        ProjectSummary NVARCHAR(500)  NOT NULL,
        ProjectMerge   NVARCHAR(4000) NOT NULL CONSTRAINT DF_PVA_QR_FeePg_Merge DEFAULT (N''),
        Remark         NVARCHAR(500)  NULL,
        UpdateTime     DATETIME       NOT NULL CONSTRAINT DF_PVA_QR_FeePg_Upd DEFAULT (GETDATE()),
        CONSTRAINT CK_PVA_QR_FeePg_TopSort CHECK (TopSort BETWEEN 1 AND 5)
    );
END
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'TopSort') IS NULL
    ALTER TABLE dbo.PVA_QuarterlyFeePgRule ADD TopSort INT NULL;
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'ProjectSummary') IS NULL
    ALTER TABLE dbo.PVA_QuarterlyFeePgRule ADD ProjectSummary NVARCHAR(500) NULL;
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'ProjectMerge') IS NULL
    ALTER TABLE dbo.PVA_QuarterlyFeePgRule ADD ProjectMerge NVARCHAR(4000) NULL;
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'ProjectMerge') IS NOT NULL
    UPDATE dbo.PVA_QuarterlyFeePgRule SET ProjectMerge = N'' WHERE ProjectMerge IS NULL;
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeeProjTopRule', N'U') IS NOT NULL
   AND OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'TopSort') IS NOT NULL
BEGIN
    EXEC(N'
        INSERT INTO dbo.PVA_QuarterlyFeePgRule (BudgetYear, BucketLabel, TopSort, ProjectSummary, ProjectMerge, Remark)
        SELECT t.BudgetYear, t.BucketLabel, t.TopSort, t.ProjectSummary, ISNULL(t.ProjectMerge, N''''), t.Remark
        FROM dbo.PVA_QuarterlyFeeProjTopRule AS t
        WHERE NOT EXISTS (
            SELECT 1 FROM dbo.PVA_QuarterlyFeePgRule AS r
            WHERE r.BudgetYear = t.BudgetYear AND r.BucketLabel = t.BucketLabel
              AND r.TopSort = t.TopSort AND r.ProjectSummary = t.ProjectSummary)');
    DROP TABLE dbo.PVA_QuarterlyFeeProjTopRule;
END
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'PrefixList') IS NOT NULL
BEGIN
    EXEC(N'
        DELETE FROM dbo.PVA_QuarterlyFeePgRule
        WHERE ProjectSummary IS NULL OR LTRIM(RTRIM(ISNULL(ProjectSummary, N''''))) = N''''');
END
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'PrefixList') IS NOT NULL
BEGIN
    DECLARE @dropDef NVARCHAR(500);
    DECLARE @defName NVARCHAR(128);
    DECLARE c CURSOR LOCAL FAST_FORWARD FOR
        SELECT name FROM sys.default_constraints
        WHERE parent_object_id = OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule')
          AND name IN (N'DF_PVA_QR_FeePg_Prefix', N'DF_PVA_QR_FeePg_Catch', N'DF_PVA_QR_FeePg_Sort');
    OPEN c;
    FETCH NEXT FROM c INTO @defName;
    WHILE @@FETCH_STATUS = 0
    BEGIN
        SET @dropDef = N'ALTER TABLE dbo.PVA_QuarterlyFeePgRule DROP CONSTRAINT ' + QUOTENAME(@defName);
        EXEC sys.sp_executesql @dropDef;
        FETCH NEXT FROM c INTO @defName;
    END
    CLOSE c;
    DEALLOCATE c;
END
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'PrefixList') IS NOT NULL
    ALTER TABLE dbo.PVA_QuarterlyFeePgRule DROP COLUMN PrefixList;
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'IsCatchAll') IS NOT NULL
    ALTER TABLE dbo.PVA_QuarterlyFeePgRule DROP COLUMN IsCatchAll;
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'SortOrder') IS NOT NULL
    ALTER TABLE dbo.PVA_QuarterlyFeePgRule DROP COLUMN SortOrder;
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'TopSort') IS NOT NULL
    UPDATE dbo.PVA_QuarterlyFeePgRule SET TopSort = 1 WHERE TopSort IS NULL;
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'TopSort') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM dbo.PVA_QuarterlyFeePgRule WHERE TopSort IS NULL)
    ALTER TABLE dbo.PVA_QuarterlyFeePgRule ALTER COLUMN TopSort INT NOT NULL;
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'ProjectSummary') IS NOT NULL
   AND NOT EXISTS (
       SELECT 1 FROM dbo.PVA_QuarterlyFeePgRule
       WHERE ProjectSummary IS NULL OR LTRIM(RTRIM(ProjectSummary)) = N'')
    ALTER TABLE dbo.PVA_QuarterlyFeePgRule ALTER COLUMN ProjectSummary NVARCHAR(500) NOT NULL;
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'ProjectMerge') IS NOT NULL
    UPDATE dbo.PVA_QuarterlyFeePgRule SET ProjectMerge = N'' WHERE ProjectMerge IS NULL;
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'TopSort') IS NOT NULL
   AND EXISTS (
       SELECT 1 FROM sys.check_constraints
       WHERE parent_object_id = OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule')
         AND name = N'CK_PVA_QR_FeePg_TopSort')
    ALTER TABLE dbo.PVA_QuarterlyFeePgRule DROP CONSTRAINT CK_PVA_QR_FeePg_TopSort;
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'TopSort') IS NOT NULL
   AND NOT EXISTS (
       SELECT 1 FROM sys.check_constraints
       WHERE parent_object_id = OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule')
         AND name = N'CK_PVA_QR_FeePg_TopSort')
    ALTER TABLE dbo.PVA_QuarterlyFeePgRule
        ADD CONSTRAINT CK_PVA_QR_FeePg_TopSort CHECK (TopSort BETWEEN 1 AND 5);
GO

IF EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_PVA_QuarterlyFeePgRule_YearOrder'
      AND object_id = OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule'))
    DROP INDEX IX_PVA_QuarterlyFeePgRule_YearOrder ON dbo.PVA_QuarterlyFeePgRule;
GO

IF OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule', N'U') IS NOT NULL
   AND COL_LENGTH(N'dbo.PVA_QuarterlyFeePgRule', N'TopSort') IS NOT NULL
   AND NOT EXISTS (
       SELECT 1 FROM sys.indexes
       WHERE name = N'IX_PVA_QuarterlyFeePgRule_YearBucket'
         AND object_id = OBJECT_ID(N'dbo.PVA_QuarterlyFeePgRule'))
    CREATE NONCLUSTERED INDEX IX_PVA_QuarterlyFeePgRule_YearBucket
        ON dbo.PVA_QuarterlyFeePgRule (BudgetYear, BucketLabel, TopSort, Id);
GO

PRINT N'OK: PVA_QuarterlyFeePgRule';
GO
