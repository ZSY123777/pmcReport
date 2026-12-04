-- =============================================================================
-- 飞书多维表格 · 到料计划明细（料号 / 年份 / 归属时间 / 到料数量）
-- 矩阵列与飞书表一致；归属时间展示 12/15`12/21。
-- 库：ProjMTR（与 PVA 其它表相同）
-- =============================================================================

IF OBJECT_ID(N'dbo.PVA_ArrivalPlanBitable', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PVA_ArrivalPlanBitable
    (
        Id              BIGINT          IDENTITY(1,1) NOT NULL,
        FeishuRecordId  NVARCHAR(64)    NULL,
        PartNo          NVARCHAR(80)    NOT NULL,
        PlanYear        INT             NOT NULL,
        PeriodLabel     NVARCHAR(40)    NOT NULL,
        Quantity        DECIMAL(18, 4)  NOT NULL CONSTRAINT DF_PVA_Apb_Qty DEFAULT (0),
        SyncBatchId     NVARCHAR(40)    NOT NULL,
        SyncedAt        DATETIME        NOT NULL CONSTRAINT DF_PVA_Apb_Synced DEFAULT (GETDATE()),
        CONSTRAINT PK_PVA_ArrivalPlanBitable PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_PVA_Apb_PnYearPeriod
        ON dbo.PVA_ArrivalPlanBitable (PartNo, PlanYear, PeriodLabel) INCLUDE (Quantity);
    CREATE NONCLUSTERED INDEX IX_PVA_Apb_SyncBatch
        ON dbo.PVA_ArrivalPlanBitable (SyncBatchId);
END
GO

IF OBJECT_ID(N'dbo.PVA_ArrivalPlanBitable', N'U') IS NOT NULL
BEGIN
    IF COL_LENGTH('dbo.PVA_ArrivalPlanBitable', 'PlanYear') IS NULL
        ALTER TABLE dbo.PVA_ArrivalPlanBitable ADD PlanYear INT NULL;
    IF COL_LENGTH('dbo.PVA_ArrivalPlanBitable', 'PeriodLabel') IS NULL
        ALTER TABLE dbo.PVA_ArrivalPlanBitable ADD PeriodLabel NVARCHAR(40) NULL;
END
GO

IF OBJECT_ID(N'dbo.PVA_ArrivalPlanBitable_SyncLog', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PVA_ArrivalPlanBitable_SyncLog
    (
        Id              BIGINT          IDENTITY(1,1) NOT NULL,
        SyncBatchId     NVARCHAR(40)    NOT NULL,
        TriggerType     NVARCHAR(20)    NOT NULL,   -- schedule / manual
        TriggeredBy     NVARCHAR(80)    NULL,
        Status          NVARCHAR(20)    NOT NULL,   -- OK / FAIL
        RowFetched      INT             NOT NULL CONSTRAINT DF_PVA_ApbLog_Fetch DEFAULT (0),
        RowStored       INT             NOT NULL CONSTRAINT DF_PVA_ApbLog_Store DEFAULT (0),
        RowSkipped      INT             NOT NULL CONSTRAINT DF_PVA_ApbLog_Skip DEFAULT (0),
        Message         NVARCHAR(1000)  NULL,
        StartedAt       DATETIME        NOT NULL,
        FinishedAt      DATETIME        NULL,
        DurationMs      BIGINT          NULL,
        CONSTRAINT PK_PVA_ArrivalPlanBitable_SyncLog PRIMARY KEY CLUSTERED (Id)
    );
    CREATE NONCLUSTERED INDEX IX_PVA_ApbLog_Started
        ON dbo.PVA_ArrivalPlanBitable_SyncLog (StartedAt DESC);
END
GO