/*==============================================================================
  Source Excel folder: D:\项目价值分析 - 副本\原始表

  Prefix PVA = Project Value Analysis (项目价值分析)

  1. PVA_DoWip         <- DO工单wip20260731.xlsx
  2. PVA_Opo           <- OPO 20230101-20260731.XLSX (all year sheets share the same layout)
  3. PVA_RdInventory   <- RD库存20260731.xlsx
  4. PVA_Wip           <- WIP导出_20260731151402.xlsx  Sheet「工单WIP信息汇总」
                           项目代码 = 项目号（如 500650-2 / 500522-4 / L00522-4）
  5. PVA_Pr            <- PR.xls
  6. PVA_DoWipProject  <- DO工单对应项目.xlsx
  7. PVA_ProjectList   <- 项目清单.xlsx
  8. PVA_RdConsume     <- 2026年研发物料消耗暂估_*.xlsx sheet「base-2026」

  Extra columns at the end of versioned tables:
    UploadTime   DATETIME   -- upload datetime, default GETDATE()
    VersionNo    CHAR(6)    -- month batch key YYYYMM from upload time, e.g. 202608
                            -- re-upload replaces only this month, previous months stay
  PVA_DoWipProject / PVA_ProjectList have UploadTime only; re-upload replaces the whole table.
  PVA_ProjectList also has LastUpdateUser / UpdatedFlag for the maintain page (not in Excel).

  Target database: ProjMTR

  Notes:
  - OPO source column "版本号" (material version like 1A) is mapped to MaterialVersion.
    VersionNo at the end is the upload batch (YYYYMM).
  - PR source column "版本" (material version like 1A.0) is also mapped to MaterialVersion.
  - PR source column "供应商" in the sample is a vendor code (e.g. 100187) -> VendorCode.
  - DO has two source columns both named "系统状态" -> SystemStatus / SystemStatus2.
  - RD has two source columns both named "产线" -> ProductionLine / ProductionLine2.
  - 项目清单 first Excel column has no header and is empty; it is not imported.
  - 项目清单 "创建时间" is stored as NVARCHAR because source may contain invalid dates (e.g. 2025-08-34).
==============================================================================*/

/*----- 1. PVA_DoWip ---------------------------------------------------------*/
IF OBJECT_ID(N'dbo.PVA_DoWip', N'U') IS NOT NULL
    DROP TABLE dbo.PVA_DoWip;
GO

CREATE TABLE dbo.PVA_DoWip
(
    OrderNo             NVARCHAR(50)    NULL,   -- 订单
    ProjectNo           NVARCHAR(20)    NULL,   -- 项目编号
    PeriodMonth         NVARCHAR(10)    NULL,   -- 月, e.g. 2026-07
    ValuationView       NVARCHAR(20)    NULL,   -- 评估视图
    OrderType           NVARCHAR(20)    NULL,   -- 订单类型
    OrderCategory       NVARCHAR(20)    NULL,   -- 订单类别
    CompanyCode         NVARCHAR(20)    NULL,   -- 公司代码
    Plant               NVARCHAR(20)    NULL,   -- 工厂
    MaterialNo          NVARCHAR(50)    NULL,   -- 物料编号
    MaterialGroup1      NVARCHAR(20)    NULL,   -- 物料组1
    Description         NVARCHAR(255)   NULL,   -- 描述
    TypeCode            NVARCHAR(20)    NULL,   -- 类型
    TypeDesc            NVARCHAR(50)    NULL,   -- 类型描述
    SystemStatus        NVARCHAR(100)   NULL,   -- 系统状态
    SystemStatus2       NVARCHAR(100)   NULL,   -- 系统状态 (2nd column, usually empty)
    CreateDate          DATE            NULL,   -- 创建日期
    TotalActualCost     DECIMAL(18, 4)  NULL,   -- 总实际成本
    ActualCostDebit     DECIMAL(18, 4)  NULL,   -- 实际成本借方
    ActualCostCredit    DECIMAL(18, 4)  NULL,   -- 实际成本贷方
    PlannedOutputQty    DECIMAL(18, 3)  NULL,   -- 计划的输出数量
    ActualOutputQty     DECIMAL(18, 3)  NULL,   -- 实际输出数量
    ActualReleaseDate   DATE            NULL,   -- 实际下达日期
    UploadTime          DATETIME        NOT NULL CONSTRAINT DF_PVA_DoWip_UploadTime DEFAULT (GETDATE()),
    VersionNo           CHAR(6)         NOT NULL    -- YYYYMM, e.g. 202608
);
GO

