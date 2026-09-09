/*==============================================================================
  库存 MC 维护：提交人 / 提交时间 / 是否已完成更新
  库：ProjMTR（与 PVA_RdInventory 同库）
==============================================================================*/

IF COL_LENGTH(N'dbo.PVA_RdInventory', N'LastSubmitUser') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD LastSubmitUser NVARCHAR(80) NULL;   -- 最后提交人
GO

IF COL_LENGTH(N'dbo.PVA_RdInventory', N'LastSubmitTime') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD LastSubmitTime DATETIME NULL;       -- 最后提交时间
GO

IF COL_LENGTH(N'dbo.PVA_RdInventory', N'UpdatedFlag') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD UpdatedFlag NVARCHAR(2) NULL;       -- 是否已完成更新 Y
GO
