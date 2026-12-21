-- =============================================================================
-- 一次性：清空并重建 dbo.mrp_production_plan（规整列序，与 Excel「项目」Sheet 一致）
-- 会删除该表全部数据；机种产销时间轴 mrp_mps_plan_period 一并清空。
-- 在 ProjMTR 执行本脚本后，请重新上传机种产销工作簿。
-- 幂等：可重复执行（DROP + CREATE）。
-- =============================================================================

IF OBJECT_ID(N'dbo.v_mrp_mps_plan_long', N'V') IS NOT NULL
    DROP VIEW dbo.v_mrp_mps_plan_long;
;

IF OBJECT_ID(N'dbo.mrp_production_plan', N'U') IS NOT NULL
    DROP TABLE dbo.mrp_production_plan;
;

IF OBJECT_ID(N'dbo.mrp_mps_plan_period', N'U') IS NOT NULL
    TRUNCATE TABLE dbo.mrp_mps_plan_period;
;

CREATE TABLE dbo.mrp_production_plan
(
    Id                     UNIQUEIDENTIFIER NOT NULL CONSTRAINT DF_mrp_production_plan_id DEFAULT (NEWID()),

    UploadBatch            NVARCHAR(30)     NOT NULL,
    SourceKind             NVARCHAR(30)     NULL,
    FileId                 INT              NULL,
    PeriodKey              NVARCHAR(20)     NULL,
    SourceFile             NVARCHAR(200)    NULL,

    SuiteSeq               INT              NULL,
    MetricSlot             SMALLINT         NULL,
    SuiteAnchorExcelRow    INT              NULL,
    PeriodColOrd           INT              NULL,
    ExcelRow               INT              NULL,

    -- Excel「项目」Sheet 固定列。PascalCase，与 PVA 业务表（UploadTime、ProjectNo）一致。
    Dept                   NVARCHAR(80)     NULL,
    Rate                   NVARCHAR(200)    NULL,
    Pc                     NVARCHAR(50)     NULL,
    ProjectCode            NVARCHAR(50)     NOT NULL,
    RdZhPc                 NVARCHAR(50)     NULL,
    SmMm                   NVARCHAR(50)     NULL,
    Platform               NVARCHAR(50)     NULL,
    MajorModel             NVARCHAR(50)     NULL,
    ModelDpMrp             NVARCHAR(80)     NULL,
    Customer               NVARCHAR(100)    NULL,
    Config                 NVARCHAR(500)    NULL,
    LastMonthOpenWo        NVARCHAR(50)     NULL,
    WipModuleOutput        NVARCHAR(50)     NULL,
    ModuleStock            NVARCHAR(50)     NULL,
    VimStock               NVARCHAR(50)     NULL,
    OpenSalesPo            NVARCHAR(50)     NULL,
    TotalYield             NVARCHAR(500)    NULL,
    TotalCycle             DECIMAL(8,2)     NULL,
    PicVersion             NVARCHAR(50)     NULL,
    Multiplier             NVARCHAR(50)     NULL,
    SalesForecastPlant     NVARCHAR(20)     NULL,

    -- ===== 套内 18 个类别，各一列，顺序与 Excel「业务分类」完全一致 =====
    -- 1) 销售预测（5000）
    SalesForecastQty       DECIMAL(18,4)    NULL,
    -- 2) 瓶颈物料
    BottleneckQty          DECIMAL(18,4)    NULL,
    -- 3) Optics良率
    OpticsYield            DECIMAL(9,6)     NULL,
    -- 4) Module 良率
    ModuleYield            DECIMAL(9,6)     NULL,
    -- 5) Optics 周期
    OpticsCycle            DECIMAL(8,2)     NULL,
    -- 6) Module 周期
    ModuleCycle            DECIMAL(8,2)     NULL,
    -- 7~12) Optics 投产厂别
    OpticsPlant1000        DECIMAL(9,6)     NULL,
    OpticsPlant2000        DECIMAL(9,6)     NULL,
    OpticsPlant5000        DECIMAL(9,6)     NULL,
    OpticsPlant6000        DECIMAL(9,6)     NULL,
    OpticsPlantHuaiAn      DECIMAL(9,6)     NULL,
    OpticsPlantVietnam     DECIMAL(9,6)     NULL,
    -- 13~18) Module 投产厂别
    ModulePlant1000        DECIMAL(9,6)     NULL,
    ModulePlant2000        DECIMAL(9,6)     NULL,
    ModulePlant5000        DECIMAL(9,6)     NULL,
    ModulePlant6000        DECIMAL(9,6)     NULL,
    ModulePlantHuaiAn      DECIMAL(9,6)     NULL,
    ModulePlantVietnam     DECIMAL(9,6)     NULL,

    Metric                 NVARCHAR(120)    NULL,

    TimeLabel              NVARCHAR(80)     NULL,
    BucketStart            DATE             NULL,
    BucketType             NVARCHAR(10)     NULL,
    PlanQty                DECIMAL(18,4)    NULL,
    ValueRaw               NVARCHAR(500)    NULL,

    ItemType               NVARCHAR(50)     NOT NULL CONSTRAINT DF_mrp_production_plan_item_type DEFAULT (N'Raw'),

    UploadTime             DATETIME         NULL,
    UpdatedBy              NVARCHAR(80)     NULL,
    UpdatedAt              DATETIME         NULL,

    CONSTRAINT PK_mrp_production_plan PRIMARY KEY CLUSTERED (id)
);
;

CREATE NONCLUSTERED INDEX IX_mrp_production_plan_scope
    ON dbo.mrp_production_plan (BucketStart, ItemType) INCLUDE (ProjectCode, PlanQty);
;

CREATE NONCLUSTERED INDEX IX_mrp_production_plan_file
    ON dbo.mrp_production_plan (FileId, ProjectCode, Metric, BucketStart);
;

CREATE NONCLUSTERED INDEX IX_mrp_production_plan_metric
    ON dbo.mrp_production_plan (ProjectCode, Metric, BucketStart);
;

CREATE NONCLUSTERED INDEX IX_mrp_production_plan_sheet
    ON dbo.mrp_production_plan (FileId, SuiteSeq, MetricSlot, PeriodColOrd)
    INCLUDE (ProjectCode, Metric, ValueRaw, BucketStart);
;