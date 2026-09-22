-- 需求汇总（RD SMT 总需求模版 · Sheet「需求汇总」）

-- 数量列与文本列均 NVARCHAR 原样入库。每次导入 TRUNCATE 后全量写入。目标库：ProjMTR



IF OBJECT_ID(N'dbo.BN_DemandSummary', N'U') IS NULL

BEGIN

    CREATE TABLE dbo.BN_DemandSummary

    (

        Id              BIGINT          IDENTITY(1,1) NOT NULL,

        AuxFormula      NVARCHAR(80)    NULL,

        ProjectListName NVARCHAR(300)   NULL,

        ProjectGroup    NVARCHAR(80)    NULL,

        MaterialType    NVARCHAR(80)    NULL,

        ModelName       NVARCHAR(300)   NULL,

        ProjectCode     NVARCHAR(80)    NULL,

        ProcessOrPcba   NVARCHAR(120)   NULL,

        PcbaEvbVer      NVARCHAR(80)    NULL,

        TopPn           NVARCHAR(80)    NULL,

        ParentPn        NVARCHAR(80)    NULL,

        BomMaterialNo   NVARCHAR(80)    NULL,

        VersionRev      NVARCHAR(40)    NULL,

        OwnerName       NVARCHAR(80)    NULL,

        PartType        NVARCHAR(120)   NULL,

        Description     NVARCHAR(500)   NULL,

        QtyBom          NVARCHAR(40)    NULL,

        ScrapRate       NVARCHAR(500)   NULL,

        Supplier        NVARCHAR(500)   NULL,

        Remark          NVARCHAR(500)   NULL,

        AltGroup        NVARCHAR(80)    NULL,

        Priority        NVARCHAR(40)    NULL,

        MaterialPhase   NVARCHAR(80)    NULL,

        AltGroupLargePriority NVARCHAR(40) NULL,

        AltGroupLarge   NVARCHAR(120)   NULL,

        DemandUsage     NVARCHAR(40)    NULL,

        Mc              NVARCHAR(80)    NULL,

        PeriodGroup     NVARCHAR(80)    NULL,

        PeriodLabel     NVARCHAR(80)    NULL,

        PeriodColNo     INT             NULL,

        QtyValue        NVARCHAR(40)    NULL,

        RowNo           INT             NOT NULL,

        UploadUser      NVARCHAR(80)    NOT NULL,

        UploadTime      DATETIME        NOT NULL CONSTRAINT DF_BN_DemandSummary_UploadTime DEFAULT (GETDATE()),

        CONSTRAINT PK_BN_DemandSummary PRIMARY KEY CLUSTERED (Id)

    );

    CREATE NONCLUSTERED INDEX IX_BN_DemandSummary_Bom_Period

        ON dbo.BN_DemandSummary (BomMaterialNo, PeriodGroup, PeriodColNo);

    CREATE NONCLUSTERED INDEX IX_BN_DemandSummary_Mc

        ON dbo.BN_DemandSummary (Mc) INCLUDE (BomMaterialNo, PeriodGroup, PeriodLabel);

END

GO



IF OBJECT_ID(N'dbo.BN_DemandSummary_Column', N'U') IS NULL

BEGIN

    CREATE TABLE dbo.BN_DemandSummary_Column

    (

        PeriodColNo   INT             NOT NULL,

        PeriodGroup   NVARCHAR(80)    NOT NULL,

        PeriodLabel   NVARCHAR(80)    NULL,

        ColKind       NVARCHAR(20)    NOT NULL,

        CONSTRAINT PK_BN_DemandSummary_Column PRIMARY KEY CLUSTERED (PeriodGroup, PeriodColNo)

    );

END

GO

-- 按 PeriodLabel 拆月 / 查删（主键仅为 PeriodColNo，需补 PeriodLabel 索引）
IF OBJECT_ID(N'dbo.BN_DemandSummary_Column', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_DemandSummary_Column_PeriodLabel' AND object_id = OBJECT_ID(N'dbo.BN_DemandSummary_Column'))
    CREATE NONCLUSTERED INDEX IX_BN_DemandSummary_Column_PeriodLabel
        ON dbo.BN_DemandSummary_Column (PeriodLabel) INCLUDE (PeriodColNo, PeriodGroup, ColKind);
IF OBJECT_ID(N'dbo.BN_DemandSummary', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_DemandSummary_PeriodLabel' AND object_id = OBJECT_ID(N'dbo.BN_DemandSummary'))
    CREATE NONCLUSTERED INDEX IX_BN_DemandSummary_PeriodLabel
        ON dbo.BN_DemandSummary (PeriodLabel)
        INCLUDE (RowNo, PeriodGroup, PeriodColNo, QtyValue, ModelName, BomMaterialNo, VersionRev, UploadUser, Mc);
GO