/*----- 2. PVA_Opo -----------------------------------------------------------*/
IF OBJECT_ID(N'dbo.PVA_Opo', N'U') IS NOT NULL
    DROP TABLE dbo.PVA_Opo;
GO

CREATE TABLE dbo.PVA_Opo
(
    CompanyCode                     NVARCHAR(20)    NULL,   -- 公司代码
    [Year]                          INT             NULL,   -- 年
    [Month]                         CHAR(2)         NULL,   -- 月, e.g. 01
    PurchaseOrder                   NVARCHAR(20)    NULL,   -- 采购订单
    VendorName                      NVARCHAR(200)   NULL,   -- 供应商名称
    LocalCurrencyMaterialAmt        DECIMAL(38, 16)  NULL,   -- 本位币材料总额
    MaterialGroup                   NVARCHAR(50)    NULL,   -- 物料组
    PurchasingGroup                 NVARCHAR(20)    NULL,   -- 采购组
    Category                        NVARCHAR(50)    NULL,   -- 类别
    MaterialNo                      NVARCHAR(50)    NULL,   -- 物料号
    MaterialVersion                 NVARCHAR(20)    NULL,   -- 版本号 (material, e.g. 1A)
    VendorCode                      NVARCHAR(20)    NULL,   -- 供应商代码 (keep leading zeros)
    MaterialDesc                    NVARCHAR(500)   NULL,   -- 物料描述
    PoQty                           DECIMAL(38, 16)  NULL,   -- 采购订单数量
    Uom                             NVARCHAR(20)    NULL,   -- 计量单位
    DeliveredQty                    DECIMAL(38, 16)  NULL,   -- 已交货数量
    DeliveredAmt                    DECIMAL(38, 16)  NULL,   -- 已交货金额
    OpenQty                         DECIMAL(38, 16)  NULL,   -- 未清数量
    NetPrice                        DECIMAL(38, 16)  NULL,   -- 净价
    Currency                        NVARCHAR(10)    NULL,   -- 货币
    LocalCurrencyRate               DECIMAL(38, 16)  NULL,   -- 本位币汇率
    UsdRate                         DECIMAL(38, 16)  NULL,   -- USD汇率
    MaterialAmt                     DECIMAL(38, 16)  NULL,   -- 材料总额
    EngineeringFeeAmt               DECIMAL(38, 16)  NULL,   -- 工程费等总额
    UsdMaterialAmt                  DECIMAL(38, 16)  NULL,   -- USD材料总额
    LocalCurrencyEngineeringFeeAmt  DECIMAL(38, 16)  NULL,   -- 本位币工程费等总额
    UsdEngineeringFeeAmt            DECIMAL(38, 16)  NULL,   -- USD工程费等总额
    LocalCurrencyTotalAmt           DECIMAL(38, 16)  NULL,   -- 本位币总额
    UsdTotalAmt                     DECIMAL(38, 16)  NULL,   -- USD总额
    CreatorName                     NVARCHAR(100)   NULL,   -- 创建人员名称
    PrNo                            NVARCHAR(20)    NULL,   -- 采购申请单号
    PrItemNo                        NVARCHAR(20)    NULL,   -- PR行项目号 (keep leading zeros)
    PrAcctAssignmentCat             NVARCHAR(20)    NULL,   -- PR科目分配类别
    PrItemCategory                  NVARCHAR(50)    NULL,   -- PR项目类别
    PrDocType                       NVARCHAR(20)    NULL,   -- PR凭证类型
    PrDocDate                       DATE            NULL,   -- PR凭证日期
    PrApprovalDate                  DATE            NULL,   -- PR审批日期
    PoApprovalDate                  DATE            NULL,   -- PO审批日期
    PrToPoApprovalDays              INT             NULL,   -- PR审批转PO审批时间差
    PoReApprovalStatus              NVARCHAR(10)    NULL,   -- PO重复审批状态
    PoCreateDate                    DATE            NULL,   -- PO创建日期
    DeliveryDate                    DATE            NULL,   -- 交货日期
    ItemNo                          NVARCHAR(20)    NULL,   -- 行项目号
    OrderType                       NVARCHAR(20)    NULL,   -- 订单类型
    ApprovalStatus                  NVARCHAR(50)    NULL,   -- 审批状态
    AcctAssignmentCat               NVARCHAR(20)    NULL,   -- 科目分配类别
    ItemCategory                    NVARCHAR(50)    NULL,   -- 项目类别
    PrRequester                     NVARCHAR(100)   NULL,   -- PR申请人
    PrCreator                       NVARCHAR(50)    NULL,   -- PR创建人
    GlAccount                       NVARCHAR(50)    NULL,   -- 总账科目
    CostCenter                      NVARCHAR(50)    NULL,   -- 成本中心
    UploadTime                      DATETIME        NOT NULL CONSTRAINT DF_PVA_Opo_UploadTime DEFAULT (GETDATE()),
    VersionNo                       CHAR(6)         NOT NULL    -- YYYYMM, e.g. 202608
);
GO

