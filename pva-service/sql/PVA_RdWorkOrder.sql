/*==============================================================================
  PVA_RdWorkOrder <- 新研发工单明细.xlsx
  SAP工单-发料：按项目号匹配，移动类型不属于 101/102/103 的金额合计
==============================================================================*/

IF OBJECT_ID(N'dbo.PVA_RdWorkOrder', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.PVA_RdWorkOrder
    (
        Plant             NVARCHAR(20)    NULL, -- 工厂
        ProductionOrder   NVARCHAR(50)    NULL, -- 生产订单
        ProjectNo         NVARCHAR(50)    NULL, -- 项目号
        CostCenter        NVARCHAR(50)    NULL, -- 成本中心
        LineBody          NVARCHAR(100)   NULL, -- 线体
        OrderStatus       NVARCHAR(200)   NULL, -- 订单状态
        PlannedOutput     DECIMAL(18, 3)  NULL, -- 计划产出
        MaterialNo        NVARCHAR(50)    NULL, -- 料号
        YieldRate         DECIMAL(18, 6)  NULL, -- 预估良率%
        MoveType          NVARCHAR(20)    NULL, -- 移动类型
        Qty               DECIMAL(18, 3)  NULL, -- 数量
        Unit              NVARCHAR(20)    NULL, -- 单位
        Amount            DECIMAL(18, 4)  NULL, -- 金额
        Currency          NVARCHAR(10)    NULL, -- 币种
        PostingDate       DATE            NULL, -- 过账日期
        UploadTime        DATETIME        NOT NULL
            CONSTRAINT DF_PVA_RdWorkOrder_UploadTime DEFAULT (GETDATE()),
        VersionNo         CHAR(6)         NOT NULL
    );
END
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes
               WHERE name = N'IX_PVA_RdWorkOrder_VersionNo'
                 AND object_id = OBJECT_ID(N'dbo.PVA_RdWorkOrder'))
    CREATE NONCLUSTERED INDEX IX_PVA_RdWorkOrder_VersionNo
        ON dbo.PVA_RdWorkOrder(VersionNo);
GO

IF NOT EXISTS (SELECT 1 FROM sys.indexes
               WHERE name = N'IX_PVA_RdWorkOrder_Version_Project'
                 AND object_id = OBJECT_ID(N'dbo.PVA_RdWorkOrder'))
    CREATE NONCLUSTERED INDEX IX_PVA_RdWorkOrder_Version_Project
        ON dbo.PVA_RdWorkOrder(VersionNo, ProjectNo)
        INCLUDE (MoveType, Amount);
GO
