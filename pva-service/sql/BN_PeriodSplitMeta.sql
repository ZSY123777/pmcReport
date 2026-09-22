-- 拆月成周：记录用户已拆月份及四周标签（导出高亮用）
IF OBJECT_ID(N'dbo.BN_PeriodSplitMeta', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.BN_PeriodSplitMeta
    (
        UploadUser      NVARCHAR(80)   NOT NULL,
        SourceMonth     NVARCHAR(80)   NOT NULL,
        Week1Label      NVARCHAR(80)   NOT NULL,
        Week2Label      NVARCHAR(80)   NOT NULL,
        Week3Label      NVARCHAR(80)   NOT NULL,
        Week4Label      NVARCHAR(80)   NOT NULL,
        SplitTime       DATETIME       NOT NULL CONSTRAINT DF_BN_PeriodSplitMeta_SplitTime DEFAULT (GETDATE()),
        CONSTRAINT PK_BN_PeriodSplitMeta PRIMARY KEY CLUSTERED (UploadUser)
    );
END
GO
