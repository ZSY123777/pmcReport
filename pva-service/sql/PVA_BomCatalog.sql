/*==============================================================================
  PVA_BomCatalog  <- D:\h\BOM清册_模板.xlsx，Sheet「BOM清册」
  25 列 + UploadTime。无 VersionNo：BOM 不是按月传，重新上传整表替换。
  库存消耗规则按 BOM料号 + 6个月总需求（空则总需求 / 需求用量）汇总。
  在 ProjMTR 执行本脚本 DROP 重建后再上传。
==============================================================================*/

IF OBJECT_ID(N'dbo.PVA_BomCatalog', N'U') IS NOT NULL
    DROP TABLE dbo.PVA_BomCatalog;
GO

CREATE TABLE dbo.PVA_BomCatalog
(
    ProjectListName         NVARCHAR(255)   NULL,   -- 项目清单名称
    ProjectGroup            NVARCHAR(100)   NULL,   -- 项目组
    MaterialType            NVARCHAR(50)    NULL,   -- 物料类型
    Model                   NVARCHAR(100)   NULL,   -- 机种
    ProjectCode             NVARCHAR(50)    NULL,   -- 项目代码
    ProcessPcbaPn           NVARCHAR(80)    NULL,   -- 制程端/PCBA料号
    PcbaEvbVersion          NVARCHAR(50)    NULL,   -- PCBA/EVB版本
    TopPn                   NVARCHAR(50)    NULL,   -- Top PN
    ParentPn                NVARCHAR(50)    NULL,   -- Parent PN
    MaterialNo              NVARCHAR(50)    NULL,   -- BOM料号
    BomVersion              NVARCHAR(50)    NULL,   -- 版本version
    OwnerName               NVARCHAR(100)   NULL,   -- Owner
    PartType                NVARCHAR(200)   NULL,   -- Part Type
    Description             NVARCHAR(500)   NULL,   -- 描述 Description
    QtyBom                  DECIMAL(18, 6)  NULL,   -- Qty-BOM
    ScrapRate               DECIMAL(18, 6)  NULL,   -- 报废率
    Supplier                NVARCHAR(2000)  NULL,   -- Suppier / Supplier
    Remark                  NVARCHAR(500)   NULL,   -- Remark
    AlternateGroup          NVARCHAR(50)    NULL,   -- 替代组 AlternateGroup
    Priority                NVARCHAR(20)    NULL,   -- 优先级 Priority
    MaterialPhase           NVARCHAR(50)    NULL,   -- 材料阶段 Material Phase
    MainAlternateGroup      NVARCHAR(50)    NULL,   -- 大替代组
    DemandQty               DECIMAL(18, 4)  NULL,   -- 需求用量
    SixMonthDemand          DECIMAL(18, 4)  NULL,   -- 6个月总需求
    TotalDemand             DECIMAL(18, 4)  NULL,   -- 总需求
    UploadTime              DATETIME        NOT NULL CONSTRAINT DF_PVA_BomCatalog_UploadTime DEFAULT (GETDATE())
);
GO

CREATE NONCLUSTERED INDEX IX_PVA_BomCatalog_MaterialNo ON dbo.PVA_BomCatalog (MaterialNo);
GO
