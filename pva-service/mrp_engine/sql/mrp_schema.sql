-- =============================================================================
-- 研发场景 MRP 物料核算 · 数据模型（15 张表）
-- 库：ProjMTR
--
-- 说明：
--   * 本文件是**唯一权威**的建表脚本。Python 引擎 `mrp_schema.py` 直接读它执行，
--     Java 侧 `/mrp/schema/init` 也是转调 Python，不另存一份 DDL。
--   * 语句以 ; 分隔，不含 GO（pyodbc 不认 GO 批处理符）。
--   * 输入表 6 张（mrp_import_batch / mrp_item / mrp_bom / mrp_production_plan
--     / mrp_stock_opo / mrp_routing）
--     输出表 9 张（mrp_run / mrp_demand / mrp_supply / mrp_netting / mrp_pegging
--     / mrp_result / mrp_purchase_suggestion / mrp_production_suggestion
--     / mrp_exception）
-- =============================================================================


-- ---------------------------------------------------------------------------
-- 输入 0/6 · 导入批次留痕（每次 Excel 导入或接口同步一行，便于追溯与回滚）
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.mrp_import_batch', N'U') IS NULL
CREATE TABLE dbo.mrp_import_batch
(
    id              UNIQUEIDENTIFIER NOT NULL CONSTRAINT DF_mrp_import_batch_id DEFAULT (NEWID()),
    batch_no        NVARCHAR(30)     NOT NULL,          -- 导入批次号，如 IMP20261215-001
    table_name      NVARCHAR(50)     NOT NULL,          -- 目标表：mrp_bom / mrp_item / ...
    source_type     NVARCHAR(20)     NULL,              -- 手工维护 / 系统同步
    source_file     NVARCHAR(200)    NULL,              -- 来源文件名（系统同步时可为接口名）
    raw_rows        INT              NULL,              -- 原始行数
    kept_rows       INT              NULL,              -- 保留行数
    dropped_rows    INT              NULL,              -- 剔除行数（汇总行/空物料号等）
    dropped_detail  NVARCHAR(MAX)    NULL,              -- 剔除清单 JSON
    status          NVARCHAR(20)     NULL,              -- 成功 / 失败 / 已回滚
    message         NVARCHAR(1000)   NULL,
    operator        NVARCHAR(80)     NULL,
    created_at      DATETIME         NOT NULL CONSTRAINT DF_mrp_import_batch_created DEFAULT (GETDATE()),
    CONSTRAINT PK_mrp_import_batch PRIMARY KEY CLUSTERED (id)
);
;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_import_batch_no'
               AND object_id = OBJECT_ID(N'dbo.mrp_import_batch'))
CREATE UNIQUE NONCLUSTERED INDEX IX_mrp_import_batch_no
    ON dbo.mrp_import_batch (batch_no, table_name);
;


-- ---------------------------------------------------------------------------
-- 输入 1/6 · 物料主数据（mrp_item）
-- 字段与「物料主数据报表」导出结果逐列对应，22 列，不增补
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.mrp_item', N'U') IS NULL
CREATE TABLE dbo.mrp_item
(
    created_date            DATE            NULL,   -- 创建日期
    material_no             NVARCHAR(50)    NOT NULL, -- 物料号（主键）
    revision                NVARCHAR(10)    NULL,   -- 版次
    description             NVARCHAR(500)   NULL,   -- 物料描述（短文本）
    purchase_group_desc     NVARCHAR(100)   NULL,   -- 采购组描述
    mrp_controller          NVARCHAR(100)   NULL,   -- MRP控制者名称
    manufacturer            NVARCHAR(100)   NULL,   -- 制造商
    base_unit               NVARCHAR(10)    NULL,   -- 基本单位
    valuation_area          NVARCHAR(20)    NULL,   -- 评估范围
    min_order_qty           DECIMAL(18,4)   NULL,   -- 最小起订量 MOQ
    min_pack_qty            DECIMAL(18,4)   NULL,   -- 最小包装量
    delivery_days           INT             NULL,   -- 交货时间（天）
    goods_receipt_days      INT             NULL,   -- 收货处理时间（天）
    material_group          NVARCHAR(20)    NULL,   -- 物料组
    category_l1             NVARCHAR(50)    NULL,   -- 一级品类
    category_l2             NVARCHAR(50)    NULL,   -- 二级品类
    category_l3             NVARCHAR(50)    NULL,   -- 三级品类
    attr_description        NVARCHAR(200)   NULL,   -- 物料属性描述
    assembly_scrap_rate     DECIMAL(5,2)    NULL,   -- 装配报废率（%）
    is_in_house_made        NVARCHAR(5)     NULL,   -- 厂内自制：是 / 否
    plant_status            NVARCHAR(10)     NULL,  -- 工厂状态：启用 / 停用
    price_control           CHAR(1)         NULL,   -- 价格控制：S / V
    upload_batch            NVARCHAR(30)    NULL,
    source_file             NVARCHAR(200)   NULL,
    updated_by              NVARCHAR(80)    NULL,
    updated_at              DATETIME        NULL,
    CONSTRAINT PK_mrp_item PRIMARY KEY CLUSTERED (material_no)
);
;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_item_batch'
               AND object_id = OBJECT_ID(N'dbo.mrp_item'))
