-- ============================================================
-- RD瓶颈（汇总）在线共享表
--   BN_BottleneckSheet        表定义（一次建，支持多张表）
--   BN_BottleneckSheetCell    单元格数据（含公式原文）
--   BN_BottleneckSheetStyle   单元格样式（所有人共享）
--   BN_BottleneckSheetFold    时间列折叠状态（所有人共享）
--   BN_BottleneckProcurement  登录人 -> 采购名 映射（采购只看自己的行）
--   BN_BottleneckSheetLog     操作日志
-- 全部语句幂等，可重复执行。
-- ============================================================

IF OBJECT_ID(N'dbo.BN_BottleneckSheet', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_BottleneckSheet
    (
        Id              INT             IDENTITY(1,1) NOT NULL,
        SheetKey        NVARCHAR(100)   NOT NULL,
        SheetName       NVARCHAR(200)   NOT NULL,
        HeaderRow       INT             NOT NULL CONSTRAINT DF_BN_BnSheet_HeaderRow DEFAULT (8),
        DataStartRow    INT             NOT NULL CONSTRAINT DF_BN_BnSheet_DataStartRow DEFAULT (9),
        FixedColCount   INT             NOT NULL CONSTRAINT DF_BN_BnSheet_FixedColCount DEFAULT (20),
        FrozenPane      NVARCHAR(30)    NULL,
        ColumnDefJson   NVARCHAR(MAX)   NULL,
        PeriodColJson   NVARCHAR(MAX)   NULL,
        OwnerColKey     NVARCHAR(10)    NOT NULL CONSTRAINT DF_BN_BnSheet_OwnerColKey DEFAULT ('C'),
        DataVersion     INT             NOT NULL CONSTRAINT DF_BN_BnSheet_DataVersion DEFAULT (1),
        UpdatedBy       NVARCHAR(80)    NULL,
        UpdatedAt       DATETIME        NOT NULL CONSTRAINT DF_BN_BnSheet_UpdatedAt DEFAULT (GETDATE()),
        CreatedAt       DATETIME        NOT NULL CONSTRAINT DF_BN_BnSheet_CreatedAt DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_BottleneckSheet PRIMARY KEY CLUSTERED (Id),
        CONSTRAINT UQ_BN_BottleneckSheet_Key UNIQUE (SheetKey)
    );
END
GO

IF OBJECT_ID(N'dbo.BN_BottleneckSheetCell', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_BottleneckSheetCell
    (
        Id          BIGINT          IDENTITY(1,1) NOT NULL,
        SheetKey    NVARCHAR(100)   NOT NULL,
        RowNo       INT             NOT NULL,
        ColKey      NVARCHAR(10)    NOT NULL,
        RawValue    NVARCHAR(MAX)   NULL,
        Formula     NVARCHAR(MAX)   NULL,
        NumValue    DECIMAL(38,8)   NULL,
        UpdatedBy   NVARCHAR(80)    NULL,
        UpdatedAt   DATETIME        NOT NULL CONSTRAINT DF_BN_BnCell_UpdatedAt DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_BottleneckSheetCell PRIMARY KEY CLUSTERED (Id),
        CONSTRAINT UQ_BN_BnCell UNIQUE (SheetKey, RowNo, ColKey)
    );
    CREATE NONCLUSTERED INDEX IX_BN_BnCell_Sheet_Row
        ON dbo.BN_BottleneckSheetCell (SheetKey, RowNo) INCLUDE (ColKey);
END
GO

IF OBJECT_ID(N'dbo.BN_BottleneckSheetStyle', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_BottleneckSheetStyle
    (
        Id          BIGINT          IDENTITY(1,1) NOT NULL,
        SheetKey    NVARCHAR(100)   NOT NULL,
        RowNo       INT             NOT NULL,
        ColKey      NVARCHAR(10)    NOT NULL,
        BgColor     NVARCHAR(20)    NULL,
        FontColor   NVARCHAR(20)    NULL,
        FontSize    DECIMAL(5,1)    NULL,
        FontWeight  NVARCHAR(10)    NULL,
        FontStyle   NVARCHAR(10)    NULL,
        TextAlign   NVARCHAR(10)    NULL,
        UpdatedBy   NVARCHAR(80)    NULL,
        UpdatedAt   DATETIME        NOT NULL CONSTRAINT DF_BN_BnStyle_UpdatedAt DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_BottleneckSheetStyle PRIMARY KEY CLUSTERED (Id),
        CONSTRAINT UQ_BN_BnStyle UNIQUE (SheetKey, RowNo, ColKey)
    );
    CREATE NONCLUSTERED INDEX IX_BN_BnStyle_Sheet
        ON dbo.BN_BottleneckSheetStyle (SheetKey, UpdatedAt DESC);
END
GO

IF OBJECT_ID(N'dbo.BN_BottleneckSheetFold', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_BottleneckSheetFold
    (
        Id          INT             IDENTITY(1,1) NOT NULL,
        SheetKey    NVARCHAR(100)   NOT NULL,
        FoldJson    NVARCHAR(MAX)   NOT NULL,
        UpdatedBy   NVARCHAR(80)    NULL,
        UpdatedAt   DATETIME        NOT NULL CONSTRAINT DF_BN_BnFold_UpdatedAt DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_BottleneckSheetFold PRIMARY KEY CLUSTERED (Id),
        CONSTRAINT UQ_BN_BnFold_Key UNIQUE (SheetKey)
    );
END
GO

IF OBJECT_ID(N'dbo.BN_BottleneckProcurement', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_BottleneckProcurement
    (
        Id          INT             IDENTITY(1,1) NOT NULL,
        SheetKey    NVARCHAR(100)   NOT NULL,
        ProcName    NVARCHAR(80)    NOT NULL,
        LoginName   NVARCHAR(80)    NOT NULL,
        CreatedBy   NVARCHAR(80)    NULL,
        CreatedAt   DATETIME        NOT NULL CONSTRAINT DF_BN_BnProc_CreatedAt DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_BottleneckProcurement PRIMARY KEY CLUSTERED (Id),
        CONSTRAINT UQ_BN_BnProc UNIQUE (SheetKey, ProcName, LoginName)
    );
    CREATE NONCLUSTERED INDEX IX_BN_BnProc_Login
        ON dbo.BN_BottleneckProcurement (SheetKey, LoginName);
END
GO

IF OBJECT_ID(N'dbo.BN_BottleneckSheetLog', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_BottleneckSheetLog
    (
        Id          BIGINT          IDENTITY(1,1) NOT NULL,
        SheetKey    NVARCHAR(100)   NOT NULL,
        RowNo       INT             NULL,
        ColKey      NVARCHAR(10)    NULL,
        Action      NVARCHAR(30)    NOT NULL,
        Detail      NVARCHAR(MAX)   NULL,
        Operator    NVARCHAR(80)    NULL,
        CreatedAt   DATETIME        NOT NULL CONSTRAINT DF_BN_BnLog_CreatedAt DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_BottleneckSheetLog PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_BN_BnLog_Sheet_Time
        ON dbo.BN_BottleneckSheetLog (SheetKey, CreatedAt DESC);
END
GO

PRINT 'BN_BottleneckSheet schema ready.';
GO