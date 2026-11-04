/*==============================================================================
  PVA_QuarterlyReportSummary — Y26 季度报告（六页 PPT 拆行入库）

  列尽量少，靠「页眉 + 二级 Title」区分块与行：
    VersionNo   YYYYMM（例 202609），有索引
    PageTitle   页眉（与 PPT 每页标题一致，如 研发费用-财务）
    Title       二级标题（块名或指标名，如 2026年度预算、总预算、金额-库存）
    ValueText   值（数字、比例、文案均可）
    Reason      原因（可空）
    ProjectName 项目名称（明细行，可空）
    ProductGroup 产品组（财务页四组等，可空）

  约定：同页多行按 SortNo 排序；块与块之间可用 Title=块名 且 ValueText 为空 作分隔行（可选）。

  Target: ProjMTR
==============================================================================*/

IF OBJECT_ID(N'dbo.PVA_QuarterlyReportSummary', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PVA_QuarterlyReportSummary
    (
        Id          BIGINT          IDENTITY(1,1) NOT NULL
            CONSTRAINT PK_PVA_QuarterlyReportSummary PRIMARY KEY,
        VersionNo   CHAR(6)         NOT NULL,
        PageTitle   NVARCHAR(200)   NOT NULL,
        Title       NVARCHAR(500)   NOT NULL,
    ValueText   NVARCHAR(1000)  NULL,
    ValueAmt    DECIMAL(18,4)   NULL,
    Reason      NVARCHAR(2000)  NULL,
        ProjectName NVARCHAR(500)   NULL,
        ProductGroup NVARCHAR(200)  NULL,
        SortNo      INT             NOT NULL CONSTRAINT DF_PVA_QR_Summary_SortNo DEFAULT (0),
        UploadTime  DATETIME        NOT NULL CONSTRAINT DF_PVA_QR_Summary_UploadTime DEFAULT (GETDATE())
    );
END
GO

/* 从旧结构（ProjectName / ValueAmt 等）迁到 PageTitle + Title + ValueText */
IF OBJECT_ID(N'dbo.PVA_QuarterlyReportSummary', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH(N'dbo.PVA_QuarterlyReportSummary', N'PageTitle') IS NULL
       AND COL_LENGTH(N'dbo.PVA_QuarterlyReportSummary', N'Title') IS NOT NULL
    BEGIN
        ALTER TABLE dbo.PVA_QuarterlyReportSummary ADD
            PageTitle NVARCHAR(200) NULL,
            ValueText NVARCHAR(1000) NULL;
        UPDATE dbo.PVA_QuarterlyReportSummary SET
            PageTitle = ISNULL(PageTitle, Title),
            Title = ISNULL(ProjectName, Title),
            ValueText = CASE
                WHEN ValueText IS NOT NULL THEN ValueText
                WHEN ValueAmt IS NOT NULL THEN CONVERT(NVARCHAR(50), ValueAmt)
                ELSE NULL END
        WHERE PageTitle IS NULL;
        ALTER TABLE dbo.PVA_QuarterlyReportSummary ALTER COLUMN PageTitle NVARCHAR(200) NOT NULL;
        IF COL_LENGTH(N'dbo.PVA_QuarterlyReportSummary', N'ProjectName') IS NOT NULL
            ALTER TABLE dbo.PVA_QuarterlyReportSummary DROP COLUMN ProjectName;
        IF COL_LENGTH(N'dbo.PVA_QuarterlyReportSummary', N'ValueAmt') IS NOT NULL
            ALTER TABLE dbo.PVA_QuarterlyReportSummary DROP COLUMN ValueAmt;
    END

    IF COL_LENGTH(N'dbo.PVA_QuarterlyReportSummary', N'SlideKey') IS NOT NULL
    BEGIN
        ALTER TABLE dbo.PVA_QuarterlyReportSummary DROP COLUMN SlideKey;
    END
    IF COL_LENGTH(N'dbo.PVA_QuarterlyReportSummary', N'BlockTitle') IS NOT NULL
        ALTER TABLE dbo.PVA_QuarterlyReportSummary DROP COLUMN BlockTitle;
    IF COL_LENGTH(N'dbo.PVA_QuarterlyReportSummary', N'RowKind') IS NOT NULL
        ALTER TABLE dbo.PVA_QuarterlyReportSummary DROP COLUMN RowKind;
    IF COL_LENGTH(N'dbo.PVA_QuarterlyReportSummary', N'MetricKey') IS NOT NULL
        ALTER TABLE dbo.PVA_QuarterlyReportSummary DROP COLUMN MetricKey;
    IF COL_LENGTH(N'dbo.PVA_QuarterlyReportSummary', N'ValueAmt2') IS NOT NULL
        ALTER TABLE dbo.PVA_QuarterlyReportSummary DROP COLUMN ValueAmt2;
    IF COL_LENGTH(N'dbo.PVA_QuarterlyReportSummary', N'ValueAmt3') IS NOT NULL
        ALTER TABLE dbo.PVA_QuarterlyReportSummary DROP COLUMN ValueAmt3;

    IF COL_LENGTH(N'dbo.PVA_QuarterlyReportSummary', N'ProjectName') IS NULL
        ALTER TABLE dbo.PVA_QuarterlyReportSummary ADD ProjectName NVARCHAR(500) NULL;
    IF COL_LENGTH(N'dbo.PVA_QuarterlyReportSummary', N'ProductGroup') IS NULL
        ALTER TABLE dbo.PVA_QuarterlyReportSummary ADD ProductGroup NVARCHAR(200) NULL;
    IF COL_LENGTH(N'dbo.PVA_QuarterlyReportSummary', N'ValueAmt') IS NULL
        ALTER TABLE dbo.PVA_QuarterlyReportSummary ADD ValueAmt DECIMAL(18,4) NULL;
END
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_PVA_QuarterlyReportSummary_VersionNo'
      AND object_id = OBJECT_ID(N'dbo.PVA_QuarterlyReportSummary')
)
    CREATE NONCLUSTERED INDEX IX_PVA_QuarterlyReportSummary_VersionNo
        ON dbo.PVA_QuarterlyReportSummary (VersionNo, SortNo, Id);
GO
