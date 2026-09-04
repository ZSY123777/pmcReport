/*==============================================================================
  PVA_Wip  <- D:\项目价值分析 - 副本\原始表\WIP导出_20260731151402.xlsx
  Sheet: 工单WIP信息汇总
  项目代码 = 项目号（如 500650-2 / 500522-4 / L00522-4）
  重新上传会按 VersionNo（上传月 YYYYMM）整月替换。
==============================================================================*/

IF OBJECT_ID(N'dbo.PVA_Wip', N'U') IS NOT NULL
    DROP TABLE dbo.PVA_Wip;
GO

CREATE TABLE dbo.PVA_Wip
(
    Seq                     INT             NULL,   -- Seq
    Plant                   NVARCHAR(20)    NULL,   -- 工厂
    ProjectGroup            NVARCHAR(100)   NULL,   -- 项目组
    ProductionYear          INT             NULL,   -- 投产年份
    IssueQuarter            NVARCHAR(10)    NULL,   -- 投料季度
    IssueMonth              NVARCHAR(10)    NULL,   -- 投料月份
    ProjectCode             NVARCHAR(50)    NULL,   -- 项目代码（即项目号）
    ProjectName             NVARCHAR(255)   NULL,   -- 项目名称
    WoType                  NVARCHAR(50)    NULL,   -- 工单类型
    WoNo                    NVARCHAR(50)    NULL,   -- 工单编号
    WoStatus                NVARCHAR(50)    NULL,   -- 工单状态
    ProductionLine          NVARCHAR(50)    NULL,   -- 生产线别
    MaterialNo              NVARCHAR(50)    NULL,   -- 料号
    Version                 NVARCHAR(20)    NULL,   -- 版本
    WoPurpose               NVARCHAR(500)   NULL,   -- 工单目的
    CreateTime              DATE            NULL,   -- 创建时间
    IssueTime               DATE            NULL,   -- 投料时间
    CloseTime               DATE            NULL,   -- 结案时间（未结案常为 9999-12-31）
    IssueQty                DECIMAL(18, 3)  NULL,   -- 投料数量
    GoodOutputQty           DECIMAL(18, 3)  NULL,   -- 产出良品数量
    DefectOutputQty         DECIMAL(18, 3)  NULL,   -- 产出不良品数量
    ScrapQty                DECIMAL(18, 3)  NULL,   -- 报废数量
    WipQty                  DECIMAL(18, 3)  NULL,   -- WIP数量
    GoodOutputAmt           DECIMAL(18, 4)  NULL,   -- 产出良品金额
    DefectOutputAmt         DECIMAL(18, 4)  NULL,   -- 产出不良品金额
    StdCostMovingAvg        DECIMAL(18, 4)  NULL,   -- 标准成本（移动均价）
    StdCostLatestPo         DECIMAL(18, 4)  NULL,   -- 标准成本（最新采购价）
    IssueTotalAmt           DECIMAL(18, 4)  NULL,   -- 投料总金额
    OutputTotalAmt          DECIMAL(18, 4)  NULL,   -- 产出总金额
    WipTotalAmt             DECIMAL(18, 4)  NULL,   -- WIP总金额
    Requester               NVARCHAR(100)   NULL,   -- 需求人
    Creator                 NVARCHAR(100)   NULL,   -- 创建人
    WoQty                   DECIMAL(18, 3)  NULL,   -- 工单数量
    ProcessEnd              NVARCHAR(50)    NULL,   -- 制程端
    EstimatedYield          NVARCHAR(20)    NULL,   -- 预估良率
    PendingGoodQty          DECIMAL(18, 3)  NULL,   -- 待产出良品数量
    PendingGoodAmt          DECIMAL(18, 4)  NULL,   -- 待产出良品金额
    UploadTime              DATETIME        NOT NULL CONSTRAINT DF_PVA_Wip_UploadTime DEFAULT (GETDATE()),
    VersionNo               CHAR(6)         NOT NULL
);
GO

CREATE NONCLUSTERED INDEX IX_PVA_Wip_VersionNo ON dbo.PVA_Wip (VersionNo);
GO
CREATE NONCLUSTERED INDEX IX_PVA_Wip_Version_Project ON dbo.PVA_Wip (VersionNo, ProjectCode);
GO
