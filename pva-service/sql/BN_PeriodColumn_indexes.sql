-- 瓶颈明细：周期列（PeriodLabel / PeriodColNo）索引
-- 用途：拆月成周、按月份查删、列号顺延、viewAll 按 PeriodLabel 查用户
-- 可重复执行（IF NOT EXISTS）
-- 建议在业务低峰执行；大表首次建索引可能需要数分钟

-- ========== BN_ProdPlan ==========
IF OBJECT_ID(N'dbo.BN_ProdPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ProdPlan_User_PeriodLabel' AND object_id = OBJECT_ID(N'dbo.BN_ProdPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ProdPlan_User_PeriodLabel
        ON dbo.BN_ProdPlan (UploadUser, PeriodLabel)
        INCLUDE (RowNo, PeriodColNo, QtyValue, Factory, ModelName, ProcessStage);
GO

IF OBJECT_ID(N'dbo.BN_ProdPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ProdPlan_User_PeriodColNo' AND object_id = OBJECT_ID(N'dbo.BN_ProdPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ProdPlan_User_PeriodColNo
        ON dbo.BN_ProdPlan (UploadUser, PeriodColNo)
        INCLUDE (PeriodLabel, RowNo, QtyValue);
GO

IF OBJECT_ID(N'dbo.BN_ProdPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ProdPlan_PeriodLabel' AND object_id = OBJECT_ID(N'dbo.BN_ProdPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ProdPlan_PeriodLabel
        ON dbo.BN_ProdPlan (PeriodLabel)
        INCLUDE (UploadUser, RowNo, PeriodColNo, QtyValue);
GO

-- ========== BN_RdDemand ==========
IF OBJECT_ID(N'dbo.BN_RdDemand', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_RdDemand_User_PeriodLabel' AND object_id = OBJECT_ID(N'dbo.BN_RdDemand'))
    CREATE NONCLUSTERED INDEX IX_BN_RdDemand_User_PeriodLabel
        ON dbo.BN_RdDemand (UploadUser, PeriodLabel)
        INCLUDE (RowNo, PeriodColNo, QtyValue, ModelName, BomMaterialNo, VersionRev);
GO

IF OBJECT_ID(N'dbo.BN_RdDemand', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_RdDemand_User_PeriodColNo' AND object_id = OBJECT_ID(N'dbo.BN_RdDemand'))
    CREATE NONCLUSTERED INDEX IX_BN_RdDemand_User_PeriodColNo
        ON dbo.BN_RdDemand (UploadUser, PeriodColNo)
        INCLUDE (PeriodLabel, RowNo, QtyValue);
GO

IF OBJECT_ID(N'dbo.BN_RdDemand', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_RdDemand_PeriodLabel' AND object_id = OBJECT_ID(N'dbo.BN_RdDemand'))
    CREATE NONCLUSTERED INDEX IX_BN_RdDemand_PeriodLabel
        ON dbo.BN_RdDemand (PeriodLabel)
        INCLUDE (UploadUser, RowNo, PeriodColNo, QtyValue);
GO

-- ========== BN_ArrivalPlan ==========
IF OBJECT_ID(N'dbo.BN_ArrivalPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ArrivalPlan_User_PeriodLabel' AND object_id = OBJECT_ID(N'dbo.BN_ArrivalPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ArrivalPlan_User_PeriodLabel
        ON dbo.BN_ArrivalPlan (UploadUser, PeriodLabel)
        INCLUDE (RowNo, PeriodColNo, QtyValue, MaterialNo);
GO

IF OBJECT_ID(N'dbo.BN_ArrivalPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ArrivalPlan_User_PeriodColNo' AND object_id = OBJECT_ID(N'dbo.BN_ArrivalPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ArrivalPlan_User_PeriodColNo
        ON dbo.BN_ArrivalPlan (UploadUser, PeriodColNo)
        INCLUDE (PeriodLabel, RowNo, QtyValue);
GO

IF OBJECT_ID(N'dbo.BN_ArrivalPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ArrivalPlan_PeriodLabel' AND object_id = OBJECT_ID(N'dbo.BN_ArrivalPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ArrivalPlan_PeriodLabel
        ON dbo.BN_ArrivalPlan (PeriodLabel)
        INCLUDE (UploadUser, RowNo, PeriodColNo, QtyValue);
GO

IF OBJECT_ID(N'dbo.BN_ArrivalPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ArrivalPlan_User_RowNo' AND object_id = OBJECT_ID(N'dbo.BN_ArrivalPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ArrivalPlan_User_RowNo
        ON dbo.BN_ArrivalPlan (UploadUser, RowNo)
        INCLUDE (MaterialNo, PeriodLabel, QtyValue);
GO

-- ========== BN_DemandSummary / Column ==========
IF OBJECT_ID(N'dbo.BN_DemandSummary_Column', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_DemandSummary_Column_PeriodLabel' AND object_id = OBJECT_ID(N'dbo.BN_DemandSummary_Column'))
    CREATE NONCLUSTERED INDEX IX_BN_DemandSummary_Column_PeriodLabel
        ON dbo.BN_DemandSummary_Column (PeriodLabel)
        INCLUDE (PeriodColNo, PeriodGroup, ColKind);
GO

IF OBJECT_ID(N'dbo.BN_DemandSummary', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_DemandSummary_PeriodLabel' AND object_id = OBJECT_ID(N'dbo.BN_DemandSummary'))
    CREATE NONCLUSTERED INDEX IX_BN_DemandSummary_PeriodLabel
        ON dbo.BN_DemandSummary (PeriodLabel)
        INCLUDE (RowNo, PeriodGroup, PeriodColNo, QtyValue, ModelName, BomMaterialNo, VersionRev, UploadUser, Mc);
GO

PRINT N'BN 周期列索引创建完成（或已存在则跳过）。';
GO