/*----- 3. PVA_RdInventory ---------------------------------------------------*/
IF OBJECT_ID(N'dbo.PVA_RdInventory', N'U') IS NOT NULL
    DROP TABLE dbo.PVA_RdInventory;
GO

CREATE TABLE dbo.PVA_RdInventory
(
    Plant                   NVARCHAR(20)    NULL,   -- 工厂
    MaterialField           NVARCHAR(20)    NULL,   -- 物料字段
    MaterialNo              NVARCHAR(50)    NULL,   -- 物料
    MaterialDesc            NVARCHAR(255)   NULL,   -- 物料描述
    StorageLocation         NVARCHAR(20)    NULL,   -- 库位
    StorageLocationDesc     NVARCHAR(100)   NULL,   -- 库位描述
    Desc2                   NVARCHAR(100)   NULL,   -- 描述2
    SpecialStock            NVARCHAR(50)    NULL,   -- 特殊库存
    SpecialStockIndicator   NVARCHAR(50)    NULL,   -- 特殊库存标识符
    ReservedQty             DECIMAL(18, 3)  NULL,   -- 预留数量
    StockQty                DECIMAL(18, 3)  NULL,   -- 库存数量
    Qty0To30Days            DECIMAL(18, 3)  NULL,   -- 0~30天
    Qty31To60Days           DECIMAL(18, 3)  NULL,   -- 31~60天
    Qty61To90Days           DECIMAL(18, 3)  NULL,   -- 61~90天
    Qty91To180Days          DECIMAL(18, 3)  NULL,   -- 91~180天
    Qty181To360Days         DECIMAL(18, 3)  NULL,   -- 181~360天
    Qty361To540Days         DECIMAL(18, 3)  NULL,   -- 361~540天
    QtyOver541Days          DECIMAL(18, 3)  NULL,   -- 541天以上
    GroupTotalAmt           DECIMAL(18, 4)  NULL,   -- 集团总金额
    AmtWithin30Days         DECIMAL(18, 4)  NULL,   -- 30天内金额
    Amt31To60Days           DECIMAL(18, 4)  NULL,   -- 31-60天金额
    Amt61To90Days           DECIMAL(18, 4)  NULL,   -- 61-90天金额
    AmtWithin180Days        DECIMAL(18, 4)  NULL,   -- 180天内金额
    Amt181To360Days         DECIMAL(18, 4)  NULL,   -- 181-360天金额
    Amt361To540Days         DECIMAL(18, 4)  NULL,   -- 361-540天金额
    AmtOver541Days          DECIMAL(18, 4)  NULL,   -- 541天以上金额
    CheckAmt                DECIMAL(18, 4)  NULL,   -- check
    MaterialCategory        NVARCHAR(20)    NULL,   -- 物料分类
    MaterialCategoryDesc    NVARCHAR(50)    NULL,   -- 物料分类描述
    MaterialGroupCode       NVARCHAR(50)    NULL,   -- 物料组编号
    MaterialGroupDesc       NVARCHAR(100)   NULL,   -- 物料组描述
    MrpController           NVARCHAR(20)    NULL,   -- MRP控制者
    PrevStorageLocation     NVARCHAR(50)    NULL,   -- 转移前库存地点
    ProductionLine          NVARCHAR(50)    NULL,   -- 产线
    ManufacturingDept       NVARCHAR(50)    NULL,   -- 制造部
    Model                   NVARCHAR(100)   NULL,   -- 机种
    NormalBin               NVARCHAR(50)    NULL,   -- 正常仓位
    Rd                      NVARCHAR(50)    NULL,   -- RD
    LegalEntityTotalAmt     DECIMAL(18, 4)  NULL,   -- 法人总金额
    WarehouseDimension      NVARCHAR(50)    NULL,   -- 仓位维度
    InternalProductName     NVARCHAR(200)   NULL,   -- 对内品名
    CategoryL1              NVARCHAR(50)    NULL,   -- 一级品类
    CategoryL2              NVARCHAR(50)    NULL,   -- 二级品类
    CategoryL3              NVARCHAR(50)    NULL,   -- 三级品类
    Intermediate            NVARCHAR(50)    NULL,   -- 中间
    MaterialAttrDesc        NVARCHAR(100)   NULL,   -- 物料属性描述
    ProductionLine2         NVARCHAR(50)    NULL,   -- 产线 (2nd column)
    MaterialCategory2       NVARCHAR(50)    NULL,   -- 物料分类2
    DeptDimension2          NVARCHAR(50)    NULL,   -- 部门维度2
    ResponsibleDept         NVARCHAR(50)    NULL,   -- 责任部门
    UploadTime              DATETIME        NOT NULL CONSTRAINT DF_PVA_RdInventory_UploadTime DEFAULT (GETDATE()),
    VersionNo               CHAR(6)         NOT NULL    -- YYYYMM, e.g. 202608
);
GO