CREATE NONCLUSTERED INDEX IX_mrp_item_batch ON dbo.mrp_item (upload_batch);
;


-- ---------------------------------------------------------------------------
-- 输入 2/6 · BOM 展开表（mrp_bom）
-- 业务唯一键：Parent PN + BOM料号 + 版本 + 替代组
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.mrp_bom', N'U') IS NULL
CREATE TABLE dbo.mrp_bom
(
    id                  UNIQUEIDENTIFIER NOT NULL CONSTRAINT DF_mrp_bom_id DEFAULT (NEWID()),
    project_group       NVARCHAR(50)     NULL,   -- 项目组
    material_type       NVARCHAR(20)     NULL,   -- 物料类型
    machine_model       NVARCHAR(50)     NULL,   -- 机种
    project_code        NVARCHAR(50)     NULL,   -- 项目代码（匹配投产计划）
    pcba_part_no        NVARCHAR(50)     NULL,   -- 制程端/PCBA料号
    pcba_version        NVARCHAR(20)     NULL,   -- PCBA/EVB版本
    top_pn              NVARCHAR(50)     NULL,   -- Top PN
    parent_pn           NVARCHAR(50)     NOT NULL, -- Parent PN
    bom_pn              NVARCHAR(50)     NOT NULL, -- BOM料号（子件）
    bom_version         NVARCHAR(20)     NOT NULL, -- 版本 version
    owner               NVARCHAR(50)     NULL,
    part_type           NVARCHAR(20)     NULL,
    description         NVARCHAR(200)    NULL,
    qty_bom             DECIMAL(18,6)    NULL,   -- 单位用量
    scrap_rate          DECIMAL(5,2)     NULL,   -- 报废率（%），空按 0
    supplier            NVARCHAR(100)    NULL,
    remark              NVARCHAR(500)    NULL,
    alt_group           NVARCHAR(20)     NULL,   -- 替代组
    alt_priority        INT              NULL,   -- 替代组优先级（小=优先）
    material_phase      NVARCHAR(20)     NULL,
    upload_batch        NVARCHAR(30)     NULL,
    source_file         NVARCHAR(200)    NULL,
    updated_by          NVARCHAR(80)     NULL,
    updated_at          DATETIME         NULL,
    CONSTRAINT PK_mrp_bom PRIMARY KEY CLUSTERED (id)
);
;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_bom_project_parent'
               AND object_id = OBJECT_ID(N'dbo.mrp_bom'))
CREATE NONCLUSTERED INDEX IX_mrp_bom_project_parent
    ON dbo.mrp_bom (project_code, parent_pn) INCLUDE (bom_pn, qty_bom, bom_version);
;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_bom_pn'
               AND object_id = OBJECT_ID(N'dbo.mrp_bom'))
CREATE NONCLUSTERED INDEX IX_mrp_bom_pn ON dbo.mrp_bom (bom_pn);
;


