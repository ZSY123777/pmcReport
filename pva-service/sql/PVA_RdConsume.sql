/*==============================================================================
  PVA_RdConsume  <- 研发物料消耗暂估_*.xlsx  仅导入 sheet 名 base%（如 base-2026）

  透视汇总-明细 / 汇总-分项目 由服务端按该表明细现算，不入库。

  Extra columns:
    UploadTime   DATETIME
    VersionNo    CHAR(6)    -- YYYYMM，再导入只替换当月

  Target database: ProjMTR
==============================================================================*/

IF OBJECT_ID(N'dbo.PVA_RdConsume', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PVA_RdConsume
    (
        Plant                   NVARCHAR(20)    NULL,   -- 工厂
        PeriodMonth             NVARCHAR(10)    NULL,   -- 期间, e.g. 1
        MaterialNo              NVARCHAR(50)    NULL,   -- 物料号
        MaterialDesc            NVARCHAR(500)   NULL,   -- 物料描述
        Qty                     DECIMAL(18, 3)  NULL,   -- 全部数量
        ReportCurrencyAmt       DECIMAL(18, 4)  NULL,   -- 报表货币值
        HeaderText              NVARCHAR(500)   NULL,   -- 凭证抬头文本
        MaterialDoc             NVARCHAR(50)    NULL,   -- 物料凭证
        CoDocNo                 NVARCHAR(50)    NULL,   -- CO凭证编号
        MoveType                NVARCHAR(20)    NULL,   -- 移动类型
        MoveTypeDesc            NVARCHAR(200)   NULL,   -- 移动类型描述
        NameText                NVARCHAR(200)   NULL,   -- 名称
        ApplyWoMaterial         NVARCHAR(50)    NULL,   -- 申请工单料号
        ApplyWoQty              DECIMAL(18, 3)  NULL,   -- 申请工单数量
        OrderNo                 NVARCHAR(50)    NULL,   -- 订单号
        OrderDesc               NVARCHAR(255)   NULL,   -- 订单描述
        ProjectNo               NVARCHAR(50)    NULL,   -- 项目号
        ProjectDesc             NVARCHAR(255)   NULL,   -- 项目描述
        GlAccount               NVARCHAR(50)    NULL,   -- 总账科目
        GlAccountDesc           NVARCHAR(200)   NULL,   -- 总帐科目描述
        CostCenter              NVARCHAR(50)    NULL,   -- 成本中心
        CostCenterDesc          NVARCHAR(255)   NULL,   -- 成本中心描述
        PurchaseDoc             NVARCHAR(50)    NULL,   -- 采购凭证
        PostingDate             DATE            NULL,   -- 过账日期
        VoucherNo               NVARCHAR(50)    NULL,   -- 凭证编号
        LineItem                NVARCHAR(20)    NULL,   -- 行项目
        Assignment              NVARCHAR(50)    NULL,   -- 分配
        MaterialType            NVARCHAR(50)    NULL,   -- 物料类型
        ValuationClass          NVARCHAR(20)    NULL,   -- 评估类
        FeeType1                NVARCHAR(50)    NULL,   -- 费用类型1
        CategoryL3              NVARCHAR(50)    NULL,   -- 品类三
        FxRate                  DECIMAL(18, 6)  NULL,   -- 折算汇率
        ReportCnyAmt            DECIMAL(18, 4)  NULL,   -- 报表货币值￥
        MaintProjectName        NVARCHAR(255)   NULL,   -- 项目描述（维护）
        MaintProjectNo          NVARCHAR(50)    NULL,   -- 维护项目号
        ProjectTeam             NVARCHAR(100)   NULL,   -- 项目团队
        FeeType12               NVARCHAR(50)    NULL,   -- 费用类型1 (第2列)
        FeeType2                NVARCHAR(50)    NULL,   -- 费用类型2
        FeeTypeFinal            NVARCHAR(50)    NULL,   -- 费用类型-最终
        FeeCategory             NVARCHAR(50)    NULL,   -- 费用大类
        WoYear2025              NVARCHAR(20)    NULL,   -- 25年工单
        SpecialAdj              NVARCHAR(20)    NULL,   -- 特殊调整
        FeeTypeInboundSplit     NVARCHAR(50)    NULL,   -- 费用类型-入库拆分
        FeeType3                NVARCHAR(50)    NULL,   -- 费用类型3
        FeeTypeDetail           NVARCHAR(100)   NULL,   -- 费用类型细化
        Remark                  NVARCHAR(500)   NULL,   -- 备注
        EcxScrapDetail          NVARCHAR(100)   NULL,   -- ECX报废-细化
        ScrapReason             NVARCHAR(200)   NULL,   -- 报废原因
        UploadTime              DATETIME        NOT NULL CONSTRAINT DF_PVA_RdConsume_UploadTime DEFAULT (GETDATE()),
        VersionNo               CHAR(6)         NOT NULL
    );
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_RdConsume_VersionNo'
               AND object_id = OBJECT_ID(N'dbo.PVA_RdConsume'))
    CREATE NONCLUSTERED INDEX IX_PVA_RdConsume_VersionNo ON dbo.PVA_RdConsume(VersionNo);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_RdConsume_Version_Project_Period'
               AND object_id = OBJECT_ID(N'dbo.PVA_RdConsume'))
    CREATE NONCLUSTERED INDEX IX_PVA_RdConsume_Version_Project_Period
        ON dbo.PVA_RdConsume(VersionNo, MaintProjectName, PeriodMonth)
        INCLUDE (ReportCnyAmt, FeeType3, FeeTypeDetail, SpecialAdj, WoYear2025, MaintProjectNo);
GO