/*----- 4. PVA_Wip  （完整脚本见 sql/PVA_Wip.sql）---------------------------*/
IF OBJECT_ID(N'dbo.PVA_Wip', N'U') IS NOT NULL
    DROP TABLE dbo.PVA_Wip;
GO

CREATE TABLE dbo.PVA_Wip
(
    Seq                     INT             NULL,   -- Seq
    Plant                   NVARCHAR(20)    NULL,   -- 工厂
    ProjectGroup            NVARCHAR(100)   NULL,   -- 项目组
    ProductionYear          INT             NULL,   -- 投产年份
    IssueQuarter            NVARCHAR(10)    NULL,   -- 投料季度, e.g. Q3
    IssueMonth              NVARCHAR(10)    NULL,   -- 投料月份, e.g. 7月
    ProjectCode             NVARCHAR(50)    NULL,   -- 项目代码（即项目号）
    ProjectName             NVARCHAR(255)   NULL,   -- 项目名称
    WoType                  NVARCHAR(50)    NULL,   -- 工单类型
    WoNo                    NVARCHAR(50)    NULL,   -- 工单编号
    WoStatus                NVARCHAR(50)    NULL,   -- 工单状态
    ProductionLine          NVARCHAR(50)    NULL,   -- 生产线别
    MaterialNo              NVARCHAR(50)    NULL,   -- 料号
    Version                 NVARCHAR(20)    NULL,   -- 版本 (material, e.g. 1A)
    WoPurpose               NVARCHAR(500)   NULL,   -- 工单目的
    CreateTime              DATE            NULL,   -- 创建时间
    IssueTime               DATE            NULL,   -- 投料时间
    CloseTime               DATE            NULL,   -- 结案时间, open WO often 9999-12-31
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
    EstimatedYield          NVARCHAR(20)    NULL,   -- 预估良率, source is text like 80%
    PendingGoodQty          DECIMAL(18, 3)  NULL,   -- 待产出良品数量 (can be negative)
    PendingGoodAmt          DECIMAL(18, 4)  NULL,   -- 待产出良品金额
    UploadTime              DATETIME        NOT NULL CONSTRAINT DF_PVA_Wip_UploadTime DEFAULT (GETDATE()),
    VersionNo               CHAR(6)         NOT NULL    -- YYYYMM, e.g. 202608
);
GO