-- ---------------------------------------------------------------------------
-- 机种产销宽表 · 时间列轴（一行 = 一个日期/周段列，对应 Sheet 动态表头）
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.mrp_mps_plan_period', N'U') IS NULL
CREATE TABLE dbo.mrp_mps_plan_period
(
    id            UNIQUEIDENTIFIER NOT NULL CONSTRAINT DF_mrp_mps_plan_period_id DEFAULT (NEWID()),
    file_id       INT              NOT NULL,
    upload_batch  NVARCHAR(30)     NULL,
    col_ord       INT              NOT NULL,   -- 0..n-1，与 Sheet 自左向右
    time_label    NVARCHAR(80)     NULL,       -- 如 26/1/15
    bucket_start  DATE             NOT NULL,
    bucket_end    DATE             NULL,
    month_key     NVARCHAR(10)     NULL,       -- 2026-1
    upload_time   DATETIME         NULL,
    CONSTRAINT PK_mrp_mps_plan_period PRIMARY KEY CLUSTERED (id),
    CONSTRAINT UQ_mrp_mps_plan_period_file_ord UNIQUE (file_id, col_ord),
    CONSTRAINT UQ_mrp_mps_plan_period_file_bucket UNIQUE (file_id, bucket_start)
);
;

-- 输入 3/6 · 投产计划 / 机种产销「项目」Sheet 长表（列序 = 来源 → 套序 → 固定列 A~T → 类别/时间 → MRP 老字段 → 审计）
-- 已有旧表列序混乱时：执行 sql/mrp_rebuild_production_plan.sql（删数重建，与下方 CREATE 一致）。
-- 一行 = 项目套 × 类别 × 时间列；MRP 运算只读 item_type = Plan Input；机种产销 source_kind = mps_project_long。
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.mrp_production_plan', N'U') IS NULL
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
    SalesForecastQty       DECIMAL(18,4)    NULL,
    BottleneckQty          DECIMAL(18,4)    NULL,
    OpticsYield            DECIMAL(9,6)     NULL,
    ModuleYield            DECIMAL(9,6)     NULL,
    OpticsCycle            DECIMAL(8,2)     NULL,
    ModuleCycle            DECIMAL(8,2)     NULL,
    OpticsPlant1000        DECIMAL(9,6)     NULL,
    OpticsPlant2000        DECIMAL(9,6)     NULL,
    OpticsPlant5000        DECIMAL(9,6)     NULL,
    OpticsPlant6000        DECIMAL(9,6)     NULL,
    OpticsPlantHuaiAn      DECIMAL(9,6)     NULL,
    OpticsPlantVietnam     DECIMAL(9,6)     NULL,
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
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_production_plan_scope'
               AND object_id = OBJECT_ID(N'dbo.mrp_production_plan'))
CREATE NONCLUSTERED INDEX IX_mrp_production_plan_scope
    ON dbo.mrp_production_plan (BucketStart, ItemType) INCLUDE (ProjectCode, PlanQty);
;
IF OBJECT_ID(N'dbo.mrp_mps_plan_period', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_mps_plan_period_file'
                   AND object_id = OBJECT_ID(N'dbo.mrp_mps_plan_period'))
CREATE NONCLUSTERED INDEX IX_mrp_mps_plan_period_file
    ON dbo.mrp_mps_plan_period (file_id, col_ord) INCLUDE (time_label, bucket_start);
;
IF OBJECT_ID(N'dbo.mrp_production_plan', N'U') IS NOT NULL
   AND COL_LENGTH('dbo.mrp_production_plan', 'suite_seq') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_production_plan_sheet'
                   AND object_id = OBJECT_ID(N'dbo.mrp_production_plan'))
CREATE NONCLUSTERED INDEX IX_mrp_production_plan_sheet
    ON dbo.mrp_production_plan (FileId, SuiteSeq, MetricSlot, PeriodColOrd)
    INCLUDE (ProjectCode, Metric, ValueRaw, BucketStart);
;
IF OBJECT_ID(N'dbo.mrp_production_plan', N'U') IS NOT NULL
   AND COL_LENGTH('dbo.mrp_production_plan', 'file_id') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_production_plan_file'
                   AND object_id = OBJECT_ID(N'dbo.mrp_production_plan'))
CREATE NONCLUSTERED INDEX IX_mrp_production_plan_file
    ON dbo.mrp_production_plan (FileId, ProjectCode, Metric, BucketStart);
;
IF OBJECT_ID(N'dbo.mrp_production_plan', N'U') IS NOT NULL
   AND NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_production_plan_metric'
                   AND object_id = OBJECT_ID(N'dbo.mrp_production_plan'))
CREATE NONCLUSTERED INDEX IX_mrp_production_plan_metric
    ON dbo.mrp_production_plan (ProjectCode, Metric, BucketStart);
