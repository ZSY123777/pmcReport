-- 拆月成周：按 UploadUser + ImportBatchId + PeriodColNo 定位顺延行（避免全表扫）
-- 可重复执行；大表首次建索引可能需要数分钟

-- ========== BN_ProdPlan ==========
IF OBJECT_ID(N'dbo.BN_ProdPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ProdPlan_User_Batch_ColNo' AND object_id = OBJECT_ID(N'dbo.BN_ProdPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ProdPlan_User_Batch_ColNo
        ON dbo.BN_ProdPlan (UploadUser, ImportBatchId, PeriodColNo)
        INCLUDE (PeriodLabel, RowNo, QtyValue, Factory, ModelName, ProcessStage);
GO

-- ========== BN_RdDemand ==========
IF OBJECT_ID(N'dbo.BN_RdDemand', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_RdDemand_User_Batch_ColNo' AND object_id = OBJECT_ID(N'dbo.BN_RdDemand'))
    CREATE NONCLUSTERED INDEX IX_BN_RdDemand_User_Batch_ColNo
        ON dbo.BN_RdDemand (UploadUser, ImportBatchId, PeriodColNo)
        INCLUDE (PeriodLabel, RowNo, QtyValue, ModelName, BomMaterialNo, VersionRev);
GO

-- ========== BN_ArrivalPlan ==========
IF OBJECT_ID(N'dbo.BN_ArrivalPlan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_ArrivalPlan_User_Batch_ColNo' AND object_id = OBJECT_ID(N'dbo.BN_ArrivalPlan'))
    CREATE NONCLUSTERED INDEX IX_BN_ArrivalPlan_User_Batch_ColNo
        ON dbo.BN_ArrivalPlan (UploadUser, ImportBatchId, PeriodColNo)
        INCLUDE (PeriodLabel, RowNo, QtyValue, MaterialNo);
GO

-- ========== BN_DemandSummary ==========
IF OBJECT_ID(N'dbo.BN_DemandSummary', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_BN_DemandSummary_User_ColNo' AND object_id = OBJECT_ID(N'dbo.BN_DemandSummary'))
    CREATE NONCLUSTERED INDEX IX_BN_DemandSummary_User_ColNo
        ON dbo.BN_DemandSummary (UploadUser, PeriodColNo)
        INCLUDE (PeriodLabel, RowNo, ModelName, BomMaterialNo, VersionRev, PeriodGroup, Mc, QtyValue);
GO

PRINT 'BN_SplitMonth_indexes done.';
GO
