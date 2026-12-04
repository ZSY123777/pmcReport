/*==============================================================================
  PVA_BomCatalog  <- RD需求汇总.xlsx，Sheet「物料需求 (RD)」
  A~U 列：机种 … 需求用量；6个月总需求 = 第1行「精准分配」+「预分配」各列之和（预分配段截止，遇 DP 停止，列范围随表头扩展）。
  物料匹配用 BOM料号。VersionNo 为上传月份 YYYYMM（按月替换，只删当月），UploadTime 为导入时间。
  在 ProjMTR 执行本脚本 DROP 重建后再上传。
==============================================================================*/

IF OBJECT_ID(N'dbo.PVA_BomCatalog', N'U') IS NOT NULL
    DROP TABLE dbo.PVA_BomCatalog;
GO

CREATE TABLE dbo.PVA_BomCatalog
(
    Model                   NVARCHAR(100)   NULL,   -- B 机种
    ProjectCode             NVARCHAR(50)    NULL,   -- C 项目代码
    ProcessPcbaPn           NVARCHAR(80)    NULL,   -- D 制程端/PCBA料号
    PcbaEvbVersion          NVARCHAR(50)    NULL,   -- E PCBA/EVB版本
    TopPn                   NVARCHAR(50)    NULL,   -- F Top PN
    ParentPn                NVARCHAR(50)    NULL,   -- G Parent PN
    MaterialNo              NVARCHAR(50)    NULL,   -- H BOM料号
    BomVersion              NVARCHAR(50)    NULL,   -- I 版本version
    OwnerName               NVARCHAR(100)   NULL,   -- J Owner
    PartType                NVARCHAR(200)   NULL,   -- K Part Type
    Description             NVARCHAR(500)   NULL,   -- L 描述 Description
    QtyBom                  DECIMAL(18, 6)  NULL,   -- M Qty-BOM
    ScrapRate               DECIMAL(18, 6)  NULL,   -- N 报废率
    Supplier                NVARCHAR(2000)  NULL,   -- O Suppier
    Remark                  NVARCHAR(500)   NULL,   -- P Remark
    AlternateGroup          NVARCHAR(50)    NULL,   -- Q 替代组
    Priority                NVARCHAR(20)    NULL,   -- R 优先级
    MaterialPhase           NVARCHAR(50)    NULL,   -- S 材料阶段
    MainAlternateGroup      NVARCHAR(50)    NULL,   -- T 大替代组
    DemandQty               DECIMAL(18, 4)  NULL,   -- U 需求用量
    SixMonthDemand          DECIMAL(18, 4)  NULL,   -- 精准分配+预分配求和后四舍五入取整
    VersionNo               CHAR(6)         NULL,   -- 上传版本 YYYYMM
    UploadTime              DATETIME        NOT NULL CONSTRAINT DF_PVA_BomCatalog_UploadTime DEFAULT (GETDATE())
);
GO

CREATE NONCLUSTERED INDEX IX_PVA_BomCatalog_MaterialNo ON dbo.PVA_BomCatalog (MaterialNo);
GO

CREATE NONCLUSTERED INDEX IX_PVA_BomCatalog_VersionNo ON dbo.PVA_BomCatalog (VersionNo);
GO