;


-- ---------------------------------------------------------------------------
-- 输入 4/6 · 库存与在途（mrp_stock_opo）
-- 库存与 OPO 未结合并表；物料号为空的行是工厂小计/全局合计，须在导入前剔除
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.mrp_stock_opo', N'U') IS NULL
CREATE TABLE dbo.mrp_stock_opo
(
    id                      UNIQUEIDENTIFIER NOT NULL CONSTRAINT DF_mrp_stock_opo_id DEFAULT (NEWID()),
    plant                   NVARCHAR(20)     NULL,   -- 工厂
    material_no             NVARCHAR(50)     NOT NULL, -- 物料号（空行已在清洗阶段剔除）
    version                 NVARCHAR(10)     NULL,   -- 版次
    material_desc           NVARCHAR(500)    NULL,
    machine_model           NVARCHAR(50)     NULL,
    storage_location        NVARCHAR(50)     NULL,   -- 库位
    location_desc           NVARCHAR(200)    NULL,
    mes_qc_qty              DECIMAL(18,4)    NULL,   -- MES质检库存
    stock_qty               DECIMAL(18,4)    NULL,   -- 库存数量
    reserved_qty            DECIMAL(18,4)    NULL,   -- 预留数量
    stock_summary           DECIMAL(18,4)    NULL,   -- 库存汇总（可用库存口径）
    intercompany_open_qty   DECIMAL(18,4)    NULL,   -- 在外订单-公司间
    prpo_pending_qty        DECIMAL(18,4)    NULL,   -- 审核中的PRPO
    rd_opr_qty              DECIMAL(18,4)    NULL,   -- RD OPR
    po_executing_qty        DECIMAL(18,4)    NULL,   -- 执行中的PO
    unit_price              DECIMAL(18,6)    NULL,
    shipped_qty             DECIMAL(18,4)    NULL,
    in_transit_qty          DECIMAL(18,4)    NULL,   -- 在途数量（在途供给口径）
    so_open_qty             DECIMAL(18,4)    NULL,
    eta_date                DATE             NULL,   -- 预计到货日（源表无此列时由 OPO 月份推算）
    import_date             DATE             NULL,   -- 导入日期
    upload_batch            NVARCHAR(30)     NULL,
    source_file             NVARCHAR(200)    NULL,
    updated_by              NVARCHAR(80)     NULL,
    updated_at              DATETIME         NULL,
    CONSTRAINT PK_mrp_stock_opo PRIMARY KEY CLUSTERED (id)
);
;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_stock_opo_batch_mat'
               AND object_id = OBJECT_ID(N'dbo.mrp_stock_opo'))
CREATE NONCLUSTERED INDEX IX_mrp_stock_opo_batch_mat
    ON dbo.mrp_stock_opo (upload_batch, material_no);
;


-- ---------------------------------------------------------------------------
-- 输入 5/6 · 制程参数（mrp_routing）
-- 一行 = 项目下的一个制程端；日期列在导入时展开为 yield_date / yield_rate
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.mrp_routing', N'U') IS NULL
CREATE TABLE dbo.mrp_routing
(
    id                  UNIQUEIDENTIFIER NOT NULL CONSTRAINT DF_mrp_routing_id DEFAULT (NEWID()),
    machine_model       NVARCHAR(200)    NULL,
    project_name        NVARCHAR(300)    NULL,
    project_code        NVARCHAR(50)     NOT NULL,
    pc                  NVARCHAR(80)     NULL,
    prev_process        NVARCHAR(50)     NULL,
    main_process        NVARCHAR(50)     NULL,
    process_end_part    NVARCHAR(200)    NULL,
    process_plant       NVARCHAR(20)     NULL,   -- 厂别（CB→计划 Optics 厂别，Module→计划 Module 厂别）
    cycle_weeks         DECIMAL(4,1)     NULL,
    time_label          NVARCHAR(80)     NULL,   -- 周次标签，如 26/12/15
    bucket_start        DATE             NULL,   -- 周起始日
    yield_rate          DECIMAL(9,6)     NULL,   -- 该周良率（0~1 小数，1=100%）
    row_ord             INT              NULL,   -- 组内行序，与 Excel 一致
    upload_batch        NVARCHAR(30)     NULL,
    source_file         NVARCHAR(200)    NULL,
    updated_by          NVARCHAR(80)     NULL,
    updated_at          DATETIME         NULL,
    CONSTRAINT PK_mrp_routing PRIMARY KEY CLUSTERED (id)
);
;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_routing_project'
               AND object_id = OBJECT_ID(N'dbo.mrp_routing'))
