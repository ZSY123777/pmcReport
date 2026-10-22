-- 2026 投产需求计划：Beta~Ramp 项目 / 良率 / 投产明细（填写）
-- VersionNo=周次(yyyyMMWn)；全量上传先 DELETE 该 VersionNo 再导入；PC 回导只 UPDATE 数量。
-- UploadTime 仅记录时间，浏览/导出/差异按 VersionNo，不按 UploadTime 筛批次。

SET QUOTED_IDENTIFIER ON;
GO

IF OBJECT_ID(N'dbo.PP_BetaRamp', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PP_BetaRamp
    (
        Id            BIGINT          IDENTITY(1,1) NOT NULL,
        VersionNo     NVARCHAR(20)    NOT NULL,
        UploadUser    NVARCHAR(80)    NOT NULL,
        UploadTime    DATETIME        NOT NULL CONSTRAINT DF_PP_BetaRamp_UploadTime DEFAULT (GETDATE()),
        ImportBatchId BIGINT          NOT NULL,
        ProjectType   NVARCHAR(80)    NOT NULL,
        RowNo         INT             NOT NULL,
        Item          NVARCHAR(40)    NOT NULL,
        ItemSort      TINYINT         NOT NULL,
        PC            NVARCHAR(80)    NULL,
        ProductFamily NVARCHAR(120)   NULL,
        PM            NVARCHAR(80)    NULL,
        ProjectName   NVARCHAR(300)   NULL,
        ProjectCode   NVARCHAR(80)    NULL,
        BatchQty      DECIMAL(18, 4)  NULL,
        LineType      NVARCHAR(80)    NULL,
        ProcessStage  NVARCHAR(80)    NULL,
        ProcessSub    NVARCHAR(80)    NULL,
        PeriodColNo   INT             NOT NULL,
        PeriodKind    NVARCHAR(20)    NOT NULL,
        PeriodLabel   NVARCHAR(80)    NULL,
        PeriodDate    DATE            NULL,
        QtyValue      DECIMAL(18, 4)  NULL,
        CONSTRAINT PK_PP_BetaRamp PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_PP_BetaRamp_User_Version
        ON dbo.PP_BetaRamp (UploadUser, VersionNo) INCLUDE (RowNo, PeriodColNo);
    CREATE NONCLUSTERED INDEX IX_PP_BetaRamp_Batch
        ON dbo.PP_BetaRamp (ImportBatchId);
    CREATE NONCLUSTERED INDEX IX_PP_BetaRamp_Type
        ON dbo.PP_BetaRamp (UploadUser, VersionNo, ProjectType) INCLUDE (RowNo);
    CREATE NONCLUSTERED INDEX IX_PP_BetaRamp_SheetRead
        ON dbo.PP_BetaRamp (UploadUser, VersionNo, UploadTime, ProjectType)
        INCLUDE (RowNo, Item, ItemSort, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType,
                 ProcessStage, ProcessSub, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, QtyValue);
END
GO

-- 已建表时补 ProjectType 列
IF OBJECT_ID(N'dbo.PP_BetaRamp', N'U') IS NOT NULL
   AND COL_LENGTH('dbo.PP_BetaRamp', 'ProjectType') IS NULL
BEGIN
    ALTER TABLE dbo.PP_BetaRamp ADD ProjectType NVARCHAR(80) NOT NULL CONSTRAINT DF_PP_BetaRamp_Type DEFAULT ('Beta~Ramp');
    CREATE NONCLUSTERED INDEX IX_PP_BetaRamp_Type
        ON dbo.PP_BetaRamp (UploadUser, VersionNo, ProjectType) INCLUDE (RowNo);
END
GO

IF OBJECT_ID(N'dbo.PP_BetaRamp', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PP_BetaRamp_SheetRead' AND object_id = OBJECT_ID(N'dbo.PP_BetaRamp'))
BEGIN
    CREATE NONCLUSTERED INDEX IX_PP_BetaRamp_SheetRead
        ON dbo.PP_BetaRamp (UploadUser, VersionNo, UploadTime, ProjectType)
        INCLUDE (RowNo, Item, ItemSort, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType,
                 ProcessStage, ProcessSub, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, QtyValue);
END
GO

IF OBJECT_ID(N'dbo.PP_Yield', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PP_Yield
    (
        Id            BIGINT          IDENTITY(1,1) NOT NULL,
        VersionNo     NVARCHAR(20)    NOT NULL,
        UploadUser    NVARCHAR(80)    NOT NULL,
        UploadTime    DATETIME        NOT NULL CONSTRAINT DF_PP_Yield_UploadTime DEFAULT (GETDATE()),
        ImportBatchId BIGINT          NOT NULL,
        RowNo         INT             NOT NULL,
        JoinColA      NVARCHAR(500)   NULL,
        JoinColB      NVARCHAR(500)   NULL,
        JoinColC      NVARCHAR(500)   NULL,
        JoinColD      NVARCHAR(500)   NULL,
        PC            NVARCHAR(80)    NULL,
        ProductFamily NVARCHAR(120)   NULL,
        PM            NVARCHAR(80)    NULL,
        ProjectName   NVARCHAR(300)   NULL,
        ProjectCode   NVARCHAR(80)    NULL,
        BatchQty      DECIMAL(18, 4)  NULL,
        LineType      NVARCHAR(80)    NULL,
        ProcessStage  NVARCHAR(80)    NULL,
        ProcessSub    NVARCHAR(80)    NULL,
        Item          NVARCHAR(40)    NOT NULL,
        PeriodColNo   INT             NOT NULL,
        PeriodKind    NVARCHAR(20)    NOT NULL,
        PeriodLabel   NVARCHAR(80)    NULL,
        PeriodDate    DATE            NULL,
        YieldValue    DECIMAL(18, 6)  NULL,
        CONSTRAINT PK_PP_Yield PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_PP_Yield_User_Version
        ON dbo.PP_Yield (UploadUser, VersionNo) INCLUDE (RowNo, PeriodColNo);
    CREATE NONCLUSTERED INDEX IX_PP_Yield_SheetRead
        ON dbo.PP_Yield (UploadUser, VersionNo, UploadTime)
        INCLUDE (RowNo, Item, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, ProcessStage,
                 ProcessSub, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, YieldValue);
    CREATE NONCLUSTERED INDEX IX_PP_Yield_Batch
        ON dbo.PP_Yield (ImportBatchId);
END
GO

-- 已建表：补 Sheet 浏览索引（UploadTime 在键上，避免 MAX 子查询扫全表）
IF OBJECT_ID(N'dbo.PP_Yield', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PP_Yield_SheetRead' AND object_id = OBJECT_ID(N'dbo.PP_Yield'))
BEGIN
    CREATE NONCLUSTERED INDEX IX_PP_Yield_SheetRead
        ON dbo.PP_Yield (UploadUser, VersionNo, UploadTime)
        INCLUDE (RowNo, Item, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, ProcessStage,
                 ProcessSub, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, YieldValue);
END
GO

IF OBJECT_ID(N'dbo.PP_ProdDetail', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PP_ProdDetail
    (
        Id            BIGINT          IDENTITY(1,1) NOT NULL,
        VersionNo     NVARCHAR(20)    NOT NULL,
        UploadUser    NVARCHAR(80)    NOT NULL,
        UploadTime    DATETIME        NOT NULL CONSTRAINT DF_PP_ProdDetail_UploadTime DEFAULT (GETDATE()),
        ImportBatchId BIGINT          NOT NULL,
        RowNo         INT             NOT NULL,
        JoinColA      NVARCHAR(500)   NULL,
        JoinColB      NVARCHAR(500)   NULL,
        JoinColC      NVARCHAR(500)   NULL,
        JoinColD      NVARCHAR(500)   NULL,
        PC            NVARCHAR(80)    NULL,
        ProductFamily NVARCHAR(120)   NULL,
        PM            NVARCHAR(80)    NULL,
        ProjectName   NVARCHAR(300)   NULL,
        ProjectCode   NVARCHAR(80)    NULL,
        BatchQty      DECIMAL(18, 4)  NULL,
        LineType      NVARCHAR(80)    NULL,
        ProcessStage  NVARCHAR(80)    NULL,
        ProcessSub    NVARCHAR(80)    NULL,
        PriorityLevel NVARCHAR(40)    NULL,
        Item          NVARCHAR(40)    NOT NULL,
        PeriodColNo   INT             NOT NULL,
        PeriodKind    NVARCHAR(20)    NOT NULL,
        PeriodLabel   NVARCHAR(80)    NULL,
        PeriodDate    DATE            NULL,
        QtyValue      DECIMAL(18, 4)  NULL,
        CONSTRAINT PK_PP_ProdDetail PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_PP_ProdDetail_User_Version
        ON dbo.PP_ProdDetail (UploadUser, VersionNo) INCLUDE (RowNo, PeriodColNo);
    CREATE NONCLUSTERED INDEX IX_PP_ProdDetail_Batch
        ON dbo.PP_ProdDetail (ImportBatchId);
    CREATE NONCLUSTERED INDEX IX_PP_ProdDetail_SheetRead
        ON dbo.PP_ProdDetail (UploadUser, VersionNo, UploadTime)
        INCLUDE (RowNo, Item, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, ProcessStage,
                 ProcessSub, PriorityLevel, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, QtyValue);
END
GO

IF OBJECT_ID(N'dbo.PP_ProdDetail', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PP_ProdDetail_SheetRead' AND object_id = OBJECT_ID(N'dbo.PP_ProdDetail'))
BEGIN
    CREATE NONCLUSTERED INDEX IX_PP_ProdDetail_SheetRead
        ON dbo.PP_ProdDetail (UploadUser, VersionNo, UploadTime)
        INCLUDE (RowNo, Item, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, ProcessStage,
                 ProcessSub, PriorityLevel, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, QtyValue);
END
GO

IF OBJECT_ID(N'dbo.PP_Yield', N'U') IS NOT NULL AND COL_LENGTH('dbo.PP_Yield', 'SubmitBy') IS NULL
BEGIN
    ALTER TABLE dbo.PP_Yield ADD SubmitBy NVARCHAR(80) NULL, SubmitTime DATETIME NULL;
END
GO

IF OBJECT_ID(N'dbo.PP_ProdDetail', N'U') IS NOT NULL AND COL_LENGTH('dbo.PP_ProdDetail', 'SubmitBy') IS NULL
BEGIN
    ALTER TABLE dbo.PP_ProdDetail ADD SubmitBy NVARCHAR(80) NULL, SubmitTime DATETIME NULL;
END
GO

IF OBJECT_ID(N'dbo.PP_ProdDetail', N'U') IS NOT NULL AND COL_LENGTH('dbo.PP_ProdDetail', 'NoteText') IS NULL
BEGIN
    ALTER TABLE dbo.PP_ProdDetail ADD NoteText NVARCHAR(500) NULL;
END
GO

IF OBJECT_ID(N'dbo.PP_ProdDetailNote', N'U') IS NOT NULL
BEGIN
    DROP TABLE dbo.PP_ProdDetailNote;
END
GO

-- 厂区 BatchQty：文字（如 1000、1000-XJY）。改类型前先卸掉 INCLUDE 了该列的索引。
IF OBJECT_ID(N'dbo.PP_ProdDetail', N'U') IS NOT NULL
   AND EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types t ON c.user_type_id = t.user_type_id
               WHERE c.object_id = OBJECT_ID(N'dbo.PP_ProdDetail') AND c.name = N'BatchQty' AND t.name = N'decimal')
BEGIN
    IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PP_ProdDetail_SheetRead' AND object_id = OBJECT_ID(N'dbo.PP_ProdDetail'))
        DROP INDEX IX_PP_ProdDetail_SheetRead ON dbo.PP_ProdDetail;
    ALTER TABLE dbo.PP_ProdDetail ALTER COLUMN BatchQty NVARCHAR(40) NULL;
    CREATE NONCLUSTERED INDEX IX_PP_ProdDetail_SheetRead
        ON dbo.PP_ProdDetail (UploadUser, VersionNo, UploadTime)
        INCLUDE (RowNo, Item, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, ProcessStage,
                 ProcessSub, PriorityLevel, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, QtyValue);
END
GO
IF OBJECT_ID(N'dbo.PP_Yield', N'U') IS NOT NULL
   AND EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types t ON c.user_type_id = t.user_type_id
               WHERE c.object_id = OBJECT_ID(N'dbo.PP_Yield') AND c.name = N'BatchQty' AND t.name = N'decimal')
BEGIN
    IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PP_Yield_SheetRead' AND object_id = OBJECT_ID(N'dbo.PP_Yield'))
        DROP INDEX IX_PP_Yield_SheetRead ON dbo.PP_Yield;
    ALTER TABLE dbo.PP_Yield ALTER COLUMN BatchQty NVARCHAR(40) NULL;
    CREATE NONCLUSTERED INDEX IX_PP_Yield_SheetRead
        ON dbo.PP_Yield (UploadUser, VersionNo, UploadTime)
        INCLUDE (RowNo, Item, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, ProcessStage,
                 ProcessSub, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, YieldValue);
END
GO
IF OBJECT_ID(N'dbo.PP_BetaRamp', N'U') IS NOT NULL
   AND EXISTS (SELECT 1 FROM sys.columns c JOIN sys.types t ON c.user_type_id = t.user_type_id
               WHERE c.object_id = OBJECT_ID(N'dbo.PP_BetaRamp') AND c.name = N'BatchQty' AND t.name = N'decimal')
BEGIN
    IF EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PP_BetaRamp_SheetRead' AND object_id = OBJECT_ID(N'dbo.PP_BetaRamp'))
        DROP INDEX IX_PP_BetaRamp_SheetRead ON dbo.PP_BetaRamp;
    ALTER TABLE dbo.PP_BetaRamp ALTER COLUMN BatchQty NVARCHAR(40) NULL;
    CREATE NONCLUSTERED INDEX IX_PP_BetaRamp_SheetRead
        ON dbo.PP_BetaRamp (UploadUser, VersionNo, UploadTime, ProjectType)
        INCLUDE (RowNo, Item, ItemSort, PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType,
                 ProcessStage, ProcessSub, PeriodColNo, PeriodKind, PeriodLabel, PeriodDate, QtyValue);
END
GO