CREATE NONCLUSTERED INDEX IX_PVA_Wip_VersionNo ON dbo.PVA_Wip (VersionNo);
GO
CREATE NONCLUSTERED INDEX IX_PVA_Wip_Version_Project ON dbo.PVA_Wip (VersionNo, ProjectCode);
GO

/*----- 5. PVA_Pr ------------------------------------------------------------*/
IF OBJECT_ID(N'dbo.PVA_Pr', N'U') IS NOT NULL
    DROP TABLE dbo.PVA_Pr;
GO

CREATE TABLE dbo.PVA_Pr
(
    PlantArea           NVARCHAR(50)    NULL,   -- 厂区
    OrderTime           DATE            NULL,   -- 下单时间
    TargetTime          DATE            NULL,   -- TargetTime
    OrderType           NVARCHAR(20)    NULL,   -- 下单类型
    MainMtrCode         NVARCHAR(50)    NULL,   -- mainMtrCode
    MaterialNo          NVARCHAR(50)    NULL,   -- 料号
    MaterialVersion     NVARCHAR(20)    NULL,   -- 版本 (material, e.g. 1A.0)
    Description         NVARCHAR(255)   NULL,   -- 描述
    MtrPhase            NVARCHAR(50)    NULL,   -- MtrPhase
    OrderQty            DECIMAL(18, 3)  NULL,   -- 下单数量
    Pries               NVARCHAR(20)    NULL,   -- PRIES
    Purpose             NVARCHAR(500)   NULL,   -- 使用目的
    ProjectName         NVARCHAR(255)   NULL,   -- 项目名称
    ProjectPhase        NVARCHAR(50)    NULL,   -- 项目阶段
    VendorCode          NVARCHAR(50)    NULL,   -- 供应商 (source is vendor code like 100187)
    Requester           NVARCHAR(100)   NULL,   -- 需求人
    Submitter           NVARCHAR(100)   NULL,   -- 提单人
    PrNo                NVARCHAR(20)    NULL,   -- PR号
    FormName            NVARCHAR(50)    NULL,   -- FormName, e.g. MRN2026081710726
    SapPrFormName       NVARCHAR(50)    NULL,   -- SAPPRFormName, e.g. PR202608184775
    UploadTime          DATETIME        NOT NULL CONSTRAINT DF_PVA_Pr_UploadTime DEFAULT (GETDATE()),
    VersionNo           CHAR(6)         NOT NULL    -- YYYYMM, e.g. 202608
);
GO