CREATE NONCLUSTERED INDEX IX_mrp_routing_project
    ON dbo.mrp_routing (project_code, prev_process, main_process);
;


-- ---------------------------------------------------------------------------
-- 输出 1/9 · 运算批次（mrp_run）
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.mrp_run', N'U') IS NULL
CREATE TABLE dbo.mrp_run
(
    id              UNIQUEIDENTIFIER NOT NULL CONSTRAINT DF_mrp_run_id DEFAULT (NEWID()),
    run_no          NVARCHAR(30)     NOT NULL,   -- MRP20261215-001
    calc_version    NVARCHAR(20)     NOT NULL,   -- 光学投产-DP / 瓶颈分配-物料 / 6+6 组合执行版
    run_type        NVARCHAR(10)     NULL,       -- 全量 / 增量 / 指定项目
    run_date        DATETIME         NULL,
    snapshot_date   DATE             NULL,
    scope_start     DATE             NULL,       -- 计划期起点（周一）
    scope_end       DATE             NULL,       -- 计划期终点
    status          NVARCHAR(10)     NULL,       -- 运算中 / 完成 / 失败
    operator        NVARCHAR(80)     NULL,
    project_scope   NVARCHAR(MAX)    NULL,       -- 指定项目时的项目号 JSON 数组
    summary         NVARCHAR(MAX)    NULL,       -- 结果摘要 JSON
    log_path        NVARCHAR(500)    NULL,       -- 引擎日志文件
    message         NVARCHAR(1000)   NULL,
    started_at      DATETIME         NULL,
    finished_at     DATETIME         NULL,
    CONSTRAINT PK_mrp_run PRIMARY KEY CLUSTERED (id)
);
;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_run_no'
               AND object_id = OBJECT_ID(N'dbo.mrp_run'))
CREATE UNIQUE NONCLUSTERED INDEX IX_mrp_run_no ON dbo.mrp_run (run_no);
;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_run_date'
               AND object_id = OBJECT_ID(N'dbo.mrp_run'))
CREATE NONCLUSTERED INDEX IX_mrp_run_date ON dbo.mrp_run (run_date DESC);
;


-- ---------------------------------------------------------------------------
-- 输出 2/9 · 需求明细（mrp_demand）
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.mrp_demand', N'U') IS NULL
CREATE TABLE dbo.mrp_demand
(
    id                  UNIQUEIDENTIFIER NOT NULL CONSTRAINT DF_mrp_demand_id DEFAULT (NEWID()),
    run_id              UNIQUEIDENTIFIER NOT NULL,
    demand_no           NVARCHAR(30)     NULL,   -- DEM-20261215-0001
    material_no         NVARCHAR(50)     NOT NULL,
    week_start          DATE             NOT NULL,
    level               INT              NOT NULL,
    demand_type         NVARCHAR(20)     NULL,   -- 独立需求 / 相关需求
    demand_qty          DECIMAL(18,4)    NOT NULL,
    source_plan_id      UNIQUEIDENTIFIER NULL,   -- 独立需求 → mrp_production_plan.id
    parent_material_no  NVARCHAR(50)     NULL,   -- 相关需求 → 触发父件
    project_code        NVARCHAR(50)     NULL,
    bom_version         NVARCHAR(20)     NULL,
    requirement_date    DATE             NULL,
    created_at          DATETIME         NULL,
    -- 粗需求展示字段（正式 BOM 需求可为空）
    source_date         DATE             NULL,   -- 成品需求日
    source_metric       NVARCHAR(120)    NULL,
    process_stage       NVARCHAR(50)     NULL,   -- 大制程：Module/BOSA/CB/COC/PCBA
    process_plant       NVARCHAR(50)     NULL,
    cycle_weeks         DECIMAL(8,2)     NULL,
    plant_share         DECIMAL(9,6)     NULL,
    yield_rate          DECIMAL(9,6)     NULL,
    parent_qty          DECIMAL(18,4)    NULL,
    parent_date         DATE             NULL,
    source_qty          DECIMAL(18,4)    NULL,
    machine_model       NVARCHAR(100)    NULL,   -- 客户 / 机种（粗需求按客户拆行）
    CONSTRAINT PK_mrp_demand PRIMARY KEY CLUSTERED (id)
);
;
-- 旧库补列（幂等）
IF COL_LENGTH(N'dbo.mrp_demand', N'source_date') IS NULL
    ALTER TABLE dbo.mrp_demand ADD source_date DATE NULL;
