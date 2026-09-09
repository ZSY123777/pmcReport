/*==============================================================================
  库存 / OPO 落库「项目」「项目号」
  库：ProjMTR
  已存在的列不会重复加。

  ProjectName     项目
  ProjectNo       项目号（分配按此列）
  ProjectManual   1=手改/已提交，匹配时不要覆盖
  AuxKey          库存辅助列 A = 工厂 + 物料号
  AuxKeyB / AuxKeyC  OPO 辅助列（公司+物料 / 物料号；上月匹配已改用采购订单/PR行）
  MaterialBelong  物料归属
  Advice          处理建议
  SharedType      公用/专用
  Remark          备注
  ConsumeRule     消耗规则 / 消耗逻辑
  ConsumeRemark   消耗原因备注
  PrevConsumeRule 上期消耗规则
  ConsumeManual   1=Excel已填消耗规则，计算时不要覆盖
==============================================================================*/

/*----- PVA_RdInventory ------------------------------------------------------*/
IF COL_LENGTH(N'dbo.PVA_RdInventory', N'ProjectName') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD ProjectName NVARCHAR(255) NULL;
GO

IF COL_LENGTH(N'dbo.PVA_RdInventory', N'ProjectNo') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD ProjectNo NVARCHAR(50) NULL;
GO

IF COL_LENGTH(N'dbo.PVA_RdInventory', N'ProjectManual') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD ProjectManual BIT NOT NULL
        CONSTRAINT DF_PVA_RdInventory_ProjectManual DEFAULT (0);
GO

IF COL_LENGTH(N'dbo.PVA_RdInventory', N'AuxKey') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD AuxKey NVARCHAR(100) NULL;
GO

IF COL_LENGTH(N'dbo.PVA_RdInventory', N'MaterialBelong') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD MaterialBelong NVARCHAR(50) NULL;   -- 物料归属
GO

IF COL_LENGTH(N'dbo.PVA_RdInventory', N'Advice') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD Advice NVARCHAR(50) NULL;           -- 处理建议
GO

IF COL_LENGTH(N'dbo.PVA_RdInventory', N'SharedType') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD SharedType NVARCHAR(50) NULL;       -- 公用/专用
GO

IF COL_LENGTH(N'dbo.PVA_RdInventory', N'Remark') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD Remark NVARCHAR(500) NULL;          -- 备注
GO

IF COL_LENGTH(N'dbo.PVA_RdInventory', N'ConsumeRule') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD ConsumeRule NVARCHAR(50) NULL;      -- 消耗规则
GO

IF COL_LENGTH(N'dbo.PVA_RdInventory', N'ConsumeRemark') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD ConsumeRemark NVARCHAR(500) NULL;   -- 消耗原因备注
GO

IF COL_LENGTH(N'dbo.PVA_RdInventory', N'PrevConsumeRule') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD PrevConsumeRule NVARCHAR(50) NULL;  -- 上期消耗规则
GO

IF COL_LENGTH(N'dbo.PVA_RdInventory', N'ConsumeManual') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD ConsumeManual BIT NOT NULL
        CONSTRAINT DF_PVA_RdInventory_ConsumeManual DEFAULT (0);
GO

IF COL_LENGTH(N'dbo.PVA_RdInventory', N'LastSubmitUser') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD LastSubmitUser NVARCHAR(80) NULL;   -- 最后提交人
GO

IF COL_LENGTH(N'dbo.PVA_RdInventory', N'LastSubmitTime') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD LastSubmitTime DATETIME NULL;       -- 最后提交时间
GO

IF COL_LENGTH(N'dbo.PVA_RdInventory', N'UpdatedFlag') IS NULL
    ALTER TABLE dbo.PVA_RdInventory ADD UpdatedFlag NVARCHAR(2) NULL;       -- 是否已完成更新 Y
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_PVA_RdInventory_Version_ProjectNo'
      AND object_id = OBJECT_ID(N'dbo.PVA_RdInventory')
)
    CREATE NONCLUSTERED INDEX IX_PVA_RdInventory_Version_ProjectNo
        ON dbo.PVA_RdInventory(VersionNo, ProjectNo);
GO

/*----- PVA_Opo --------------------------------------------------------------*/
IF COL_LENGTH(N'dbo.PVA_Opo', N'ProjectName') IS NULL
    ALTER TABLE dbo.PVA_Opo ADD ProjectName NVARCHAR(255) NULL;
GO

IF COL_LENGTH(N'dbo.PVA_Opo', N'ProjectNo') IS NULL
    ALTER TABLE dbo.PVA_Opo ADD ProjectNo NVARCHAR(50) NULL;
GO

IF COL_LENGTH(N'dbo.PVA_Opo', N'ProjectManual') IS NULL
    ALTER TABLE dbo.PVA_Opo ADD ProjectManual BIT NOT NULL
        CONSTRAINT DF_PVA_Opo_ProjectManual DEFAULT (0);
GO

IF COL_LENGTH(N'dbo.PVA_Opo', N'AuxKeyB') IS NULL
    ALTER TABLE dbo.PVA_Opo ADD AuxKeyB NVARCHAR(100) NULL;
GO

IF COL_LENGTH(N'dbo.PVA_Opo', N'AuxKeyC') IS NULL
    ALTER TABLE dbo.PVA_Opo ADD AuxKeyC NVARCHAR(100) NULL;
GO

IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_PVA_Opo_Version_ProjectNo'
      AND object_id = OBJECT_ID(N'dbo.PVA_Opo')
)
    CREATE NONCLUSTERED INDEX IX_PVA_Opo_Version_ProjectNo
        ON dbo.PVA_Opo(VersionNo, ProjectNo);
GO

-- 下月按上月同一张单带项目号：采购订单 + 行项目 + 物料号
IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_PVA_Opo_PrevPoLine'
      AND object_id = OBJECT_ID(N'dbo.PVA_Opo')
)
    CREATE NONCLUSTERED INDEX IX_PVA_Opo_PrevPoLine
        ON dbo.PVA_Opo(VersionNo, PurchaseOrder, ItemNo, MaterialNo);
GO

-- 采购申请单 + PR行项目 + 物料号
IF NOT EXISTS (
    SELECT 1 FROM sys.indexes
    WHERE name = N'IX_PVA_Opo_PrevPrLine'
      AND object_id = OBJECT_ID(N'dbo.PVA_Opo')
)
    CREATE NONCLUSTERED INDEX IX_PVA_Opo_PrevPrLine
        ON dbo.PVA_Opo(VersionNo, PrNo, PrItemNo, MaterialNo);
GO