/*----- 6. PVA_DoWipProject --------------------------------------------------*/
IF OBJECT_ID(N'dbo.PVA_DoWipProject', N'U') IS NOT NULL
    DROP TABLE dbo.PVA_DoWipProject;
GO

CREATE TABLE dbo.PVA_DoWipProject
(
    MaterialGroup1      NVARCHAR(20)    NULL,   -- 物料组1
    Description         NVARCHAR(255)   NULL,   -- 描述
    ProjectName         NVARCHAR(255)   NULL,   -- 项目
    UploadTime          DATETIME        NOT NULL CONSTRAINT DF_PVA_DoWipProject_UploadTime DEFAULT (GETDATE())
);
GO

/*----- 7. PVA_ProjectList ---------------------------------------------------*/
IF OBJECT_ID(N'dbo.PVA_ProjectList', N'U') IS NOT NULL
    DROP TABLE dbo.PVA_ProjectList;
GO

CREATE TABLE dbo.PVA_ProjectList
(
    ProjectCode             NVARCHAR(50)    NULL,   -- 代码
    ProjectName             NVARCHAR(255)   NULL,   -- 名称
    Phase                   NVARCHAR(50)    NULL,   -- 阶段
    Remark                  NVARCHAR(500)   NULL,   -- 说明
    Pm                      NVARCHAR(50)    NULL,   -- PM
    Tl                      NVARCHAR(50)    NULL,   -- TL
    Pdm                     NVARCHAR(50)    NULL,   -- PDM
    Plm                     NVARCHAR(50)    NULL,   -- PLM
    Status                  NVARCHAR(50)    NULL,   -- 状态
    ReportDuty              INT             NULL,   -- 述职
    ProjectType             NVARCHAR(50)    NULL,   -- 类型
    ProductGroup            NVARCHAR(100)   NULL,   -- 产品组
    ProductionWoType        NVARCHAR(100)   NULL,   -- 生产工单类型
    ProjectRowMark          NVARCHAR(50)    NULL,   -- 项目行标
    CreateTime              NVARCHAR(20)    NULL,   -- 创建时间 (keep source text; may be invalid date)
    ProjectShortCode        NVARCHAR(50)    NULL,   -- 项目简码
    Platform                NVARCHAR(50)    NULL,   -- 平台
    ProjectAlias            NVARCHAR(50)    NULL,   -- 项目代号
    MfgProjectName          NVARCHAR(255)   NULL,   -- 制造部项目名称
    ProjectGroupShortName   NVARCHAR(50)    NULL,   -- 项目组简称
    SecurityLevel           NVARCHAR(20)    NULL,   -- 项目保密等级
    ProjectTeam             NVARCHAR(100)   NULL,   -- 项目团队
    Gen                     NVARCHAR(50)    NULL,   -- Gen
    Mc                      NVARCHAR(50)    NULL,   -- MC
    Pc                      NVARCHAR(80)    NULL,   -- PC
    Pdm2                    NVARCHAR(50)    NULL,   -- PDM2
    Pm2                     NVARCHAR(50)    NULL,   -- PM2
    TransferStatus          NVARCHAR(50)    NULL,   -- 转产状态
    Status2                 NVARCHAR(50)    NULL,   -- 状态2
    ListInOut               NVARCHAR(20)    NULL,   -- 清单内/外
    ProjectNo               NVARCHAR(50)    NULL,   -- 项目号
    ProductGroup4           NVARCHAR(255)   NULL,   -- 产品组4
    ProjectNameMerged       NVARCHAR(255)   NULL,   -- 项目名称合并
    UploadTime              DATETIME        NOT NULL CONSTRAINT DF_PVA_ProjectList_UploadTime DEFAULT (GETDATE()),
    LastUpdateUser          NVARCHAR(80)    NULL,   -- 维护页：最后更新人（Excel 原表没有）
    UpdatedFlag             NVARCHAR(2)     NULL    -- 维护页：已更新 Y（Excel 原表没有）
);
GO