IF COL_LENGTH(N'dbo.mrp_demand', N'source_metric') IS NULL
    ALTER TABLE dbo.mrp_demand ADD source_metric NVARCHAR(120) NULL;
IF COL_LENGTH(N'dbo.mrp_demand', N'process_stage') IS NULL
    ALTER TABLE dbo.mrp_demand ADD process_stage NVARCHAR(50) NULL;
IF COL_LENGTH(N'dbo.mrp_demand', N'process_plant') IS NULL
    ALTER TABLE dbo.mrp_demand ADD process_plant NVARCHAR(50) NULL;
IF COL_LENGTH(N'dbo.mrp_demand', N'cycle_weeks') IS NULL
    ALTER TABLE dbo.mrp_demand ADD cycle_weeks DECIMAL(8,2) NULL;
IF COL_LENGTH(N'dbo.mrp_demand', N'plant_share') IS NULL
    ALTER TABLE dbo.mrp_demand ADD plant_share DECIMAL(9,6) NULL;
IF COL_LENGTH(N'dbo.mrp_demand', N'yield_rate') IS NULL
    ALTER TABLE dbo.mrp_demand ADD yield_rate DECIMAL(9,6) NULL;
IF COL_LENGTH(N'dbo.mrp_demand', N'parent_qty') IS NULL
    ALTER TABLE dbo.mrp_demand ADD parent_qty DECIMAL(18,4) NULL;
IF COL_LENGTH(N'dbo.mrp_demand', N'parent_date') IS NULL
    ALTER TABLE dbo.mrp_demand ADD parent_date DATE NULL;
IF COL_LENGTH(N'dbo.mrp_demand', N'source_qty') IS NULL
    ALTER TABLE dbo.mrp_demand ADD source_qty DECIMAL(18,4) NULL;
IF COL_LENGTH(N'dbo.mrp_demand', N'machine_model') IS NULL
    ALTER TABLE dbo.mrp_demand ADD machine_model NVARCHAR(100) NULL;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_demand_run'
               AND object_id = OBJECT_ID(N'dbo.mrp_demand'))
CREATE NONCLUSTERED INDEX IX_mrp_demand_run
    ON dbo.mrp_demand (run_id, material_no, week_start);
;


-- ---------------------------------------------------------------------------
-- 输出 3/9 · 供给明细（mrp_supply）
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.mrp_supply', N'U') IS NULL
CREATE TABLE dbo.mrp_supply
(
    id              UNIQUEIDENTIFIER NOT NULL CONSTRAINT DF_mrp_supply_id DEFAULT (NEWID()),
    run_id          UNIQUEIDENTIFIER NOT NULL,
    material_no     NVARCHAR(50)     NOT NULL,
    week_start      DATE             NOT NULL,
    supply_type     NVARCHAR(20)     NULL,   -- 库存快照 / 在途 OPO / 计划订单
    supply_qty      DECIMAL(18,4)    NOT NULL,
    available_qty   DECIMAL(18,4)    NULL,
    source_ref      NVARCHAR(50)     NULL,
    created_at      DATETIME         NULL,
    CONSTRAINT PK_mrp_supply PRIMARY KEY CLUSTERED (id)
);
;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_supply_run'
               AND object_id = OBJECT_ID(N'dbo.mrp_supply'))
CREATE NONCLUSTERED INDEX IX_mrp_supply_run
    ON dbo.mrp_supply (run_id, material_no, week_start);
;


-- ---------------------------------------------------------------------------
-- 输出 4/9 · 净需求扣减（mrp_netting）
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.mrp_netting', N'U') IS NULL
CREATE TABLE dbo.mrp_netting
(
    id                  UNIQUEIDENTIFIER NOT NULL CONSTRAINT DF_mrp_netting_id DEFAULT (NEWID()),
    run_id              UNIQUEIDENTIFIER NOT NULL,
    material_no         NVARCHAR(50)     NOT NULL,
    week_start          DATE             NOT NULL,
    level               INT              NULL,
    opening_inventory   DECIMAL(18,4)    NULL,
    gross_req_qty       DECIMAL(18,4)    NULL,
    supply_qty          DECIMAL(18,4)    NULL,
    net_req_qty         DECIMAL(18,4)    NULL,
    planned_order_qty   DECIMAL(18,4)    NULL,
    ending_inventory    DECIMAL(18,4)    NULL,
    shortage_qty        DECIMAL(18,4)    NULL,
    CONSTRAINT PK_mrp_netting PRIMARY KEY CLUSTERED (id)
);
;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_netting_run'
               AND object_id = OBJECT_ID(N'dbo.mrp_netting'))
CREATE NONCLUSTERED INDEX IX_mrp_netting_run
    ON dbo.mrp_netting (run_id, material_no, week_start);
;


-- ---------------------------------------------------------------------------
-- 输出 5/9 · 供需匹配（mrp_pegging）
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.mrp_pegging', N'U') IS NULL
CREATE TABLE dbo.mrp_pegging
(
    id              UNIQUEIDENTIFIER NOT NULL CONSTRAINT DF_mrp_pegging_id DEFAULT (NEWID()),
    run_id          UNIQUEIDENTIFIER NOT NULL,
    demand_id       UNIQUEIDENTIFIER NOT NULL,
    supply_id       UNIQUEIDENTIFIER NOT NULL,
    matched_qty     DECIMAL(18,4)    NOT NULL,
    match_type      NVARCHAR(20)     NULL,   -- 自动匹配 / 手工调整 / 替代料
    matched_at      DATETIME         NULL,
    CONSTRAINT PK_mrp_pegging PRIMARY KEY CLUSTERED (id)
);
;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_pegging_run'
               AND object_id = OBJECT_ID(N'dbo.mrp_pegging'))
CREATE NONCLUSTERED INDEX IX_mrp_pegging_run ON dbo.mrp_pegging (run_id, demand_id);
;


-- ---------------------------------------------------------------------------
-- 输出 6/9 · 运算结果（mrp_result）
-- 前 6 个月按周，其后按月（bucket_kind 区分）
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.mrp_result', N'U') IS NULL
CREATE TABLE dbo.mrp_result
(
    id                      UNIQUEIDENTIFIER NOT NULL CONSTRAINT DF_mrp_result_id DEFAULT (NEWID()),
    run_id                  UNIQUEIDENTIFIER NOT NULL,
    material_no             NVARCHAR(50)     NOT NULL,
    description             NVARCHAR(500)    NULL,
    low_level_code          INT              NULL,
    week_start              DATE             NOT NULL,
    bucket_kind             NVARCHAR(10)     NULL,     -- week / month
    gross_req_qty           DECIMAL(18,4)    NULL,
    on_hand_qty             DECIMAL(18,4)    NULL,
    in_transit_qty          DECIMAL(18,4)    NULL,
    supply_qty              DECIMAL(18,4)    NULL,
    gap_qty                 DECIMAL(18,4)    NULL,
    suggested_qty           DECIMAL(18,4)    NULL,
    suggested_release_week  DATE             NULL,
    demand_week             DATE             NULL,
    parent_material_no      NVARCHAR(50)     NULL,
    project_code            NVARCHAR(50)     NULL,
    action_type             NVARCHAR(10)     NULL,     -- 采购 / 生产
    exception_code          NVARCHAR(20)     NULL,     -- 逾期 / 紧急
    CONSTRAINT PK_mrp_result PRIMARY KEY CLUSTERED (id)
);
;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_result_run_mat'
               AND object_id = OBJECT_ID(N'dbo.mrp_result'))
CREATE NONCLUSTERED INDEX IX_mrp_result_run_mat
    ON dbo.mrp_result (run_id, material_no, week_start) INCLUDE (gap_qty);
;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_result_run_week'
               AND object_id = OBJECT_ID(N'dbo.mrp_result'))
CREATE NONCLUSTERED INDEX IX_mrp_result_run_week
    ON dbo.mrp_result (run_id, week_start);
;


-- ---------------------------------------------------------------------------
-- 输出 7/9 · 采购建议（mrp_purchase_suggestion）
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.mrp_purchase_suggestion', N'U') IS NULL
CREATE TABLE dbo.mrp_purchase_suggestion
(
    id              UNIQUEIDENTIFIER NOT NULL CONSTRAINT DF_mrp_purchase_suggestion_id DEFAULT (NEWID()),
    suggestion_no   NVARCHAR(30)     NULL,   -- PUR-20261215-001
    run_id          UNIQUEIDENTIFIER NOT NULL,
    material_no     NVARCHAR(50)     NOT NULL,
    description     NVARCHAR(500)    NULL,
    supplier        NVARCHAR(100)    NULL,
    suggest_qty     DECIMAL(18,4)    NOT NULL,
    suggest_week    DATE             NULL,   -- 建议下单周次
    required_week   DATE             NULL,   -- 需求到料周次
    gap_reason      NVARCHAR(200)    NULL,
    status          NVARCHAR(20)     NULL,   -- 待确认 / 已确认 / 已导出 / 已关闭
    confirmed_by    NVARCHAR(80)     NULL,
    confirmed_at    DATETIME         NULL,
    remark          NVARCHAR(500)    NULL,
    CONSTRAINT PK_mrp_purchase_suggestion PRIMARY KEY CLUSTERED (id)
);
;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_purchase_suggestion_run'
               AND object_id = OBJECT_ID(N'dbo.mrp_purchase_suggestion'))
CREATE NONCLUSTERED INDEX IX_mrp_purchase_suggestion_run
    ON dbo.mrp_purchase_suggestion (run_id, material_no);
;


-- ---------------------------------------------------------------------------
-- 输出 8/9 · 生产建议（mrp_production_suggestion）
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.mrp_production_suggestion', N'U') IS NULL
CREATE TABLE dbo.mrp_production_suggestion
(
    id              UNIQUEIDENTIFIER NOT NULL CONSTRAINT DF_mrp_production_suggestion_id DEFAULT (NEWID()),
    suggestion_no   NVARCHAR(30)     NULL,   -- PROD-20261215-001
    run_id          UNIQUEIDENTIFIER NOT NULL,
    material_no     NVARCHAR(50)     NOT NULL,
    description     NVARCHAR(500)    NULL,
    process         NVARCHAR(30)     NULL,
    suggest_qty     DECIMAL(18,4)    NOT NULL,
    start_week      DATE             NULL,   -- 建议开工周次
    due_week        DATE             NULL,   -- 建议完工周次
    gap_reason      NVARCHAR(200)    NULL,
    status          NVARCHAR(20)     NULL,
    confirmed_by    NVARCHAR(80)     NULL,
    confirmed_at    DATETIME         NULL,
    remark          NVARCHAR(500)    NULL,
    CONSTRAINT PK_mrp_production_suggestion PRIMARY KEY CLUSTERED (id)
);
;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_production_suggestion_run'
               AND object_id = OBJECT_ID(N'dbo.mrp_production_suggestion'))
CREATE NONCLUSTERED INDEX IX_mrp_production_suggestion_run
    ON dbo.mrp_production_suggestion (run_id, material_no);
;


-- ---------------------------------------------------------------------------
-- 输出 9/9 · 例外信息（mrp_exception）
-- ---------------------------------------------------------------------------
IF OBJECT_ID(N'dbo.mrp_exception', N'U') IS NULL
CREATE TABLE dbo.mrp_exception
(
    id              UNIQUEIDENTIFIER NOT NULL CONSTRAINT DF_mrp_exception_id DEFAULT (NEWID()),
    run_id          UNIQUEIDENTIFIER NOT NULL,
    material_no     NVARCHAR(50)     NULL,
    week_start      DATE             NULL,
    exception_code  NVARCHAR(30)     NOT NULL, -- 缺BOM / 缺提前期 / 负库存 / 需求逾期 / 供应商缺失 / 替代组冲突
    severity        NVARCHAR(10)     NULL,     -- 高 / 中 / 低
    message         NVARCHAR(500)    NULL,
    created_at      DATETIME         NULL,
    CONSTRAINT PK_mrp_exception PRIMARY KEY CLUSTERED (id)
);
;
IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_mrp_exception_run'
               AND object_id = OBJECT_ID(N'dbo.mrp_exception'))
CREATE NONCLUSTERED INDEX IX_mrp_exception_run
    ON dbo.mrp_exception (run_id, exception_code);
;
